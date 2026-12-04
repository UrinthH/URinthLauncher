package dev.urinth.boost;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The quick path: short readings (a quarter of a second each) that answer a collapse in half a second. */
public class GovernorFastTest {
    private static final int TARGET = 85;

    /** A governor that has seen a few calm seconds at 88 fps (above the aim), and the clock where that ended. */
    private static final class Calm {
        final Governor governor = new Governor(TARGET);
        long now = 100_000;

        Calm() {
            for (int i = 0; i < 4; i++) {
                governor.sample(now, 88);
                now += 1000;
            }
        }
    }

    @Test
    public void oneBadWindowDoesNothing() {
        Calm c = new Calm();
        c.governor.sampleFast(c.now, 8);
        assertEquals(0, c.governor.level());
    }

    @Test
    public void twoCrashWindowsGoStraightToTheTopLevel() {
        Calm c = new Calm();
        c.governor.sampleFast(c.now, 8);
        c.governor.sampleFast(c.now + 250, 9);
        assertEquals(BoostLevel.MAX, c.governor.level());
        assertTrue(c.governor.judging());
        assertTrue(c.governor.note().contains("half a second"), c.governor.note());
        assertTrue(c.governor.note().contains("going straight to"), c.governor.note());
    }

    @Test
    public void twoSevereWindowsRaiseOneLevel() {
        Calm c = new Calm();
        c.governor.sampleFast(c.now, 40); // below 60% of 85, above 35%
        c.governor.sampleFast(c.now + 250, 44);
        assertEquals(1, c.governor.level());
    }

    @Test
    public void aGoodWindowBetweenBadOnesStartsTheCountAgain() {
        Calm c = new Calm();
        c.governor.sampleFast(c.now, 8);
        c.governor.sampleFast(c.now + 250, 88);
        c.governor.sampleFast(c.now + 500, 8);
        assertEquals(0, c.governor.level());
    }

    @Test
    public void aDipThatIsOnlyBelowTheAimIsLeftToTheOnceASecondPath() {
        Calm c = new Calm();
        for (int i = 0; i < 12; i++) c.governor.sampleFast(c.now + i * 250L, 70);
        assertEquals(0, c.governor.level());
    }

    @Test
    public void theVerdictUsesTheBaselineFromBeforeTheRaiseNotTheGoodSecondsOfBeforeTheCollapse() {
        Calm c = new Calm();
        c.governor.sampleFast(c.now, 8);
        c.governor.sampleFast(c.now + 250, 8);
        assertEquals(BoostLevel.MAX, c.governor.level());
        // The level brings it from 8 to 45: a huge gain over the collapse, though far below the 88 of the calm seconds.
        long t = c.now + 1000;
        for (int i = 0; i < 6; i++) {
            c.governor.sample(t, 45);
            t += 1000;
        }
        assertFalse(c.governor.judging(), "the verdict has been given");
        assertEquals(BoostLevel.MAX, c.governor.level(), "kept: " + c.governor.note());
        assertFalse(c.governor.raiseLocked(t), c.governor.note());
        assertTrue(c.governor.note().contains("helps"), c.governor.note());
    }

    @Test
    public void aQuickRaiseThatDoesNotHelpIsPutBackAndLocked() {
        Calm c = new Calm();
        c.governor.sampleFast(c.now, 8);
        c.governor.sampleFast(c.now + 250, 8);
        long t = c.now + 1000;
        for (int i = 0; i < 6; i++) {
            c.governor.sample(t, 8);
            t += 1000;
        }
        assertEquals(0, c.governor.level(), c.governor.note());
        assertTrue(c.governor.raiseLocked(t), c.governor.note());
        // And while it is locked the quick path does not raise again.
        c.governor.sampleFast(t, 8);
        c.governor.sampleFast(t + 250, 8);
        assertEquals(0, c.governor.level());
    }

    @Test
    public void aCollapseThatGoesOnWhileALevelIsBeingTriedGoesStraightToTheTop() {
        Calm c = new Calm();
        c.governor.sampleFast(c.now, 40);
        c.governor.sampleFast(c.now + 250, 40);
        assertEquals(1, c.governor.level());
        c.governor.sampleFast(c.now + 500, 8);
        c.governor.sampleFast(c.now + 750, 8);
        assertEquals(BoostLevel.MAX, c.governor.level());
    }

    @Test
    public void nothingHappensAtTheTopLevel() {
        Governor governor = new Governor(TARGET);
        long now = 100_000;
        governor.sampleFast(now, 8);
        governor.sampleFast(now + 250, 8);
        assertEquals(BoostLevel.MAX, governor.level());
        long t = now + 500;
        for (int i = 0; i < 5; i++) {
            governor.sampleFast(t, 8);
            t += 250;
        }
        assertEquals(BoostLevel.MAX, governor.level());
    }

    @Test
    public void thereIsACooldownBetweenQuickChanges() {
        Calm c = new Calm();
        c.governor.sampleFast(c.now, 40);
        c.governor.sampleFast(c.now + 250, 40);
        assertEquals(1, c.governor.level());
        // judge it quickly as helping (the once-a-second path), then the collapse comes again right away
        long t = c.now + 1000;
        for (int i = 0; i < 4; i++) {
            c.governor.sample(t, 60);
            t += 1000;
        }
        int after = c.governor.level();
        c.governor.sampleFast(t, 40);
        c.governor.sampleFast(t + 250, 40);
        assertTrue(c.governor.level() >= after);
    }

    @Test
    public void resetAndANewTargetForgetTheQuickReadings() {
        Calm c = new Calm();
        c.governor.sampleFast(c.now, 8);
        c.governor.reset();
        c.governor.sampleFast(c.now + 250, 8);
        assertEquals(0, c.governor.level(), "one reading after the reset is only one");

        Calm d = new Calm();
        d.governor.sampleFast(d.now, 8);
        d.governor.setTarget(60);
        d.governor.sampleFast(d.now + 250, 8);
        assertEquals(0, d.governor.level());
    }

    @Test
    public void zeroAndNegativeReadingsAreIgnored() {
        Calm c = new Calm();
        c.governor.sampleFast(c.now, 0);
        c.governor.sampleFast(c.now + 250, -3);
        c.governor.sampleFast(c.now + 500, 8);
        assertEquals(0, c.governor.level());
    }
}
