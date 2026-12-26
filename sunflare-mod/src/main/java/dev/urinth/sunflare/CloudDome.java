package dev.urinth.sunflare;

/**
 * The volumetric clouds of the "Realistic Clouds", worked out as one picture of the whole sky. Plain Java, no Minecraft classes, so it
 * can be unit tested; {@link SkyLook} only uploads the picture and draws it.
 *
 * <p>The clouds are the cloud slab of the MakeUp Ultra Fast shader pack (javiergcim, https://modrinth.com/shader/makeup-ultra-fast-shaders,
 * https://github.com/javiergcim/MakeUpUltraFast), in the pack's high profile (static volumetric clouds that drift with the wind): the
 * pack's noise ({@link CloudField}) cut at a level gives, for every spot of the ground, a cloud that reaches 56 blocks below and 215
 * blocks above a centre height of 375 (flat undersides, tall billowing tops), floating between the heights 319 and 590. The pack looks
 * along the line of sight of every pixel through that slab and adds up how much cloud the line meets (40 blocks of cloud are opaque,
 * thin clouds and low views are more see-through) and colours it by how deep below the cloud's top the line first meets it (the top is
 * lit, the thick body a blue grey, thin edges near the sun shine). This does the same walk for every point of a picture of the sky,
 * which is a disc (the point straight up in the middle, the horizon at the rim), a few times a second on a background thread. Seen from
 * the game the picture is stretched over a dome, so every pixel gets a smooth, real view into the slab from where the player stands,
 * without a pixel shader.
 *
 * <p>Between two pictures the clouds are carried along by the wind and the player's own movement is followed by sliding the picture on
 * the dome ({@link #warp}), so the motion is smooth at any frame rate. This is a new implementation in Java, not a copy of the pack's
 * shader code. Where the pack takes 10 jittered samples per pixel (and lets a blur over several frames smooth the grain), this adds up
 * the exact length of the line of sight inside the cloud in every step of the walk, which is what the pack's samples add up to on
 * average, so the result has no grain.
 */
public final class CloudDome {
    private CloudDome() {}

    /** The number of quality levels: 1 fast, 2 balanced, 3 best. */
    public static final int QUALITIES = 3;
    private static final int[] SIZES = {176, 240, 320};
    private static final int[] STEPS = {8, 10, 12};
    private static final long[] MIN_INTERVAL_MS = {300, 220, 180};
    /** The share of one processor core the background work may use at most; it waits longer between pictures when the device is slow. */
    private static final double[] DUTY = {0.06, 0.09, 0.12};
    private static final long MAX_INTERVAL_MS = 1200;

    /** Width and height of the picture, in pixels, for a quality (1..3). */
    public static int sizeOf(int quality) {
        return SIZES[clampQuality(quality) - 1];
    }

    /** How many steps the line of sight through the slab is cut into, for a quality. */
    public static int stepsOf(int quality) {
        return STEPS[clampQuality(quality) - 1];
    }

    /** The shortest time between two pictures in milliseconds, for a quality. */
    public static long minIntervalMillis(int quality) {
        return MIN_INTERVAL_MS[clampQuality(quality) - 1];
    }

    /**
     * How long to wait before the next picture when the last one took {@code workMillis}: long enough that the work stays within its
     * share of a core, never shorter than the quality's shortest time and never longer than 1.2 seconds.
     */
    public static long intervalMillis(int quality, double workMillis) {
        double wanted = workMillis / DUTY[clampQuality(quality) - 1];
        long ms = (long) Math.ceil(wanted);
        return Math.max(minIntervalMillis(quality), Math.min(MAX_INTERVAL_MS, ms));
    }

    private static int clampQuality(int q) {
        return q < 1 ? 1 : (q > QUALITIES ? QUALITIES : q);
    }

    // ---- the pack's numbers --------------------------------------------------------------------------------------------------------

