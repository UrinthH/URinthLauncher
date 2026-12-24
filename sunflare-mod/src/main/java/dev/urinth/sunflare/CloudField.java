package dev.urinth.sunflare;

import java.util.Random;

/**
 * The pictures of the "Realistic Clouds": a cloud slab with a flat underside and billowing tops, cut into a few horizontal slices, each
 * slice one seamless (tiling) picture. Stacked in the sky at their real heights the slices give the clouds depth: you see their
 * flat bottoms from below, their rounded tops from the side, and they slide past each other when you move (parallax). Plain Java, no
 * Minecraft classes, so it can be unit tested; the renderer only uploads the bytes.
 *
 * <p>The look and the numbers follow the volumetric clouds of the MakeUp Ultra Fast shader pack (javiergcim,
 * https://modrinth.com/shader/makeup-ultra-fast-shaders, https://github.com/javiergcim/MakeUpUltraFast): a cloud noise whose values are
 * cut at a level (the "umbral": 0.55 on a fair day, 0.25 in rain); where the noise is above the cut the cloud is as thick as it is
 * above it, growing a short way down from a centre height and a long way up (flat bottom, tall top); the colour goes from lit to a blue
 * grey with the square root of how much cloud lies above the point you look at. The pack walks a ray through that slab for every pixel
 * of every frame, which is why it needs a strong GPU. This does the same walk once, on a background thread, by cutting the slab into
 * slices, and the GPU only draws a few pictures. It is a new implementation in Java, not a copy of the pack's shader code or of its
 * noise picture; the noise is made here and tuned to have the same spread of values and the same mix of big and small shapes.
 */
public final class CloudField {
    private CloudField() {}

    /** Width and height of a picture, and of the noise, in texels; a power of two so every mip level is a whole number of texels. */
    public static final int SIZE = 512;
    /** How many blocks of sky one picture covers before it repeats (the pack's noise repeats every 3600 blocks). */
    public static final double TILE_BLOCKS = 3600.0;
    /** Mip levels below the full size (the picture is shrunk by half this many times so it does not shimmer near the horizon). */
    public static final int MIP_LEVELS = 5;

    /** The pack's cut levels: the noise above this is cloud. Fair weather, and rain (clouds nearly everywhere). */
    public static final double CLEAR_UMBRAL = 0.55;
    public static final double RAIN_UMBRAL = 0.25;
    /** Mean and spread of the noise values, those of the pack's noise picture. */
    static final double MEAN = 0.501;
    static final double SPREAD = 0.142;

    /** Cells of noise across one picture, per layer of detail: big shapes first, then finer and finer feathers. */
    private static final int[] PERIODS = {2, 4, 8, 16, 32, 64, 128};
    /** How much weaker every finer layer is; 0.63 gives the same mix of big and small shapes as the pack's noise. */
    private static final double GAIN = 0.63;
    /** How far (as a share of the picture) the noise is pushed around by a slow second noise, which makes the shapes billow. */
    private static final double WARP = 0.06;

    /** How much cloud, as a part of the slab's height, makes a slice fully opaque: the pack's 40 blocks of 271. Less cloud is see-through. */
    static final double OPAQUE = 0.15;
    /** A slice holds a fully visible share of cloud only when this much of the slab's height (0.02 = 5 blocks) of the cloud is in it. */
    static final double SLIVER = 0.02;
    /** How strongly the thickness darkens the cloud, and how strongly a bump in the noise (a puff standing out) brightens it. */
    static final double SHADE_AMOUNT = 1.0;
    static final double BILLOW = 3.0;
    /** How big a puff is, in noise texels (the neighbourhood a spot is compared with). */
    private static final int BILLOW_RADIUS = 3;

    // colours baked into the pictures, as a share of the light of the moment: the lit side is white, the shaded side a blue grey (the
    // pack's lit and dark cloud colours at noon are about 218,221,225 and 97,121,147, a ratio of 0.45, 0.55, 0.65)
    private static final int[] LIT = {255, 255, 255};
    private static final int[] DARK = {113, 140, 167};
    private static final int[] DARK_RAIN = {118, 128, 144};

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

    // ---- the slab ---------------------------------------------------------------------------------------------------------------

    /** How thick the cloud is where the noise is {@code noise}, 0..1, for a cut level {@code umbral} (the pack's formula). */
    public static double thickness(double noise, double umbral) {
        return clamp((noise - umbral) / (1.0 - umbral), 0.0, 1.0);
    }

    /** Height, in slab units (0 = the bottom of the slab, 1 = its top), of the underside of a cloud of thickness {@code v}. */
    public static double bottomOf(double v) {
        return SkyLayout.CENTER_FRACTION * (1.0 - v);
    }

    /** Height, in slab units, of the top of a cloud of thickness {@code v}. */
    public static double topOf(double v) {
        return SkyLayout.CENTER_FRACTION + (1.0 - SkyLayout.CENTER_FRACTION) * v;
    }

