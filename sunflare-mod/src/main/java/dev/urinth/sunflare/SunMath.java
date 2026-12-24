package dev.urinth.sunflare;

/**
 * Where is the sun on the screen? Plain maths, no Minecraft classes, so it can be unit tested.
 *
 * Minecraft moves the sun on a fixed east-west arc, so its screen position follows from the time of day and the
 * camera rotation alone. No depth buffer is read, which keeps the cost close to zero on a phone GPU.
 */
public final class SunMath {
    private SunMath() {}

    /** The vanilla "sky angle" (0..1, 0 = noon, 0.5 = midnight) for a world day time in ticks. */
    public static double skyAngle(long dayTime) {
        double d = frac(dayTime / 24000.0 - 0.25);
        double e = 0.5 - Math.cos(d * Math.PI) / 2.0;
        return (d * 2.0 + e) / 3.0;
    }

    /**
     * Unit vector from the player to the sun in world space (x east, y up, z south). It follows the tilt of the sun path
     * the sky was drawn with ({@link SunPath#applied}), which is 0 (the game's own east-west path) unless the Sun Angle setting is on.
     */
    public static void sunDirection(long dayTime, double[] out) {
        SunPath.direction(dayTime, SunPath.applied(), out);
    }

    /**
     * Projects a world direction to screen space for a camera with the given Minecraft yaw/pitch (degrees).
     *
     * @param out receives {u, v} in 0..1 with v pointing up, like the shader pack's texcoord
     * @return false when the direction is behind the camera
     */
    public static boolean project(double[] dir, double yawDeg, double pitchDeg, double fovDeg, double aspect, double[] out) {
        return projectWide(dir, yawDeg, pitchDeg, fovDeg, aspect, out) >= 0.05;
    }

    /**
     * Like {@link #project}, but the answer is also given for directions well outside the screen (u or v below 0 or above 1).
     *
     * @return how much the direction points along the view direction (1 = straight ahead, 0 = to the side, negative = behind).
     *         u and v are only meaningful when this is at least 0.05; otherwise they are set to the screen centre.
     */
    public static double projectWide(double[] dir, double yawDeg, double pitchDeg, double fovDeg, double aspect, double[] out) {
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        double fx = -Math.sin(yaw) * Math.cos(pitch);
        double fy = -Math.sin(pitch);
        double fz = Math.cos(yaw) * Math.cos(pitch);
        double lx = Math.cos(yaw);
        double lz = Math.sin(yaw);
        // up = forward x left, left has no y part
        double ux = fy * lz;
        double uy = fz * lx - fx * lz;
        double uz = -fy * lx;

        double forward = dir[0] * fx + dir[1] * fy + dir[2] * fz;
        if (forward < 0.05) {
            out[0] = 0.5;
            out[1] = 0.5;
            return forward;
        }
        double left = dir[0] * lx + dir[2] * lz;
        double up = dir[0] * ux + dir[1] * uy + dir[2] * uz;

        double t = Math.tan(Math.toRadians(fovDeg) / 2.0);
        double ndcX = -left / (forward * t * aspect);
        double ndcY = up / (forward * t);
        out[0] = ndcX * 0.5 + 0.5;
        out[1] = ndcY * 0.5 + 0.5;
        return forward;
    }

    /**
     * How strongly a glow around the sun still shows when the sun is at (u, v): 1 anywhere on the screen, then fading to 0 as the
     * sun gets further outside it (0.7 of a screen away). Bright light just out of frame still washes into the picture.
     */
    public static double glowReach(double u, double v) {
        double ox = Math.max(0.0, Math.max(-u, u - 1.0));
        double oy = Math.max(0.0, Math.max(-v, v - 1.0));
        return 1.0 - smoothstep(0.0, 0.7, Math.hypot(ox, oy));
    }

    /** The pack's "night" (0 = day, 1 = night) for a world day time, as in its shaders.properties. */
    public static double nightFactor(long dayTime) {
        double worldTime = Math.floorMod(dayTime, 24000L);
        double ticks = Math.abs(((worldTime / 1000.0 + 6.0) % 24.0) - 12.0);
        return clamp(ticks - 6.7, 0.0, 1.0);
    }

    /** The shader fades the flare out in the last 20% towards any screen edge. */
    public static double edgeFade(double u, double v) {
        double shortest = Math.min(Math.min(u, 1.0 - u), Math.min(v, 1.0 - v));
        return smoothstep(0.0, 0.2, clamp(shortest, 0.0, 0.2));
    }

    public static double smoothstep(double e0, double e1, double x) {
        double t = clamp((x - e0) / (e1 - e0), 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    public static double clamp(double x, double lo, double hi) {
        return x < lo ? lo : (x > hi ? hi : x);
    }

    private static double frac(double x) {
        return x - Math.floor(x);
    }
}
