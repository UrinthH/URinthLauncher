package dev.urinth.sunflare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The shapes of the sky: the cloud slab and the wind, the rings of the two domes, the fade at the horizon, and that everything stays in the camera's reach. */
class SkyLayoutTest {
    @Test
    void theSlabAndTheWindArePacks() {
        assertEquals(319.0, SkyLayout.SLAB_BOTTOM_Y, 1.0e-9);
        assertEquals(590.0, SkyLayout.SLAB_TOP_Y, 1.0e-9);
        assertEquals(375.0, SkyLayout.SLAB_CENTER_Y, 1.0e-9);
        assertTrue(SkyLayout.SLAB_BOTTOM_Y < SkyLayout.SLAB_CENTER_Y && SkyLayout.SLAB_CENTER_Y < SkyLayout.SLAB_TOP_Y);
        // the pack lets the noise run 0.0016667 of its 3600 blocks every second: 6 blocks a second, towards the west and the north
        assertEquals(-6.0, SkyLayout.WIND_X, 1.0e-9);
        assertEquals(-6.0, SkyLayout.WIND_Z, 1.0e-9);
    }

    @Test
    void everythingDrawnStaysInsideTheCamerasReach() {
        // the camera cuts off beyond 128 blocks on the shortest render distance; both domes have all their points at the same radius
        assertTrue(SkyLayout.DOME_RADIUS < 100.0);
        assertTrue(SkyLayout.DOME_RADIUS > 1.0, "and well away from the near plane");
        float[] p = new float[3];
        for (int r = 0; r < SkyLayout.DOME_RINGS.length; r++) {
            for (int s = 0; s <= SkyLayout.DOME_SEGMENTS; s++) {
                SkyLayout.domeVertex(r, s, p);
                assertEquals(SkyLayout.DOME_RADIUS, Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]), 1.0e-3);
            }
        }
    }

    @Test
    void ringsGoDownwardsFromTheZenith() {
        for (int i = 1; i < SkyLayout.CLOUD_RINGS.length; i++) assertTrue(SkyLayout.CLOUD_RINGS[i] < SkyLayout.CLOUD_RINGS[i - 1]);
        assertEquals(90.0, SkyLayout.CLOUD_RINGS[0], 1.0e-9);
        for (int i = 1; i < SkyLayout.DOME_RINGS.length; i++) assertTrue(SkyLayout.DOME_RINGS[i] < SkyLayout.DOME_RINGS[i - 1]);
        assertEquals(90.0, SkyLayout.DOME_RINGS[0], 1.0e-9);
    }

    @Test
    void theCloudRingsAreCloserTogetherTowardsTheHorizon() {
        double previousGap = Double.MAX_VALUE;
        for (int i = 1; i < SkyLayout.CLOUD_RINGS.length; i++) {
            double gap = SkyLayout.CLOUD_RINGS[i - 1] - SkyLayout.CLOUD_RINGS[i];
            assertTrue(gap > 0.0 && gap <= previousGap + 1.0e-9, "gap " + gap + " at ring " + i);
            previousGap = gap;
        }
        assertTrue(SkyLayout.CLOUD_SEGMENTS >= 32, "enough segments that the picture is not bent into corners");
    }

    @Test
    void theCloudDomeEndsWhereTheCloudsHaveFadedOut() {
        double lowest = SkyLayout.CLOUD_RINGS[SkyLayout.CLOUD_RINGS.length - 1];
        assertEquals(0.0, SkyLayout.cloudFade(Math.sin(Math.toRadians(lowest))), 1.0e-9, "nothing is lost by stopping there");
        assertTrue(lowest > 0.0, "above the horizon");
    }

    @Test
    void directionsAreUnitVectorsWithTheRightHeight() {
        double[] d = new double[3];
        for (double e : SkyLayout.CLOUD_RINGS) {
            for (int s = 0; s < SkyLayout.CLOUD_SEGMENTS; s++) {
                SkyLayout.direction(e, s, SkyLayout.CLOUD_SEGMENTS, d);
                assertEquals(1.0, Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]), 1.0e-9);
                assertEquals(Math.sin(Math.toRadians(e)), d[1], 1.0e-9);
            }
        }
        SkyLayout.direction(0.0, 0, 4, d);
        assertEquals(1.0, d[0], 1.0e-9, "the first segment looks east");
        SkyLayout.direction(0.0, 1, 4, d);
        assertEquals(1.0, d[2], 1.0e-9, "the next one looks south");
    }

    @Test
    void cloudsFadeOutTowardsTheHorizonLikeThePacks() {
        assertEquals(0.0, SkyLayout.cloudFade(0.0), 1.0e-9);
        assertEquals(0.0, SkyLayout.cloudFade(0.06), 1.0e-9);
        assertEquals(1.0, SkyLayout.cloudFade(0.26), 1.0e-9);
        assertEquals(1.0, SkyLayout.cloudFade(1.0), 1.0e-9);
        assertEquals(0.5, SkyLayout.cloudFade(0.16), 1.0e-9);
        for (double s = 0.0; s < 1.0; s += 0.01) assertTrue(SkyLayout.cloudFade(s + 0.01) >= SkyLayout.cloudFade(s), "never fades back in");
    }
}
