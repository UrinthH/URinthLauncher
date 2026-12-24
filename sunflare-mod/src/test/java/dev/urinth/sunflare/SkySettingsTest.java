package dev.urinth.sunflare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The sky settings: the cloud depth choices and names, and that applying them reaches the places that read them. */
class SkySettingsTest {
    @AfterEach
    void reset() {
        SkySettings.apply(true, 0, true, true, SkySettings.CLOUD_DEPTH_DEFAULT);
        SunPath.setTilt(0);
    }

    @Test
    void depthChoicesAreAscendingAndNamed() {
        assertEquals(SkySettings.CLOUD_DEPTHS.length, SkySettings.CLOUD_DEPTH_NAMES.length);
        for (int i = 1; i < SkySettings.CLOUD_DEPTHS.length; i++) assertTrue(SkySettings.CLOUD_DEPTHS[i] > SkySettings.CLOUD_DEPTHS[i - 1]);
        assertEquals(1, SkySettings.CLOUD_DEPTHS[0], "the first choice is the flat single picture");
        assertEquals(SkySettings.CLOUD_DEPTH_DEFAULT, SkySettings.nearestDepth(SkySettings.CLOUD_DEPTH_DEFAULT));
        for (int d : SkySettings.CLOUD_DEPTHS) assertTrue(d <= SkyLayout.MAX_SLICES);
    }

    @Test
    void nearestDepthSnapsAnyNumber() {
        assertEquals(1, SkySettings.nearestDepth(-4));
        assertEquals(1, SkySettings.nearestDepth(0));
        assertEquals(4, SkySettings.nearestDepth(3));
        assertEquals(4, SkySettings.nearestDepth(4));
        assertEquals(6, SkySettings.nearestDepth(6));
        assertEquals(6, SkySettings.nearestDepth(99));
    }

    @Test
    void namesRoundTrip() {
        for (int d : SkySettings.CLOUD_DEPTHS) {
            assertEquals(d, SkySettings.depthFromName(SkySettings.depthToName(d)));
        }
        assertEquals("Flat", SkySettings.depthName(1));
        assertEquals("Standard", SkySettings.depthName(4));
        assertEquals("Full 3D", SkySettings.depthName(6));
        assertEquals(1, SkySettings.depthFromName("FLAT"));
        assertEquals(4, SkySettings.depthFromName(" standard "));
        assertEquals(6, SkySettings.depthFromName("full"));
        assertEquals(6, SkySettings.depthFromName("7"));
        assertEquals(1, SkySettings.depthFromName("2"));
        assertEquals(SkySettings.CLOUD_DEPTH_DEFAULT, SkySettings.depthFromName(null));
        assertEquals(SkySettings.CLOUD_DEPTH_DEFAULT, SkySettings.depthFromName("nonsense"));
    }

    @Test
    void applyHandsEverythingOver() {
        SkySettings.apply(false, 35, false, false, 6);
        assertFalse(SkySettings.skyColors());
        assertFalse(SkySettings.softFog());
        assertFalse(SkySettings.realClouds());
        assertEquals(6, SkySettings.cloudDepth());
        assertEquals(35.0, SunPath.tilt(), 1.0e-9);
        SkySettings.apply(true, 0, true, true, 2);
        assertTrue(SkySettings.skyColors() && SkySettings.softFog() && SkySettings.realClouds());
        assertEquals(1, SkySettings.cloudDepth());
        assertEquals(0.0, SunPath.tilt(), 1.0e-9);
    }
}
