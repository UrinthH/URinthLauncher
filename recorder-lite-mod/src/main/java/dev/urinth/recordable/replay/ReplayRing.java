package dev.urinth.recordable.replay;

import dev.urinth.recordable.mux.AudioSink;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The last seconds of a game, kept in memory as encoded video and sound, ready to be saved as a clip.
 *
 * <p>The encoder thread adds everything the video encoder and the AAC encoder produce. Old data falls out at the front, by time and by
 * size (a high bit rate would otherwise use too much memory; the clip is then a little shorter than asked, but the newest keyframe and
 * what follows it always stay, so there is always something to save). A clip starts at a keyframe, because a video can only be played
 * from one, so it is up to one keyframe interval longer than the time asked for.
 *
 * <p>Everything stored is immutable, so a clip that is being written to disk is not affected by the buffer moving on.
 */
public final class ReplayRing implements AudioSink {
    /** How far before the clip's first picture sound is kept, so a sound that began just before it is not cut. */
    private static final long AUDIO_LEAD_US = 100_000;
    /** Room for the distance between two keyframes, so a clip of the wanted length can always start at one. */
    public static final long KEYFRAME_SLACK_MS = 2_500;

    /** One encoded picture. */
    public static final class Video {
        public final byte[] data;
        public final long ptsUs;
        public final boolean key;

        Video(byte[] data, long ptsUs, boolean key) {
            this.data = data;
            this.ptsUs = ptsUs;
            this.key = key;
        }
    }

    /** One AAC frame. */
    public static final class Audio {
        public final byte[] data;
        public final long ptsUs;

        Audio(byte[] data, long ptsUs) {
            this.data = data;
            this.ptsUs = ptsUs;
        }
    }

    /** A piece of the buffer, cut for saving. */
    public static final class Clip {
        public final int width;
        public final int height;
        public final int fps;
        /** Buffers that held only the video parameters (SPS and PPS), to be given to the writer first. */
        public final List<byte[]> config;
        public final List<Video> video;
        public final List<Audio> audio;
        public final int audioRate;
        public final int audioChannels;
        public final byte[] audioConfig;

        Clip(int width, int height, int fps, List<byte[]> config, List<Video> video, List<Audio> audio, int audioRate,
             int audioChannels, byte[] audioConfig) {
            this.width = width;
            this.height = height;
            this.fps = fps;
            this.config = config;
            this.video = video;
            this.audio = audio;
            this.audioRate = audioRate;
            this.audioChannels = audioChannels;
            this.audioConfig = audioConfig;
        }

        public boolean hasSound() {
            return !audio.isEmpty() && audioConfig != null && audioRate > 0 && audioChannels > 0;
        }

        /** Length of the clip's picture in milliseconds. */
        public long durationMs() {
            if (video.isEmpty()) {
                return 0;
            }
            long span = video.get(video.size() - 1).ptsUs - video.get(0).ptsUs;
            return (span + 1_000_000L / Math.max(1, fps)) / 1000L;
        }

        public long bytes() {
            long b = 0;
            for (Video v : video) {
                b += v.data.length;
            }
            for (Audio a : audio) {
                b += a.data.length;
            }
            return b;
        }
    }

    private final Object lock = new Object();
    private final ArrayDeque<Video> video = new ArrayDeque<>();
    private final ArrayDeque<Audio> audio = new ArrayDeque<>();
    private final List<byte[]> config = new ArrayList<>();
    private long maxUs = 30_000_000L + KEYFRAME_SLACK_MS * 1000L;
    private long maxBytes = 48L * 1024 * 1024;
    private long bytes;
    private int width;
    private int height;
    private int fps = 30;
    private int audioRate;
    private int audioChannels;
    private byte[] audioConfig;
    private boolean failed;
    private String failure;
    private long pictures;
    /** The newest keyframe in the buffer: it is never dropped, so a clip can always be made (the memory limit may be passed by a bit). */
    private Video newestKey;

