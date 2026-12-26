package dev.urinth.sunflare;

/**
 * The shapes the sky is drawn with: a dome of coloured rings around the player (the "Sky Colors") and a dome that carries the picture
 * of the clouds (the "Realistic Clouds", see {@link CloudDome}). Plain maths, no Minecraft classes, so it can be unit tested; the
 * renderer only turns these numbers into vertices.
 *
 * <p>Both are drawn small and close to the camera, because the game's camera cuts everything off beyond 4 times the render distance
 * (128 blocks on render distance 2). Only the direction of every point matters for a picture of the sky, so the clouds, which really
 * are 300 to 600 blocks up and thousands of blocks wide, look exactly the same drawn on a dome of radius 90.
 */
public final class SkyLayout {
    private SkyLayout() {}

    /** Height of every ring of the sky dome above the horizon, in degrees, from straight up down to a bit below the horizon. */
    public static final double[] DOME_RINGS = {90, 70, 52, 40, 30, 22, 16, 11.5, 8, 5.5, 3.5, 2, 1, 0, -3, -8};
    public static final int DOME_SEGMENTS = 24;
    /** Radius of the dome. Every point is at exactly this distance, well inside the camera's reach. */
    public static final float DOME_RADIUS = 90.0f;

    /**
     * Height of every ring of the cloud dome, in degrees above the horizon: it ends at 3.4 degrees, where the clouds have faded out
     * ({@link #cloudFade}). The rings are closer together where the picture changes faster (towards the horizon).
     */
    public static final double[] CLOUD_RINGS = {90, 80, 70, 60, 50, 41, 33, 26, 20, 15, 11, 8, 5.5, 3.4};
    public static final int CLOUD_SEGMENTS = 48;

    /**
     * The cloud slab, in blocks above the sea (the world's own height, not above the player): the clouds float between the bottom and the
     * top, and the middle is the height their flat undersides are near. These are the heights of the MakeUp Ultra Fast pack.
     */
    public static final double SLAB_BOTTOM_Y = 319.0;
    public static final double SLAB_TOP_Y = 590.0;
    public static final double SLAB_CENTER_Y = 375.0;
    /** How fast the wind carries the clouds, in blocks per second towards the east (x) and the south (z): the pack moves them 6 blocks a second towards the west and the north. */
    public static final double WIND_X = -6.0;
    public static final double WIND_Z = -6.0;

    /** Direction of a ring vertex: x east, y up, z south, a unit vector. {@code ring} indexes the ring heights, {@code seg} the angle. */
    public static void direction(double elevationDeg, int seg, int segments, double[] out) {
        double e = Math.toRadians(elevationDeg);
        double a = seg * (2.0 * Math.PI / segments);
        double c = Math.cos(e);
        out[0] = c * Math.cos(a);
        out[1] = Math.sin(e);
        out[2] = c * Math.sin(a);
    }

    /** Position of a vertex of the sky dome (camera relative). */
    public static void domeVertex(int ring, int seg, float[] out) {
        double[] d = new double[3];
        direction(DOME_RINGS[ring], seg, DOME_SEGMENTS, d);
        out[0] = (float) (d[0] * DOME_RADIUS);
        out[1] = (float) (d[1] * DOME_RADIUS);
        out[2] = (float) (d[2] * DOME_RADIUS);
    }

    /** How much of the clouds shows at a height in the sky (the sine of the angle above the horizon): none at 3.4 degrees, all above 15 (the pack's fade). */
    public static double cloudFade(double sinElevation) {
        return SunMath.clamp((sinElevation - 0.06) * 5.0, 0.0, 1.0);
    }
}
