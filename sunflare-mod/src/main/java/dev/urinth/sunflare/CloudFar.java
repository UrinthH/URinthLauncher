package dev.urinth.sunflare;

/**
 * Clouds that stay visible when the render distance is short. Two things hide them, and this fixes both.
 *
 * <p>1. Below render distance 4 the game draws no clouds at all, whatever the Clouds setting says: Options.getCloudsType answers OFF
 * ("if the render distance is at least 4, the player's choice, otherwise OFF", read from the 1.21.4 game code). A phone player on
 * render distance 2 picks Fast or Fancy and sees nothing. The Options mixin gives the player's choice back, see
 * {@link #switchBackOn}.
 *
 * <p>2. The game draws nothing farther away than four times the render distance (the "far plane" of the camera): 128 blocks at render
 * distance 2. The clouds are 192 blocks up, so from the ground nearly all of them are beyond that and are cut off. While the clouds
 * are drawn, this gives that one draw call a camera that reaches at least {@link #REACH} blocks, which is where the clouds have
 * faded into the fog. Everything else keeps the camera the game made, so the world is not drawn any farther and costs nothing more.
 *
 * <p>Only the decisions and the arithmetic are here, on the four numbers of the projection matrix that carry the near and far plane
 * (m22, m23, m32, m33), so it needs neither Minecraft nor JOML and is unit tested; the mixins do the game's own objects.
 */
public final class CloudFar {
    private CloudFar() {}

    /**
     * The least far plane, in blocks, the clouds are drawn with. Sodium's clouds are at full strength up to about 230 blocks and fade
     * out by about 333 blocks sideways (fog of 32 cells at 8 blocks per cell, faded over four times its width); a cloud that far
     * out and 130 to 250 blocks up is up to about 420 blocks from the camera, so a little more than that never ends in a visible edge.
     */
    public static final float REACH = 448.0f;

    /** The game draws no clouds below this render distance, whatever the Clouds setting says (Options.getCloudsType). */
    public static final int VANILLA_MIN_RENDER_DISTANCE = 4;

    private static final float EPSILON = 1.0e-4f;
    private static final int MAX_REPORTS = 4;

    // The two halves of Cloud Fix. The setting switches both; tests and the check on a virtual screen switch them one by one.
    private static volatile boolean enabled = true;
    private static volatile boolean keepOn = true;

    // The reports below are only called from the render thread, once per frame, so these are plain fields.
    private static int reportedFar = -1;
    private static int reportedWanted = -1;
    private static int reports;
    private static int keptDistance = -1;
    private static String keptMode;
    private static int keptReports;

    /** Whether the clouds are given a longer reach (the far plane half). */
    public static boolean enabled() {
        return enabled;
    }

    /** Whether the clouds the player chose stay on below render distance 4 (the render distance half). */
    public static boolean keepOn() {
        return keepOn;
    }

    /** The Cloud Fix setting: both halves on or off. */
    public static void setEnabled(boolean on) {
        enabled = on;
        keepOn = on;
    }

    /** One half at a time, for tests and for the check on a virtual screen. */
    static void setHalves(boolean reach, boolean keepClouds) {
        enabled = reach;
        keepOn = keepClouds;
    }

    /**
     * Whether the clouds are to be switched back on: Cloud Fix keeps them on, the game answered OFF (all it does below render
     * distance {@value #VANILLA_MIN_RENDER_DISTANCE}) and the player had chosen Fast or Fancy. When the player chose Off the answer
     * stays Off.
     */
    public static boolean switchBackOn(boolean gameSaysOff, boolean playerWantsClouds) {
        return keepOn && gameSaysOff && playerWantsClouds;
    }

    /**
     * Whether these entries are those of an ordinary perspective projection (OpenGL depth, as the game makes it) with a far plane that
     * can be read from them. Orthographic and identity matrices are not, and neither is a projection with no far plane at all.
     */
    public static boolean isPerspective(float m22, float m23, float m32, float m33) {
        return Math.abs(m23 + 1.0f) < EPSILON && Math.abs(m33) < EPSILON && m22 < -1.0f && m32 < 0.0f
            && !Float.isNaN(m22) && !Float.isNaN(m32);
    }

    /** The near plane of a perspective projection. */
    public static float nearOf(float m22, float m32) {
        return m32 / (m22 - 1.0f);
    }

    /** The far plane of a perspective projection. */
    public static float farOf(float m22, float m32) {
        return m32 / (m22 + 1.0f);
    }

    /**
     * The far plane the clouds are drawn with, given the camera's: the camera's own when that reaches {@link #REACH} already, otherwise
     * {@link #REACH}. A far plane that is not a number or not a distance is returned as it is.
     */
    public static float farFor(float far) {
        if (!(far > 0.0f) || Float.isInfinite(far)) return far;
        return far >= REACH ? far : REACH;
    }

    /** Entry m22 of a perspective projection with these planes. */
    public static float m22For(float near, float far) {
        return (far + near) / (near - far);
    }

    /** Entry m32 of a perspective projection with these planes. */
    public static float m32For(float near, float far) {
        return 2.0f * far * near / (near - far);
    }

    /**
     * A line for the game log the first few times the camera reaches a different distance (and never more than a handful of lines),
     * otherwise null. It is how a log shows whether the clouds hook ran and what it found.
     */
    public static String report(float far, float wanted) {
        int f = Math.round(far);
        int w = Math.round(wanted);
        if ((f == reportedFar && w == reportedWanted) || reports >= MAX_REPORTS) return null;
        reportedFar = f;
        reportedWanted = w;
        reports++;
        return w > f
            ? "[Clouds] the camera reaches " + f + " blocks, the clouds are drawn with a reach of " + w + " blocks"
            : "[Clouds] the camera reaches " + f + " blocks already, the clouds are drawn as the game makes them";
    }

    /**
     * A line for the game log the first few times clouds are kept on at a render distance, otherwise null. It is how a log shows that
     * the render distance was what hid the clouds.
     */
    public static String reportKeptOn(int renderDistance, String mode) {
        if (renderDistance == keptDistance && java.util.Objects.equals(mode, keptMode)) return null;
        if (keptReports >= MAX_REPORTS) return null;
        keptDistance = renderDistance;
        keptMode = mode;
        keptReports++;
        return "[Clouds] render distance " + renderDistance + " is below " + VANILLA_MIN_RENDER_DISTANCE
            + ", where the game draws no clouds; they are kept on as " + (mode == null ? "chosen" : mode.toLowerCase(java.util.Locale.ROOT))
            + " (Cloud Fix)";
    }

    /** For tests: forget what was reported. */
    static void resetReports() {
        reportedFar = -1;
        reportedWanted = -1;
        reports = 0;
        keptDistance = -1;
        keptMode = null;
        keptReports = 0;
    }
}