    /** How much to keep: at most {@code seconds} of play (plus the keyframe slack) and {@code maxBytes} of data. */
    public void setLimits(int seconds, long maxBytes) {
        synchronized (lock) {
            this.maxUs = Math.max(1, seconds) * 1_000_000L + KEYFRAME_SLACK_MS * 1000L;
            this.maxBytes = Math.max(1L << 20, maxBytes);
            evict();
        }
    }

    /** A new video encoder starts: what was kept belongs to another stream and cannot be joined to it. */
    public void begin(int width, int height, int fps) {
        synchronized (lock) {
            clearLocked();
            this.width = width;
            this.height = height;
            this.fps = Math.max(1, fps);
            this.failed = false;
            this.failure = null;
        }
    }

    public void clear() {
        synchronized (lock) {
            clearLocked();
        }
    }

    private void clearLocked() {
        video.clear();
        audio.clear();
        config.clear();
        newestKey = null;
        bytes = 0;
        pictures = 0;
        audioRate = 0;
        audioChannels = 0;
        audioConfig = null;
    }

    /** True if the buffer stopped working (out of memory); it keeps nothing then, and the recording itself is not affected. */
    public boolean hasFailed() {
        synchronized (lock) {
            return failed;
        }
    }

    public String failure() {
        synchronized (lock) {
            return failure;
        }
    }

    // ---- input (encoder thread) -----------------------------------------------------------------------------------------------

    /**
     * Adds one buffer from the video encoder: a keyframe (with its parameter sets in front), a plain picture, or only the parameter sets.
     * Never throws; if memory runs out the buffer gives up instead of taking the recording down with it.
     *
     * @param flags the encoder's buffer flags (1 = keyframe, 2 = codec configuration)
     */
    public void addVideo(byte[] data, int off, int len, long ptsUs, int flags) {
        if (len <= 0) {
            return;
        }
        try {
            boolean configOnly = (flags & 2) != 0;
            boolean key = (flags & 1) != 0 || (!configOnly && hasIdr(data, off, len));
            byte[] copy = new byte[len];
            System.arraycopy(data, off, copy, 0, len);
            synchronized (lock) {
                if (failed) {
                    return;
                }
                if (configOnly) {
                    if (config.size() < 4) {
                        config.add(copy);
                    }
                    return;
                }
                Video v = new Video(copy, ptsUs, key);
                video.addLast(v);
                if (key) {
                    newestKey = v;
                }
                bytes += len;
                pictures++;
                evict();
            }
        } catch (OutOfMemoryError e) {
            giveUp("out of memory");
        } catch (RuntimeException e) {
            giveUp(e.toString());
        }
    }

    @Override
    public void enableAudio(int sampleRate, int channels) {
        synchronized (lock) {
            audioRate = sampleRate;
            audioChannels = channels;
        }
    }

    @Override
    public void setAudioConfig(byte[] asc) {
        if (asc == null || asc.length == 0) {
            return;
        }
        synchronized (lock) {
            audioConfig = asc.clone();
        }
    }

    @Override
    public boolean writeAudio(byte[] data, int off, int len, long ptsUs) {
        if (len <= 0) {
            return false;
        }
        try {
            byte[] copy = new byte[len];
            System.arraycopy(data, off, copy, 0, len);
            synchronized (lock) {
                if (failed) {
                    return false;
                }
                audio.addLast(new Audio(copy, ptsUs));
                bytes += len;
                evict();
            }
            return true;
        } catch (OutOfMemoryError e) {
            giveUp("out of memory");
            return false;
        } catch (RuntimeException e) {
            giveUp(e.toString());
            return false;
        }
    }

    private void giveUp(String why) {
        synchronized (lock) {
            failed = true;
            failure = why;
            clearLocked();
        }
    }

