package dev.urinth.sunflare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The cloud pictures: the noise has the pack's spread and tiles, and the slices of the slab have the right shape and shading. */
class CloudFieldTest {
    private static final long SEED = 20261222L;
    private static float[] noise;

    private static synchronized float[] field() {
        if (noise == null) noise = CloudField.field(CloudField.SIZE, SEED);
        return noise;
    }

    private static double share(float[] v, double above) {
        int n = 0;
        for (float f : v) if (f > above) n++;
        return (double) n / v.length;
    }

    @Test
    void theNoiseHasThePacksMeanSpreadAndCoverage() {
        float[] f = field();
        assertEquals(CloudField.SIZE * CloudField.SIZE, f.length);
        double sum = 0;
        for (float v : f) sum += v;
        double mean = sum / f.length;
        double sq = 0;
        for (float v : f) sq += (v - mean) * (v - mean);
        double sd = Math.sqrt(sq / f.length);
        assertEquals(0.501, mean, 0.01);
        assertEquals(0.142, sd, 0.012);
        // the pack's picture: 36% of it is above 0.55 (fair weather clouds) and 97% above 0.25 (rain)
        assertEquals(0.36, share(f, 0.55), 0.05);
        assertEquals(0.97, share(f, 0.25), 0.03);
        for (float v : f) assertTrue(v >= 0.0f && v <= 1.0f);
    }

