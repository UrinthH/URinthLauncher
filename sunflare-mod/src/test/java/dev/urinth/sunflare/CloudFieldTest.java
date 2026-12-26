package dev.urinth.sunflare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The cloud noise: the pack's own picture is in the mod unchanged and is read right, it has the spread and the coverage the cut levels
 * need and it tiles; the made-up noise that stands in for it has the same spread and tiles too.
 */
class CloudFieldTest {
    private static final long SEED = 20261222L;
    private static float[] made;
    private static float[] pack;

    private static synchronized float[] field() {
        if (made == null) made = CloudField.field(CloudField.SIZE, SEED);
        return made;
    }

    private static synchronized float[] packNoise() {
        if (pack == null) pack = CloudField.packNoise();
        return pack;
    }

    private static double share(float[] v, double above) {
        int n = 0;
        for (float f : v) if (f > above) n++;
        return (double) n / v.length;
    }

    private static void assertSpread(float[] f, double meanTolerance, double sdTolerance) {
        double sum = 0;
        for (float v : f) sum += v;
        double mean = sum / f.length;
        double sq = 0;
        for (float v : f) sq += (v - mean) * (v - mean);
        double sd = Math.sqrt(sq / f.length);
        assertEquals(0.501, mean, meanTolerance);
        assertEquals(0.142, sd, sdTolerance);
        // the pack's picture: 36% of it is above 0.55 (fair weather clouds) and 97% above 0.25 (rain)
        assertEquals(0.36, share(f, 0.55), 0.05);
        assertEquals(0.97, share(f, 0.25), 0.03);
        for (float v : f) assertTrue(v >= 0.0f && v <= 1.0f);
    }

    private static void assertTiles(float[] f) {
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

    // ---- the pack's picture --------------------------------------------------------------------------------------------------------

    @Test
    void thePacksNoisePictureIsInTheModAndHasTheRightSize() {
        float[] f = packNoise();
        assertNotNull(f, "cloudnoise.bin is part of the mod");
        assertEquals(CloudField.SIZE * CloudField.SIZE, f.length);
    }

    @Test
    void thePacksNoiseIsReadRowAfterRowTopRowFirst() {
        float[] f = packNoise();
        int n = CloudField.SIZE;
        // values of the pack's clouds_natural_512_R_8bit.png at (row, column), 8 bits each
        assertEquals(129.0f / 255.0f, f[0 * n + 0], 1.0e-6f);
        assertEquals(129.0f / 255.0f, f[0 * n + 511], 1.0e-6f);
        assertEquals(115.0f / 255.0f, f[511 * n + 0], 1.0e-6f);
        assertEquals(132.0f / 255.0f, f[255 * n + 255], 1.0e-6f);
        assertEquals(160.0f / 255.0f, f[100 * n + 300], 1.0e-6f);
    }

    @Test
    void thePacksNoiseHasThePacksMeanSpreadAndCoverageAndTiles() {
        float[] f = packNoise();
        assertSpread(f, 0.005, 0.006);
        assertTiles(f);
    }

    @Test
    void theNoticeNamesTheExactFileItDescribes() throws IOException, NoSuchAlgorithmException {
        byte[] raw;
        try (InputStream in = CloudField.class.getResourceAsStream(CloudField.NOISE_RESOURCE)) {
            assertNotNull(in);
            raw = in.readAllBytes();
        }
        assertEquals(CloudField.SIZE * CloudField.SIZE, raw.length);
        String notice;
        try (InputStream in = CloudField.class.getResourceAsStream("/assets/urinth_sunflare/cloudnoise-NOTICE.txt")) {
            assertNotNull(in, "the credit for the pack's noise travels with it");
            notice = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher m = Pattern.compile("SHA-256 of cloudnoise\\.bin:\\s*([0-9a-f]{64})").matcher(notice);
        assertTrue(m.find(), "the notice states the SHA-256 of the file");
        StringBuilder hex = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(raw)) hex.append(String.format("%02x", b));
        assertEquals(m.group(1), hex.toString(), "the file is the one the notice describes");
        for (String needle : new String[] {"javiergcim", "https://modrinth.com/shader/makeup-ultra-fast-shaders",
            "https://github.com/javiergcim/MakeUpUltraFast", "GNU Lesser General Public License"}) {
            assertTrue(notice.contains(needle), "the notice names " + needle);
        }
        try (InputStream in = CloudField.class.getResourceAsStream("/assets/urinth_sunflare/LICENSE-MakeUpUltraFast-LGPL-3.0.txt")) {
            assertNotNull(in, "the licence text travels with the noise");
            assertTrue(new String(in.readAllBytes(), StandardCharsets.UTF_8).contains("GNU LESSER GENERAL PUBLIC LICENSE"));
        }
    }

    @Test
    void loadGivesThePacksNoiseAndTheStandInOnlyWhenThereIsNone() {
        float[] loaded = CloudField.load();
        float[] packs = packNoise();
        assertEquals(packs.length, loaded.length);
        for (int i = 0; i < packs.length; i += 997) assertEquals(packs[i], loaded[i], 0.0f);
    }

    @Test
    void decodeTakesExactlyOneFullPicture() {
        assertNull(CloudField.decode(null));
        assertNull(CloudField.decode(new byte[0]));
        assertNull(CloudField.decode(new byte[CloudField.SIZE * CloudField.SIZE - 1]));
        assertNull(CloudField.decode(new byte[CloudField.SIZE * CloudField.SIZE + 1]));
        byte[] raw = new byte[CloudField.SIZE * CloudField.SIZE];
        raw[0] = (byte) 255;
        raw[1] = (byte) 128;
        raw[2] = 0;
        float[] f = CloudField.decode(raw);
        assertNotNull(f);
        assertEquals(1.0f, f[0], 1.0e-6f);
        assertEquals(128.0f / 255.0f, f[1], 1.0e-6f);
        assertEquals(0.0f, f[2], 1.0e-6f);
    }

    // ---- the made-up noise that stands in for it -----------------------------------------------------------------------------------

    @Test
    void theMadeUpNoiseHasThePacksMeanSpreadAndCoverage() {
        float[] f = field();
        assertEquals(CloudField.SIZE * CloudField.SIZE, f.length);
        assertSpread(f, 0.01, 0.012);
    }

    @Test
    void theMadeUpNoiseTilesWithoutSeams() {
        assertTiles(field());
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
        assertFalse(a.length == 0);
    }

    @Test
    void theCutLevelsArethePacks() {
        assertEquals(0.55, CloudField.CLEAR_UMBRAL, 1.0e-9);
        assertEquals(0.25, CloudField.RAIN_UMBRAL, 1.0e-9);
        assertEquals(3600.0, CloudField.TILE_BLOCKS, 1.0e-9);
        assertTrue(CloudField.RAIN_UMBRAL < CloudField.CLEAR_UMBRAL);
    }
}
