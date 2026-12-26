package dev.urinth.sunflare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The sky settings: the cloud quality choices and names, and that applying them reaches the places that read them. */
class SkySettingsTest {
    @AfterEach
    void reset() {
        SkySettings.apply(true, 0, true, true, SkySettings.CLOUD_QUALITY_DEFAULT);
        SunPath.setTilt(0);
    }

    @Test
    void qualityChoicesAreAscendingAndNamed() {
        assertEquals(SkySettings.CLOUD_QUALITIES.length, SkySettings.CLOUD_QUALITY_NAMES.length);
        assertEquals(CloudDome.QUALITIES, SkySettings.CLOUD_QUALITIES.length, "one choice for each way the dome can be baked");
        for (int i = 1; i < SkySettings.CLOUD_QUALITIES.length; i++) {
            assertTrue(SkySettings.CLOUD_QUALITIES[i] > SkySettings.CLOUD_QUALITIES[i - 1]);
        }
        assertEquals(1, SkySettings.CLOUD_QUALITIES[0], "the first choice is the lightest");
        assertEquals(SkySettings.CLOUD_QUALITY_DEFAULT, SkySettings.nearestQuality(SkySettings.CLOUD_QUALITY_DEFAULT));
        for (int q : SkySettings.CLOUD_QUALITIES) assertTrue(q >= 1 && q <= CloudDome.QUALITIES, "every choice is a quality the dome knows");
    }

    @Test
    void nearestQualitySnapsAnyNumber() {
        assertEquals(1, SkySettings.nearestQuality(-4));
        assertEquals(1, SkySettings.nearestQuality(0));
        assertEquals(1, SkySettings.nearestQuality(1));
        assertEquals(2, SkySettings.nearestQuality(2));
        assertEquals(3, SkySettings.nearestQuality(3));
        assertEquals(3, SkySettings.nearestQuality(6));
        assertEquals(3, SkySettings.nearestQuality(99));
    }

    @Test
    void namesRoundTrip() {
        for (int q : SkySettings.CLOUD_QUALITIES) {
            assertEquals(q, SkySettings.qualityFromName(SkySettings.qualityToName(q)));
        }
        assertEquals("Fast", SkySettings.qualityName(1));
        assertEquals("Balanced", SkySettings.qualityName(2));
        assertEquals("Best", SkySettings.qualityName(3));
        assertEquals("Best", SkySettings.qualityName(50), "a number off the scale shows the nearest name");
        assertEquals(1, SkySettings.qualityFromName("FAST"));
        assertEquals(2, SkySettings.qualityFromName(" balanced "));
        assertEquals(3, SkySettings.qualityFromName("best"));
        assertEquals(3, SkySettings.qualityFromName("7"));
        assertEquals(1, SkySettings.qualityFromName("1"));
        assertEquals(SkySettings.CLOUD_QUALITY_DEFAULT, SkySettings.qualityFromName(null));
        assertEquals(SkySettings.CLOUD_QUALITY_DEFAULT, SkySettings.qualityFromName(""));
        assertEquals(SkySettings.CLOUD_QUALITY_DEFAULT, SkySettings.qualityFromName("nonsense"));
    }

    @Test
    void theNamesOfTheOldDepthSettingStillMeanSomething() {
        // an options file written by the version with stacked slices says cloudDepth=flat, standard, full or full-3d
        assertEquals(1, SkySettings.qualityFromName("flat"));
        assertEquals(2, SkySettings.qualityFromName("standard"));
        assertEquals(3, SkySettings.qualityFromName("full"));
        assertEquals(3, SkySettings.qualityFromName("full-3d"));
    }

    @Test
    void applyHandsEverythingOver() {
        SkySettings.apply(false, 35, false, false, 3);
        assertFalse(SkySettings.skyColors());
        assertFalse(SkySettings.softFog());
        assertFalse(SkySettings.realClouds());
        assertEquals(3, SkySettings.cloudQuality());
        assertEquals(35.0, SunPath.tilt(), 1.0e-9);
        SkySettings.apply(true, 0, true, true, 1);
        assertTrue(SkySettings.skyColors() && SkySettings.softFog() && SkySettings.realClouds());
        assertEquals(1, SkySettings.cloudQuality());
        assertEquals(0.0, SunPath.tilt(), 1.0e-9);
        SkySettings.apply(true, 0, true, true, 40);
        assertEquals(3, SkySettings.cloudQuality(), "a number off the scale is snapped to the nearest choice");
    }
}
