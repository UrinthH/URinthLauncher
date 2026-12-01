package dev.urinth.sunflare;

import org.joml.Matrix4f;

/**
 * Gives a cloud draw call a camera that reaches far enough (the far plane half of Cloud Fix). Both cloud mixins, the one on Sodium's
 * clouds and the one on the game's own, call this with the projection matrix they were handed. The arithmetic is {@link CloudFar}'s.
 */
public final class CloudReach {
    private CloudReach() {}

    /**
     * The projection with a far plane of at least {@link CloudFar#REACH} blocks, as a copy; the game's own matrix is never changed.
     * The same object comes back when Cloud Fix is off, when the matrix is not an ordinary perspective projection (which also covers
     * being handed the wrong one of the two matrices) or when the camera reaches that far already.
     */
    public static Matrix4f widen(Matrix4f projection) {
        if (projection == null || !CloudFar.enabled()) return projection;
        float m22 = projection.m22();
        float m32 = projection.m32();
        if (!CloudFar.isPerspective(m22, projection.m23(), m32, projection.m33())) return projection;
        float far = CloudFar.farOf(m22, m32);
        float wanted = CloudFar.farFor(far);
        String line = CloudFar.report(far, wanted);
        if (line != null) SunFlareMod.note(line);
        if (!(wanted > far)) return projection;
        float near = CloudFar.nearOf(m22, m32);
        return new Matrix4f(projection).m22(CloudFar.m22For(near, wanted)).m32(CloudFar.m32For(near, wanted));
    }
}
