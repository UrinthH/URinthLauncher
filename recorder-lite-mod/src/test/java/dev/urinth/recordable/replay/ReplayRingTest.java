package dev.urinth.recordable.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The memory buffer: what it keeps, what it drops, and where a clip starts. */
final class ReplayRingTest {
    private static final int FPS = 30;
    private static final long FRAME_US = 1_000_000L / FPS;

    /** Adds {@code seconds} of pictures, a keyframe every {@code gopSeconds}; each picture has {@code size} bytes. */
    private static void fill(ReplayRing ring, int seconds, int gopSeconds, int size, long startUs) {
        int frames = seconds * FPS;
        for (int i = 0; i < frames; i++) {
            boolean key = i % (gopSeconds * FPS) == 0;
            byte[] d = new byte[size];
            d[0] = (byte) (key ? 0x65 : 0x41);
            ring.addVideo(d, 0, d.length, startUs + i * FRAME_US, key ? 1 : 0);
        }
    }

    @Test
    void itKeepsAboutTheLastSecondsAndDropsTheRest() {
        ReplayRing ring = new ReplayRing();
        ring.setLimits(5, 48L << 20);
        ring.begin(640, 360, FPS);
        fill(ring, 40, 1, 500, 0);
        long kept = ring.bufferedMs();
        assertTrue(kept <= 5000 + ReplayRing.KEYFRAME_SLACK_MS, "kept " + kept + " ms");
        assertTrue(kept >= 4900, "kept " + kept + " ms");
        assertEquals(40 * FPS, ring.pictureCount(), "every picture was counted when it arrived");
    }

    @Test
    void aClipStartsAtAKeyframeAndIsAtLeastAsLongAsAsked() {
        ReplayRing ring = new ReplayRing();
        ring.setLimits(30, 48L << 20);
        ring.begin(640, 360, FPS);
        fill(ring, 20, 1, 400, 5_000_000L);
        ReplayRing.Clip clip = ring.snapshot(7000);
        assertNotNull(clip);
        assertTrue(clip.video.get(0).key, "a video can only start at a keyframe");
        long ms = clip.durationMs();
        assertTrue(ms >= 7000 && ms <= 8100, "asked for 7 s, got " + ms + " ms");
        assertEquals(640, clip.width);
        assertEquals(360, clip.height);
        assertEquals(FPS, clip.fps);
        for (int i = 1; i < clip.video.size(); i++) {
            assertTrue(clip.video.get(i).ptsUs > clip.video.get(i - 1).ptsUs, "pictures stay in order");
        }
    }

    @Test
    void askingForMoreThanThereIsGivesEverythingFromTheFirstKeyframe() {
        ReplayRing ring = new ReplayRing();
        ring.setLimits(120, 48L << 20);
        ring.begin(640, 360, FPS);
        ring.addVideo(new byte[]{0x41, 1}, 0, 2, 0, 0);                 // a plain picture first: cannot start a clip
        fill(ring, 3, 1, 300, 100_000L);
        ReplayRing.Clip clip = ring.snapshot(60_000);
        assertNotNull(clip);
        assertTrue(clip.video.get(0).key);
        assertEquals(100_000L, clip.video.get(0).ptsUs, "starts at the first keyframe there is");
        assertEquals(3 * FPS, clip.video.size());
    }

    @Test
    void withoutAKeyframeThereIsNoClip() {
        ReplayRing ring = new ReplayRing();
        ring.begin(640, 360, FPS);
        assertNull(ring.snapshot(5000), "nothing yet");
        ring.addVideo(new byte[]{0x41, 1}, 0, 2, 0, 0);
        ring.addVideo(new byte[]{0x41, 2}, 0, 2, FRAME_US, 0);
        assertNull(ring.snapshot(5000), "only plain pictures");
    }

    @Test
    void theMemoryLimitDropsOldPicturesEvenWithinTheTimeLimit() {
        ReplayRing ring = new ReplayRing();
        ring.setLimits(120, 2L << 20);                                   // 2 MB for up to 2 minutes
        ring.begin(1280, 720, FPS);
        fill(ring, 20, 1, 100_000, 0);                                   // 3 MB per second of play (a keyframe every second)
        // a second of play is 3 MB, more than the limit: the newest keyframe and what follows it stay, so a clip can still be made
        assertTrue(ring.bufferedBytes() <= 30 * 100_000L + 100_000, "holds " + ring.bufferedBytes() + " bytes");
        assertTrue(ring.bufferedMs() <= 1000, "only the last second is kept: " + ring.bufferedMs());
        ReplayRing.Clip clip = ring.snapshot(60_000);
        assertNotNull(clip, "there is still a keyframe to start from");
        assertTrue(clip.video.get(0).key);
    }

