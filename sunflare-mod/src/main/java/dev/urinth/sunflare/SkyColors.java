package dev.urinth.sunflare;

/**
 * The sky colours of the "Sky Colors" setting: a blue sky that is deep overhead and pale at the horizon, a warm orange horizon at
 * sunrise and sunset, a dark blue night. Plain maths, no Minecraft classes, so it can be unit tested.
 *
 * <p>The look and the palette numbers are those of the MakeUp Ultra Fast shader pack (javiergcim, https://modrinth.com/shader/makeup-ultra-fast-shaders,
 * https://github.com/javiergcim/MakeUpUltraFast), which this follows on purpose: zenith and horizon colours for day, sunset and night
 * (its default "New shoka" scheme), blended by the time of day, mixed towards grey when it rains, and a gradient from the horizon
 * to the zenith that is made in the XYZ colour space. This is a new implementation of that idea in Java, not a copy of the pack's
 * shader code. The day zenith and the exposure were fitted to one reference screenshot of the pack on a phone, so the clear daytime
 * sky comes within a few points per colour channel of it. Sunsets and nights use the pack's numbers unchanged and were not
 * compared with a picture.
 *
 * <p>All colours handed out are what the screen shows, 0..1 per channel.
 */
public final class SkyColors {
    private SkyColors() {}

    /** Brightness before the soft roll-off to white, fitted to the reference screenshot. */
    public static final double EXPOSURE = 0.914;

    private static final double NIGHT_BRIGHT = 0.60;

    // zenith: the colour straight overhead; horizon: the colour at eye level; light: the colour of the sunlight on the clouds
    private static final double[] ZENITH_DAY = {0.154, 0.231, 0.311};
    private static final double[] ZENITH_SUNSET = ZENITH_DAY;
    private static final double[] ZENITH_NIGHT = {0.014, 0.019, 0.025};
    private static final double[] HORIZON_DAY = {0.65, 0.91, 1.3};
    private static final double[] HORIZON_SUNSET = {1.0, 0.648, 0.37824};
    private static final double[] HORIZON_NIGHT = {0.0213, 0.0306, 0.0387};
    private static final double[] LIGHT_DAY = {0.90, 0.84, 0.79};
    private static final double[] LIGHT_SUNSET = {1.0, 0.588, 0.3555};
    private static final double[] LIGHT_NIGHT = {0.04786874, 0.05175001, 0.06112969};
    private static final double[] ZENITH_RAIN = {0.7, 0.85, 1.0};
    private static final double[] HORIZON_RAIN = {0.35, 0.425, 0.5};

    private static final double[] LUMA = {0.299, 0.587, 0.114};
    /** The pack's own luma weights, used by its cloud colours. */
    private static final double[] PACK_LUMA = {0.2126, 0.7152, 0.0722};
    /** The shaded side of the clouds starts from the pack's zenith colour of the day (not the one fitted for the sky gradient). */
    private static final double[] CLOUD_ZENITH_DAY = {0.143, 0.24394118, 0.36450981};
    /** The night light on the clouds is tinted blue (the pack multiplies it by this). */
    private static final double[] NIGHT_CLOUD_TINT = {0.5, 0.6, 0.75};

    // sRGB <-> CIE XYZ (D65), the matrices of the standard
    private static final double[][] TO_XYZ = {
        {0.4124564, 0.3575761, 0.1804375},
        {0.2126729, 0.7151522, 0.0721750},
        {0.0193339, 0.1191920, 0.9503041}};
    private static final double[][] FROM_XYZ = {
        {3.2404542, -1.5371385, -0.4985314},
        {-0.9692660, 1.8760108, 0.0415560},
        {0.0556434, -0.2040259, 1.0572252}};

    /** The colours of one moment: what {@link #sky} and the cloud colours are made from. */
    public static final class Palette {
        /** Zenith and horizon after the time of day and the weather, before the gradient (the pack's numbers). */
        public final double[] zenith = new double[3];
        public final double[] horizon = new double[3];
        /** Colour of the light that falls on the clouds. */
        public final double[] light = new double[3];
        final double[] zenithXyz = new double[3];
        final double[] horizonXyz = new double[3];
        /** 0 = day, 1 = deep night or sunset only; how far the moment is from full daylight, 0..1. */
        public double warmth;
        /** 1 in full daylight, 0 at sunrise, sunset and at night. */
        public double daylight;
    }

    /** 1 around noon, 0 at sunrise and sunset (the pack's dayMixer); {@code dayMoment} is the day time divided by 24000. */
    public static double dayMixer(double dayMoment) {
        double d = dayMoment - 0.25;
        return clamp(-d * d * 20.0 + 1.25, 0.0, 1.0);
    }

