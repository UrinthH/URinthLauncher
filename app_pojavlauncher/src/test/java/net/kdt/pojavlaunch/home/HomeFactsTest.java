package net.kdt.pojavlaunch.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HomeFactsTest {
    @Test
    public void oneGigabyteIsTheLine() {
        assertFalse(HomeFacts.inGigabytes(1023));
        assertTrue(HomeFacts.inGigabytes(1024));
        assertTrue(HomeFacts.inGigabytes(4096));
    }

    @Test
    public void wholeGigabytesHaveNoDecimal() {
        assertEquals("1", HomeFacts.gigabytes(1024));
        assertEquals("2", HomeFacts.gigabytes(2048));
        assertEquals("4", HomeFacts.gigabytes(4096));
    }

    @Test
    public void otherAmountsRoundToOneDecimal() {
        assertEquals("1.5", HomeFacts.gigabytes(1536));
        assertEquals("1.1", HomeFacts.gigabytes(1100));
        assertEquals("2.6", HomeFacts.gigabytes(2700));
        assertEquals("3.3", HomeFacts.gigabytes(3400));
    }

    @Test
    public void nothingOrNegativeIsZero() {
        assertEquals("0", HomeFacts.gigabytes(0));
        assertEquals("0", HomeFacts.gigabytes(-5));
    }
}
