package dev.urinth.sunflare;

import java.io.IOException;
import java.io.InputStream;
import java.util.Random;

/**
 * The cloud noise of the "Realistic Clouds": a seamless (tiling) picture of {@value #SIZE} x {@value #SIZE} values between 0 and 1 that
 * {@link CloudDome} cuts at a level to get the clouds. Plain Java, no Minecraft classes, so it can be unit tested.
 *
 * <p>The clouds follow the volumetric clouds of the MakeUp Ultra Fast shader pack (javiergcim,
 * https://modrinth.com/shader/makeup-ultra-fast-shaders, https://github.com/javiergcim/MakeUpUltraFast), and so does their shape: the
 * noise is the pack's own cloud noise picture ({@code clouds_natural_512_R_8bit.png}, 512 x 512 values, repeating every 3600 blocks),
 * stored here without any change as raw bytes in {@code cloudnoise.bin}. The pack is licensed under the GNU Lesser General Public License
 * v3.0; see {@code CREDITS.md} and {@code cloudnoise-NOTICE.txt}. Should that file ever be missing, {@link #field} makes a noise of the
 * same spread and the same mix of big and small shapes, so the clouds still work.
 */
public final class CloudField {
    private CloudField() {}

    /** Width and height of the noise, in texels; a power of two so every mip level is a whole number of texels. */
    public static final int SIZE = 512;
    /** How many blocks of sky the noise covers before it repeats (the pack's noise repeats every 3600 blocks). */
    public static final double TILE_BLOCKS = 3600.0;

    /** The pack's cut levels: the noise above this is cloud. Fair weather, and rain (clouds nearly everywhere). */
    public static final double CLEAR_UMBRAL = 0.55;
    public static final double RAIN_UMBRAL = 0.25;
    /** Mean and spread of the noise values, those of the pack's noise picture. */
    static final double MEAN = 0.501;
    static final double SPREAD = 0.142;

    /** Where the pack's noise picture lives in the mod, as raw bytes (row after row, 0..255). */
    static final String NOISE_RESOURCE = "/assets/urinth_sunflare/cloudnoise.bin";
    /** The seed of the made-up noise that stands in when the picture is missing. */
    static final long FALLBACK_SEED = 20261222L;

    /** Cells of noise across one picture, per layer of detail: big shapes first, then finer and finer feathers. */
    private static final int[] PERIODS = {2, 4, 8, 16, 32, 64, 128};
    /** How much weaker every finer layer is; 0.63 gives the same mix of big and small shapes as the pack's noise. */
    private static final double GAIN = 0.63;
    /** How far (as a share of the picture) the noise is pushed around by a slow second noise, which makes the shapes billow. */
    private static final double WARP = 0.06;

    /**
     * The noise the clouds are made from: the pack's picture when the mod has it, else {@link #field made-up noise}. Reads a file of
     * 256 KB, so call it from a background thread.
     */
    public static float[] load() {
        float[] pack = packNoise();
        return pack != null ? pack : field(SIZE, FALLBACK_SEED);
    }