    /** 1 in the middle of the night, 0 at sunset and sunrise (the pack's nightMixer). */
    public static double nightMixer(double dayMoment) {
        double d = dayMoment - 0.75;
        return clamp(-d * d * 50.0 + 3.125, 0.0, 1.0);
    }

    /** Day time in ticks to 0..1 of the day (0 = sunrise, 0.25 = noon, 0.5 = sunset, 0.75 = midnight). */
    public static double dayMoment(long dayTime) {
        return Math.floorMod(dayTime, 24000L) / 24000.0;
    }

    /** The brightness factor of the night colours: a full moon (phase 0) is twice as bright as a new moon (phase 4). */
    public static double nightBright(int moonPhase) {
        return NIGHT_BRIGHT + NIGHT_BRIGHT * (Math.abs(4.0 - moonPhase) * 0.25);
    }

    /** The pack's dayBlend: sunset colour to day colour by dayMixer in the first half of the day, to night colour by nightMixer in the second. */
    static void blend(double dm, double[] sunset, double[] day, double[] night, double nightScale, double[] out) {
        boolean firstHalf = dm < 0.5;
        double mixer = firstHalf ? dayMixer(dm) : nightMixer(dm);
        double[] other = firstHalf ? day : night;
        double scale = firstHalf ? 1.0 : nightScale;
        for (int i = 0; i < 3; i++) out[i] = sunset[i] + (other[i] * scale - sunset[i]) * mixer;
    }

    /**
     * Fills {@code p} for a moment. {@code rain} and {@code thunder} are 0..1 (the game's rain and thunder level); rain turns the colours
     * towards grey, thunder makes them darker still.
     */
    public static void palette(long dayTime, int moonPhase, double rain, double thunder, Palette p) {
        double dm = dayMoment(dayTime);
        double night = nightBright(moonPhase);
        blend(dm, ZENITH_SUNSET, ZENITH_DAY, ZENITH_NIGHT, night, p.zenith);
        blend(dm, HORIZON_SUNSET, HORIZON_DAY, HORIZON_NIGHT, night, p.horizon);
        blend(dm, LIGHT_SUNSET, LIGHT_DAY, LIGHT_NIGHT, night, p.light);
        double r = clamp(rain, 0.0, 1.0);
        double dark = 1.0 - 0.45 * clamp(thunder, 0.0, 1.0);
        double zl = luma(p.zenith);
        double hl = luma(p.horizon);
        for (int i = 0; i < 3; i++) {
            p.zenith[i] = (p.zenith[i] + (ZENITH_RAIN[i] * zl - p.zenith[i]) * r) * dark;
            p.horizon[i] = (p.horizon[i] + (HORIZON_RAIN[i] * hl - p.horizon[i]) * r) * dark;
            p.light[i] *= 1.0 - 0.35 * r;
        }
        toXyz(p.zenith, p.zenithXyz);
        toXyz(p.horizon, p.horizonXyz);
        double day = dayMixer(dm);
        p.daylight = dm < 0.5 ? day : 0.0;
        p.warmth = clamp(1.0 - Math.max(day, nightMixer(dm)), 0.0, 1.0);
    }

    /**
     * The colour of the sky in a direction, from its height: {@code sinElevation} is the sine of the angle above the horizon
     * (0 at the horizon, 1 straight up; below the horizon it is the horizon colour). {@code out} gets the colour to show.
     */
    public static void sky(Palette p, double sinElevation, double[] out) {
        skyRaw(p, sinElevation, out);
        for (int i = 0; i < 3; i++) out[i] = rollOff(out[i] * EXPOSURE);
    }

    /** The colour of the sky in a direction before the exposure and the soft roll-off: the numbers the pack mixes its clouds into. */
    public static void skyRaw(Palette p, double sinElevation, double[] out) {
        double n = clamp(sinElevation, 0.0, 1.0);
        double t = smooth(Math.pow(n, 0.333));
        double[] xyz = new double[3];
        for (int i = 0; i < 3; i++) xyz[i] = p.horizonXyz[i] + (p.zenithXyz[i] - p.horizonXyz[i]) * t;
        fromXyz(xyz, out);
        for (int i = 0; i < 3; i++) out[i] = Math.max(0.0, out[i]);
    }

    /** The colour at eye level, which is also the colour of the fog and of the empty space beyond the world. */
    public static void horizon(Palette p, double[] out) {
        sky(p, 0.0, out);
    }

