package dev.urinth.recordable.replay;

import dev.urinth.recordable.mux.Fmp4Writer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes a {@link ReplayRing.Clip} as a normal fragmented MP4 file (the same writer the recordings use, so the same players work). */
public final class ClipWriter {
    private ClipWriter() {
    }

    /** What was written. */
    public static final class Result {
        public final long durationMs;
        public final long fileBytes;
        public final boolean withSound;

        Result(long durationMs, long fileBytes, boolean withSound) {
            this.durationMs = durationMs;
            this.fileBytes = fileBytes;
            this.withSound = withSound;
        }
    }

    /**
     * Writes the clip. A file that could not be finished is removed again, so no half clip stays behind.
     *
     * @throws IOException if the file cannot be written
     */
    public static Result write(ReplayRing.Clip clip, Path file) throws IOException {
        if (clip == null || clip.video.isEmpty()) {
            throw new IOException("there is nothing in the replay buffer");
        }
        boolean sound = clip.hasSound();
        Fmp4Writer w = new Fmp4Writer(file, clip.width, clip.height, clip.fps);
        boolean ok = false;
        try {
            if (sound) {
                w.enableAudio(clip.audioRate, clip.audioChannels);
                w.setAudioConfig(clip.audioConfig);
            }
            long firstPts = clip.video.get(0).ptsUs;
            for (byte[] c : clip.config) {
                w.write(c, 0, c.length, firstPts);
            }
            int ai = 0;
            int audioCount = clip.audio.size();
            for (ReplayRing.Video v : clip.video) {
                // the sound that belongs before this picture goes in first, as it does while recording
                while (sound && ai < audioCount && clip.audio.get(ai).ptsUs <= v.ptsUs) {
                    ReplayRing.Audio a = clip.audio.get(ai++);
                    w.writeAudio(a.data, 0, a.data.length, a.ptsUs);
                }
                w.write(v.data, 0, v.data.length, v.ptsUs);
            }
            while (sound && ai < audioCount) {
                ReplayRing.Audio a = clip.audio.get(ai++);
                w.writeAudio(a.data, 0, a.data.length, a.ptsUs);
            }
            if (!w.hasVideo()) {
                throw new IOException("the buffer holds no picture that a video can start with");
            }
            w.close();
            ok = true;
        } finally {
            if (!ok) {
                try {
                    w.close();
                } catch (IOException | RuntimeException ignored) {
                    // the file is removed below
                }
                try {
                    Files.deleteIfExists(file);
                } catch (IOException | RuntimeException ignored) {
                    // nothing more can be done
                }
            }
        }
        return new Result(Math.max(w.durationMs(), clip.durationMs()), sizeOf(file), sound && w.hasAudioTrack());
    }

    /** The size of a written file, 0 if it cannot be read. */
    public static long sizeOf(Path file) {
        try {
            return Files.size(file);
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }
}
