package dev.urinth.sunflare;

/**
 * The settings of the MakeUp-style sky ({@link SkyLook}) in plain static fields, handed over by {@link FlareConfig#applyRenderSettings}.
 * They live here, away from the Minecraft classes, so they can be unit tested and read from anywhere.
 */
public final class SkySettings {
    private SkySettings() {}

    /** How finely the realistic clouds are worked out: fast, balanced and best (see {@link CloudDome}). */
    public static final int[] CLOUD_QUALITIES = {1, 2, 3};
    public static final String[] CLOUD_QUALITY_NAMES = {"Fast", "Balanced", "Best"};
    public static final int CLOUD_QUALITY_DEFAULT = 2;

    private static volatile boolean skyColors = true;
    private static volatile boolean softFog = true;
    private static volatile boolean realClouds = true;
    private static volatile int cloudQuality = CLOUD_QUALITY_DEFAULT;

    /** Hands over all five settings at once (the sun angle goes to {@link SunPath}). */
    public static void apply(boolean sky, int sunAngle, boolean fog, boolean clouds, int quality) {
        skyColors = sky;
        softFog = fog;
        realClouds = clouds;
        cloudQuality = nearestQuality(quality);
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

    public static int cloudQuality() {
        return cloudQuality;
    }

    /** The allowed quality closest to {@code value}. */
    public static int nearestQuality(int value) {
        int best = CLOUD_QUALITIES[0];
        for (int q : CLOUD_QUALITIES) {
            if (Math.abs(q - value) < Math.abs(best - value)) best = q;
        }
        return best;
    }

    /** "Fast", "Balanced" or "Best" for a quality. */
    public static String qualityName(int quality) {
        int n = nearestQuality(quality);
        for (int i = 0; i < CLOUD_QUALITIES.length; i++) {
            if (CLOUD_QUALITIES[i] == n) return CLOUD_QUALITY_NAMES[i];
        }
        return CLOUD_QUALITY_NAMES[0];
    }

    /**
     * The quality for a name typed in a command or read from a file ("fast", "balanced", "best", or a number from 1 to 3). The names of
     * the earlier "Cloud Depth" setting count too (flat is fast, standard is balanced, full or full-3d is best). The default if unknown.
     */
    public static int qualityFromName(String raw) {
        if (raw == null) return CLOUD_QUALITY_DEFAULT;
        String s = raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (s.isEmpty()) return CLOUD_QUALITY_DEFAULT;
        if (s.startsWith("fast") || s.startsWith("flat") || s.equals("low") || s.equals("off")) return CLOUD_QUALITIES[0];
        if (s.startsWith("bal") || s.startsWith("stand") || s.equals("normal") || s.equals("default") || s.equals("medium")) return CLOUD_QUALITIES[1];
        if (s.startsWith("best") || s.startsWith("full") || s.equals("3d") || s.equals("max") || s.equals("high")) return CLOUD_QUALITIES[2];
        try {
            return nearestQuality(Integer.parseInt(s));
        } catch (NumberFormatException e) {
            return CLOUD_QUALITY_DEFAULT;
        }
    }

    /** The settings file name of a quality. */
    public static String qualityToName(int quality) {
        return qualityName(quality).toLowerCase(java.util.Locale.ROOT);
    }
}
