package dev.urinth.sunflare;

/**
 * The shapes the sky is drawn with: a dome of coloured rings around the player (the "Sky Colors") and a few flat layers of clouds high
 * above the player, one on top of the other, seen from below (the "Realistic Clouds"). Plain maths, no Minecraft classes, so it can be
 * unit tested; the renderer only turns these numbers into vertices.
 *
 * <p>Both are drawn small and close to the camera, because the game's camera cuts everything off beyond 4 times the render distance
 * (128 blocks on render distance 2). Only the direction of every point matters for the picture, so the clouds, which really are 300 to
 * 600 blocks up and thousands of blocks wide, are drawn at 1/128 of that size and look exactly the same; the pictures on them are
 * placed as if they were full size.
 */
public final class SkyLayout {
    private SkyLayout() {}

    /** Height of every ring of the sky dome above the horizon, in degrees, from straight up down to a bit below the horizon. */
    public static final double[] DOME_RINGS = {90, 70, 52, 40, 30, 22, 16, 11.5, 8, 5.5, 3.5, 2, 1, 0, -3, -8};
    public static final int DOME_SEGMENTS = 24;
    /** Radius of the dome. Every point is at exactly this distance, well inside the camera's reach. */
    public static final float DOME_RADIUS = 90.0f;

    /** Height of every ring of the cloud layers, in degrees above the horizon (the layers end at the last one, where they have faded out). */
    public static final double[] CLOUD_RINGS = {90, 76, 62, 50, 40, 31, 24, 18.5, 14, 10.5, 8, 6, 4.5, 3.4};
    public static final int CLOUD_SEGMENTS = 24;

    /**
     * The cloud slab, in blocks above the sea (the world's own height, not above the player): the clouds float between the bottom and the
     * top, and the middle is the height their flat undersides are near. These are the heights of the MakeUp Ultra Fast pack.
     */
    public static final double SLAB_BOTTOM_Y = 319.0;
    public static final double SLAB_TOP_Y = 590.0;
    public static final double SLAB_CENTER_Y = 375.0;
    /** Where the middle lies in the slab, 0..1: the underside is near it, the tops reach far above it. */
    public static final double CENTER_FRACTION = (SLAB_CENTER_Y - SLAB_BOTTOM_Y) / (SLAB_TOP_Y - SLAB_BOTTOM_Y);
    /** The clouds are drawn this much smaller than they are (see the class comment). */
    public static final double CLOUD_SCALE = 1.0 / 128.0;
    /** A slice less than this many blocks above the player is not drawn (the player is inside or above the clouds). */
    public static final double MIN_GAP = 24.0;
    /** How fast the wind carries the clouds, in blocks per second towards the east (x) and the south (z): the pack moves them 6 blocks a second towards the west and the north. */
    public static final double WIND_X = -6.0;
    public static final double WIND_Z = -6.0;
    /** The share of the picture's colours the clouds keep in full sun; the rest is the room for the bright rim near the sun. */
    public static final double BASE_LIGHT = 0.88;

    /** Lowest and highest slice, in slab units; the clouds of fair weather are mostly between them. */
    static final double SLICE_LOW = 0.15;
    static final double SLICE_HIGH = 0.62;
    /** Above 1 packs the slices closer together near the bottom, where most of the cloud is. */
    static final double SLICE_BIAS = 1.35;

    /** The most slices the clouds are cut into. */
    public static final int MAX_SLICES = 8;

    /**
     * The heights, in slab units (0 bottom, 1 top), of the slices the clouds are cut into, lowest first. One slice is the flat layer
     * at the middle of the slab; more slices reach from just under the underside of a thick cloud to the top of a tall one.
     */
    public static double[] sliceHeights(int count) {
        int n = Math.max(1, Math.min(MAX_SLICES, count));
        double[] h = new double[n];
        if (n == 1) {
            h[0] = CENTER_FRACTION;
            return h;
        }
        for (int k = 0; k < n; k++) {
            double t = (double) k / (n - 1);
            h[k] = SLICE_LOW + (SLICE_HIGH - SLICE_LOW) * Math.pow(t, SLICE_BIAS);
        }
        return h;
    }

    /** The height in blocks above the sea of a height in slab units. */
    public static double sliceY(double slabHeight) {
        return SLAB_BOTTOM_Y + slabHeight * (SLAB_TOP_Y - SLAB_BOTTOM_Y);
    }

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

    /**
     * How far (in world blocks) the point of a flat layer {@code gap} blocks above the player lies, seen at {@code elevationDeg} above
     * the horizon: straight above for 90 degrees, further and further away the lower you look.
     */
    public static double reach(double gap, double elevationDeg) {
        return elevationDeg >= 89.999 ? 0.0 : gap / Math.tan(Math.toRadians(elevationDeg));
    }

    /** How much of the clouds shows at a height in the sky (the sine of the angle above the horizon): none at 3.4 degrees, all above 15 (the pack's fade). */
    public static double cloudFade(double sinElevation) {
        return SunMath.clamp((sinElevation - 0.06) * 5.0, 0.0, 1.0);
    }

    /** How much the clouds take the colour of the horizon haze (0..0.6): the far ones are hazy, the ones overhead are not. */
    public static double cloudHaze(double sinElevation) {
        return 0.6 * (1.0 - SunMath.smoothstep(0.05, 0.45, sinElevation));
    }

    /**
     * The bright rim clouds get around the sun, 0..1: the closer the cloud is to the sun's direction, the more of the picture's white
     * shows. {@code cosToSun} is the cosine of the angle between the direction and the sun, {@code sunUp} is 0 when the sun is down.
     */
    public static double silverLining(double cosToSun, double sunUp) {
        double c = Math.max(0.0, cosToSun);
        return 0.9 * c * c * c * SunMath.clamp(sunUp, 0.0, 1.0);
    }

    /** 1 with the sun well above the horizon, 0 below it (the rim only shows by day). */
    public static double sunUp(double sunHeight) {
        return SunMath.smoothstep(-0.05, 0.25, sunHeight);
    }

    /**
     * Where the pictures start: the fraction of the player's position plus the wind, in picture units (0..1), so the numbers added to it
     * stay small and the clouds do not jitter far from the world's centre. {@code out[0]}, {@code out[1]} get the fraction of u and v.
     */
    public static void picturePhase(double playerX, double playerZ, double seconds, double[] out) {
        // a cloud that drifts east by w blocks is found at the place w blocks west of where it was, hence the minus
        double u = (playerX - WIND_X * seconds) / CloudField.TILE_BLOCKS;
        double v = (playerZ - WIND_Z * seconds) / CloudField.TILE_BLOCKS;
        out[0] = u - Math.floor(u);
        out[1] = v - Math.floor(v);
    }
}