    /**
     * The colours the pack's clouds are made of, before the exposure and the roll-off: the sunlit side ({@code lit}) and the shaded body
     * ({@code dark}). They follow the pack's own recipe: the light of the moment (half grey, a bit brighter) with a little of the horizon
     * colour in it for the lit side, the zenith colour with a little of the lit side in it for the shaded side, both turned towards a
     * bluish grey when it rains, and the shaded side takes up the sunlight at sunrise and sunset. The pack mixes the two with the depth
     * of the cloud and only then rolls the result off ({@link #rollOff}); doing it in that order keeps the clouds as bright as the pack's.
     */
    public static void cloudColours(long dayTime, int moonPhase, double rain, double[] lit, double[] dark) {
        double dm = dayMoment(dayTime);
        double night = nightBright(moonPhase);
        double r = clamp(rain, 0.0, 1.0);

        double[] zenith = new double[3];
        blend(dm, ZENITH_SUNSET_CLOUD, CLOUD_ZENITH_DAY, ZENITH_NIGHT, night, zenith);
        double zenithAverage = (zenith[0] + zenith[1] + zenith[2]) / 3.0;
        for (int i = 0; i < 3; i++) zenith[i] += (ZENITH_RAIN[i] * zenithAverage - zenith[i]) * r;

        double[] nightLight = new double[3];
        for (int i = 0; i < 3; i++) nightLight[i] = LIGHT_NIGHT[i] * NIGHT_CLOUD_TINT[i];
        double[] aux = new double[3];
        blend(dm, LIGHT_SUNSET, LIGHT_DAY, nightLight, night, aux);
        double zenithAverage2 = (zenith[0] + zenith[1] + zenith[2]) / 3.0;
        for (int i = 0; i < 3; i++) aux[i] += (ZENITH_RAIN[i] * zenithAverage2 - aux[i]) * r;
        double auxLuma = packLuma(aux);

        double[] horizon = new double[3];
        blend(dm, HORIZON_SUNSET, HORIZON_DAY, HORIZON_NIGHT, night, horizon);
        for (int i = 0; i < 3; i++) {
            double base = clamp((auxLuma + (aux[i] - auxLuma) * 0.5) * 1.5, 0.0, 1.4);
            double c = base * 0.7 + horizon[i] * 0.3;
            lit[i] = c + (HORIZON_RAIN[i] * auxLuma * 5.0 - c) * r;
        }

        double[] shaded = new double[3];
        for (int i = 0; i < 3; i++) shaded[i] = zenith[i] + (lit[i] - zenith[i]) * 0.22;
        double[] atSunset = new double[3];
        blend(dm, aux, shaded, shaded, 1.0, atSunset);
        for (int i = 0; i < 3; i++) dark[i] = shaded[i] + (atSunset[i] - shaded[i]) * 0.4;
    }

    private static final double[] ZENITH_SUNSET_CLOUD = {0.143, 0.24394118, 0.36450981};

    private static double packLuma(double[] c) {
        return c[0] * PACK_LUMA[0] + c[1] * PACK_LUMA[1] + c[2] * PACK_LUMA[2];
    }

    // ---- colour maths ---------------------------------------------------------------------------------------------------

    /** The pack's final soft roll-off: values above about 1 flatten towards white instead of being cut off. */
    public static double rollOff(double c) {
        double v = Math.max(0.0, c) * 1.4;
        v = v / Math.pow(Math.pow(v, 2.5) + 1.0, 0.4);
        return Math.min(1.0, Math.pow(v, 1.15));
    }

    private static double decode(double c) {
        return c > 0.04045 ? Math.pow((c + 0.055) / 1.055, 2.4) : c / 12.92;
    }

    private static double encode(double c) {
        double v = c > 0.0031308 ? 1.055 * Math.pow(c, 1.0 / 2.4) - 0.055 : 12.92 * c;
        return clamp(v, 0.0, 1.0);
    }

    static void toXyz(double[] rgb, double[] out) {
        double r = decode(rgb[0]);
        double g = decode(rgb[1]);
        double b = decode(rgb[2]);
        for (int i = 0; i < 3; i++) out[i] = TO_XYZ[i][0] * r + TO_XYZ[i][1] * g + TO_XYZ[i][2] * b;
    }

    static void fromXyz(double[] xyz, double[] out) {
        for (int i = 0; i < 3; i++) {
            out[i] = encode(FROM_XYZ[i][0] * xyz[0] + FROM_XYZ[i][1] * xyz[1] + FROM_XYZ[i][2] * xyz[2]);
        }
    }

    static double luma(double[] c) {
        return c[0] * LUMA[0] + c[1] * LUMA[1] + c[2] * LUMA[2];
    }

    private static double smooth(double x) {
        double t = clamp(x, 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    private static double clamp(double x, double lo, double hi) {
        return x < lo ? lo : (x > hi ? hi : x);
    }
}
