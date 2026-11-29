package dev.urinth.recordable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.urinth.recordable.replay.ReplayRing;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The replay buffer's control logic: when it starts, when it gives up, and how automatic clips are timed. No phone is needed. */
final class ReplayTest {
    private static final long S = 1_000_000_000L;
    /** A keyframe with its parameter sets (the way the phone's encoder delivers it) and a plain picture. */
    private static final byte[] KEYFRAME = {0, 0, 0, 1, 0x67, 0x64, 0x00, 0x1F, (byte) 0xAC, (byte) 0xD9, 0x40, 0x50, 0x05, (byte) 0xBB, 0x01, 0x10,
            0, 0, 0, 1, 0x68, (byte) 0xEB, (byte) 0xE3, (byte) 0xCB, 0x22, (byte) 0xC0, 0, 0, 1, 0x65, 1, 2, 3, 4, 5, 6};
    private static final byte[] PLAIN = {0, 0, 1, 0x41, 1, 2, 3, 4, 5, 6};

    private static final class Rig {
        final Path dir;
        final ConcurrentLinkedQueue<String> said = new ConcurrentLinkedQueue<>();
        final AtomicInteger starts = new AtomicInteger();
        final Replay replay;
        final Settings settings = new Settings();

        Rig() throws IOException {
            dir = TestFiles.tempDir();
            settings.saveToGallery = false;                    // clips go to <game folder>/recordings
            replay = new Replay(dir, said::add, (s, gameDir, w, h, say, ring) -> {
                starts.incrementAndGet();
                return null;                                   // "the video encoder could not be used"
            });
        }

        void fill(int seconds) {
            ReplayRing ring = replay.ring();
            ring.begin(640, 360, 30);
            for (int i = 0; i < seconds * 30; i++) {
                boolean key = i % 30 == 0;
                byte[] d = key ? KEYFRAME : PLAIN;
                ring.addVideo(d, 0, d.length, i * 33_333L, key ? 1 : 0);
            }
        }

        List<String> clips() throws IOException {
            Path folder = dir.resolve("recordings");
            if (!Files.isDirectory(folder)) {
                return List.of();
            }
            try (Stream<Path> files = Files.list(folder)) {
                List<String> names = new ArrayList<>();
                files.forEach(p -> names.add(p.getFileName().toString()));
                return names;
            }
        }

        boolean waitFor(String start) throws InterruptedException {
            for (int i = 0; i < 300; i++) {
                if (said.stream().anyMatch(m -> m.startsWith(start))) {
                    return true;
                }
                Thread.sleep(20);
            }
            return false;
        }

        void close() {
            TestFiles.deleteTree(dir);
        }
    }

    @Test
    void nothingRunsWhileTheBufferIsOff() throws Exception {
        Rig r = new Rig();
        try {
            for (int i = 0; i < 100; i++) {
                r.replay.tick(true, false, false, 1280, 720, r.settings, (10 + i) * S);
            }
            assertEquals(0, r.starts.get());
            assertTrue(r.said.isEmpty(), r.said.toString());
            assertFalse(Replay.enabled(r.settings));
            assertTrue(r.replay.status(r.settings).startsWith("Replay buffer: off"));
        } finally {
            r.close();
        }
    }

    @Test
    void itStartsInAWorldAfterAShortDelayAndNeverInAMenu() throws Exception {
        Rig r = new Rig();
        try {
            r.settings.replaySeconds = 30;
            r.replay.tick(false, false, false, 1280, 720, r.settings, 10 * S);
            r.replay.tick(false, false, false, 1280, 720, r.settings, 20 * S);
            assertEquals(0, r.starts.get(), "no world, no buffer");
            r.replay.tick(true, false, false, 1280, 720, r.settings, 30 * S);
            assertEquals(0, r.starts.get(), "the join is not slowed down by it");
            r.replay.tick(true, false, false, 1280, 720, r.settings, 30 * S + Replay.START_DELAY_NS + 1);
            assertEquals(1, r.starts.get());
        } finally {
            r.close();
        }
    }

    @Test
    void aStartThatFailsIsNotRepeatedUntilTheSettingsChange() throws Exception {
        Rig r = new Rig();
        try {
            r.settings.replaySeconds = 60;
            long t = 100 * S;
            r.replay.tick(true, false, false, 1280, 720, r.settings, t);
            t += 4 * S;
            r.replay.tick(true, false, false, 1280, 720, r.settings, t);
            assertEquals(1, r.starts.get());
            assertTrue(r.said.stream().anyMatch(m -> m.contains("stays off until")), r.said.toString());
            for (int i = 0; i < 50; i++) {
                t += S;
                r.replay.tick(true, false, false, 1280, 720, r.settings, t);
            }
            assertEquals(1, r.starts.get(), "it does not try again and again");
            r.replay.settingsChanged();
            t += S;
            r.replay.tick(true, false, false, 1280, 720, r.settings, t);
            assertEquals(2, r.starts.get(), "a new chance after the player changed something");
            assertTrue(r.replay.status(r.settings).contains("stopped"), r.replay.status(r.settings));
        } finally {
            r.close();
        }
    }