    private static final double CENTER = SkyLayout.SLAB_CENTER_Y;
    private static final double BELOW = SkyLayout.SLAB_CENTER_Y - SkyLayout.SLAB_BOTTOM_Y;
    private static final double ABOVE = SkyLayout.SLAB_TOP_Y - SkyLayout.SLAB_CENTER_Y;
    private static final double RANGE = SkyLayout.SLAB_TOP_Y - SkyLayout.SLAB_BOTTOM_Y;
    private static final double INV_RANGE = 1.0 / RANGE;
    /** Blocks of cloud (counted in height) that make the pack's line of sight fully opaque: 15 % of the slab. */
    private static final double FULL_BLOCKS = 0.15 * RANGE;
    private static final double INV_FULL = 1.0 / FULL_BLOCKS;
    /** The pack takes 10 samples through the slab; a cloud thinner than one of its steps (measured along the line of sight's height) is see-through. */
    private static final double PACK_SAMPLES = 10.0;
    /** One of the pack's samples is worth 0.667 of opacity, two are fully opaque: the opacity that adds up to full, and the share of it the colour is taken from. */
    private static final double FULL_COVER = 4.0 / 3.0;
    private static final double FIRST_COVER = 2.0 / 3.0;
    /** The least sine of the height above the horizon that is worked out: the pack fades its clouds out entirely below this one. */
    private static final double MIN_SIN = 0.06;
    private static final float MAX_BLUR = 4.5f;
    /** The soft edge of a cloud in the pack: a line of sight that passes this close (in blocks) to a surface still counts, less and less. */
    private static final float MARGIN = (float) (0.3 * 0.075 * RANGE);
    /** The picture is smoothed a little where it is seen at a low angle: twice (about 2 texels) below the first sine, once below the second. */
    private static final float SMOOTH_BELOW_1 = 0.30f;
    private static final float SMOOTH_BELOW_2 = 0.15f;

    /** The cut level of the noise: 0.55 on a fair day, 0.25 in rain (the pack's smoothstep between them). */
    public static double umbralOf(double rain) {
        double t = SunMath.smoothstep(0.0, 1.0, rain);
        return CloudField.RAIN_UMBRAL + (CloudField.CLEAR_UMBRAL - CloudField.RAIN_UMBRAL) * (1.0 - t);
    }

    // ---- the colours of the moment -------------------------------------------------------------------------------------------------

    private static final int SKY_STEPS = 65;
    private static final int ROLL_STEPS = 4096;
    private static final float ROLL_MAX = 6.0f;
    /** The pack's soft roll-off ({@link SkyColors#rollOff}) as a table, so a cloud pixel costs a lookup and not three powers. */
    private static final float[] ROLL = new float[ROLL_STEPS + 1];

    static {
        for (int i = 0; i <= ROLL_STEPS; i++) ROLL[i] = (float) SkyColors.rollOff(i * (double) ROLL_MAX / ROLL_STEPS);
    }

    private static float roll(float x) {
        if (x <= 0.0f) return 0.0f;
        final float f = x * (ROLL_STEPS / ROLL_MAX);
        final int i = (int) f;
        if (i >= ROLL_STEPS) return ROLL[ROLL_STEPS];
        final float t = f - i;
        return ROLL[i] + (ROLL[i + 1] - ROLL[i]) * t;
    }

    /**
     * What the clouds are lit with at one moment, for {@link Baker#bake}: the pack's colours of the lit and the shaded side of a cloud, the
     * direction of the sun and the colour of the sky behind the clouds (the pack mixes a cloud into the sky colour and only then rolls the
     * result off, so the picture is made to give exactly that when it is drawn over the sky). Immutable; make one for every picture.
     */
    public static final class Look {
        final float litR;
        final float litG;
        final float litB;
        final float darkR;
        final float darkG;
        final float darkB;
        final float sunX;
        final float sunY;
        final float sunZ;
        /** The rain, 0..1: it sets the cut level of the noise and takes the shine out of the clouds. */
        final float rain;
        /** The sky behind the clouds by {@code (sine of the height)^0.333}, in 65 steps: the colour times the exposure, and as shown. */
        final float[] skyScaled = new float[SKY_STEPS * 3];
        final float[] skyShown = new float[SKY_STEPS * 3];

