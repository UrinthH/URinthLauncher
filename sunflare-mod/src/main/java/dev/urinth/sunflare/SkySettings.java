package dev.urinth.sunflare;

/**
 * The settings of the MakeUp-style sky ({@link SkyLook}) in plain static fields, handed over by {@link FlareConfig#applyRenderSettings}.
 * They live here, away from the Minecraft classes, so they can be unit tested and read from anywhere.
 */
public final class SkySettings {
    private SkySettings() {}

    /** How many slices the realistic clouds are cut into: flat (one picture), standard and full 3D. */
    public static final int[] CLOUD_DEPTHS = {1, 4, 6};
    public static final String[] CLOUD_DEPTH_NAMES = {"Flat", "Standard", "Full 3D"};
    public static final int CLOUD_DEPTH_DEFAULT = 4;

    private static volatile boolean skyColors = true;
    private static volatile boolean softFog = true;
    private static volatile boolean realClouds = true;
    private static volatile int cloudDepth = CLOUD_DEPTH_DEFAULT;

    /** Hands over all five settings at once (the sun angle goes to {@link SunPath}). */
    public static void apply(boolean sky, int sunAngle, boolean fog, boolean clouds, int depth) {
        skyColors = sky;
        softFog = fog;
        realClouds = clouds;
        cloudDepth = nearestDepth(depth);
        SunPath.setTilt(sunAngle);
    }

    public static boolean skyColors() {
        return skyColors;
    }

    public static boolean softFog() {
        return softFog;
    }

    public static boolean realClouds() {
        return realClouds;
    }

    public static int cloudDepth() {
        return cloudDepth;
    }

    /** The allowed number of slices closest to {@code value}. */
    public static int nearestDepth(int value) {
        int best = CLOUD_DEPTHS[0];
        for (int d : CLOUD_DEPTHS) {
            if (Math.abs(d - value) < Math.abs(best - value)) best = d;
        }
        return best;
    }

    /** "Flat", "Standard" or "Full 3D" for a number of slices. */
    public static String depthName(int depth) {
        int n = nearestDepth(depth);
        for (int i = 0; i < CLOUD_DEPTHS.length; i++) {
            if (CLOUD_DEPTHS[i] == n) return CLOUD_DEPTH_NAMES[i];
        }
        return CLOUD_DEPTH_NAMES[0];
    }

    /** The depth (number of slices) for a name typed in a command or read from a file ("flat", "standard", "full", or a number); the default if unknown. */
    public static int depthFromName(String raw) {
        if (raw == null) return CLOUD_DEPTH_DEFAULT;
        String s = raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (s.isEmpty()) return CLOUD_DEPTH_DEFAULT;
        if (s.startsWith("flat") || s.equals("off")) return CLOUD_DEPTHS[0];
        if (s.startsWith("stand") || s.equals("normal") || s.equals("default")) return CLOUD_DEPTHS[1];
        if (s.startsWith("full") || s.equals("3d") || s.equals("max")) return CLOUD_DEPTHS[2];
        try {
            return nearestDepth(Integer.parseInt(s));
        } catch (NumberFormatException e) {
            return CLOUD_DEPTH_DEFAULT;
        }
    }

    /** The settings file name of a depth. */
    public static String depthToName(int depth) {
        return depthName(depth).toLowerCase(java.util.Locale.ROOT).replace(' ', '-');
    }
}