    /** The pack's noise picture as values between 0 and 1, or {@code null} when the mod does not have it (or it cannot be read). */
    public static float[] packNoise() {
        try (InputStream in = CloudField.class.getResourceAsStream(NOISE_RESOURCE)) {
            if (in == null) return null;
            return decode(in.readNBytes(SIZE * SIZE + 1));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Turns the raw bytes of the noise picture into values between 0 and 1; {@code null} when there are not exactly {@code SIZE * SIZE} of them. */
    static float[] decode(byte[] raw) {
        if (raw == null || raw.length != SIZE * SIZE) return null;
        float[] out = new float[raw.length];
        for (int i = 0; i < raw.length; i++) out[i] = (raw[i] & 0xFF) * (1.0f / 255.0f);
        return out;
    }

    /**
     * A seamless noise field of {@code size} x {@code size} values (row after row) with the mean and the spread of the pack's noise,
     * so the cut levels of the pack can be used as they are. The same seed always gives the same clouds.
     */
    public static float[] field(int size, long seed) {
        int octaves = PERIODS.length;
        float[][] gx = new float[octaves][];
        float[][] gy = new float[octaves][];
        for (int o = 0; o < octaves; o++) {
            int n = PERIODS[o];
            gx[o] = new float[n * n];
            gy[o] = new float[n * n];
            Random r = new Random(seed * 31L + o * 7919L + 17L);
            for (int i = 0; i < n * n; i++) {
                double a = r.nextDouble() * Math.PI * 2.0;
                gx[o][i] = (float) Math.cos(a);
                gy[o][i] = (float) Math.sin(a);
            }
        }
        float[] wgx = new float[16];
        float[] wgy = new float[16];
        float[] wgx2 = new float[25];
        float[] wgy2 = new float[25];
        Random wr = new Random(seed * 131L + 5L);
        for (int i = 0; i < 16; i++) {
            double a = wr.nextDouble() * Math.PI * 2.0;
            wgx[i] = (float) Math.cos(a);
            wgy[i] = (float) Math.sin(a);
        }
        for (int i = 0; i < 25; i++) {
            double a = wr.nextDouble() * Math.PI * 2.0;
            wgx2[i] = (float) Math.cos(a);
            wgy2[i] = (float) Math.sin(a);
        }

        float[] out = new float[size * size];
        double inv = 1.0 / size;
        for (int y = 0; y < size; y++) {
            double fy = y * inv;
            for (int x = 0; x < size; x++) {
                double fx = x * inv;
                double wx = perlin(wgx, wgy, 4, fx * 4.0, fy * 4.0);
                double wy = perlin(wgx2, wgy2, 5, fx * 5.0 + 0.37, fy * 5.0 + 0.61);
                double sx = fx + WARP * wx;
                double sy = fy + WARP * wy;
                double v = 0.0;
                double a = 1.0;
                for (int o = 0; o < octaves; o++) {
                    int n = PERIODS[o];
                    v += a * perlin(gx[o], gy[o], n, sx * n, sy * n);
                    a *= GAIN;
                }
                out[y * size + x] = (float) v;
            }
        }
        standardise(out);
        return out;
    }

    /** Gives the values the mean {@link #MEAN} and the spread {@link #SPREAD}, kept inside 0..1. */
    static void standardise(float[] v) {
        double sum = 0.0;
        for (float f : v) sum += f;
        double mean = sum / v.length;
        double sq = 0.0;
        for (float f : v) sq += (f - mean) * (f - mean);
        double sd = Math.sqrt(sq / v.length);
        double k = SPREAD / Math.max(1.0e-9, sd);
        for (int i = 0; i < v.length; i++) {
            double t = MEAN + (v[i] - mean) * k;
            v[i] = (float) (t < 0.0 ? 0.0 : (t > 1.0 ? 1.0 : t));
        }
    }

    private static double perlin(float[] gx, float[] gy, int n, double px, double py) {
        int xi = (int) Math.floor(px);
        int yi = (int) Math.floor(py);
        double xf = px - xi;
        double yf = py - yi;
        int x0 = Math.floorMod(xi, n);
        int y0 = Math.floorMod(yi, n);
        int x1 = x0 + 1 == n ? 0 : x0 + 1;
        int y1 = y0 + 1 == n ? 0 : y0 + 1;
        int i00 = y0 * n + x0;
        int i10 = y0 * n + x1;
        int i01 = y1 * n + x0;
        int i11 = y1 * n + x1;
        double d00 = gx[i00] * xf + gy[i00] * yf;
        double d10 = gx[i10] * (xf - 1.0) + gy[i10] * yf;
        double d01 = gx[i01] * xf + gy[i01] * (yf - 1.0);
        double d11 = gx[i11] * (xf - 1.0) + gy[i11] * (yf - 1.0);
        double u = fade(xf);
        double v = fade(yf);
        double top = d00 + (d10 - d00) * u;
        double bottom = d01 + (d11 - d01) * u;
        return top + (bottom - top) * v;
    }

    private static double fade(double t) {
        return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
    }
}