    /** Drops the oldest data while there is too much of it (lock held). */
    private void evict() {
        while (video.size() > 1) {
            Video head = video.peekFirst();
            Video tail = video.peekLast();
            if (tail.ptsUs - head.ptsUs <= maxUs && bytes <= maxBytes) {
                break;
            }
            if (head == newestKey) {
                break;                                        // what follows the newest keyframe is the least that makes a clip
            }
            video.pollFirst();
            bytes -= head.data.length;
        }
        Video first = video.peekFirst();
        if (first != null) {
            while (!audio.isEmpty() && audio.peekFirst().ptsUs < first.ptsUs - AUDIO_LEAD_US) {
                bytes -= audio.pollFirst().data.length;
            }
        } else {
            // sound alone must not pile up while no picture arrives
            while (audio.size() > 2000) {
                bytes -= audio.pollFirst().data.length;
            }
        }
    }

    // ---- output ---------------------------------------------------------------------------------------------------------------

    /**
     * Cuts the last {@code wantMs} milliseconds out of the buffer, starting at the last keyframe at or before that point (or at the first
     * keyframe there is, if the buffer holds less). Null if there is no keyframe yet.
     */
    public Clip snapshot(long wantMs) {
        synchronized (lock) {
            if (failed || video.isEmpty()) {
                return null;
            }
            Video[] all = video.toArray(new Video[0]);
            long target = all[all.length - 1].ptsUs - Math.max(0, wantMs) * 1000L;
            int start = -1;
            for (int i = all.length - 1; i >= 0; i--) {
                if (all[i].key) {
                    start = i;
                    if (all[i].ptsUs <= target) {
                        break;
                    }
                }
            }
            if (start < 0) {
                return null;
            }
            List<Video> vs = new ArrayList<>(all.length - start);
            for (int i = start; i < all.length; i++) {
                vs.add(all[i]);
            }
            long from = all[start].ptsUs - AUDIO_LEAD_US;
            List<Audio> as = new ArrayList<>();
            for (Audio a : audio) {
                if (a.ptsUs >= from) {
                    as.add(a);
                }
            }
            return new Clip(width, height, fps, new ArrayList<>(config), Collections.unmodifiableList(vs),
                    Collections.unmodifiableList(as), audioRate, audioChannels, audioConfig);
        }
    }

    /** Length of the picture that is kept, in milliseconds. */
    public long bufferedMs() {
        synchronized (lock) {
            if (video.isEmpty()) {
                return 0;
            }
            return (video.peekLast().ptsUs - video.peekFirst().ptsUs) / 1000L;
        }
    }

    public long bufferedBytes() {
        synchronized (lock) {
            return bytes;
        }
    }

    public long pictureCount() {
        synchronized (lock) {
            return pictures;
        }
    }

    public boolean hasSound() {
        synchronized (lock) {
            return audioConfig != null && !audio.isEmpty();
        }
    }

    /** One line for the report and the status command. */
    public String describe() {
        synchronized (lock) {
            if (failed) {
                return "replay buffer stopped: " + failure;
            }
            long ms = video.isEmpty() ? 0 : (video.peekLast().ptsUs - video.peekFirst().ptsUs) / 1000L;
            return String.format("replay buffer: %.1f s of %.1f s, %.1f MB of %.0f MB%s", ms / 1000.0,
                    (maxUs - KEYFRAME_SLACK_MS * 1000L) / 1e6, bytes / 1048576.0, maxBytes / 1048576.0, audioConfig != null ? ", with sound" : "");
        }
    }

    // ---- helpers --------------------------------------------------------------------------------------------------------------

    /** True if an Annex B buffer holds an IDR slice (a picture that can start a video). */
    static boolean hasIdr(byte[] d, int off, int len) {
        int end = off + len;
        for (int i = off; i + 3 < end; i++) {
            if (d[i] == 0 && d[i + 1] == 0 && d[i + 2] == 1) {
                if ((d[i + 3] & 0x1F) == 5) {
                    return true;
                }
                i += 2;
            }
        }
        return false;
    }
}
