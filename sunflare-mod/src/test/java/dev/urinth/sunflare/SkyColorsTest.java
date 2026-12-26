package dev.urinth.sunflare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The sky colours: the day gradient (checked against the reference screenshot's numbers), sunsets, nights, rain. */
class SkyColorsTest {
    private static int[] rgb(SkyColors.Palette p, double sinElevation) {
        double[] c = new double[3];
        SkyColors.sky(p, sinElevation, c);
        return new int[] {(int) Math.round(c[0] * 255), (int) Math.round(c[1] * 255), (int) Math.round(c[2] * 255)};
    }

    private static SkyColors.Palette palette(long dayTime, double rain, double thunder) {
        SkyColors.Palette p = new SkyColors.Palette();
        SkyColors.palette(dayTime, 0, rain, thunder, p);
        return p;
    }

    private static void near(int[] expected, int[] actual, int slack) {
        for (int i = 0; i < 3; i++) {
            assertTrue(Math.abs(expected[i] - actual[i]) <= slack, "channel " + i + " expected " + expected[i] + " but was " + actual[i]);
        }
    }

    @Test
    void clearNoonSkyMatchesTheReferenceScreenshot() {
        SkyColors.Palette day = palette(6000L, 0.0, 0.0);
        // measured in the screenshot of the pack: about 1.6, 8.6 and 49.7 degrees above the horizon
        near(new int[] {156, 189, 210}, rgb(day, Math.sin(Math.toRadians(1.6))), 8);
        near(new int[] {130, 165, 200}, rgb(day, Math.sin(Math.toRadians(8.6))), 8);
        near(new int[] {45, 74, 106}, rgb(day, Math.sin(Math.toRadians(49.7))), 8);
    }

    @Test
    void theDayGradientGetsDeeperTowardsTheZenith() {
        SkyColors.Palette day = palette(6000L, 0.0, 0.0);
        int[] low = rgb(day, 0.02);
        int[] mid = rgb(day, 0.3);
        int[] high = rgb(day, 1.0);
        for (int k = 0; k < 3; k++) {
            assertTrue(low[k] > mid[k] && mid[k] > high[k], "channel " + k + " darkens with height");
        }
        assertTrue(high[2] > high[0], "blue overhead");
    }

    @Test
    void sunsetHorizonIsWarmAndNightIsDark() {
        SkyColors.Palette sunset = palette(12600L, 0.0, 0.0);
        int[] h = rgb(sunset, 0.0);
        assertTrue(h[0] > h[2] + 40, "orange horizon at sunset: " + h[0] + "," + h[1] + "," + h[2]);
        SkyColors.Palette night = palette(18000L, 0.0, 0.0);
        int[] top = rgb(night, 1.0);
        int[] edge = rgb(night, 0.0);
        for (int k = 0; k < 3; k++) assertTrue(top[k] < 25 && edge[k] < 25, "dark at night");
    }

    @Test
    void rainTurnsTheSkyGreyer() {
        int[] dry = rgb(palette(6000L, 0.0, 0.0), 0.3);
        int[] wet = rgb(palette(6000L, 1.0, 0.0), 0.3);
        int dryRange = Math.max(dry[0], Math.max(dry[1], dry[2])) - Math.min(dry[0], Math.min(dry[1], dry[2]));
        int wetRange = Math.max(wet[0], Math.max(wet[1], wet[2])) - Math.min(wet[0], Math.min(wet[1], wet[2]));
        assertTrue(wetRange < dryRange, "less colourful in rain");
        int[] storm = rgb(palette(6000L, 1.0, 1.0), 0.3);
        assertTrue(storm[0] + storm[1] + storm[2] < wet[0] + wet[1] + wet[2], "darker in a thunderstorm");
    }

    @Test
    void everyColourStaysBetweenZeroAndOne() {
        double[] c = new double[3];
        for (long t = 0; t < 24000; t += 600) {
            for (int moon = 0; moon < 8; moon += 4) {
                for (double rain = 0.0; rain <= 1.0; rain += 0.5) {
                    SkyColors.Palette p = new SkyColors.Palette();
                    SkyColors.palette(t, moon, rain, rain, p);
                    for (double s = -0.2; s <= 1.0; s += 0.1) {
                        SkyColors.sky(p, s, c);
                        for (int k = 0; k < 3; k++) assertTrue(c[k] >= 0.0 && c[k] <= 1.0);
                    }
                    double[] lit = new double[3];
                    double[] dark = new double[3];
                    SkyColors.cloudColours(t, moon, rain, lit, dark);
                    for (int k = 0; k < 3; k++) {
                        assertTrue(lit[k] >= 0.0 && lit[k] < 3.0 && dark[k] >= 0.0 && dark[k] < 3.0, "cloud colour at " + t + " rain " + rain);
                        assertTrue(SkyColors.rollOff(lit[k] * SkyColors.EXPOSURE) <= 1.0 && SkyColors.rollOff(dark[k] * SkyColors.EXPOSURE) <= 1.0);
                    }
                }
            }
        }
    }

    /** The colour of a cloud's lit or shaded side as it is shown, 0..255 per channel. */
    private static int[] shown(long dayTime, double rain, boolean lit) {
        double[] l = new double[3];
        double[] d = new double[3];
        SkyColors.cloudColours(dayTime, 0, rain, l, d);
        double[] c = lit ? l : d;
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) out[i] = (int) Math.round(SkyColors.rollOff(c[i] * SkyColors.EXPOSURE) * 255.0);
        return out;
    }

    private static int sum(int[] c) {
        return c[0] + c[1] + c[2];
    }

    @Test
    void cloudsAreWhiteOnTheirSunSideAndBlueGreyUnderneathAtNoon() {
        near(new int[] {218, 220, 225}, shown(6000L, 0.0, true), 8);
        near(new int[] {97, 121, 147}, shown(6000L, 0.0, false), 8);
        assertTrue(sum(shown(6000L, 0.0, true)) > sum(shown(6000L, 0.0, false)) + 150, "the lit side is much brighter than the body");
    }

    @Test
    void cloudsAreDimmerAtNightAndWarmAtSunset() {
        assertTrue(sum(shown(18000L, 0.0, true)) < 90, "dark at night");
        assertTrue(sum(shown(18000L, 0.0, true)) < sum(shown(6000L, 0.0, true)) / 4);
        int[] sunset = shown(12600L, 0.0, true);
        assertTrue(sunset[0] > sunset[2] + 30, "sunset light is warm: " + sunset[0] + " " + sunset[2]);
        assertTrue(sum(sunset) < sum(shown(6000L, 0.0, true)), "and dimmer than noon");
    }

    @Test
    void cloudsTurnDarkBlueGreyInRainAndDarkerInAThunderstorm() {
        int[] dry = shown(6000L, 0.0, true);
        int[] wet = shown(6000L, 1.0, true);
        assertTrue(sum(wet) < sum(dry) - 200, "much darker in rain");
        assertTrue(wet[2] > wet[0], "with a blue grey");
        int[] half = shown(6000L, 0.5, true);
        assertTrue(sum(dry) > sum(half) && sum(half) > sum(wet), "in between at half rain");
        double[] lit = new double[3];
        double[] dark = new double[3];
        SkyColors.cloudColours(6000L, 0, 7.0, lit, dark);
        double[] lit1 = new double[3];
        double[] dark1 = new double[3];
        SkyColors.cloudColours(6000L, 0, 1.0, lit1, dark1);
        for (int i = 0; i < 3; i++) {
            assertEquals(lit1[i], lit[i], 1.0e-12, "rain above 1 counts as 1");
            assertEquals(dark1[i], dark[i], 1.0e-12);
        }
    }

    @Test
    void fogColourIsTheHorizonColour() {
        SkyColors.Palette day = palette(6000L, 0.0, 0.0);
        double[] h = new double[3];
        SkyColors.horizon(day, h);
        int[] low = rgb(day, 0.0);
        assertEquals(low[0], (int) Math.round(h[0] * 255));
        assertEquals(low[1], (int) Math.round(h[1] * 255));
        assertEquals(low[2], (int) Math.round(h[2] * 255));
    }
}