    @Test
    void noBufferWhileARecordingHoldsTheEncoder() throws Exception {
        Rig r = new Rig();
        try {
            r.settings.replaySeconds = 30;
            long t = 100 * S;
            r.replay.tick(true, false, true, 1280, 720, r.settings, t);
            t += 10 * S;
            r.replay.tick(true, false, true, 1280, 720, r.settings, t);
            assertEquals(0, r.starts.get(), "the recording feeds the buffer itself");
            assertTrue(r.replay.status(r.settings).contains("fed by the recording"), r.replay.status(r.settings));
        } finally {
            r.close();
        }
    }

    @Test
    void withoutThePhonesVideoChipThePlayerIsToldOnce() throws Exception {
        Rig r = new Rig();
        try {
            r.settings.replaySeconds = 30;
            r.settings.hardwareEncoder = false;
            long t = 100 * S;
            for (int i = 0; i < 30; i++) {
                t += S;
                r.replay.tick(true, false, false, 1280, 720, r.settings, t);
            }
            assertEquals(0, r.starts.get());
            assertEquals(1, r.said.stream().filter(m -> m.contains("video chip")).count(), r.said.toString());
        } finally {
            r.close();
        }
    }

    @Test
    void asksToSwitchTheBufferOnWhenAClipIsWantedWithoutIt() throws Exception {
        Rig r = new Rig();
        try {
            r.replay.clipNow(r.settings);
            assertTrue(r.said.stream().anyMatch(m -> m.contains("buffer is off")), r.said.toString());
            r.settings.replaySeconds = 30;
            r.replay.clipNow(r.settings);
            assertTrue(r.said.stream().anyMatch(m -> m.contains("holds nothing yet")), r.said.toString());
        } finally {
            r.close();
        }
    }

    @Test
    void aClipIsSavedAsAFileInTheRecordingsFolder() throws Exception {
        Rig r = new Rig();
        try {
            r.settings.replaySeconds = 30;
            r.fill(12);
            r.replay.clipNow(r.settings);
            assertTrue(r.waitFor("Clip saved"), r.said.toString());
            List<String> clips = r.clips();
            assertEquals(1, clips.size(), clips.toString());
            assertTrue(clips.get(0).startsWith("clip_") && clips.get(0).endsWith("_clip.mp4"), clips.get(0));
            assertTrue(Files.size(r.dir.resolve("recordings").resolve(clips.get(0))) > 100);
            assertTrue(r.replay.lastWasSaved());
            assertTrue(r.replay.sinceLastResultMs() < 5000);
        } finally {
            r.close();
        }
    }

    @Test
    void eventsThatComeCloseTogetherMakeOneClipAfterThePostRoll() throws Exception {
        Rig r = new Rig();
        try {
            r.settings.autoClip = true;
            r.fill(15);
            long t = 100 * S;
            r.replay.tick(true, false, true, 1280, 720, r.settings, t);          // a recording feeds the buffer: it is live
            r.replay.trigger("death", 3000, r.settings, t);
            assertTrue(r.replay.hasPending());
            r.replay.trigger("kill", 2000, r.settings, t + S);                   // moves the end of the clip a little, adds no clip
            r.replay.tick(true, false, true, 1280, 720, r.settings, t + 2 * S);
            assertTrue(r.replay.hasPending(), "the post-roll is not over");
            assertEquals(0, r.clips().size());
            r.replay.tick(true, false, true, 1280, 720, r.settings, t + 3 * S + 1);
            assertFalse(r.replay.hasPending(), "the clip was started");
            assertTrue(r.waitFor("Clip saved"), r.said.toString());
            assertEquals(1, r.clips().size(), r.clips().toString());
            assertTrue(r.clips().get(0).endsWith("_death.mp4"), r.clips().toString());
        } finally {
            r.close();
        }
    }

    @Test
    void twoAutomaticClipsAreNeverCloserThanAFewSeconds() throws Exception {
        Rig r = new Rig();
        try {
            r.settings.autoClip = true;
            r.fill(15);
            long t = 100 * S;
            r.replay.tick(true, false, true, 1280, 720, r.settings, t);
            r.replay.trigger("death", 1000, r.settings, t);
            r.replay.tick(true, false, true, 1280, 720, r.settings, t + 2 * S);
            assertFalse(r.replay.hasPending());
            r.replay.trigger("dimension", 1000, r.settings, t + 3 * S);
            assertFalse(r.replay.hasPending(), "too soon after the last one");
            r.replay.trigger("dimension", 1000, r.settings, t + 12 * S);
            assertTrue(r.replay.hasPending(), "after the pause between clips it works again");
            assertTrue(r.waitFor("Clip saved"), "the first clip finishes before the folder is removed");
        } finally {
            r.close();
        }
    }