        private Look(double[] lit, double[] dark, double[] sun, double rain, SkyColors.Palette palette) {
            final double e = SkyColors.EXPOSURE;
            litR = (float) (lit[0] * e);
            litG = (float) (lit[1] * e);
            litB = (float) (lit[2] * e);
            darkR = (float) (dark[0] * e);
            darkG = (float) (dark[1] * e);
            darkB = (float) (dark[2] * e);
            sunX = (float) sun[0];
            sunY = (float) sun[1];
            sunZ = (float) sun[2];
            this.rain = (float) rain;
            double[] c = new double[3];
            for (int j = 0; j < SKY_STEPS; j++) {
                final double q = j / (double) (SKY_STEPS - 1);
                SkyColors.skyRaw(palette, Math.pow(q, 1.0 / 0.333), c);
                for (int k = 0; k < 3; k++) {
                    skyScaled[j * 3 + k] = (float) (c[k] * e);
                    skyShown[j * 3 + k] = (float) SkyColors.rollOff(c[k] * e);
                }
            }
        }

        /**
         * The look of the moment {@code dayTime} (ticks), with the moon at {@code moonPhase} (0..7), {@code rain} and {@code thunder} (0..1,
         * the game's rain and thunder levels). The sun is where {@link SunMath#sunDirection} puts it, so the sun angle setting counts.
         */
        public static Look of(long dayTime, int moonPhase, double rain, double thunder) {
            final double wet = rain < 0.0 ? 0.0 : (rain > 1.0 ? 1.0 : rain);
            final double dim = 1.0 - 0.3 * (thunder < 0.0 ? 0.0 : (thunder > 1.0 ? 1.0 : thunder));
            double[] lit = new double[3];
            double[] dark = new double[3];
            SkyColors.cloudColours(dayTime, moonPhase, wet, lit, dark);
            for (int i = 0; i < 3; i++) {
                lit[i] *= dim;
                dark[i] *= dim;
            }
            double[] sun = new double[3];
            SunMath.sunDirection(dayTime, sun);
            SkyColors.Palette palette = new SkyColors.Palette();
            SkyColors.palette(dayTime, moonPhase, wet, thunder, palette);
            return new Look(lit, dark, sun, wet, palette);
        }

        private Look(Look o, double[] sun) {
            litR = o.litR;
            litG = o.litG;
            litB = o.litB;
            darkR = o.darkR;
            darkG = o.darkG;
            darkB = o.darkB;
            double len = Math.sqrt(sun[0] * sun[0] + sun[1] * sun[1] + sun[2] * sun[2]);
            if (len < 1.0e-9) len = 1.0;
            sunX = (float) (sun[0] / len);
            sunY = (float) (sun[1] / len);
            sunZ = (float) (sun[2] / len);
            rain = o.rain;
            System.arraycopy(o.skyScaled, 0, skyScaled, 0, skyScaled.length);
            System.arraycopy(o.skyShown, 0, skyShown, 0, skyShown.length);
        }

        /** The same look with the sun in another direction (x east, y up, z south); for tests and previews. */
        public Look withSun(double[] direction) {
            return new Look(this, direction);
        }

        /** The colour of the lit side of a cloud as shown, 0..1 per channel (for tests and previews). */
        public double[] litShown() {
            return new double[] {SkyColors.rollOff(litR), SkyColors.rollOff(litG), SkyColors.rollOff(litB)};
        }

        /** The colour of the shaded side of a cloud as shown, 0..1 per channel (for tests and previews). */
        public double[] darkShown() {
            return new double[] {SkyColors.rollOff(darkR), SkyColors.rollOff(darkG), SkyColors.rollOff(darkB)};
        }
    }

