package dev.urinth.sunflare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The shapes of the sky: the slab and its slices, where the layers are seen, the fades, and that everything stays in the camera's reach. */
class SkyLayoutTest {
    @Test
    void theSlabIsThePacksAndTheMiddleLiesLow() {
        assertEquals(319.0, SkyLayout.SLAB_BOTTOM_Y, 1.0e-9);
        assertEquals(590.0, SkyLayout.SLAB_TOP_Y, 1.0e-9);
        assertEquals(375.0, SkyLayout.SLAB_CENTER_Y, 1.0e-9);
        assertEquals(56.0 / 271.0, SkyLayout.CENTER_FRACTION, 1.0e-9);
        assertEquals(319.0, SkyLayout.sliceY(0.0), 1.0e-9);
        assertEquals(590.0, SkyLayout.sliceY(1.0), 1.0e-9);
        assertEquals(375.0, SkyLayout.sliceY(SkyLayout.CENTER_FRACTION), 1.0e-9);
    }

    @Test
    void slicesAscendInsideTheSlab() {
        for (int n = 1; n <= SkyLayout.MAX_SLICES; n++) {
            double[] h = SkyLayout.sliceHeights(n);
            assertEquals(n, h.length);
            for (int i = 0; i < n; i++) {
                assertTrue(h[i] > 0.0 && h[i] < 1.0);
                if (i > 0) assertTrue(h[i] > h[i - 1], "ascending");
            }
        }
        assertEquals(SkyLayout.CENTER_FRACTION, SkyLayout.sliceHeights(1)[0], 1.0e-9, "the flat choice is the layer at the middle");
        assertEquals(1, SkyLayout.sliceHeights(0).length, "at least one");
        assertEquals(SkyLayout.MAX_SLICES, SkyLayout.sliceHeights(99).length, "at most the limit");
        double[] four = SkyLayout.sliceHeights(4);
        assertTrue(four[3] < 0.7 && four[0] < SkyLayout.CENTER_FRACTION, "from under the underside up to a tall top");
    }

    @Test
    void layersAreSeenFurtherOutTheLowerYouLook() {
        assertEquals(0.0, SkyLayout.reach(300.0, 90.0), 1.0e-9);
        assertEquals(300.0, SkyLayout.reach(300.0, 45.0), 1.0e-6);
        assertEquals(300.0 / Math.tan(Math.toRadians(10.0)), SkyLayout.reach(300.0, 10.0), 1.0e-6);
        assertTrue(SkyLayout.reach(300.0, 5.0) > SkyLayout.reach(300.0, 10.0));
    }

    @Test
    void everythingDrawnStaysInsideTheCamerasReach() {
        // the camera cuts off beyond 128 blocks on the shortest render distance; the highest slice seen from the lowest place in the world
        double gap = SkyLayout.sliceY(SkyLayout.sliceHeights(SkyLayout.MAX_SLICES)[SkyLayout.MAX_SLICES - 1]) + 64.0;
        double lowest = SkyLayout.CLOUD_RINGS[SkyLayout.CLOUD_RINGS.length - 1];
        double distance = gap / Math.sin(Math.toRadians(lowest)) * SkyLayout.CLOUD_SCALE;
        assertTrue(distance < 100.0, "farthest cloud vertex at " + distance);
        assertTrue(SkyLayout.DOME_RADIUS < 100.0);
        // and it is farther than the near plane right above the player
        assertTrue(SkyLayout.MIN_GAP * SkyLayout.CLOUD_SCALE > 0.1);
    }

    @Test
    void ringsGoDownwardsFromTheZenith() {
        for (int i = 1; i < SkyLayout.CLOUD_RINGS.length; i++) assertTrue(SkyLayout.CLOUD_RINGS[i] < SkyLayout.CLOUD_RINGS[i - 1]);
        assertEquals(90.0, SkyLayout.CLOUD_RINGS[0], 1.0e-9);
        for (int i = 1; i < SkyLayout.DOME_RINGS.length; i++) assertTrue(SkyLayout.DOME_RINGS[i] < SkyLayout.DOME_RINGS[i - 1]);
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
    }

    @Test
    void cloudsFadeOutTowardsTheHorizonLikeThePacks() {
        assertEquals(0.0, SkyLayout.cloudFade(0.0), 1.0e-9);
        assertEquals(0.0, SkyLayout.cloudFade(0.06), 1.0e-9);
        assertEquals(1.0, SkyLayout.cloudFade(0.26), 1.0e-9);
        assertEquals(1.0, SkyLayout.cloudFade(1.0), 1.0e-9);
        assertEquals(0.5, SkyLayout.cloudFade(0.16), 1.0e-9);
        assertTrue(SkyLayout.cloudHaze(0.0) > SkyLayout.cloudHaze(0.3) && SkyLayout.cloudHaze(1.0) < 1.0e-9);
    }

    @Test
    void theRimNeedsTheSunUpAndFacingIt() {
        assertEquals(0.0, SkyLayout.silverLining(1.0, 0.0), 1.0e-9);
        assertEquals(0.0, SkyLayout.silverLining(-0.5, 1.0), 1.0e-9);
        assertTrue(SkyLayout.silverLining(1.0, 1.0) > SkyLayout.silverLining(0.7, 1.0));
        assertEquals(0.0, SkyLayout.sunUp(-0.5), 1.0e-9);
        assertEquals(1.0, SkyLayout.sunUp(0.9), 1.0e-9);
    }

    @Test
    void thePictureMovesWithThePlayerAndTheWindTowardsTheWestAndNorth() {
        double[] a = new double[2];
        double[] b = new double[2];
        SkyLayout.picturePhase(0.0, 0.0, 0.0, a);
        SkyLayout.picturePhase(0.0, 0.0, 100.0, b);
        // the pattern drifts 6 blocks a second towards -x and -z, so it is looked up further along: u and v grow by 600 blocks of 3600
        assertEquals((600.0 / CloudField.TILE_BLOCKS), (b[0] - a[0] + 1.0) % 1.0, 1.0e-9);
        assertEquals((600.0 / CloudField.TILE_BLOCKS), (b[1] - a[1] + 1.0) % 1.0, 1.0e-9);
        SkyLayout.picturePhase(123456.7, -98765.4, 3.0, a);
        assertTrue(a[0] >= 0.0 && a[0] < 1.0 && a[1] >= 0.0 && a[1] < 1.0);
    }
}
