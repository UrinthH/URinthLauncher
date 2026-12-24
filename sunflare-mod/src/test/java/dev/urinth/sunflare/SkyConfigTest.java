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
        SkySettings.apply(true, 0, true, true, SkySettings.CLOUD_DEPTH_DEFAULT);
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
        assertEquals(4, c.cloudDepth());
    }

    @Test
    void settingsAreSavedAndLoadedAgain() throws IOException {
        Path f = file();
        FlareConfig c = new FlareConfig(f);
        c.setSkyColors(false);
        c.setSunAngle(45);
        c.setSoftFog(false);
        c.setRealClouds(false);
        c.setCloudDepth(6);
        c.save();
        FlareConfig again = new FlareConfig(f);
        again.load();
        assertFalse(again.skyColors());
        assertEquals(45, again.sunAngle());
        assertFalse(again.softFog());
        assertFalse(again.realClouds());
        assertEquals(6, again.cloudDepth());
        String text = Files.readString(f);
        assertTrue(text.contains("sunAngle=45") && text.contains("cloudDepth=full-3d") && text.contains("realClouds=off"), text);
    }

    @Test
    void numbersSnapToTheChoices() throws IOException {
        FlareConfig c = new FlareConfig(file());
        assertEquals(35, c.setSunAngle(31));
        assertEquals(0, c.setSunAngle(-9));
        assertEquals(45, c.setSunAngle(500));
        assertEquals(4, c.setCloudDepth(3));
        assertEquals(1, c.setCloudDepth(0));
        assertEquals(6, c.setCloudDepth(100));
    }

    @Test
    void aFileFromAnOlderBuildKeepsTheSkySettingsItHas() throws IOException {
        Path f = file();
        Files.writeString(f, "version=1\nmode=3\nbeams=1\nsunAngle=15\nskyColors=off\ncloudDepth=full\n");
        FlareConfig c = new FlareConfig(f);
        c.load();
        assertEquals(15, c.sunAngle());
        assertFalse(c.skyColors());
        assertEquals(6, c.cloudDepth());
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
        assertEquals(4, c.cloudDepth());
        Files.writeString(f, "version=2\nsunAngle=abc\ncloudDepth=zzz\nsoftFog=maybe\nskyColors=OFF\n");
        FlareConfig g = new FlareConfig(f);
        g.load();
        assertEquals(25, g.sunAngle());
        assertEquals(4, g.cloudDepth());
        assertTrue(g.softFog(), "anything but off is on");
        assertFalse(g.skyColors(), "off in any case");
    }

    @Test
    void applyingReachesTheCodeThatDrawsTheSky() throws IOException {
        FlareConfig c = new FlareConfig(file());
        c.setSkyColors(false);
        c.setSoftFog(false);
        c.setRealClouds(false);
        c.setSunAngle(35);
        c.setCloudDepth(1);
        c.applyRenderSettings();
        assertFalse(SkySettings.skyColors());
        assertFalse(SkySettings.softFog());
        assertFalse(SkySettings.realClouds());
        assertEquals(1, SkySettings.cloudDepth());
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
        assertEquals(SkySettings.CLOUD_DEPTHS.length, PageChoices.Depth.values().length);
        for (PageChoices.Depth d : PageChoices.Depth.values()) {
            assertEquals(SkySettings.CLOUD_DEPTHS[d.ordinal()], d.slices());
            assertEquals(SkySettings.CLOUD_DEPTH_NAMES[d.ordinal()], d.label());
            assertEquals(d, PageChoices.Depth.nearest(d.slices()));
        }
        assertEquals(PageChoices.Depth.STANDARD, PageChoices.Depth.nearest(SkySettings.CLOUD_DEPTH_DEFAULT));
    }

    @Test
    void everyNewRowHasANameAndAnHonestTip() {
        for (String s : new String[] {PageChoices.SKY_NAME, PageChoices.SUN_ANGLE_NAME, PageChoices.FOG_NAME, PageChoices.REAL_CLOUDS_NAME,
            PageChoices.CLOUD_DEPTH_NAME, PageChoices.SKY_TIP, PageChoices.SUN_ANGLE_TIP, PageChoices.FOG_TIP, PageChoices.REAL_CLOUDS_TIP,
            PageChoices.CLOUD_DEPTH_TIP}) {
            assertFalse(s.isBlank());
        }
        assertTrue(PageChoices.REAL_CLOUDS_TIP.contains("Clouds video setting"), "says that the game's Clouds setting Off hides them");
        assertTrue(PageChoices.FOG_TIP.contains("does not change how far the game draws"));
    }
}