    // ---- the picture: a disc, the zenith in the middle and the horizon at the rim --------------------------------------------------

    /**
     * How the height above the horizon is stretched towards the rim of the disc: the distance from the middle is {@code 1 - (e / 90)^0.75}.
     * With this the pixels cover about the same angle everywhere (half a degree at the horizon, one at the zenith).
     */
    static final double EDGE_POWER = 0.75;
    private static final double HALF_PI = Math.PI * 0.5;

    /** Where the point of the sky in direction (dx, dy, dz), a unit vector (x east, y up, z south), lies in the picture: {@code out} gets u and v, 0..1. */
    public static void uv(double dx, double dy, double dz, double[] out) {
        double e = Math.asin(dy > 1.0 ? 1.0 : (dy < -1.0 ? -1.0 : dy));
        double r = e <= 0.0 ? 1.0 : 1.0 - Math.pow(e / HALF_PI, EDGE_POWER);
        double h = Math.sqrt(dx * dx + dz * dz);
        double c = h > 1.0e-12 ? dx / h : 1.0;
        double s = h > 1.0e-12 ? dz / h : 0.0;
        out[0] = 0.5 + 0.5 * r * c;
        out[1] = 0.5 + 0.5 * r * s;
    }

    /** The direction of a point of the picture; false when the point lies beyond the horizon (outside the disc). */
    public static boolean direction(double u, double v, double[] out) {
        double x = 2.0 * u - 1.0;
        double y = 2.0 * v - 1.0;
        double r = Math.sqrt(x * x + y * y);
        if (r >= 1.0) return false;
        double e = HALF_PI * Math.pow(1.0 - r, 1.0 / EDGE_POWER);
        double c = Math.cos(e);
        double ca = r > 1.0e-12 ? x / r : 1.0;
        double sa = r > 1.0e-12 ? y / r : 0.0;
        out[0] = c * ca;
        out[1] = Math.sin(e);
        out[2] = c * sa;
        return true;
    }

    /**
     * Where to read the picture for the direction (dx, dy, dz) now, when the picture was made a moment ago from another place: the clouds
     * have been carried by the wind since, and the player may have moved. The spot of the middle of the slab that the direction meets is
     * traced back to where it was when the picture was made, and seen from where the player stood then. This keeps the clouds moving
     * smoothly between two pictures; the little that is left (the clouds high above or below the middle of the slab shift a bit more or
     * less) is made good by the next picture.
     *
     * @param picture the eye position and the time ({@code x, y, z, seconds}) the picture was made for
     * @param out     u and v
     */
    public static void warp(double dx, double dy, double dz, double eyeX, double eyeY, double eyeZ, double seconds, double[] picture, double[] out) {
        if (dy < 0.02) {
            uv(dx, dy, dz, out);
            return;
        }
        double plane = Math.max(CENTER, eyeY + 30.0);
        double k = (plane - eyeY) / dy;
        double dt = seconds - picture[3];
        double px = dx * k + (eyeX - picture[0]) - SkyLayout.WIND_X * dt;
        double py = plane - picture[1];
        double pz = dz * k + (eyeZ - picture[2]) - SkyLayout.WIND_Z * dt;
        double len = Math.sqrt(px * px + py * py + pz * pz);
        uv(px / len, py / len, pz / len, out);
    }

    /** The fixed direction of every pixel of a picture of one size (made once). */
    private static final class Grid {
        final int size;
        /** Sine of the height above the horizon, or -1 for a pixel that is not worked out (outside the disc, or too near the horizon). */
        final float[] sin;
        /** Horizontal parts of the unit direction. */
        final float[] hx;
        final float[] hz;
        /** How much of the cloud the pack lets through at that height (it fades the clouds out towards the horizon). */
        final float[] fade;
        /** The place of the pixel's height in the table of the sky colours (0..64). */
        final float[] skyAt;

