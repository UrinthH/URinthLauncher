package dev.urinth.sunflare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The tilt of the sun's path: the choices, the maths of the tilted direction, and that the horizon crossing times do not move. */
class SunPathTest {
    @AfterEach
    void reset() {
        SunPath.setTilt(0);
        SunPath.markApplied(0);
    }

    @Test
    void choicesStartWithOffAndIncludeThePacksAngle() {
        assertEquals(0, SunPath.ANGLES[0]);
        boolean found = false;
        for (int i = 1; i < SunPath.ANGLES.length; i++) {
            assertTrue(SunPath.ANGLES[i] > SunPath.ANGLES[i - 1], "ascending");
            if (SunPath.ANGLES[i] == 25) found = true;
        }
        assertTrue(found, "25 degrees, the pack's own value, is a choice");
        assertEquals(25, SunPath.DEFAULT);
    }

    @Test
    void nearestSnapsAnyNumberToAChoice() {
        assertEquals(0, SunPath.nearest(-40));
        assertEquals(0, SunPath.nearest(3));
        assertEquals(15, SunPath.nearest(14));
        assertEquals(25, SunPath.nearest(26));
        assertEquals(45, SunPath.nearest(300));
        for (int a : SunPath.ANGLES) assertEquals(a, SunPath.nearest(a));
    }

    @Test
    void labelsAreReadable() {
        assertEquals("Off", SunPath.label(0));
        assertEquals("25\u00b0", SunPath.label(25));
    }

    @Test
    void tiltIsClampedAndTheAppliedValueIsSeparate() {
        SunPath.setTilt(400);
        assertEquals(SunPath.MAX, SunPath.tilt(), 1.0e-9);
        SunPath.setTilt(-5);
        assertEquals(0.0, SunPath.tilt(), 1.0e-9);
        SunPath.setTilt(Double.NaN);
        assertEquals(0.0, SunPath.tilt(), 1.0e-9);
        SunPath.setTilt(25);
        assertEquals(0.0, SunPath.applied(), 1.0e-9, "asking for a tilt does not change what was drawn");
        SunPath.markApplied(25);
        assertEquals(25.0, SunPath.applied(), 1.0e-9);
    }

    @Test
    void noTiltIsTheGamesOwnDirection() {
        double[] d = new double[3];
        for (long t = 0; t < 24000; t += 500) {
            SunPath.direction(t, 0.0, d);
            double theta = SunMath.skyAngle(t) * 2.0 * Math.PI;
            assertEquals(-Math.sin(theta), d[0], 1.0e-9);
            assertEquals(Math.cos(theta), d[1], 1.0e-9);
            assertEquals(0.0, d[2], 1.0e-9);
        }
    }

    @Test
    void tiltedDirectionIsAUnitVectorAndTheSunStillCrossesTheHorizonAtTheSameTimes() {
        double[] plain = new double[3];
        double[] tilted = new double[3];
        for (long t = 0; t < 24000; t += 250) {
            SunPath.direction(t, 0.0, plain);
            SunPath.direction(t, 25.0, tilted);
            double len = Math.sqrt(tilted[0] * tilted[0] + tilted[1] * tilted[1] + tilted[2] * tilted[2]);
            assertEquals(1.0, len, 1.0e-9);
            assertEquals(plain[0], tilted[0], 1.0e-9, "east-west part does not change");
            assertTrue(plain[1] * tilted[1] >= 0.0, "above the horizon in the same moments");
        }
    }

    @Test
    void atNoonTheTiltedSunStandsLowerInTheSouth() {
        double[] d = new double[3];
        SunPath.direction(6000L, 25.0, d);
        assertEquals(Math.cos(Math.toRadians(25)), d[1], 1.0e-6);
        assertEquals(Math.sin(Math.toRadians(25)), d[2], 1.0e-6);
        assertEquals(0.0, d[0], 1.0e-6);
        assertFalse(d[2] <= 0.0, "towards the south (+z)");
    }

    @Test
    void sunMathFollowsTheTiltTheSkyReallyDrew() {
        double[] d = new double[3];
        SunPath.setTilt(25);
        SunMath.sunDirection(6000L, d);
        assertEquals(1.0, d[1], 1.0e-6, "asked for, but not drawn: still the game's sun");
        SunPath.markApplied(25);
        SunMath.sunDirection(6000L, d);
        assertEquals(Math.cos(Math.toRadians(25)), d[1], 1.0e-6);
    }
}
