package dev.urinth.boost;

/**
 * Measures the frame rate frame by frame, so the mod can react to a collapse in about half a second instead of waiting
 * for the game's own counter, which is renewed once a second (and then needs two readings in a row).
 *
 * The game side calls {@link #frame(long)} with a clock in nanoseconds at the start of every frame. The meter closes a
 * short window (about a quarter of a second) after that, and says how many frames per second it held. A gap of more
 * than a second between two frames is not a slow frame: the game was paused, in the background or busy with something
 * that is not drawing (joining a world, reloading), so that frame is not counted and the window starts again. The
 * once-a-second counter still sees such a stall.
 *
 * Plain Java with no game code, so it is unit tested with made-up clocks. It is only called from the game's main
 * thread.
 */
public final class FrameMeter {
    /** About how long one short window is. */
    public static final long WINDOW_NS = 250_000_000L;
    /** A gap longer than this between two frames is a pause, not a slow frame. */
    public static final long MAX_GAP_NS = 1_000_000_000L;

    private boolean started;
    private long previousNs;
    private long windowStartNs;
    private int windowFrames;
    private long lastFrameNs;

    /**
     * One frame has started.
     *
     * @param nowNs a clock in nanoseconds that only goes forward
     * @return the frames per second of the short window that has just closed, or 0 when no window closed with this frame
     */
    public int frame(long nowNs) {
        lastFrameNs = 0;
        if (!started) {
            start(nowNs);
            return 0;
        }
        long gap = nowNs - previousNs;
        previousNs = nowNs;
        if (gap <= 0) return 0;
        if (gap > MAX_GAP_NS) {
            windowStartNs = nowNs;
            windowFrames = 0;
            return 0;
        }
        lastFrameNs = gap;
        windowFrames++;
        long span = nowNs - windowStartNs;
        if (span < WINDOW_NS) return 0;
        int fps = (int) Math.max(1L, Math.round(windowFrames * 1.0e9 / span));
        windowStartNs = nowNs;
        windowFrames = 0;
        return fps;
    }

    /** How long the frame that has just finished took, in nanoseconds; 0 when it was a pause or the first one. */
    public long lastFrameNs() {
        return lastFrameNs;
    }

    /** Forget everything (a new start after a change of world or of the clock). */
    public void reset() {
        started = false;
        previousNs = 0;
        windowStartNs = 0;
        windowFrames = 0;
        lastFrameNs = 0;
    }

    private void start(long nowNs) {
        started = true;
        previousNs = nowNs;
        windowStartNs = nowNs;
        windowFrames = 0;
    }
}