        Grid(int size) {
            this.size = size;
            sin = new float[size * size];
            hx = new float[size * size];
            hz = new float[size * size];
            fade = new float[size * size];
            skyAt = new float[size * size];
            double[] d = new double[3];
            for (int j = 0; j < size; j++) {
                for (int i = 0; i < size; i++) {
                    int k = j * size + i;
                    if (direction((i + 0.5) / size, (j + 0.5) / size, d) && d[1] >= MIN_SIN) {
                        sin[k] = (float) d[1];
                        hx[k] = (float) d[0];
                        hz[k] = (float) d[2];
                        fade[k] = (float) SkyLayout.cloudFade(d[1]);
                        skyAt[k] = (float) (Math.pow(d[1], 0.333) * (SKY_STEPS - 1));
                    } else {
                        sin[k] = -1.0f;
                    }
                }
            }
        }
    }

    /**
     * Works out pictures of the sky of one quality. Holds the pixels of the last picture, so make one {@code Baker} per quality and keep it.
     * Not thread safe.
     */
    public static final class Baker {
        private final int quality;
        private final int size;
        private final int steps;
        private final Grid grid;
        private final int[] pixels;
        // the picture as it is worked out: premultiplied colour and opacity, 0..1 (two sets, for smoothing)
        private final float[] cr;
        private final float[] cg;
        private final float[] cb;
        private final float[] ca;
        private final float[] dr;
        private final float[] dg;
        private final float[] db;
        private final float[] da;

        public Baker(int quality) {
            this.quality = clampQuality(quality);
            this.size = sizeOf(quality);
            this.steps = stepsOf(quality);
            this.grid = new Grid(size);
            int n = size * size;
            this.pixels = new int[n];
            cr = new float[n];
            cg = new float[n];
            cb = new float[n];
            ca = new float[n];
            dr = new float[n];
            dg = new float[n];
            db = new float[n];
            da = new float[n];
        }

        public int quality() {
            return quality;
        }

        public int size() {
            return size;
        }

        /**
         * The pixels of the last picture, ARGB, row after row. The colour is premultiplied with the opacity: draw it with the blend
         * {@code ONE, ONE_MINUS_SRC_ALPHA}.
         */
        public int[] pixels() {
            return pixels;
        }

        /** True when the pixel is part of the picture of the sky (not beyond the horizon, not too near it). */
        public boolean worked(int index) {
            return grid.sin[index] >= 0.0f;
        }

        /** The share of the worked pixels whose opacity is above {@code alphaMin} (0..255). */
        public double coverage(int alphaMin) {
            int cloud = 0;
            int all = 0;
            for (int i = 0; i < pixels.length; i++) {
                if (grid.sin[i] < 0.0f) continue;
                all++;
                if ((pixels[i] >>> 24) > alphaMin) cloud++;
            }
            return all == 0 ? 0.0 : (double) cloud / all;
        }

