package dev.urinth.boost;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The frame by frame side of the runtime: quick reactions, the frame summary, display entities. */
public class BoostRuntimeFrameTest {
    private static final long MS = 1_000_000L;
    private static final int TARGET = 85;

    /** Feeds frames of one length from {@code fromMs} up to {@code toMs}; returns the time of the last frame. */
    private static long frames(BoostRuntime runtime, long fromMs, long toMs, long frameNs) {
        long t = fromMs * MS;
        long end = toMs * MS;
        long last = t;
        while (t <= end) {
            runtime.frame(t);
            last = t;
            t += frameNs;
        }
        return last / MS;
    }

    private static BoostRuntime joined(BoostMode mode) {
        BoostRuntime runtime = new BoostRuntime(mode, TARGET);
        runtime.tick(0, 88, true);
        return runtime;
    }

    @Test
    public void framesBeforeJoiningAWorldDoNothing() {
        BoostRuntime runtime = new BoostRuntime(BoostMode.AUTO, TARGET);
        frames(runtime, 0, 6000, 125 * MS);
        assertEquals(0, runtime.level());
        assertTrue(runtime.frameHookLive());
    }

    @Test
    public void aCrashIsNotActedOnInTheFirstThreeSecondsInAWorld() {
        BoostRuntime runtime = joined(BoostMode.AUTO);
        frames(runtime, 0, BoostRuntime.FAST_WARMUP_MS - 100, 125 * MS);
        assertEquals(0, runtime.level());
    }

    @Test
    public void aCrashIsAnsweredWithinAboutHalfASecondOfTheWarmup() {
        BoostRuntime runtime = joined(BoostMode.AUTO);
        long t = frames(runtime, 0, BoostRuntime.FAST_WARMUP_MS + 50, 125 * MS);
        int level = runtime.level();
        long answeredAt = -1;
        while (t < BoostRuntime.FAST_WARMUP_MS + 2000 && level < BoostLevel.MAX) {
            t += 125;
            runtime.frame(t * MS);
            level = runtime.level();
            if (level == BoostLevel.MAX) answeredAt = t;
        }
        assertEquals(BoostLevel.MAX, runtime.level(), runtime.governorNote());
        assertTrue(answeredAt - BoostRuntime.FAST_WARMUP_MS <= 1000, "answered at " + answeredAt);
        assertTrue(runtime.lastFps() <= 12, "the reading shown is the quick one: " + runtime.lastFps());
    }

    @Test
    public void aFixedModeIsNotChangedByTheQuickPath() {
        BoostRuntime runtime = joined(BoostMode.STRONG);
        frames(runtime, 0, 10_000, 125 * MS);
        assertEquals(2, runtime.level());
    }

    @Test
    public void theBenchTestIsNotDisturbedByTheQuickPath() {
        BoostRuntime runtime = joined(BoostMode.AUTO);
        assertTrue(runtime.startBench());
        int level = runtime.level();
        frames(runtime, 0, 10_000, 125 * MS);
        assertEquals(level, runtime.level());
    }

    @Test
    public void steadyFramesAtTheAimChangeNothing() {
        BoostRuntime runtime = joined(BoostMode.AUTO);
        frames(runtime, 0, 20_000, 11_111_111L);
        assertEquals(0, runtime.level());
    }

    @Test
    public void aPauseIsNotACrash() {
        BoostRuntime runtime = joined(BoostMode.AUTO);
        long t = frames(runtime, 0, 5000, 11_111_111L);
        // The app was in the background for a minute, then frames come again.
        t += 60_000;
        frames(runtime, t, t + 3000, 11_111_111L);
        assertEquals(0, runtime.level(), runtime.governorNote());
    }

    @Test
    public void theHookNewsComesExactlyOnce() {
        BoostRuntime runtime = new BoostRuntime(BoostMode.AUTO, TARGET);
        assertFalse(runtime.frameHookLive());
        assertFalse(runtime.takeFrameHookNews());
        runtime.frame(1_000 * MS);
        assertTrue(runtime.frameHookLive());
        assertTrue(runtime.takeFrameHookNews());
        assertFalse(runtime.takeFrameHookNews());
    }

    @Test
    public void aSwitchedOffModIgnoresFrames() {
        BoostRuntime runtime = joined(BoostMode.AUTO);
        runtime.disable("test");
        frames(runtime, 0, 10_000, 125 * MS);
        assertFalse(runtime.frameHookLive());
        assertEquals(0, runtime.level());
    }

