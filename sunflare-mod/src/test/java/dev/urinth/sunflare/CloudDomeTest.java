package dev.urinth.sunflare;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The volumetric cloud picture: the maths of the picture's shape, the smooth motion between two pictures (checked against really making
 * a new picture), the look of the clouds (smooth, not layered, grey in rain, warm at sunset, dark at night, shining near the sun), and the
 * time it takes.
 */
class CloudDomeTest {
    private static CloudSampler packSampler;
    private static CloudSampler blobSampler;

    /** The pack's own noise. */
    private static synchronized CloudSampler pack() {
        if (packSampler == null) {
            packSampler = new CloudSampler(CloudField.SIZE);
            packSampler.load(CloudField.packNoise());
        }
        return packSampler;
    }

    /** A noise with one single big cloud over the world point (500, 0), everything else clear: easy to follow when it moves. */
    private static synchronized CloudSampler blob() {
        if (blobSampler == null) {
            int n = CloudField.SIZE;
            double cx = 500.0 / CloudField.TILE_BLOCKS * n;
            double cz = 0.0;
            double radius = 22.0;
            float[] f = new float[n * n];
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    double dx = Math.abs(x + 0.5 - cx);
                    dx = Math.min(dx, n - dx);
                    double dz = Math.abs(y + 0.5 - cz);
                    dz = Math.min(dz, n - dz);
                    double d = Math.sqrt(dx * dx + dz * dz) / radius;
                    f[y * n + x] = (float) (0.3 + 0.7 * Math.exp(-d * d));
                }
            }
            blobSampler = new CloudSampler(n);
            blobSampler.load(f);
        }
        return blobSampler;
    }

    private static CloudDome.Look noon() {
        return CloudDome.Look.of(6000L, 0, 0.0, 0.0);
    }

    private static int alphaOf(int pixel) {
        return pixel >>> 24;
    }

    private static double brightness(double[] rgb) {
        return (rgb[0] + rgb[1] + rgb[2]) / 3.0;
    }

    // ---- the qualities and the pace ------------------------------------------------------------------------------------------------

    @Test
    void theQualitiesGrowInSizeAndStepsAndAreWorkedOutLessOften() {
        assertEquals(3, CloudDome.QUALITIES);
        for (int q = 2; q <= CloudDome.QUALITIES; q++) {
            assertTrue(CloudDome.sizeOf(q) > CloudDome.sizeOf(q - 1), "bigger picture at " + q);
            assertTrue(CloudDome.stepsOf(q) > CloudDome.stepsOf(q - 1), "more steps at " + q);
            assertTrue(CloudDome.minIntervalMillis(q) < CloudDome.minIntervalMillis(q - 1), "the best one is made a little more often");
        }
        assertEquals(CloudDome.sizeOf(1), CloudDome.sizeOf(-5));
        assertEquals(CloudDome.sizeOf(CloudDome.QUALITIES), CloudDome.sizeOf(99));
        for (int q = 1; q <= CloudDome.QUALITIES; q++) {
            assertTrue(CloudDome.sizeOf(q) >= 128 && CloudDome.sizeOf(q) <= 512, "a picture that fits a phone's memory and a texture");
            assertTrue(CloudDome.stepsOf(q) >= 6 && CloudDome.stepsOf(q) <= 16);
            assertEquals(q, new CloudDome.Baker(q).quality());
            assertEquals(CloudDome.sizeOf(q), new CloudDome.Baker(q).size());
        }
    }

    @Test
    void theWaitBetweenPicturesKeepsTheWorkWithinItsShareOfACore() {
        double[] share = {0.06, 0.09, 0.12};
        double[] works = {2.0, 5.0, 20.0, 50.0, 100.0, 300.0, 1000.0};
        for (int q = 1; q <= CloudDome.QUALITIES; q++) {
            long previous = 0;
            for (double work : works) {
                long wait = CloudDome.intervalMillis(q, work);
                assertTrue(wait >= CloudDome.minIntervalMillis(q), "never more often than the quality's shortest time");
                assertTrue(wait <= 1200, "never less often than every 1.2 seconds: " + wait);
                assertTrue(wait >= previous, "more work, a longer wait");
                if (wait < 1200) assertTrue(work / wait <= share[q - 1] + 1.0e-9, "q" + q + " work " + work + " wait " + wait);
                previous = wait;
            }
        }
        // the same work waits longer for the lighter qualities
        assertTrue(CloudDome.intervalMillis(1, 50.0) > CloudDome.intervalMillis(2, 50.0));
        assertTrue(CloudDome.intervalMillis(2, 50.0) > CloudDome.intervalMillis(3, 50.0));
        // a phone that needs 50 ms for a balanced picture still gets a new one about twice a second
        assertTrue(CloudDome.intervalMillis(2, 50.0) < 700);
    }

    // ---- the shape of the picture ---------------------------------------------------------------------------------------------------

    @Test
    void theZenithIsInTheMiddleAndTheHorizonAtTheRim() {
        double[] uv = new double[2];
        CloudDome.uv(0.0, 1.0, 0.0, uv);
        assertEquals(0.5, uv[0], 1.0e-9);
        assertEquals(0.5, uv[1], 1.0e-9);
        // due east on the horizon is the right edge of the disc, due south the bottom (v grows towards the south)
        CloudDome.uv(1.0, 0.0, 0.0, uv);
        assertEquals(1.0, uv[0], 1.0e-9);
        assertEquals(0.5, uv[1], 1.0e-9);
        CloudDome.uv(0.0, 0.0, 1.0, uv);
        assertEquals(0.5, uv[0], 1.0e-9);
        assertEquals(1.0, uv[1], 1.0e-9);
        double[] d = new double[3];
        assertFalse(CloudDome.direction(0.0, 0.0, d), "the corners of the picture are beyond the horizon");
        assertFalse(CloudDome.direction(1.0, 0.5, d), "and so is the rim");
        assertTrue(CloudDome.direction(0.5, 0.5, d));
        assertEquals(1.0, d[1], 1.0e-9, "the middle looks straight up");
    }

    @Test
    void aDirectionAndItsPlaceInThePictureAreInverses() {
        double[] uv = new double[2];
        double[] back = new double[3];
        for (double elevation = 4.0; elevation <= 90.0; elevation += 7.0) {
            for (double azimuth = 0.0; azimuth < 360.0; azimuth += 23.0) {
                double e = Math.toRadians(elevation);
                double a = Math.toRadians(azimuth);
                double dx = Math.cos(e) * Math.cos(a);
                double dy = Math.sin(e);
                double dz = Math.cos(e) * Math.sin(a);
                CloudDome.uv(dx, dy, dz, uv);
                assertTrue(uv[0] >= 0.0 && uv[0] <= 1.0 && uv[1] >= 0.0 && uv[1] <= 1.0);
                assertTrue(CloudDome.direction(uv[0], uv[1], back), "inside the disc at " + elevation);
                assertEquals(dx, back[0], 1.0e-9);
                assertEquals(dy, back[1], 1.0e-9);
                assertEquals(dz, back[2], 1.0e-9);
            }
        }
    }

    @Test
    void pixelsCoverSimilarAnglesEverywhereInThePicture() {
        // the stretch towards the rim keeps a pixel from covering far more sky near the horizon than at the top
        int n = CloudDome.sizeOf(2);
        double[] a = new double[3];
        double[] b = new double[3];
        double highest = 0.0;
        double lowest = 1.0e9;
        for (int i = 2; i < n / 2 - 2; i += 6) {
            double u = 0.5 + (i + 0.5) / n;
            if (!CloudDome.direction(u, 0.5, a) || !CloudDome.direction(u + 1.0 / n, 0.5, b)) continue;
            double angle = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, a[0] * b[0] + a[1] * b[1] + a[2] * b[2]))));
            highest = Math.max(highest, angle);
            lowest = Math.min(lowest, angle);
        }
        assertTrue(highest < 1.2, "no pixel covers more than about a degree: " + highest);
        assertTrue(lowest > 0.15, "and none is wasted on a tiny angle: " + lowest);
        assertTrue(highest / lowest < 4.0, "similar everywhere: " + lowest + " to " + highest);
    }

    // ---- the smooth motion between two pictures ----------------------------------------------------------------------------------------

    @Test
    void theSlidingDoesNothingWhenNothingMoved() {
        double[] stamp = {120.5, 70.0, -33.25, 41.0};
        double[] expected = new double[2];
        double[] got = new double[2];
        for (double elevation = 5.0; elevation <= 90.0; elevation += 9.0) {
            for (double azimuth = 0.0; azimuth < 360.0; azimuth += 41.0) {
                double e = Math.toRadians(elevation);
                double a = Math.toRadians(azimuth);
                double dx = Math.cos(e) * Math.cos(a);
                double dy = Math.sin(e);
                double dz = Math.cos(e) * Math.sin(a);
                CloudDome.uv(dx, dy, dz, expected);
                CloudDome.warp(dx, dy, dz, stamp[0], stamp[1], stamp[2], stamp[3], stamp, got);
                assertEquals(expected[0], got[0], 1.0e-9);
                assertEquals(expected[1], got[1], 1.0e-9);
            }
        }
    }

    @Test
    void theSlidingCarriesACloudWithTheWindTowardsTheWestAndTheNorth() {
        // a cloud over the point P0 at the middle height of the slab when the picture was made; 10 seconds later the wind has carried it 60 blocks
        // towards -x and -z. The direction to where it is now must read the picture where the cloud was.
        double[] eye = {0.0, 64.0, 0.0};
        double[] stamp = {eye[0], eye[1], eye[2], 0.0};
        double[] p0 = {100.0, SkyLayout.SLAB_CENTER_Y - eye[1], -50.0};
        double[] p1 = {100.0 + SkyLayout.WIND_X * 10.0, p0[1], -50.0 + SkyLayout.WIND_Z * 10.0};
        double[] now = unit(p1);
        double[] was = unit(p0);
        double[] expected = new double[2];
        double[] got = new double[2];
        CloudDome.uv(was[0], was[1], was[2], expected);
        CloudDome.warp(now[0], now[1], now[2], eye[0], eye[1], eye[2], 10.0, stamp, got);
        assertEquals(expected[0], got[0], 1.0e-9);
        assertEquals(expected[1], got[1], 1.0e-9);
        // and a picture that is not slid would show the cloud somewhere else
        CloudDome.uv(now[0], now[1], now[2], got);
        assertTrue(Math.abs(got[0] - expected[0]) + Math.abs(got[1] - expected[1]) > 0.01);
    }

    @Test
    void theSlidingFollowsThePlayersStepsWhileTheCloudsStayWhereTheyAre() {
        double[] stamp = {0.0, 64.0, 0.0, 5.0};
        double[] p0 = {100.0, SkyLayout.SLAB_CENTER_Y - 64.0, -50.0};
        // the player walked 50 blocks east; the cloud is now 50 blocks nearer in x
        double[] now = unit(new double[] {50.0, p0[1], -50.0});
        double[] was = unit(p0);
        double[] expected = new double[2];
        double[] got = new double[2];
        CloudDome.uv(was[0], was[1], was[2], expected);
        CloudDome.warp(now[0], now[1], now[2], 50.0, 64.0, 0.0, 5.0, stamp, got);
        assertEquals(expected[0], got[0], 1.0e-9);
        assertEquals(expected[1], got[1], 1.0e-9);
    }

    @Test
    void theSlidingJustReadsThePictureNearTheHorizon() {
        double[] stamp = {0.0, 64.0, 0.0, 0.0};
        double[] d = unit(new double[] {1.0, 0.01, 0.3});
        double[] expected = new double[2];
        double[] got = new double[2];
        CloudDome.uv(d[0], d[1], d[2], expected);
        CloudDome.warp(d[0], d[1], d[2], 300.0, 64.0, 200.0, 90.0, stamp, got);
        assertEquals(expected[0], got[0], 1.0e-9);
        assertEquals(expected[1], got[1], 1.0e-9);
    }

    /** The share of the solid pixels of a new picture that the old picture, slid, shows on a cloud (or not slid, when {@code slide} is false). */
    private static double hits(CloudDome.Baker old, double[] oldStamp, CloudDome.Baker fresh, double x, double z, double seconds, boolean slide) {
        int n = old.size();
        int[] before = old.pixels();
        int[] after = fresh.pixels();
        double[] d = new double[3];
        double[] uv = new double[2];
        int solid = 0;
        int hit = 0;
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int k = j * n + i;
                if (alphaOf(after[k]) <= 128) continue;
                if (!CloudDome.direction((i + 0.5) / n, (j + 0.5) / n, d)) continue;
                solid++;
                int wi = i;
                int wj = j;
                if (slide) {
                    CloudDome.warp(d[0], d[1], d[2], x, 64.0, z, seconds, oldStamp, uv);
                    wi = Math.max(0, Math.min(n - 1, (int) Math.floor(uv[0] * n)));
                    wj = Math.max(0, Math.min(n - 1, (int) Math.floor(uv[1] * n)));
                }
                if (alphaOf(before[wj * n + wi]) > 40) hit++;
            }
        }
        assertTrue(solid > 100, "there is a cloud to follow: " + solid);
        return (double) hit / solid;
    }

    private static void checkSlidingAgainstANewPicture(double x, double z, double seconds, double slidMin, double unslidMax) {
        CloudDome.Baker old = new CloudDome.Baker(1);
        CloudDome.Baker fresh = new CloudDome.Baker(1);
        old.bake(0.0, 64.0, 0.0, 0.0, noon(), blob());
        fresh.bake(x, 64.0, z, seconds, noon(), blob());
        double[] stamp = {0.0, 64.0, 0.0, 0.0};
        double slid = hits(old, stamp, fresh, x, z, seconds, true);
        double unslid = hits(old, stamp, fresh, x, z, seconds, false);
        assertTrue(slid >= slidMin, "slid picture on the new clouds: " + slid + " (wanted at least " + slidMin + ")");
        assertTrue(unslid <= unslidMax, "the old picture as it was: " + unslid + " (it should be clearly worse than " + unslidMax + ")");
        assertTrue(slid > unslid + 0.1, "sliding helps: " + slid + " against " + unslid);
    }

    @Test
    void theSlidingAgreesWithMakingANewPictureAfterTheWindHasBlown() {
        checkSlidingAgainstANewPicture(0.0, 0.0, 20.0, 0.9, 0.6);
        checkSlidingAgainstANewPicture(0.0, 0.0, 60.0, 0.8, 0.2);
    }

    @Test
    void theSlidingAgreesWithMakingANewPictureAfterThePlayerHasWalked() {
        checkSlidingAgainstANewPicture(100.0, 60.0, 0.0, 0.9, 0.75);
        checkSlidingAgainstANewPicture(30.0, -20.0, 20.0, 0.9, 0.6);
    }

    @Test
    void aCloudDriftsTowardsTheNorthWestAtTheWindsSpeed() {
        CloudDome.Baker baker = new CloudDome.Baker(1);
        int n = baker.size();
        double[] d = new double[3];
        for (double seconds : new double[] {0.0, 30.0, 60.0}) {
            baker.bake(0.0, 64.0, 0.0, seconds, noon(), blob());
            int[] p = baker.pixels();
            double sx = 0.0;
            double sz = 0.0;
            for (int j = 0; j < n; j++) {
                for (int i = 0; i < n; i++) {
                    int a = alphaOf(p[j * n + i]);
                    if (a < 100 || !CloudDome.direction((i + 0.5) / n, (j + 0.5) / n, d)) continue;
                    double h = Math.hypot(d[0], d[2]);
                    sx += a * d[0] / h;
                    sz += a * d[2] / h;
                }
            }
            double measured = Math.toDegrees(Math.atan2(sz, sx));
            // the cloud was over (500, 0); the wind carries it to (500 - 6 t, -6 t)
            double expected = Math.toDegrees(Math.atan2(SkyLayout.WIND_Z * seconds, 500.0 + SkyLayout.WIND_X * seconds));
            assertEquals(expected, measured, 6.0, "after " + seconds + " seconds");
        }
    }

    // ---- the colour and the shape of the clouds -----------------------------------------------------------------------------------------

    @Test
    void nothingIsDrawnBeyondTheHorizonAndTheCloudsFadeOutTowardsIt() {
        CloudDome.Baker baker = new CloudDome.Baker(2);
        baker.bake(0.0, 64.0, 0.0, 0.0, CloudDome.Look.of(6000L, 0, 1.0, 0.0), pack());
        int n = baker.size();
        int[] p = baker.pixels();
        assertTrue(baker.worked((n / 2) * n + n / 2), "the middle of the picture is worked out");
        assertFalse(baker.worked(0), "the corner is not");
        double[] d = new double[3];
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int k = j * n + i;
                int a = alphaOf(p[k]);
                if (!baker.worked(k)) {
                    assertEquals(0, p[k], "pixel " + i + "," + j + " is empty");
                    continue;
                }
                assertTrue(CloudDome.direction((i + 0.5) / n, (j + 0.5) / n, d));
                // the pack fades its clouds out from 15 degrees down to 3.4 degrees; the smoothing may carry a little over to a neighbour
                double limit = SkyLayout.cloudFade(d[1] + 0.03) + 0.01;
                assertTrue(a / 255.0 <= limit, "at height " + d[1] + " the opacity is " + a / 255.0 + " and may be " + limit);
            }
        }
    }

    @Test
    void theSameMomentGivesTheSamePictureEveryTime() {
        CloudDome.Baker a = new CloudDome.Baker(2);
        CloudDome.Baker b = new CloudDome.Baker(2);
        a.bake(12.5, 70.0, -40.0, 33.0, noon(), pack());
        b.bake(3.0, 90.0, 8.0, 1.0, noon(), pack());
        b.bake(12.5, 70.0, -40.0, 33.0, noon(), pack());
        assertArrayEquals(a.pixels(), b.pixels(), "a baker keeps nothing from its earlier picture");
        a.bake(12.5, 70.0, -40.0, 33.0, noon(), pack());
        assertArrayEquals(a.pixels(), b.pixels());
    }

    @Test
    void thePictureIsSmoothAndNotMadeOfLayers() {
        for (int q = 1; q <= CloudDome.QUALITIES; q++) {
            CloudDome.Baker baker = new CloudDome.Baker(q);
            baker.bake(0.0, 64.0, 0.0, 0.0, noon(), pack());
            int n = baker.size();
            int[] p = baker.pixels();
            boolean[] seen = new boolean[256];
            int distinct = 0;
            double speckle = 0.0;
            int counted = 0;
            for (int j = 1; j < n - 1; j++) {
                for (int i = 1; i < n - 1; i++) {
                    int k = j * n + i;
                    if (!baker.worked(k)) continue;
                    int a = alphaOf(p[k]);
                    if (a > 0 && !seen[a]) {
                        seen[a] = true;
                        distinct++;
                    }
                    if (a > 0 && a < 255) {
                        double around = (alphaOf(p[k - 1]) + alphaOf(p[k + 1]) + alphaOf(p[k - n]) + alphaOf(p[k + n])) / 4.0;
                        speckle += Math.abs(a - around) / 255.0;
                        counted++;
                    }
                }
            }
            // a stack of a few flat pictures can only make a few different opacities; a real walk through the cloud makes all of them
            assertTrue(distinct >= 200, "quality " + q + " uses " + distinct + " of the 255 opacities");
            // and a pixel is close to the average of its neighbours: no grain
            assertTrue(counted > 500);
            assertTrue(speckle / counted < 0.04, "quality " + q + " graininess " + speckle / counted);
        }
    }

    @Test
    void aFairSkyHasBothClearSpotsAndSolidClouds() {
        CloudDome.Baker baker = new CloudDome.Baker(2);
        baker.bake(0.0, 64.0, 0.0, 0.0, noon(), pack());
        double any = baker.coverage(14);
        double solid = baker.coverage(200);
        assertTrue(any > 0.2 && any < 0.6, "some cloud, not an overcast sky: " + any);
        assertTrue(solid > 0.05 && solid < any, "and parts that are solid: " + solid);
    }

    @Test
    void everyQualityShowsTheSameSky() {
        double first = -1.0;
        for (int q = 1; q <= CloudDome.QUALITIES; q++) {
            CloudDome.Baker baker = new CloudDome.Baker(q);
            baker.bake(0.0, 64.0, 0.0, 0.0, noon(), pack());
            double c = baker.coverage(14);
            if (first < 0.0) first = c;
            assertEquals(first, c, 0.03, "coverage at quality " + q);
        }
    }

    @Test
    void rainCoversMuchMoreOfTheSkyThanFairWeather() {
        CloudDome.Baker baker = new CloudDome.Baker(1);
        baker.bake(0.0, 64.0, 0.0, 0.0, noon(), pack());
        double fair = baker.coverage(14);
        baker.bake(0.0, 64.0, 0.0, 0.0, CloudDome.Look.of(6000L, 0, 1.0, 0.0), pack());
        double rain = baker.coverage(14);
        assertTrue(rain > 0.8 && rain > fair + 0.3, "rain " + rain + " fair " + fair);
    }

    @Test
    void aHighPlayerLooksIntoTheSlabAndAVeryHighOneSeesNothing() {
        CloudDome.Baker baker = new CloudDome.Baker(1);
        baker.bake(0.0, 330.0, 0.0, 0.0, noon(), pack());
        assertTrue(baker.coverage(14) > 0.1, "standing inside the slab the clouds are all around and above");
        baker.bake(0.0, 600.0, 0.0, 0.0, noon(), pack());
        assertEquals(0.0, baker.coverage(0), 0.0, "above the slab there is nothing to see");
    }

    @Test
    void theCloudColoursFollowTheTimeOfDayAndTheWeather() {
        CloudDome.Look noon = CloudDome.Look.of(6000L, 0, 0.0, 0.0);
        double[] lit = noon.litShown();
        double[] dark = noon.darkShown();
        // the pack's noon: a white lit side with a slight blue, a blue grey shaded side
        assertEquals(218.0 / 255.0, lit[0], 0.05);
        assertEquals(220.0 / 255.0, lit[1], 0.05);
        assertEquals(225.0 / 255.0, lit[2], 0.05);
        assertEquals(97.0 / 255.0, dark[0], 0.06);
        assertEquals(121.0 / 255.0, dark[1], 0.06);
        assertEquals(147.0 / 255.0, dark[2], 0.06);
        assertTrue(brightness(lit) > brightness(dark) + 0.3);
        assertTrue(lit[2] >= lit[0], "cool at noon");

        double[] sunsetLit = CloudDome.Look.of(12600L, 0, 0.0, 0.0).litShown();
        assertTrue(sunsetLit[0] > sunsetLit[2] + 0.2, "warm at sunset");
        assertTrue(brightness(sunsetLit) < brightness(lit), "and dimmer");

        double[] nightLit = CloudDome.Look.of(18000L, 0, 0.0, 0.0).litShown();
        assertTrue(brightness(nightLit) < 0.1, "dark at night: " + brightness(nightLit));

        double halfRain = brightness(CloudDome.Look.of(6000L, 0, 0.5, 0.0).litShown());
        double fullRain = brightness(CloudDome.Look.of(6000L, 0, 1.0, 0.0).litShown());
        assertTrue(brightness(lit) > halfRain && halfRain > fullRain, "darker the harder it rains");
        assertTrue(fullRain > 0.2, "but not black");
        double storm = brightness(CloudDome.Look.of(6000L, 0, 1.0, 1.0).litShown());
        assertTrue(storm < fullRain * 0.85, "darker still in a thunderstorm: " + storm + " vs " + fullRain);
        double clamped = brightness(CloudDome.Look.of(6000L, 0, 5.0, 0.0).litShown());
        assertEquals(fullRain, clamped, 1.0e-9, "rain is clamped to 0..1");
    }

    @Test
    void thinCloudsShineNearTheSunWhenItIsDryAndNotInRain() {
        double[] near = {0.6, 0.55, 0.58};
        double[] far = {-0.6, 0.55, -0.58};
        double len = Math.sqrt(near[0] * near[0] + near[1] * near[1] + near[2] * near[2]);
        CloudDome.Baker baker = new CloudDome.Baker(2);
        int n = baker.size();
        double[] d = new double[3];
        for (double rain : new double[] {0.0, 1.0}) {
            double[] mean = new double[2];
            int counted = 0;
            for (int w = 0; w < 2; w++) {
                baker.bake(0.0, 64.0, 0.0, 0.0, CloudDome.Look.of(6000L, 0, rain, 0.0).withSun(w == 0 ? near : far), pack());
                int[] p = baker.pixels();
                double sum = 0.0;
                counted = 0;
                for (int j = 0; j < n; j++) {
                    for (int i = 0; i < n; i++) {
                        int px = p[j * n + i];
                        int a = alphaOf(px);
                        if (a < 20 || a > 150 || !CloudDome.direction((i + 0.5) / n, (j + 0.5) / n, d)) continue;
                        if ((d[0] * near[0] + d[1] * near[1] + d[2] * near[2]) / len < 0.9) continue;
                        sum += ((px >> 16 & 255) + (px >> 8 & 255) + (px & 255)) / 3.0 / a;
                        counted++;
                    }
                }
                mean[w] = sum / Math.max(1, counted);
            }
            assertTrue(counted > 50, "thin cloud near the sun to look at: " + counted);
            if (rain == 0.0) {
                assertTrue(mean[0] > 1.5 * mean[1], "silver lining: " + mean[0] + " near the sun, " + mean[1] + " away from it");
            } else {
                assertEquals(mean[0], mean[1], 1.0e-6, "no shine in the rain");
            }
        }
    }

    @Test
    void theSunDirectionOfALookCanBeChangedWithoutChangingTheOriginal() {
        CloudDome.Look noon = noon();
        float before = noon.sunY;
        CloudDome.Look moved = noon.withSun(new double[] {0.0, 0.0, 5.0});
        assertEquals(before, noon.sunY, 0.0f, "the look it was made from is not touched");
        assertEquals(0.0f, moved.sunY, 1.0e-6f);
        assertEquals(1.0f, moved.sunZ, 1.0e-6f, "the direction is made a unit vector");
        assertEquals(noon.litR, moved.litR, 0.0f);
        assertEquals(noon.rain, moved.rain, 0.0f);
    }

    @Test
    void theOpacityRisesSmoothlyFromNothingToFull() {
        assertEquals(0.0, CloudDome.opacity(0.0), 0.0);
        assertEquals(0.0, CloudDome.opacity(-1.0), 0.0);
        assertEquals(1.0, CloudDome.opacity(4.0 / 3.0), 1.0e-12);
        assertEquals(1.0, CloudDome.opacity(9.0), 0.0);
        assertEquals(2.0 / 3.0, CloudDome.opacity(2.0 / 3.0), 1.0e-12, "one sample inside a cloud");
        double previous = 0.0;
        for (double c = 0.0; c <= 1.5; c += 0.001) {
            double o = CloudDome.opacity(c);
            assertTrue(o >= previous - 1.0e-12, "never falls: " + c);
            assertTrue(o <= 1.0 + 1.0e-12 && o >= 0.0);
            assertTrue(o - previous < 0.0015, "no jumps at " + c);
            previous = o;
        }
    }

    @Test
    void makingAPictureTakesMilliseconds() {
        for (int q = 1; q <= CloudDome.QUALITIES; q++) {
            CloudDome.Baker baker = new CloudDome.Baker(q);
            baker.bake(0.0, 64.0, 0.0, 0.0, noon(), pack());
            long best = Long.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                long start = System.nanoTime();
                baker.bake(i * 10.0, 64.0, 0.0, i, noon(), pack());
                best = Math.min(best, System.nanoTime() - start);
            }
            double ms = best / 1.0e6;
            // about 4, 10 and 20 ms on a desktop processor; a very generous bound that still catches work that grows far out of line
            assertTrue(ms < 1500.0, "quality " + q + " took " + ms + " ms");
        }
    }

    private static double[] unit(double[] v) {
        double len = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return new double[] {v[0] / len, v[1] / len, v[2] / len};
    }
}