        /**
         * Works out the picture of the sky seen from ({@code eyeX}, {@code eyeY}, {@code eyeZ}) at the time {@code seconds} (which sets how
         * far the wind has carried the clouds), lit as {@code look} says.
         */
        public void bake(double eyeX, double eyeY, double eyeZ, double seconds, Look look, CloudSampler field) {
            final double umbral = umbralOf(look.rain);
            final double stretch = 1.0 / (1.0 - umbral);

            final double y0 = Math.max(SkyLayout.SLAB_BOTTOM_Y, eyeY + 1.0);
            final double y1 = SkyLayout.SLAB_TOP_Y;
            if (y1 - y0 < 40.0) {
                java.util.Arrays.fill(pixels, 0);
                return;
            }
            final int n = steps;
            final double dy = (y1 - y0) / n;
            final double invTile = 1.0 / CloudField.TILE_BLOCKS;
            final float cell = (float) (CloudField.TILE_BLOCKS / field.size());
            final double texelAngle = Math.PI / size;
            // the clouds are carried by the wind: what is at x now was at x - wind * time when the noise was laid out
            final double baseX = eyeX - SkyLayout.WIND_X * seconds;
            final double baseZ = eyeZ - SkyLayout.WIND_Z * seconds;
            final double firstRise = y0 + 0.5 * dy - eyeY;
            final float[] sinE = grid.sin;
            final float[] hxs = grid.hx;
            final float[] hzs = grid.hz;
            final float[] fades = grid.fade;
            final float[] skyAts = grid.skyAt;

            final float invCell = (float) (1.0 / cell);
            final float texelAngleF = (float) texelAngle;
            final float umbralF = (float) umbral;
            final float stretchF = (float) stretch;
            final float dyF = (float) dy;
            final float centerF = (float) CENTER;
            final float belowF = (float) BELOW;
            final float aboveF = (float) ABOVE;
            final float invFullF = (float) INV_FULL;
            final float invRangeF = (float) INV_RANGE;
            final float firstCoverF = (float) FIRST_COVER;
            final float fullCoverF = (float) FULL_COVER;
            final float y0F = (float) y0;
            final float packF = (float) PACK_SAMPLES;
            final float halfInvMargin = 0.5f / MARGIN;
            final float dry = 1.0f - look.rain;
            final float litR = look.litR;
            final float litG = look.litG;
            final float litB = look.litB;
            final float dkR = look.darkR - look.litR;
            final float dkG = look.darkG - look.litG;
            final float dkB = look.darkB - look.litB;
            final float[] skyScaled = look.skyScaled;
            final float[] skyShown = look.skyShown;

            for (int idx = 0; idx < cr.length; idx++) {
                final float s = sinE[idx];
                if (s < 0.0f) {
                    cr[idx] = 0.0f;
                    cg[idx] = 0.0f;
                    cb[idx] = 0.0f;
                    ca[idx] = 0.0f;
                    continue;
                }
                final float invS = 1.0f / s;
                final float ax = hxs[idx] * invS;
                final float az = hzs[idx] * invS;
                double uu = (baseX + ax * firstRise) * invTile;
                double vv = (baseZ + az * firstRise) * invTile;
                float u = (float) (uu - Math.floor(uu));
                float v = (float) (vv - Math.floor(vv));
                final float du = (float) (ax * dy * invTile);
                final float dv = (float) (az * dy * invTile);
                float dist = (float) (firstRise * invS);
                final float dDist = dyF * invS;

                float cover = 0.0f;
                float shade = 0.0f;
                float shadeLeft = firstCoverF;
                float yLo = y0F;
                for (int i = 0; i < n; i++) {
                    final float foot = texelAngleF * dist;
                    float blur = foot > cell ? fastLog2(foot * invCell) : 0.0f;
                    if (blur > MAX_BLUR) blur = MAX_BLUR;
                    final float noise = field.sample(u, v, blur);
                    if (noise > umbralF) {
                        final float thick = (noise - umbralF) * stretchF;
                        final float bottom = centerF - belowF * thick;
                        final float top = centerF + aboveF * thick;
                        final float yHi = yLo + dyF;
                        final float lo = yLo > bottom ? yLo : bottom;
                        final float hi = yHi < top ? yHi : top;
                        final float core = hi > lo ? hi - lo : 0.0f;
                        float inside = core;
                        // the soft edge the pack gives a cloud: a line of sight that passes within 6 blocks of a surface still counts a bit
                        final float below = bottom - MARGIN;
                        final float a1 = yLo > below ? yLo : below;
                        final float b1 = yHi < bottom ? yHi : bottom;
                        if (b1 > a1) inside += ((b1 - below) * (b1 - below) - (a1 - below) * (a1 - below)) * halfInvMargin;
                        final float above = top + MARGIN;
                        final float a2 = yLo > top ? yLo : top;
                        final float b2 = yHi < above ? yHi : above;
                        if (b2 > a2) inside += ((above - a2) * (above - a2) - (above - b2) * (above - b2)) * halfInvMargin;
                        if (inside > 0.0f) {
                            // the pack counts a thin cloud, or a cloud seen at a low angle, for less (its samples are worth the height of the cloud)
                            final float thin = packF * thick * s;
                            final float a = inside * (thin < 1.0f ? thin : 1.0f) * invFullF;
                            cover += a;
                            if (shadeLeft > 0.0f) {
                                final float w = a < shadeLeft ? a : shadeLeft;
                                final float mid = core > 0.0f ? 0.5f * (lo + hi) : yLo + 0.5f * dyF;
                                float depth = (top - mid) * invRangeF;
                                if (depth < 1.0e-4f) depth = 1.0e-4f;
                                else if (depth > 1.0f) depth = 1.0f;
                                shade += w * (float) Math.sqrt(depth);
                                shadeLeft -= w;
                            }
                            if (cover >= fullCoverF) break;
                        }
                    }
                    u += du;
                    v += dv;
                    dist += dDist;
                    yLo += dyF;
                }

                final float alpha = (float) opacity(cover);
                final float a = alpha * fades[idx];
                if (a < 0.002f) {
                    cr[idx] = 0.0f;
                    cg[idx] = 0.0f;
                    cb[idx] = 0.0f;
                    ca[idx] = 0.0f;
                    continue;
                }
                float m = shadeLeft < firstCoverF ? shade / (firstCoverF - shadeLeft) : 0.0f;
                if (m > 1.0f) m = 1.0f;

                // the pack's colour: lit to shaded by the depth, dimmer towards the sun, shining where a thin cloud is near the sun
                final float cosSun = hxs[idx] * look.sunX + s * look.sunY + hzs[idx] * look.sunZ;
                float bright = cosSun > 0.0f ? cosSun * cosSun * cosSun : 0.0f;
                if (bright > 1.0f) bright = 1.0f;
                final float att = 1.0f - 0.25f * bright * dry;
                final float silver = (1.0f - (float) Math.sqrt(Math.sqrt(alpha))) * bright * bright * dry;
                final float k = att * (1.0f + 12.0f * silver);

                // mixed into the sky as the pack does it, rolled off, and made premultiplied for the sky shown behind
                final float sq = skyAts[idx];
                int j = (int) sq;
                if (j > SKY_STEPS - 2) j = SKY_STEPS - 2;
                final float sf = sq - j;
                final int t0 = j * 3;
                final float keep = 1.0f - a;
                final float sr = skyScaled[t0] + (skyScaled[t0 + 3] - skyScaled[t0]) * sf;
                final float sg = skyScaled[t0 + 1] + (skyScaled[t0 + 4] - skyScaled[t0 + 1]) * sf;
                final float sb = skyScaled[t0 + 2] + (skyScaled[t0 + 5] - skyScaled[t0 + 2]) * sf;
                final float shr = skyShown[t0] + (skyShown[t0 + 3] - skyShown[t0]) * sf;
                final float shg = skyShown[t0 + 1] + (skyShown[t0 + 4] - skyShown[t0 + 1]) * sf;
                final float shb = skyShown[t0 + 2] + (skyShown[t0 + 5] - skyShown[t0 + 2]) * sf;
                float pr = roll(sr * keep + (litR + dkR * m) * k * a) - keep * shr;
                float pg = roll(sg * keep + (litG + dkG * m) * k * a) - keep * shg;
                float pb = roll(sb * keep + (litB + dkB * m) * k * a) - keep * shb;
                if (pr < 0.0f) pr = 0.0f;
                if (pg < 0.0f) pg = 0.0f;
                if (pb < 0.0f) pb = 0.0f;
                cr[idx] = pr;
                cg[idx] = pg;
                cb[idx] = pb;
                ca[idx] = a;
            }

            // the clouds seen at a low angle are made of a few far samples; a little smoothing gives the average the pack gets over many frames
            smooth(cr, cg, cb, ca, dr, dg, db, da, SMOOTH_BELOW_1);
            smooth(dr, dg, db, da, cr, cg, cb, ca, SMOOTH_BELOW_2);

            for (int i = 0; i < pixels.length; i++) {
                final float a = ca[i];
                if (a <= 0.0f) {
                    pixels[i] = 0;
                    continue;
                }
                final int a8 = a >= 1.0f ? 255 : (int) (a * 255.0f + 0.5f);
                final int r8 = Math.min(255, (int) (cr[i] * 255.0f + 0.5f));
                final int g8 = Math.min(255, (int) (cg[i] * 255.0f + 0.5f));
                final int b8 = Math.min(255, (int) (cb[i] * 255.0f + 0.5f));
                pixels[i] = (a8 << 24) | (r8 << 16) | (g8 << 8) | b8;
            }
        }