    @Test
    public void aSummaryIsWrittenEveryThirtySecondsInAWorld() {
        BoostRuntime runtime = new BoostRuntime(BoostMode.AUTO, TARGET);
        List<String> lines = new ArrayList<>();
        runtime.setLagSink(lines::add);
        long[] collections = {0};
        runtime.setProbe(reading -> {
            collections[0] += 3;
            reading.gcCount = collections[0];
            reading.gcMillis = collections[0] * 20;
            reading.heapUsedMb = 410;
            reading.heapMaxMb = 1024;
        });
        runtime.tick(0, 88, true);
        frames(runtime, 0, 65_000, 11_111_111L);
        assertEquals(2, lines.size(), lines.toString());
        String line = lines.get(0);
        assertTrue(line.startsWith(FrameLog.TAG), line);
        assertTrue(line.contains("avg 90 fps"), line);
        assertTrue(line.contains("memory collections 3 (60 ms)"), line);
        assertTrue(line.contains("memory 40% of 1024 MB"), line);
        assertTrue(line.contains("drawn per frame 0 entities, 0 players"), line);
        assertTrue(line.endsWith("Boost off"), line);
        assertEquals(lines.get(1), runtime.lastFrameLine());
    }

    @Test
    public void theSummaryCountsTheCrowdThatWasDrawn() {
        BoostRuntime runtime = new BoostRuntime(BoostMode.OFF, TARGET);
        List<String> lines = new ArrayList<>();
        runtime.setLagSink(lines::add);
        runtime.tick(0, 88, true);
        long t = 0;
        long end = 31_000;
        while (t <= end) {
            runtime.frame(t * MS);
            for (int i = 0; i < 40; i++) runtime.hideEntity(EntityKind.MOB, 100);
            for (int i = 0; i < 6; i++) runtime.hidePlayer(i);
            t += 11;
        }
        assertEquals(1, lines.size(), lines.toString());
        assertTrue(lines.get(0).contains("drawn per frame 40 entities, 6 players"), lines.get(0));
    }

    @Test
    public void withoutASinkNothingIsWrittenAndNothingIsAsked() {
        BoostRuntime runtime = new BoostRuntime(BoostMode.AUTO, TARGET);
        int[] asked = {0};
        runtime.setProbe(reading -> asked[0]++);
        runtime.tick(0, 88, true);
        frames(runtime, 0, 40_000, 11_111_111L);
        assertEquals(0, asked[0]);
        assertEquals("", runtime.lastFrameLine());
    }

    @Test
    public void leavingTheWorldDropsTheFrameCountsOfThatWorld() {
        BoostRuntime runtime = new BoostRuntime(BoostMode.AUTO, TARGET);
        List<String> lines = new ArrayList<>();
        runtime.setLagSink(lines::add);
        runtime.tick(0, 88, true);
        long t = frames(runtime, 0, 20_000, 11_111_111L);
        runtime.tick(t, 88, false);
        runtime.tick(t + 1000, 88, true);
        frames(runtime, t + 1000, t + 21_000, 11_111_111L);
        assertTrue(lines.isEmpty(), lines.toString());
    }

    @Test
    public void aFailingProbeNeverSwitchesTheModOff() {
        BoostRuntime runtime = new BoostRuntime(BoostMode.AUTO, TARGET);
        runtime.setLagSink(line -> { });
        runtime.setProbe(reading -> {
            throw new IllegalStateException("no management classes");
        });
        runtime.tick(0, 88, true);
        frames(runtime, 0, 40_000, 11_111_111L);
        assertEquals(null, runtime.problem());
    }

    @Test
    public void displayEntitiesAreLeftOutFarAtStrongAndMaxOnly() {
        BoostRuntime light = new BoostRuntime(BoostMode.LIGHT, TARGET);
        assertFalse(light.hideEntity(EntityKind.DISPLAY, 1e9));
        BoostRuntime strong = new BoostRuntime(BoostMode.STRONG, TARGET);
        double strongLimit = strong.limits().displayDistSq;
        assertFalse(strong.hideEntity(EntityKind.DISPLAY, strongLimit - 1));
        assertTrue(strong.hideEntity(EntityKind.DISPLAY, strongLimit + 1));
        BoostRuntime max = new BoostRuntime(BoostMode.MAX, TARGET);
        assertTrue(max.limits().displayDistSq < strongLimit);
        assertTrue(max.hideEntity(EntityKind.DISPLAY, max.limits().displayDistSq + 1));
        BoostRuntime off = new BoostRuntime(BoostMode.OFF, TARGET);
        assertFalse(off.hideEntity(EntityKind.DISPLAY, 1e9));
    }

    @Test
    public void theStatusSaysWhetherEveryFrameIsTimed() {
        BoostRuntime runtime = new BoostRuntime(BoostMode.AUTO, TARGET);
        String before = String.join("\n", BoostText.status(runtime));
        assertTrue(before.contains("not active in this game"), before);
        runtime.setLagSink(line -> { });
        runtime.tick(0, 88, true);
        frames(runtime, 0, 31_000, 11_111_111L);
        String after = String.join("\n", BoostText.status(runtime));
        assertTrue(after.contains("Every frame is timed"), after);
        assertTrue(after.contains("Last 30 seconds: 30 s: avg 90 fps"), after);
        assertFalse(after.contains(FrameLog.TAG), "the tag is for the log, not for the chat");
    }
}
