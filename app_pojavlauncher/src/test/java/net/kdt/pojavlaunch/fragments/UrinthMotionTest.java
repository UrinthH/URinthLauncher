package net.kdt.pojavlaunch.fragments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UrinthMotionTest {
    @Test
    public void firstPartStartsAtOnce() {
        assertEquals(0L, UrinthMotion.delayFor(0));
        assertEquals(0L, UrinthMotion.delayFor(-3));
    }

    @Test
    public void eachPartWaitsOneStepLonger() {
        assertEquals(UrinthMotion.STAGGER_MS, UrinthMotion.delayFor(1));
        assertEquals(3 * UrinthMotion.STAGGER_MS, UrinthMotion.delayFor(3));
    }

    @Test
    public void theWaitStopsGrowingAfterAFewParts() {
        long longest = UrinthMotion.MAX_STAGGER_STEPS * UrinthMotion.STAGGER_MS;
        assertEquals(longest, UrinthMotion.delayFor(UrinthMotion.MAX_STAGGER_STEPS));
        assertEquals(longest, UrinthMotion.delayFor(50));
    }

    @Test
    public void theHomeEntranceStaysUnderHalfASecond() {
        // Five parts: the sidebar, the hero and three cards.
        long total = UrinthMotion.totalFor(5);
        assertEquals(4 * UrinthMotion.STAGGER_MS + UrinthMotion.ENTER_MS, total);
        assertTrue("entrance takes " + total + " ms", total <= 500L);
    }
}
