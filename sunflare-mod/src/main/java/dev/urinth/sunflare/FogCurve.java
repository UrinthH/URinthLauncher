package dev.urinth.sunflare;

/**
 * Where the fog starts. Plain maths, no Minecraft classes, so it can be unit tested.
 *
 * <p>The game's terrain fog is a wall: it starts 1/10 of the render distance (at least 4 blocks) before the end, so on a short render
 * distance the world ends in a sharp edge, 4 blocks wide. MakeUp Ultra Fast fades the world out slowly instead: its fog grows with
 * the 6th power of the distance on a clear day (the 4th at sunset) and thickens towards a linear rise when it rains. The game's
 * shader can only do a straight ramp between a start and an end distance, so this moves the start of the ramp closer and keeps the
 * end where it was: the same far edge, reached through a longer, softer fade. Moving only the start also means no chunk is hidden
 * or shown differently, so the world costs the same to draw.
 */
public final class FogCurve {
    private FogCurve() {}

    /** Share of the distance to the end of the fog where it starts, on a clear day (the game's own is 0.9 or more). */
    public static final double CLEAR_START = 0.72;
    /** How much closer the start comes at the warm light of sunrise and sunset, which are a little hazier in the pack. */
    public static final double WARM_SHIFT = 0.10;
    /** How much closer the start comes in full rain. */
    public static final double RAIN_SHIFT = 0.45;
    /** The fog never starts closer than this share of the end, so there is always a clear stretch around the player. */
    public static final double LEAST_START = 0.2;

    /**
     * The share of the end distance where the fog starts, 0..1. {@code rain} is the rain level (0..1) and {@code warmth} how close
     * the moment is to sunrise or sunset (0..1, see {@link SkyColors.Palette#warmth}).
     */
    public static double startFraction(double rain, double warmth) {
        double s = CLEAR_START - WARM_SHIFT * clamp(warmth, 0.0, 1.0) - RAIN_SHIFT * clamp(rain, 0.0, 1.0);
        return Math.max(LEAST_START, Math.min(CLEAR_START, s));
    }

    /**
     * The start distance for a fog that ends at {@code end}. It is never farther than the start the game chose ({@code vanillaStart}),
     * so a world that was already foggier is not made clearer, and never negative.
     */
    public static float start(float end, float vanillaStart, double rain, double warmth) {
        if (!(end > 0.0f)) return vanillaStart;
        float wanted = (float) (end * startFraction(rain, warmth));
        return Math.max(0.0f, Math.min(vanillaStart, wanted));
    }

    private static double clamp(double x, double lo, double hi) {
        return x < lo ? lo : (x > hi ? hi : x);
    }
}
