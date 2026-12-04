package dev.urinth.boost;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

public class FrameLogTest {
    private static final long MS = 1_000_000L;

    /** Adds frames of one length for {@code seconds} of game time, starting at {@code startMs}; returns the end time. */
    private static long feed(FrameLog log, long startMs, long frameNs, double seconds) {
        long now = startMs;
        long end = startMs + (long) (seconds * 1000);
        long ns = 0;
        while (now < end) {
            log.add(now, frameNs);
            ns += frameNs;
            now = startMs + ns / MS;
        }
        return now;
    }

    @Test
    public void nothingIsDueBeforeThirtySeconds() {
        FrameLog log = new FrameLog();
        long now = feed(log, 1000, 11_111_111L, 29.0);
        assertFalse(log.due(now));
        now = feed(log, now, 11_111_111L, 2.0);
        assertTrue(log.due(now));
    }

    @Test
    public void aSteadyNinetyReadsNinetyEverywhere() {
        FrameLog log = new FrameLog();
        long now = feed(log, 1000, 11_111_111L, 30.5);
        String line = log.take(now, "Boost off");
        assertNotNull(line);
        assertTrue(line.startsWith(FrameLog.TAG), line);
        assertTrue(line.contains("avg 90 fps"), line);
        assertTrue(line.contains("1% low 90 fps"), line);
        assertTrue(line.contains("worst frame 11 ms"), line);
        assertTrue(line.contains("slower than 16.7 ms 0.0%, 33 ms 0.0%, 50 ms 0.0%, 100 ms 0.0%"), line);
        assertTrue(line.endsWith("; Boost off"), line);
        assertEquals(line, log.last());
    }

    @Test
    public void aStutterShowsInTheWorstFrameAndTheOnePercentLowEvenWhenTheAverageLooksFine() {
        FrameLog log = new FrameLog();
        long now = 1000;
        // 30 seconds of 90 fps with a 140 ms frame every second: the one-second counter would still read 88.
        for (int second = 0; second < 30; second++) {
            now = feed(log, now, 11_111_111L, 0.86);
            log.add(now, 140 * MS);
            now += 140;
        }
        String line = log.take(now, "");
        assertNotNull(line);
        assertTrue(line.contains("worst frame 140 ms"), line);
        // 30 slow frames in about 2300: more than 1 percent, so the 1% low is the slow frame rate.
        assertTrue(line.contains("1% low 7 fps"), line);
        assertTrue(line.contains("100 ms 1."), "1.3% of the frames over 100 ms: " + line);
    }

    @Test
    public void aFewSlowFramesBelowOnePercentDoNotDragTheOnePercentLowDown() {
        FrameLog log = new FrameLog();
        long now = feed(log, 1000, 11_111_111L, 29.0);
        for (int i = 0; i < 5; i++) {
            log.add(now, 80 * MS);
            now += 80;
        }
        now = feed(log, now, 11_111_111L, 1.5);
        String line = log.take(now, "");
        assertNotNull(line);
        assertTrue(line.contains("worst frame 80 ms"), line);
        assertTrue(line.contains("1% low 90 fps"), "5 slow frames in about 2700 are under 1 percent: " + line);
    }

    @Test
    public void tooFewFramesSayNothingAndStartANewPeriod() {
        FrameLog log = new FrameLog();
        long now = 1000;
        for (int i = 0; i < 10; i++) {
            log.add(now, 500 * MS);
            now += 3100;
        }
        assertTrue(log.due(now));
        assertNull(log.take(now, "x"));
        assertFalse(log.due(now), "a new period started");
        assertEquals("", log.last());
    }

    @Test
    public void everyPeriodStartsFromZero() {
        FrameLog log = new FrameLog();
        long now = feed(log, 1000, 33_333_333L, 30.5);
        String slow = log.take(now, "");
        assertTrue(slow.contains("avg 30 fps"), slow);
        now = feed(log, now, 11_111_111L, 30.5);
        String fast = log.take(now, "");
        assertTrue(fast.contains("avg 90 fps"), fast);
        assertTrue(fast.contains("worst frame 11 ms"), fast);
    }

    @Test
    public void leavingTheWorldDropsWhatWasCounted() {
        FrameLog log = new FrameLog();
        long now = feed(log, 1000, 11_111_111L, 20.0);
        assertTrue(log.frames() > 1000);
        log.leaveWorld();
        assertEquals(0, log.frames());
        assertFalse(log.due(now + 60_000));
    }

    @Test
    public void thereIsALimitToTheNumberOfLines() {
        FrameLog log = new FrameLog();
        long now = 1000;
        String lastLine = null;
        int lines = 0;
        for (int period = 0; period < FrameLog.MAX_LINES + 20; period++) {
            now = feed(log, now, 11_111_111L, 30.5);
            if (log.due(now)) {
                String line = log.take(now, "");
                if (line != null) {
                    lines++;
                    lastLine = line;
                }
            }
        }
        assertEquals(FrameLog.MAX_LINES, lines);
        assertTrue(lastLine.endsWith("(the last frame line of this game start)"), lastLine);
        assertFalse(log.due(now + 1_000_000));
    }

    @Test
    public void ignoresFramesThatAreNotFrames() {
        FrameLog log = new FrameLog();
        log.add(1000, 0);
        log.add(1000, -5);
        assertEquals(0, log.frames());
    }
}
