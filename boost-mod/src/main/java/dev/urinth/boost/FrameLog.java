package dev.urinth.boost;

import java.util.Locale;

/**
 * A short summary of how smooth the game was, every 30 seconds in a world, for the game log. The once-a-second frame
 * rate hides a stutter (one 140 ms frame in a second of 90 fps still reads "88"), so this counts every frame: the
 * average, the frame rate of the slowest 1 percent of frames, the worst single frame and how many frames took longer
 * than 16.7, 33, 50 and 100 ms. With the memory collections and the crowd size that the game side adds, a log shows
 * whether a "little lag" is stutter, a slow average, memory, or a crowd.
 *
 * Plain Java, unit tested. It writes nothing itself; adding a frame costs a few additions, and at most
 * {@value #MAX_LINES} lines are made per game start so a log cannot fill up.
 */
public final class FrameLog {
    /** The tag every line starts with. The launcher looks for it when it copies the game log. */
    public static final String TAG = "[URinth Frames] ";
    /** A summary is made after this long in a world. */
    static final long EVERY_MS = 30_000;
    /** The most lines one game start writes. */
    static final int MAX_LINES = 60;
    /** Fewer frames than this in a period say too little to be worth a line (a paused game). */
    static final int MIN_FRAMES = 60;

    /** The slowest frames of the period are kept exactly (enough for 1 percent of up to 8000 frames). */
    private static final int KEEP = 80;
    private static final long NS_17 = 16_667_000L;
    private static final long NS_33 = 33_333_000L;
    private static final long NS_50 = 50_000_000L;
    private static final long NS_100 = 100_000_000L;

    /** The slowest frames of the period, slowest first. */
    private final long[] slowest = new long[KEEP];
    private int slowestCount;
    private long frames;
    private long totalNs;
    private long worstNs;
    private long over17;
    private long over33;
    private long over50;
    private long over100;
    private long periodStartMs = -1;
    private int lines;
    private String last = "";

    /** One finished frame, {@code frameNs} nanoseconds long, noticed at {@code nowMs}. */
    public void add(long nowMs, long frameNs) {
        if (lines >= MAX_LINES || frameNs <= 0) return;
        if (periodStartMs < 0) periodStartMs = nowMs;
        frames++;
        totalNs += frameNs;
        if (frameNs > worstNs) worstNs = frameNs;
        if (slowestCount < KEEP || frameNs > slowest[slowestCount - 1]) keepSlow(frameNs);
        if (frameNs > NS_17) {
            over17++;
            if (frameNs > NS_33) {
                over33++;
                if (frameNs > NS_50) {
                    over50++;
                    if (frameNs > NS_100) over100++;
                }
            }
        }
    }

    /** True when it is time for {@link #take}. */
    public boolean due(long nowMs) {
        return lines < MAX_LINES && periodStartMs >= 0 && nowMs - periodStartMs >= EVERY_MS;
    }

    /** Frames counted since the last line (or since the player came into the world). */
    public long frames() {
        return frames;
    }

    /** The player left the world: what was counted so far is dropped. */
    public void leaveWorld() {
        clear();
    }

    /** The last line that was made; empty until there was one. */
    public String last() {
        return last;
    }

    /**
     * Makes the summary of the period that has just ended and starts the next one.
     *
     * @param nowMs a clock in milliseconds that only goes forward
     * @param extra what the game side adds (memory, crowd, Boost level), already worded; may be empty
     * @return the line for the log, or null when there were too few frames to say anything
     */
    public String take(long nowMs, String extra) {
        if (frames < MIN_FRAMES || totalNs <= 0) {
            clear();
            periodStartMs = nowMs;
            return null;
        }
        long seconds = Math.max(1, Math.round((nowMs - periodStartMs) / 1000.0));
        double average = frames * 1.0e9 / totalNs;
        StringBuilder text = new StringBuilder(TAG);
        text.append(seconds).append(" s: avg ").append(Math.round(average)).append(" fps, 1% low ").append(onePercentLow())
                .append(" fps, worst frame ").append(Math.round(worstNs / 1.0e6)).append(" ms; slower than 16.7 ms ")
                .append(percent(over17)).append(", 33 ms ").append(percent(over33)).append(", 50 ms ").append(percent(over50))
                .append(", 100 ms ").append(percent(over100));
        if (extra != null && !extra.isEmpty()) text.append("; ").append(extra);
        lines++;
        if (lines == MAX_LINES) text.append(" (the last frame line of this game start)");
        last = text.toString();
        clear();
        periodStartMs = nowMs;
        return last;
    }

    /** Puts a frame among the slowest ones (it is slower than the last of them, or there is still room). */
    private void keepSlow(long frameNs) {
        int at = slowestCount < KEEP ? slowestCount++ : KEEP - 1;
        while (at > 0 && slowest[at - 1] < frameNs) {
            slowest[at] = slowest[at - 1];
            at--;
        }
        slowest[at] = frameNs;
    }

    /**
     * The frame rate of the slowest 1 percent of the frames: 99 percent of the frames were at least this fast. When 1
     * percent is more frames than are kept (over 8000 frames in a period), the last kept one is used, which is a little low.
     */
    private long onePercentLow() {
        int index = (int) Math.min(slowestCount, Math.max(1, (long) Math.ceil(frames * 0.01))) - 1;
        long ns = slowest[Math.max(0, index)];
        return Math.max(1, Math.round(1.0e9 / Math.max(ns, 1)));
    }

    private String percent(long count) {
        return String.format(Locale.ROOT, "%.1f%%", count * 100.0 / frames);
    }

    private void clear() {
        slowestCount = 0;
        frames = 0;
        totalNs = 0;
        worstNs = 0;
        over17 = 0;
        over33 = 0;
        over50 = 0;
        over100 = 0;
        periodStartMs = -1;
    }
}