        /** Copies the picture and averages every worked pixel whose height sine is below {@code below} with its 8 neighbours. */
        private void smooth(float[] sr, float[] sg, float[] sb, float[] sa, float[] tr, float[] tg, float[] tb, float[] ta, float below) {
            System.arraycopy(sr, 0, tr, 0, sr.length);
            System.arraycopy(sg, 0, tg, 0, sg.length);
            System.arraycopy(sb, 0, tb, 0, sb.length);
            System.arraycopy(sa, 0, ta, 0, sa.length);
            final int n = size;
            final float[] sin = grid.sin;
            final float ninth = 1.0f / 9.0f;
            for (int j = 1; j < n - 1; j++) {
                for (int i = 1; i < n - 1; i++) {
                    final int k = j * n + i;
                    final float s = sin[k];
                    if (s < 0.0f || s >= below) continue;
                    float r = 0.0f;
                    float g = 0.0f;
                    float b = 0.0f;
                    float a = 0.0f;
                    for (int dj = -n; dj <= n; dj += n) {
                        final int row = k + dj;
                        r += sr[row - 1] + sr[row] + sr[row + 1];
                        g += sg[row - 1] + sg[row] + sg[row + 1];
                        b += sb[row - 1] + sb[row] + sb[row + 1];
                        a += sa[row - 1] + sa[row] + sa[row + 1];
                    }
                    tr[k] = r * ninth;
                    tg[k] = g * ninth;
                    tb[k] = b * ninth;
                    ta[k] = a * ninth;
                }
            }
        }
    }