    @Test
    void aFightThatNeverEndsDoesNotHoldTheClipBackForEver() throws Exception {
        Rig r = new Rig();
        try {
            r.settings.autoClip = true;
            r.fill(15);
            long t = 100 * S;
            r.replay.tick(true, false, true, 1280, 720, r.settings, t);
            for (int i = 0; i < 40; i++) {
                r.replay.trigger("kill", 3000, r.settings, t + i * S);
            }
            r.replay.tick(true, false, true, 1280, 720, r.settings, t + Replay.MAX_WAIT_NS + 1);
            assertFalse(r.replay.hasPending(), "saved at the latest " + Replay.MAX_WAIT_NS / S + " s after the first kill");
            assertTrue(r.waitFor("Clip saved"), r.said.toString());
        } finally {
            r.close();
        }
    }

    @Test
    void automaticClipsNeedAnAutoClipSettingALiveBufferAndSomethingInIt() throws Exception {
        Rig r = new Rig();
        try {
            r.fill(15);
            long t = 100 * S;
            r.replay.tick(true, false, true, 1280, 720, r.settings, t);
            r.replay.trigger("death", 1000, r.settings, t);
            assertFalse(r.replay.hasPending(), "auto-clips are off");
            r.settings.autoClip = true;
            r.replay.tick(true, false, false, 1280, 720, r.settings, t + S);     // nobody feeds the buffer now
            r.replay.trigger("death", 1000, r.settings, t + S);
            assertFalse(r.replay.hasPending(), "the buffer is not running");
            r.replay.tick(true, false, true, 1280, 720, r.settings, t + 2 * S);
            r.replay.ring().begin(640, 360, 30);                                  // an empty buffer
            r.replay.trigger("death", 1000, r.settings, t + 2 * S);
            assertFalse(r.replay.hasPending(), "nothing to save");
        } finally {
            r.close();
        }
    }

    @Test
    void aClipThatWaitsIsSavedWhenTheRecordingTakesOverTheEncoder() throws Exception {
        Rig r = new Rig();
        try {
            r.settings.autoClip = true;
            r.fill(15);
            long t = 100 * S;
            r.replay.tick(true, false, true, 1280, 720, r.settings, t);
            r.replay.trigger("advancement", 3000, r.settings, t);
            assertTrue(r.replay.hasPending());
            r.replay.handOver(r.settings, t + S);                                 // a recording starts: the buffer is emptied then
            assertFalse(r.replay.hasPending());
            assertNotNull(r.replay.ringFor(r.settings));                          // this empties the buffer
            assertTrue(r.waitFor("Clip saved"), r.said.toString());
            assertEquals(1, r.clips().size());
            assertTrue(r.clips().get(0).endsWith("_advancement.mp4"), r.clips().toString());
        } finally {
            r.close();
        }
    }

    @Test
    void theBufferIsOnlyHandedToARecordingWhenItIsWanted() throws Exception {
        Rig r = new Rig();
        try {
            assertEquals(null, r.replay.ringFor(r.settings), "off: the recording does not feed it");
            r.settings.replaySeconds = 60;
            assertNotNull(r.replay.ringFor(r.settings));
            r.settings.replaySeconds = 0;
            r.settings.autoClip = true;
            assertNotNull(r.replay.ringFor(r.settings), "automatic clips alone need it too");
            assertEquals(Replay.AUTO_ONLY_SECONDS, Replay.bufferSeconds(r.settings));
        } finally {
            r.close();
        }
    }

    @Test
    void theSecondsThatFitDependOnTheQuality() {
        Settings s = new Settings();
        s.preset = Settings.Preset.BALANCED;
        s.fpsCap = 30;
        int balanced = Replay.possibleSeconds(s);
        s.preset = Settings.Preset.ULTRA;
        s.fpsCap = 90;
        int ultra = Replay.possibleSeconds(s);
        assertTrue(balanced > 60, "balanced 30 fps: " + balanced);
        assertTrue(ultra < 20 && ultra > 3, "ultra 90 fps: " + ultra);
        assertTrue(Replay.signature(s).contains("ultra"));
        Settings other = new Settings();
        other.preset = Settings.Preset.ULTRA;
        other.fpsCap = 60;
        assertFalse(Replay.signature(s).equals(Replay.signature(other)), "a change of the frame rate rebuilds the buffer's session");
    }
}