    /**
     * Cuts the slab into pictures, one for every height in {@code heights} (slab units, lowest first): RGBA bytes, {@link #SIZE} x
     * {@link #SIZE}, row after row. In a picture the alpha is how much of the cloud body is at that height there (soft at the edge, so a
     * thin cloud is see-through) and the colour is the shade at that height: white at the top of a cloud, a blue grey the more cloud
         * lies above the spot, as the pack colours it. A slice stands for the part of the slab between the middles to the next slices.
     * The colour of the see-through texels is the colour the cloud would have, not black, so shrinking the picture (mip levels) does
     * not dim the edges.
     *
     * @param umbral the cut level, {@link #CLEAR_UMBRAL} or {@link #RAIN_UMBRAL}
     * @param rainy  greyer, darker shade for a rainy sky
     */
    public static byte[][] slices(float[] field, int size, double umbral, boolean rainy, double[] heights) {
        int count = heights.length;
        float[] around = blur(field, size, BILLOW_RADIUS);
        int[] dark = rainy ? DARK_RAIN : DARK;
        // every slice stands for the part of the slab between the middles to its neighbours
        double[] from = new double[count];
        double[] to = new double[count];
        for (int k = 0; k < count; k++) {
            from[k] = k == 0 ? 0.0 : 0.5 * (heights[k - 1] + heights[k]);
            to[k] = k == count - 1 ? 1.0 : 0.5 * (heights[k] + heights[k + 1]);
        }
        byte[][] out = new byte[count][size * size * 4];
        for (int i = 0; i < size * size; i++) {
            double f = field[i];
            double v = thickness(f, umbral);
            double rise = f - around[i];
            double bottom = bottomOf(v);
            double top = topOf(v);
            // from the top slice down, so that every slice knows how much cloud lies in it and above it
            double up = 0.0;
            for (int k = count - 1; k >= 0; k--) {
                double lo = Math.max(from[k], bottom);
                double hi = Math.min(to[k], top);
                double inSlice = v > 0.0 ? Math.max(0.0, hi - lo) : 0.0;
                up += inSlice;
                // A ray from below meets the lowest slice that holds cloud first: that slice shows its colour, as opaque as all the cloud
                // from there upwards makes it (the pack's opacity: 40 blocks of cloud are opaque, less is see-through). Slices above are
                // seen over the edges of the lower ones. A sliver of cloud in a slice fades in, so no slice has a hard edge.
                double alpha = clamp(up / OPAQUE, 0.0, 1.0) * smoothstep(0.0, SLIVER, inSlice);
                // the shade is that of the middle of the cloud in the slice: the more cloud lies above it, the darker
                double s = inSlice > 0.0 ? 0.5 * (lo + hi) : clamp(heights[k], bottom, Math.max(bottom, top));
                double above = clamp(top - s, 0.0001, 1.0);
                double m = clamp(Math.sqrt(above) * SHADE_AMOUNT - BILLOW * rise, 0.0, 1.0);
                if (rainy) m = 0.35 + 0.65 * m;
                byte[] o = out[k];
                int j = i * 4;
                o[j] = (byte) Math.round(LIT[0] + (dark[0] - LIT[0]) * m);
                o[j + 1] = (byte) Math.round(LIT[1] + (dark[1] - LIT[1]) * m);
                o[j + 2] = (byte) Math.round(LIT[2] + (dark[2] - LIT[2]) * m);
                o[j + 3] = (byte) Math.round(alpha * 255.0);
            }
        }
        return out;
    }

    /** Average of the values within {@code radius} (a box), wrapping around the edges, which keeps the picture seamless. */
    static float[] blur(float[] v, int n, int radius) {
        float[] tmp = new float[v.length];
        float[] out = new float[v.length];
        float inv = 1.0f / (2 * radius + 1);
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                float sum = 0f;
                for (int k = -radius; k <= radius; k++) sum += v[y * n + Math.floorMod(x + k, n)];
                tmp[y * n + x] = sum * inv;
            }
        }
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                float sum = 0f;
                for (int k = -radius; k <= radius; k++) sum += tmp[Math.floorMod(y + k, n) * n + x];
                out[y * n + x] = sum * inv;
            }
        }
        return out;
    }

    /** The next smaller mip level: every 2 x 2 texels averaged into one (RGBA bytes, {@code size} is the width of the input). */
    public static byte[] halve(byte[] rgba, int size) {
        int half = size / 2;
        byte[] out = new byte[half * half * 4];
        for (int y = 0; y < half; y++) {
            for (int x = 0; x < half; x++) {
                int a = ((2 * y) * size + 2 * x) * 4;
                int b = a + 4;
                int c = a + size * 4;
                int d = c + 4;
                int o = (y * half + x) * 4;
                for (int k = 0; k < 4; k++) {
                    int sum = (rgba[a + k] & 0xFF) + (rgba[b + k] & 0xFF) + (rgba[c + k] & 0xFF) + (rgba[d + k] & 0xFF);
                    out[o + k] = (byte) ((sum + 2) >> 2);
                }
            }
        }
        return out;
    }

    /** The share of texels of a baked picture that are mostly cloud (alpha above half). */
    public static double coverageOf(byte[] rgba) {
        int n = rgba.length / 4;
        int cloud = 0;
        for (int i = 0; i < n; i++) {
            if ((rgba[i * 4 + 3] & 0xFF) > 127) cloud++;
        }
        return n == 0 ? 0.0 : (double) cloud / n;
    }

    private static double smoothstep(double e0, double e1, double x) {
        double t = clamp((x - e0) / (e1 - e0), 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    private static double clamp(double x, double lo, double hi) {
        return x < lo ? lo : (x > hi ? hi : x);
    }
}