    @Test
    void theNoiseTilesWithoutSeams() {
        float[] f = field();
        int n = CloudField.SIZE;
        double inside = 0;
        double seamX = 0;
        double seamY = 0;
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n - 1; x++) inside += Math.abs(f[y * n + x + 1] - f[y * n + x]);
            seamX += Math.abs(f[y * n] - f[y * n + n - 1]);
        }
        for (int x = 0; x < n; x++) seamY += Math.abs(f[x] - f[(n - 1) * n + x]);
        inside /= (double) n * (n - 1);
        seamX /= n;
        seamY /= n;
        assertTrue(seamX < 2.5 * inside + 0.002, "left/right seam " + seamX + " vs " + inside);
        assertTrue(seamY < 2.5 * inside + 0.002, "top/bottom seam " + seamY + " vs " + inside);
    }

    @Test
    void theSameSeedGivesTheSameCloudsAndAnotherSeedOtherOnes() {
        float[] a = CloudField.field(64, 7L);
        float[] b = CloudField.field(64, 7L);
        float[] c = CloudField.field(64, 8L);
        boolean same = true;
        boolean differs = false;
        for (int i = 0; i < a.length; i++) {
            if (a[i] != b[i]) same = false;
            if (a[i] != c[i]) differs = true;
        }
        assertTrue(same);
        assertTrue(differs);
    }

    @Test
    void theSlabFormulasAreThePacks() {
        assertEquals(0.0, CloudField.thickness(0.55, 0.55), 1.0e-9);
        assertEquals(0.0, CloudField.thickness(0.2, 0.55), 1.0e-9);
        assertEquals(1.0, CloudField.thickness(1.0, 0.55), 1.0e-9);
        assertEquals(0.5, CloudField.thickness(0.775, 0.55), 1.0e-9);
        assertEquals(0.5, CloudField.thickness(0.625, 0.25), 1.0e-9);
        assertEquals(SkyLayout.CENTER_FRACTION, CloudField.bottomOf(0.0), 1.0e-9);
        assertEquals(SkyLayout.CENTER_FRACTION, CloudField.topOf(0.0), 1.0e-9);
        assertEquals(0.0, CloudField.bottomOf(1.0), 1.0e-9);
        assertEquals(1.0, CloudField.topOf(1.0), 1.0e-9);
        // flat bottom, tall top: a cloud grows 4 times further up than down
        double v = 0.3;
        assertEquals(SkyLayout.CENTER_FRACTION - CloudField.bottomOf(v), (CloudField.topOf(v) - SkyLayout.CENTER_FRACTION) * 56.0 / 215.0, 1.0e-9);
    }

    @Test
    void slicesHaveTheRightSizeAndCloudOnlyWhereTheNoiseIsAboveTheCut() {
        float[] f = field();
        double[] heights = SkyLayout.sliceHeights(4);
        byte[][] s = CloudField.slices(f, CloudField.SIZE, CloudField.CLEAR_UMBRAL, false, heights);
        assertEquals(4, s.length);
        for (byte[] slice : s) assertEquals(CloudField.SIZE * CloudField.SIZE * 4, slice.length);
        for (int i = 0; i < f.length; i++) {
            if (f[i] <= CloudField.CLEAR_UMBRAL) {
                for (byte[] slice : s) assertEquals(0, slice[i * 4 + 3] & 0xFF, "no cloud under the cut level");
            }
        }
    }

    @Test
    void higherSlicesHoldLessCloudBecauseOnlyTheTallTopsReachThem() {
        byte[][] s = CloudField.slices(field(), CloudField.SIZE, CloudField.CLEAR_UMBRAL, false, SkyLayout.sliceHeights(6));
        double middle = CloudField.coverageOf(s[1]);
        double top = CloudField.coverageOf(s[5]);
        assertTrue(middle > 0.2, "most of the cloud is low: " + middle);
        assertTrue(top < middle * 0.6, "the highest slice holds the tall tops only: " + top + " vs " + middle);
        assertTrue(top > 0.0005, "but a few tops reach it");
    }

    @Test
    void rainCoversMoreOfTheSkyThanFairWeather() {
        double[] one = SkyLayout.sliceHeights(1);
        double fair = CloudField.coverageOf(CloudField.slices(field(), CloudField.SIZE, CloudField.CLEAR_UMBRAL, false, one)[0]);
        double rain = CloudField.coverageOf(CloudField.slices(field(), CloudField.SIZE, CloudField.RAIN_UMBRAL, true, one)[0]);
        assertTrue(rain > 0.5 && rain > fair + 0.2, "rain " + rain + " fair " + fair);
    }

    private static double brightness(byte[] slice, boolean opaqueOnly) {
        double sum = 0;
        int n = 0;
        for (int i = 0; i < slice.length; i += 4) {
            int a = slice[i + 3] & 0xFF;
            if (opaqueOnly ? a < 250 : a < 1) continue;
            sum += (slice[i] & 0xFF) + (slice[i + 1] & 0xFF) + (slice[i + 2] & 0xFF);
            n++;
        }
        return n == 0 ? -1.0 : sum / n / 3.0;
    }

    @Test
    void theUndersideIsDarkerThanTheTopsAndTheColourIsBlueGrey() {
        byte[][] s = CloudField.slices(field(), CloudField.SIZE, CloudField.CLEAR_UMBRAL, false, SkyLayout.sliceHeights(4));
        double under = brightness(s[0], true);
        double tops = brightness(s[3], true);
        assertTrue(under > 0 && tops > 0, "both have solid cloud");
        assertTrue(tops > under + 15.0, "tops " + tops + " underside " + under);
        // every texel is lit white at most and a blue-grey at least, never black and never tinted red
        for (byte[] slice : s) {
            for (int i = 0; i < slice.length; i += 4) {
                int r = slice[i] & 0xFF;
                int g = slice[i + 1] & 0xFF;
                int b = slice[i + 2] & 0xFF;
                assertTrue(r >= 100 && b >= r && g >= r && b <= 255, "texel " + r + "," + g + "," + b);
            }
        }
    }

    @Test
    void seeThroughTexelsKeepACloudColourSoTheEdgesDoNotDarkenInTheMipLevels() {
        byte[][] s = CloudField.slices(field(), CloudField.SIZE, CloudField.CLEAR_UMBRAL, false, SkyLayout.sliceHeights(2));
        double edge = brightness(s[0], false);
        assertTrue(edge > 150.0, "average colour of all cloud texels: " + edge);
        for (int i = 0; i < s[0].length; i += 4) {
            if ((s[0][i + 3] & 0xFF) == 0) {
                assertTrue((s[0][i] & 0xFF) > 100, "colour of a see-through texel");
                break;
            }
        }
    }

    @Test
    void thinCloudIsSeeThroughAndThickCloudIsSolid() {
        // a cloud of thickness v spans 0.15 of the slab or more before it is opaque; check on a hand-made field
        float[] f = new float[16 * 16];
        java.util.Arrays.fill(f, 0.3f);
        f[0] = 0.56f;   // barely above the cut: very thin
        f[1] = 0.62f;   // thickness 0.16 of the way up: solid
        f[2] = 0.9f;    // thick
        byte[][] s = CloudField.slices(f, 16, CloudField.CLEAR_UMBRAL, false, SkyLayout.sliceHeights(1));
        int thin = s[0][3] & 0xFF;
        int solid = s[0][7] & 0xFF;
        int thick = s[0][11] & 0xFF;
        assertTrue(thin > 0 && thin < 110, "thin: " + thin);
        assertEquals(255, solid, 3, "solid");
        assertEquals(255, thick);
        assertEquals(0, s[0][4 * 5 + 3] & 0xFF);
    }

    @Test
    void mipLevelsHalveTheSizeAndKeepTheAverage() {
        int n = 8;
        byte[] a = new byte[n * n * 4];
        for (int i = 0; i < a.length; i++) a[i] = (byte) (i % 4 == 3 ? 200 : 100);
        byte[] h = CloudField.halve(a, n);
        assertEquals((n / 2) * (n / 2) * 4, h.length);
        for (int i = 0; i < h.length; i++) assertEquals(i % 4 == 3 ? 200 : 100, h[i] & 0xFF);
        assertEquals(CloudField.SIZE >> CloudField.MIP_LEVELS, 16, "the smallest level is 16 texels wide");
        assertFalse(CloudField.coverageOf(new byte[0]) > 0.0);
    }

    @Test
    void makingAllSlicesIsQuick() {
        long start = System.nanoTime();
        CloudField.slices(field(), CloudField.SIZE, CloudField.CLEAR_UMBRAL, false, SkyLayout.sliceHeights(SkyLayout.MAX_SLICES));
        long ms = (System.nanoTime() - start) / 1_000_000L;
        assertTrue(ms < 5000, "8 slices took " + ms + " ms");
    }
}
