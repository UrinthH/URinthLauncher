package dev.urinth.recordable.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.urinth.recordable.TestFiles;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A clip cut from the buffer becomes a normal fragmented MP4, with the picture from a keyframe on and the sound that goes with it. */
final class ClipWriterTest {
    private static final byte[] SPS = {0x67, 0x64, 0x00, 0x1F, (byte) 0xAC, (byte) 0xD9, 0x40, 0x50, 0x05, (byte) 0xBB, 0x01, 0x10};
    private static final byte[] PPS = {0x68, (byte) 0xEB, (byte) 0xE3, (byte) 0xCB, 0x22, (byte) 0xC0};
    private static final byte[] SC4 = {0, 0, 0, 1};
    private static final byte[] SC3 = {0, 0, 1};
    private static final byte[] ASC = {0x11, (byte) 0x90};
    private static final int FPS = 30;
    private static final long FRAME_US = 1_000_000L / FPS;
    private static final long AAC_US = 1024L * 1_000_000L / 48000;

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] p : parts) {
            o.write(p, 0, p.length);
        }
        return o.toByteArray();
    }

    private static byte[] nal(int header, int seed, int payload) {
        byte[] n = new byte[1 + payload];
        n[0] = (byte) header;
        for (int i = 1; i < n.length; i++) {
            n[i] = (byte) (0x10 + (seed * 31 + i * 7) % 0xE0);
        }
        return n;
    }

    private static ReplayRing ring(int seconds, boolean sound) {
        ReplayRing ring = new ReplayRing();
        ring.setLimits(60, 48L << 20);
        ring.begin(640, 360, FPS);
        if (sound) {
            ring.enableAudio(48000, 2);
            ring.setAudioConfig(ASC);
        }
        int frames = seconds * FPS;
        long nextAudio = 0;
        for (int i = 0; i < frames; i++) {
            long pts = 2_000_000L + i * FRAME_US;
            if (sound) {
                while (nextAudio <= pts) {
                    ring.writeAudio(new byte[]{(byte) 0x21, (byte) (nextAudio / AAC_US), 7, 7, 7, 7}, 0, 6, nextAudio);
                    nextAudio += AAC_US;
                }
            }
            boolean key = i % FPS == 0;
            byte[] data = key ? join(SC4, SPS, SC4, PPS, SC3, nal(0x65, i, 80)) : join(SC3, nal(0x41, i, 80));
            ring.addVideo(data, 0, data.length, pts, key ? 1 : 0);
        }
        return ring;
    }

    // ---- reading the result ---------------------------------------------------------------------------------------------------

    private static long u32(byte[] d, int p) {
        return ((d[p] & 0xFFL) << 24) | ((d[p + 1] & 0xFFL) << 16) | ((d[p + 2] & 0xFFL) << 8) | (d[p + 3] & 0xFFL);
    }

    private static String type(byte[] d, int p) {
        return new String(d, p + 4, 4, StandardCharsets.ISO_8859_1);
    }

    /** Samples per track, counted from every fragment (moof > traf > tfhd, trun). */
    private static Map<Long, Long> samplesPerTrack(byte[] d) {
        Map<Long, Long> out = new HashMap<>();
        int p = 0;
        while (p + 8 <= d.length) {
            long size = u32(d, p);
            if (size < 8 || p + size > d.length) {
                break;
            }
            if (type(d, p).equals("moof")) {
                int q = p + 8;
                int end = (int) (p + size);
                while (q + 8 <= end) {
                    long s2 = u32(d, q);
                    if (type(d, q).equals("traf")) {
                        long track = -1;
                        long count = 0;
                        int r = q + 8;
                        int e2 = (int) (q + s2);
                        while (r + 8 <= e2) {
                            long s3 = u32(d, r);
                            if (type(d, r).equals("tfhd")) {
                                track = u32(d, r + 12);
                            } else if (type(d, r).equals("trun")) {
                                count += u32(d, r + 12);
                            }
                            r += (int) s3;
                        }
                        out.merge(track, count, Long::sum);
                    }
                    q += (int) s2;
                }
            }
            p += (int) size;
        }
        return out;
    }

    private static boolean hasBox(byte[] d, String type) {
        int p = 0;
        while (p + 8 <= d.length) {
            long size = u32(d, p);
            if (size < 8 || p + size > d.length) {
                return false;
            }
            if (type(d, p).equals(type)) {
                return true;
            }
            p += (int) size;
        }
        return false;
    }

    // ---- tests ----------------------------------------------------------------------------------------------------------------

    @Test
    void aClipWithSoundHasAPictureTrackAndASoundTrack() throws IOException {
        Path dir = TestFiles.tempDir();
        try {
            ReplayRing ring = ring(10, true);
            ReplayRing.Clip clip = ring.snapshot(4000);
            assertTrue(clip.hasSound());
            Path file = dir.resolve("clip.mp4");
            ClipWriter.Result r = ClipWriter.write(clip, file);
            assertTrue(r.withSound);
            assertEquals(Files.size(file), r.fileBytes);
            assertTrue(r.durationMs >= 4000 && r.durationMs <= 5100, "duration " + r.durationMs);
            byte[] d = Files.readAllBytes(file);
            assertEquals("ftyp", type(d, 0), "it starts like a video file");
            assertTrue(hasBox(d, "moov"));
            Map<Long, Long> tracks = samplesPerTrack(d);
            assertEquals((long) clip.video.size(), (long) tracks.get(1L), "every picture of the clip is in the file");
            long audio = tracks.getOrDefault(2L, 0L);
            double seconds = clip.video.size() / (double) FPS;
            assertTrue(audio >= seconds * 46 && audio <= seconds * 48 + 10, audio + " sound frames for " + seconds + " s");
        } finally {
            TestFiles.deleteTree(dir);
        }
    }

    @Test
    void aClipWithoutSoundHasOnlyThePicture() throws IOException {
        Path dir = TestFiles.tempDir();
        try {
            ReplayRing.Clip clip = ring(6, false).snapshot(3000);
            assertFalse(clip.hasSound());
            Path file = dir.resolve("quiet.mp4");
            ClipWriter.Result r = ClipWriter.write(clip, file);
            assertFalse(r.withSound);
            Map<Long, Long> tracks = samplesPerTrack(Files.readAllBytes(file));
            assertEquals((long) clip.video.size(), (long) tracks.get(1L));
            assertFalse(tracks.containsKey(2L), "no sound track");
        } finally {
            TestFiles.deleteTree(dir);
        }
    }

    @Test
    void theClipIsTheSameWhenWrittenTwice() throws IOException {
        Path dir = TestFiles.tempDir();
        try {
            ReplayRing.Clip clip = ring(5, true).snapshot(3000);
            ClipWriter.write(clip, dir.resolve("a.mp4"));
            ClipWriter.write(clip, dir.resolve("b.mp4"));
            assertEquals(Files.size(dir.resolve("a.mp4")), Files.size(dir.resolve("b.mp4")));
            assertTrue(java.util.Arrays.equals(Files.readAllBytes(dir.resolve("a.mp4")), Files.readAllBytes(dir.resolve("b.mp4"))));
        } finally {
            TestFiles.deleteTree(dir);
        }
    }

    @Test
    void nothingToWriteIsAnErrorAndLeavesNoFile() throws IOException {
        Path dir = TestFiles.tempDir();
        try {
            Path file = dir.resolve("none.mp4");
            assertThrows(IOException.class, () -> ClipWriter.write(null, file));
            assertFalse(Files.exists(file));
        } finally {
            TestFiles.deleteTree(dir);
        }
    }

    @Test
    void aFolderThatCannotBeWrittenIsAnErrorWithoutALeftover() throws IOException {
        Path dir = TestFiles.tempDir();
        try {
            ReplayRing.Clip clip = ring(3, false).snapshot(1000);
            Path file = dir.resolve("missing-folder").resolve("clip.mp4");
            assertThrows(IOException.class, () -> ClipWriter.write(clip, file));
            assertFalse(Files.exists(file));
        } finally {
            TestFiles.deleteTree(dir);
        }
    }
}
