package dev.urinth.boost;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

public class FrameMeterTest {
    private static final long MS = 1_000_000L;

    /** Runs frames of one length for {@code seconds}, collecting what every closed window said. */
    private static java.util.List<Integer> run(FrameMeter meter, long startNs, long frameNs, double seconds) {
        java.util.List<Integer> windows = new java.util.ArrayList<>();
        long end = startNs + (long) (seconds * 1e9);
        for (long t = startNs; t <= end; t += frameNs) {
            int fps = meter.frame(t);
            if (fps > 0) windows.add(fps);
        }
        return windows;
    }

    @Test
    public void theFirstFrameOnlyStartsTheClock() {
        FrameMeter meter = new FrameMeter();
        assertEquals(0, meter.frame(5_000_000_000L));
        assertEquals(0, meter.lastFrameNs());
    }

    @Test
    public void aSteadyNinetyFramesPerSecondReadsNinety() {
        FrameMeter meter = new FrameMeter();
        java.util.List<Integer> windows = run(meter, 1_000_000_000L, 11_111_111L, 2.0);
        assertTrue(windows.size() >= 7 && windows.size() <= 9, "about four windows a second, got " + windows.size());
        for (int fps : windows) assertEquals(90, fps, 2);
    }

    @Test
    public void aCollapseToEightFramesPerSecondShowsInTwoFramesAndAQuarterOfASecond() {
        FrameMeter meter = new FrameMeter();
        // Steady 90 until a window has just closed, so the next window starts exactly where the collapse starts.
        long t = 1_000_000_000L;
        while (meter.frame(t) == 0) t += 11_111_111L;
        long collapseStart = t;
        int seen = 0;
        int frames = 0;
        while (seen == 0 && frames < 10) {
            t += 125 * MS;
            frames++;
            seen = meter.frame(t);
        }
        assertEquals(2, frames, "two slow frames fill a quarter of a second");
        assertEquals(8, seen, 1);
        assertTrue(t - collapseStart <= 500 * MS, "and it is there within half a second");
        assertEquals(125 * MS, meter.lastFrameNs());
    }

    @Test
    public void aGapOverASecondIsAPauseNotASlowFrame() {
        FrameMeter meter = new FrameMeter();
        run(meter, 1_000_000_000L, 16_666_667L, 1.0);
        long resume = 10_000_000_000L;
        assertEquals(0, meter.frame(resume));
        assertEquals(0, meter.lastFrameNs(), "the frame after the pause is not counted");
        java.util.List<Integer> windows = run(meter, resume + 16_666_667L, 16_666_667L, 1.0);
        assertTrue(windows.size() >= 3);
        for (int fps : windows) assertEquals(60, fps, 2);
    }

    @Test
    public void aClockThatDoesNotMoveForwardIsIgnored() {
        FrameMeter meter = new FrameMeter();
        meter.frame(1_000_000_000L);
        assertEquals(0, meter.frame(1_000_000_000L));
        assertEquals(0, meter.lastFrameNs());
        assertEquals(0, meter.frame(900_000_000L));
        assertEquals(0, meter.lastFrameNs());
    }

    @Test
    public void resetStartsOver() {
        FrameMeter meter = new FrameMeter();
        run(meter, 1_000_000_000L, 11_111_111L, 1.0);
        meter.reset();
        assertEquals(0, meter.frame(50_000_000_000L));
        assertEquals(0, meter.lastFrameNs());
        assertEquals(11_111_111L, metered(meter, 50_000_000_000L + 11_111_111L));
    }

    private static long metered(FrameMeter meter, long nowNs) {
        meter.frame(nowNs);
        return meter.lastFrameNs();
    }

    @Test
    public void anyStartOfTheClockWorksEvenZeroOrNegative() {
        for (long start : new long[] {0L, -3_000_000_000L, Long.MIN_VALUE / 2}) {
            FrameMeter meter = new FrameMeter();
            java.util.List<Integer> windows = run(meter, start, 16_666_667L, 1.0);
            assertTrue(windows.size() >= 3, "start " + start);
            for (int fps : windows) assertEquals(60, fps, 2);
        }
    }
}