    @Test
    void soundFromJustBeforeTheClipToItsEndGoesIntoTheClip() {
        ReplayRing ring = new ReplayRing();
        ring.setLimits(30, 48L << 20);
        ring.begin(640, 360, FPS);
        ring.enableAudio(48000, 2);
        ring.setAudioConfig(new byte[]{0x11, (byte) 0x90});
        long frameUs = 1024L * 1_000_000L / 48000;
        for (int i = 0; i < 20 * 47; i++) {
            ring.writeAudio(new byte[]{(byte) (i & 0x7F), 1, 2, 3}, 0, 4, i * frameUs);
        }
        fill(ring, 20, 1, 300, 0);
        ReplayRing.Clip clip = ring.snapshot(6000);
        assertNotNull(clip);
        assertTrue(clip.hasSound());
        assertEquals(48000, clip.audioRate);
        assertEquals(2, clip.audioChannels);
        long first = clip.video.get(0).ptsUs;
        long firstAudio = clip.audio.get(0).ptsUs;
        assertTrue(firstAudio >= first - 100_000 - frameUs && firstAudio <= first, "the sound starts just before the picture: " + (first - firstAudio));
        long lastAudio = clip.audio.get(clip.audio.size() - 1).ptsUs;
        assertTrue(lastAudio >= 19_000_000L, "the sound reaches the end of the clip");
        assertTrue(ring.hasSound());
    }

    @Test
    void soundThatNoPictureEverFollowsDoesNotPileUp() {
        ReplayRing ring = new ReplayRing();
        ring.begin(640, 360, FPS);
        ring.enableAudio(48000, 2);
        for (int i = 0; i < 20_000; i++) {
            ring.writeAudio(new byte[100], 0, 100, i * 21_333L);
        }
        assertTrue(ring.bufferedBytes() <= 2000 * 100, "held " + ring.bufferedBytes());
    }

    @Test
    void parameterSetsAreKeptApartAndAreNotPictures() {
        ReplayRing ring = new ReplayRing();
        ring.begin(640, 360, FPS);
        ring.addVideo(new byte[]{0, 0, 0, 1, 0x67, 1, 2}, 0, 7, 0, 2);   // the encoder's codec-config buffer
        fill(ring, 2, 1, 200, 0);
        assertEquals(2 * FPS, ring.pictureCount());
        ReplayRing.Clip clip = ring.snapshot(1000);
        assertNotNull(clip);
        assertEquals(1, clip.config.size());
        assertEquals(0x67, clip.config.get(0)[4]);
    }

    @Test
    void aKeyframeIsAlsoRecognisedByItsSliceTypeWhenTheFlagIsMissing() {
        byte[] idr = {0, 0, 0, 1, 0x67, 1, 2, 0, 0, 0, 1, 0x68, 3, 0, 0, 1, 0x65, 9, 9};
        byte[] plain = {0, 0, 1, 0x41, 9, 9, 9};
        assertTrue(ReplayRing.hasIdr(idr, 0, idr.length));
        assertFalse(ReplayRing.hasIdr(plain, 0, plain.length));
        ReplayRing ring = new ReplayRing();
        ring.begin(320, 180, FPS);
        ring.addVideo(idr, 0, idr.length, 0, 0);
        ring.addVideo(plain, 0, plain.length, FRAME_US, 0);
        ReplayRing.Clip clip = ring.snapshot(1000);
        assertNotNull(clip);
        assertEquals(2, clip.video.size());
        assertTrue(clip.video.get(0).key);
        assertFalse(clip.video.get(1).key);
    }

    @Test
    void aNewStreamForgetsTheOldOne() {
        ReplayRing ring = new ReplayRing();
        ring.begin(640, 360, FPS);
        ring.enableAudio(48000, 2);
        ring.setAudioConfig(new byte[]{0x11, (byte) 0x90});
        ring.writeAudio(new byte[10], 0, 10, 0);
        fill(ring, 3, 1, 200, 0);
        assertTrue(ring.bufferedMs() > 0);
        ring.begin(854, 480, 60);
        assertEquals(0, ring.bufferedMs());
        assertEquals(0, ring.bufferedBytes());
        assertEquals(0, ring.pictureCount());
        assertFalse(ring.hasSound());
        assertNull(ring.snapshot(1000));
    }

    @Test
    void aClipIsNotChangedWhenTheBufferMovesOn() {
        ReplayRing ring = new ReplayRing();
        ring.setLimits(3, 48L << 20);
        ring.begin(640, 360, FPS);
        fill(ring, 5, 1, 200, 0);
        ReplayRing.Clip clip = ring.snapshot(2000);
        assertNotNull(clip);
        int pictures = clip.video.size();
        long first = clip.video.get(0).ptsUs;
        fill(ring, 30, 1, 200, 10_000_000L);                             // the buffer moves far on
        assertEquals(pictures, clip.video.size());
        assertEquals(first, clip.video.get(0).ptsUs);
    }

    @Test
    void theDescriptionSaysHowFullTheBufferIs() {
        ReplayRing ring = new ReplayRing();
        ring.setLimits(30, 48L << 20);
        ring.begin(640, 360, FPS);
        fill(ring, 10, 1, 1000, 0);
        String d = ring.describe();
        assertTrue(d.startsWith("replay buffer: 10.0 s of 30.0 s"), d);
        assertTrue(d.contains("MB of 48 MB"), d);
    }
}
