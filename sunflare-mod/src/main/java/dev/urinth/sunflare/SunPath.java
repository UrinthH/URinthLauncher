package dev.urinth.sunflare;

/**
 * The tilt of the sun's path ("Sun angle"). Plain maths, no Minecraft classes, so it can be unit tested.
 *
 * <p>Vanilla Minecraft sends the sun straight over your head at noon along an east-west line. MakeUp Ultra Fast tilts that path by
 * 25 degrees (its {@code sunPathRotation = -25}): at noon the sun stands lower in the south and the whole sky turns with it. Sunrise
 * and sunset stay due east and west, and the sun is above the horizon at exactly the same times as before, so day and night are
 * not changed, only where in the sky the sun and the moon travel.
 *
 * <p>The game draws the sun with {@code Y(-90) * X(sky angle)}. The shader packs insert {@code Z(sunPathRotation)} between the two;
 * that is the same picture as turning the whole sky by {@code X(tilt)} first, which is what the sky mixin does (one extra rotation,
 * no change to the sun's own drawing). {@link #direction} is the same rotation applied to the vanilla direction, so the flare, the
 * sun beams and the blob shadows follow the sun the player sees.
 */
public final class SunPath {
    private SunPath() {}

    /** The angles the settings offer, in degrees. 0 is the game's own sun path. */
    public static final int[] ANGLES = {0, 15, 25, 35, 45};
    /** The pack's own value. */
    public static final int DEFAULT = 25;
    /** The most the path is ever tilted, whatever a settings file says. */
    public static final int MAX = 60;

    private static volatile double requested;
    private static volatile double applied;

    /** The tilt in degrees the settings ask for (0 = vanilla). The sky mixin reads this. */
    public static double tilt() {
        return requested;
    }

    /** Sets the tilt the settings ask for. Anything outside 0..{@value #MAX} is cut to that range. */
    public static void setTilt(double degrees) {
        requested = Double.isNaN(degrees) ? 0.0 : Math.max(0.0, Math.min(MAX, degrees));
    }

    /**
     * The tilt the sky was really drawn with last. It is what {@link SunMath#sunDirection} uses, so the lens flare, the sun beams and the
     * shadows always follow the sun the player can see: if the sky code could not be hooked into the game (a different game version),
     * this stays 0 and they keep following the game's own sun.
     */
    public static double applied() {
        return applied;
    }

    /** Called by the sky code when it has drawn the sun and the moon with this tilt (0 when it drew them as the game does). */
    public static void markApplied(double degrees) {
        applied = Double.isNaN(degrees) ? 0.0 : Math.max(0.0, Math.min(MAX, degrees));
    }

    /** The choice in {@link #ANGLES} closest to a number of degrees (a settings file may hold any number). */
    public static int nearest(int degrees) {
        int best = ANGLES[0];
        for (int a : ANGLES) {
            if (Math.abs(a - degrees) < Math.abs(best - degrees)) best = a;
        }
        return best;
    }

    /** "Off" for the game's own path, otherwise "25 degrees". */
    public static String label(int degrees) {
        return degrees <= 0 ? "Off" : degrees + "\u00b0";
    }

    /**
     * Unit vector from the player to the sun (x east, y up, z south) when the sun path is tilted by {@code tiltDegrees} towards the
     * south. With 0 this is the vanilla direction (-sin, cos, 0) of the sky angle; the height of the sun is the vanilla height times
     * cos(tilt), so it still crosses the horizon at the same moments.
     */
    public static void direction(long dayTime, double tiltDegrees, double[] out) {
        double theta = SunMath.skyAngle(dayTime) * 2.0 * Math.PI;
        double a = Math.toRadians(tiltDegrees);
        double c = Math.cos(theta);
        out[0] = -Math.sin(theta);
        out[1] = c * Math.cos(a);
        out[2] = c * Math.sin(a);
    }
}