    /**
     * The opacity of a line of sight that meets {@code cover} (the pack's sum, 0.667 for one sample inside a cloud). The pack's samples are
     * placed at random, so on average the opacity rises as fast as the sum up to about two thirds, then more and more slowly, and is full
     * from 1.33 on; this is that average, as a smooth curve.
     */
    static double opacity(double cover) {
        if (cover <= 0.0) return 0.0;
        if (cover >= FULL_COVER) return 1.0;
        if (cover <= FIRST_COVER) return hermite(0.0, 0.0, 1.0, FIRST_COVER, FIRST_COVER, 0.75, cover);
        return hermite(FIRST_COVER, FIRST_COVER, 0.75, FULL_COVER, 1.0, 0.0, cover);
    }

    private static double hermite(double x0, double y0, double m0, double x1, double y1, double m1, double x) {
        double h = x1 - x0;
        double t = (x - x0) / h;
        double t2 = t * t;
        double t3 = t2 * t;
        return (2.0 * t3 - 3.0 * t2 + 1.0) * y0 + (t3 - 2.0 * t2 + t) * h * m0 + (-2.0 * t3 + 3.0 * t2) * y1 + (t3 - t2) * h * m1;
    }

    /** A quick estimate of log2 of a number of 1 or more (right to within 0.09), for choosing a blur. */
    private static float fastLog2(float x) {
        int bits = Float.floatToRawIntBits(x);
        return (bits >> 23) - 127 + (bits & 0x7FFFFF) * (1.0f / 8388608.0f);
    }
}
