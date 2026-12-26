package dev.urinth.sunflare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The settings of the MakeUp-style sky in the settings file and in the page: defaults, saving, loading, snapping, applying. */
class SkyConfigTest {
    @AfterEach
    void reset() {
        SkySettings.apply(true, 0, true, true, SkySettings.CLOUD_QUALITY_DEFAULT);
        SunPath.setTilt(0);
    }

    private static Path file() throws IOException {
        return Files.createTempDirectory("sunflare-sky").resolve("urinth-sunflare.properties");
    }

    @Test
    void everythingIsOnByDefaultWithThePacksSunAngle() throws IOException {
        FlareConfig c = new FlareConfig(file());
        assertTrue(c.skyColors());
        assertTrue(c.softFog());
        assertTrue(c.realClouds());
        assertEquals(25, c.sunAngle());
        assertEquals(2, c.cloudQuality(), "balanced");
    }

    @Test
    void settingsAreSavedAndLoadedAgain() throws IOException {
        Path f = file();
        FlareConfig c = new FlareConfig(f);
        c.setSkyColors(false);
        c.setSunAngle(45);
        c.setSoftFog(false);
        c.setRealClouds(false);
        c.setCloudQuality(3);
        c.save();
        FlareConfig again = new FlareConfig(f);
        again.load();
        assertFalse(again.skyColors());
        assertEquals(45, again.sunAngle());
        assertFalse(again.softFog());
        assertFalse(again.realClouds());
        assertEquals(3, again.cloudQuality());
        String text = Files.readString(f);
        assertTrue(text.contains("sunAngle=45") && text.contains("cloudQuality=best") && text.contains("realClouds=off"), text);
        assertFalse(text.contains("cloudDepth"), "the old key is not written any more");
    }

    @Test
    void numbersSnapToTheChoices() throws IOException {
        FlareConfig c = new FlareConfig(file());
        assertEquals(35, c.setSunAngle(31));
        assertEquals(0, c.setSunAngle(-9));
        assertEquals(45, c.setSunAngle(500));
        assertEquals(2, c.setCloudQuality(2));
        assertEquals(1, c.setCloudQuality(0));
        assertEquals(3, c.setCloudQuality(100));
    }

    @Test
    void aFileFromAnOlderBuildKeepsTheSkySettingsItHas() throws IOException {
        Path f = file();
        Files.writeString(f, "version=1\nmode=3\nbeams=1\nsunAngle=15\nskyColors=off\ncloudDepth=full\n");
        FlareConfig c = new FlareConfig(f);
        c.load();
        assertEquals(15, c.sunAngle());
        assertFalse(c.skyColors());
        assertEquals(3, c.cloudQuality(), "the old cloudDepth=full still means the best quality");
        assertTrue(c.softFog(), "not in the file: the default");
        assertEquals(FlareConfig.BEAMS_DEFAULT, c.beams(), "the old-version reset still happens");
    }

    @Test
    void aFileWithoutTheKeysGetsTheDefaultsAndGarbageIsIgnored() throws IOException {
        Path f = file();
        Files.writeString(f, "version=2\nmode=2\n");
        FlareConfig c = new FlareConfig(f);
        c.load();
        assertTrue(c.skyColors() && c.softFog() && c.realClouds());
        assertEquals(25, c.sunAngle());
        assertEquals(2, c.cloudQuality());
        Files.writeString(f, "version=2\nsunAngle=abc\ncloudQuality=zzz\nsoftFog=maybe\nskyColors=OFF\n");
        FlareConfig g = new FlareConfig(f);
        g.load();
        assertEquals(25, g.sunAngle());
        assertEquals(2, g.cloudQuality());
        assertTrue(g.softFog(), "anything but off is on");
        assertFalse(g.skyColors(), "off in any case");
    }

    @Test
    void theOldDepthKeyIsReadOnlyWhenThereIsNoQualityKey() throws IOException {
        Path f = file();
        Files.writeString(f, "version=2\ncloudDepth=flat\n");
        FlareConfig c = new FlareConfig(f);
        c.load();
        assertEquals(1, c.cloudQuality(), "cloudDepth=flat from the older build is the fast quality");
        Files.writeString(f, "version=2\ncloudDepth=flat\ncloudQuality=best\n");
        FlareConfig g = new FlareConfig(f);
        g.load();
        assertEquals(3, g.cloudQuality(), "the new key wins when both are there");
        g.setCloudQuality(2);
        g.save();
        FlareConfig h = new FlareConfig(f);
        h.load();
        assertEquals(2, h.cloudQuality(), "saving writes the new key, so the old one can no longer win");
    }

    @Test
    void applyingReachesTheCodeThatDrawsTheSky() throws IOException {
        FlareConfig c = new FlareConfig(file());
        c.setSkyColors(false);
        c.setSoftFog(false);
        c.setRealClouds(false);
        c.setSunAngle(35);
        c.setCloudQuality(1);
        c.applyRenderSettings();
        assertFalse(SkySettings.skyColors());
        assertFalse(SkySettings.softFog());
        assertFalse(SkySettings.realClouds());
        assertEquals(1, SkySettings.cloudQuality());
        assertEquals(35.0, SunPath.tilt(), 1.0e-9);
    }

    @Test
    void theNewRowsOfThePageOfferExactlyTheChoicesTheSettingsHave() {
        assertEquals(SunPath.ANGLES.length, PageChoices.Angle.values().length);
        for (PageChoices.Angle a : PageChoices.Angle.values()) {
            assertEquals(SunPath.ANGLES[a.ordinal()], a.degrees());
            assertEquals(SunPath.label(a.degrees()), a.label());
            assertEquals(a, PageChoices.Angle.nearest(a.degrees()));
        }
        assertEquals(PageChoices.Angle.DEG_25, PageChoices.Angle.nearest(26));
        assertEquals(PageChoices.Angle.OFF, PageChoices.Angle.nearest(-3));
        assertEquals(SkySettings.CLOUD_QUALITIES.length, PageChoices.Quality.values().length);
        for (PageChoices.Quality q : PageChoices.Quality.values()) {
            assertEquals(SkySettings.CLOUD_QUALITIES[q.ordinal()], q.level());
            assertEquals(SkySettings.CLOUD_QUALITY_NAMES[q.ordinal()], q.label());
            assertEquals(q, PageChoices.Quality.nearest(q.level()));
        }
        assertEquals(PageChoices.Quality.BALANCED, PageChoices.Quality.nearest(SkySettings.CLOUD_QUALITY_DEFAULT));
        assertEquals(PageChoices.Quality.BEST, PageChoices.Quality.nearest(40));
    }

    @Test
    void everyNewRowHasANameAndAnHonestTip() {
        for (String s : new String[] {PageChoices.SKY_NAME, PageChoices.SUN_ANGLE_NAME, PageChoices.FOG_NAME, PageChoices.REAL_CLOUDS_NAME,
            PageChoices.CLOUD_QUALITY_NAME, PageChoices.SKY_TIP, PageChoices.SUN_ANGLE_TIP, PageChoices.FOG_TIP, PageChoices.REAL_CLOUDS_TIP,
            PageChoices.CLOUD_QUALITY_TIP}) {
            assertFalse(s.isBlank());
        }
        assertTrue(PageChoices.REAL_CLOUDS_TIP.contains("Clouds video setting"), "says that the game's Clouds setting Off hides them");
        assertTrue(PageChoices.FOG_TIP.contains("does not change how far the game draws"));
    }
}
