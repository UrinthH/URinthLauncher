package net.kdt.pojavlaunch.skin;

import java.util.Arrays;

/**
 * Draws a SkinModel into an ARGB pixel array with a depth buffer and perspective-correct texture mapping, so it
 * needs no OpenGL and gives the same picture on every device. Textures are sampled without smoothing to keep the
 * pixel-art look; the caller can draw the result smaller to soften the edges.
 *
 * The same instance can be reused for every frame: it keeps its work arrays and does not allocate while drawing.
 */
public final class SkinRenderer {
    /** Distance of the camera from the middle of the model, in model units. */
    public static final float CAMERA = 70f;
    private static final float LIGHT_X = -0.35f, LIGHT_Y = 0.55f, LIGHT_Z = 0.75f;
    private static final float EDGE = -1e-4f;
    private static final int SHADOW_RGB = 0x101828;

    private final float[] sx = new float[4];
    private final float[] sy = new float[4];
    private final float[] iz = new float[4];
    private final float[] pc = new float[6];
    private final float[] ps = new float[6];
    private final float lightLength = (float) Math.sqrt(LIGHT_X * LIGHT_X + LIGHT_Y * LIGHT_Y + LIGHT_Z * LIGHT_Z);

    private float cosYaw, sinYaw, cosPitch, sinPitch;
    private int[] texture;
    private int textureWidth, textureHeight;
    private int[] out;
    private float[] depth;
    private int width, height;

    /**
     * @param yaw   turn around the vertical axis in degrees; 0 shows the front, 90 shows the player's right side
     * @param pitch tilt in degrees; positive looks down on the player
     * @param swing how far the arms and legs swing, in degrees
     * @param lift  moves the model up in model units
     * @param out   width * height pixels, cleared here; pixels that nothing covers stay fully transparent
     * @param depth width * height floats of scratch space
     */
    public void render(SkinModel model, int[] texture, int textureWidth, int textureHeight,
                       float yaw, float pitch, float swing, float lift,
                       int[] out, float[] depth, int width, int height) {
        this.texture = texture;
        this.textureWidth = textureWidth;
        this.textureHeight = textureHeight;
        this.out = out;
        this.depth = depth;
        this.width = width;
        this.height = height;
        Arrays.fill(out, 0, width * height, 0);
        Arrays.fill(depth, 0, width * height, 0f);

        double yawRad = Math.toRadians(yaw), pitchRad = Math.toRadians(pitch);
        cosYaw = (float) Math.cos(yawRad);
        sinYaw = (float) Math.sin(yawRad);
        cosPitch = (float) Math.cos(pitchRad);
        sinPitch = (float) Math.sin(pitchRad);
        for (int part = 0; part < 6; part++) {
            double a = Math.toRadians(swing * SkinModel.swingDirection(part));
            pc[part] = (float) Math.cos(a);
            ps[part] = (float) Math.sin(a);
        }

        float unit = Math.min(height / model.fitHeight, width / model.fitWidth);
        float focal = unit * CAMERA;
        drawShadow(model, unit, lift);
        for (int pass = 0; pass < 2; pass++) {
            int from = pass == 0 ? 0 : model.baseCount;
            int to = pass == 0 ? model.baseCount : model.faces.length;
            for (int i = from; i < to; i++) drawFace(model, model.faces[i], focal, lift);
        }
    }

    /** Where a point of the model lands in the picture; used by tests and to place the shadow. */
    public void project(SkinModel model, float x, float y, float z, float lift, float[] result) {
        float unit = Math.min(height / model.fitHeight, width / model.fitWidth);
        float focal = unit * CAMERA;
        float yy = y - model.centerY;
        float x1 = x * cosYaw + z * sinYaw;
        float z1 = -x * sinYaw + z * cosYaw;
        float y2 = yy * cosPitch - z1 * sinPitch + lift;
        float z2 = yy * sinPitch + z1 * cosPitch;
        float k = focal / (CAMERA - z2);
        result[0] = width / 2f + x1 * k;
        result[1] = height / 2f - y2 * k;
    }

    private void drawShadow(SkinModel model, float unit, float lift) {
        float[] p = new float[2];
        project(model, 0, 0, 0, lift * 0f, p);
        float rx = model.shadowRadius * unit;
        float ry = rx * (0.26f + 0.5f * Math.abs(sinPitch));
        int x0 = Math.max(0, (int) (p[0] - rx)), x1 = Math.min(width - 1, (int) (p[0] + rx) + 1);
        int y0 = Math.max(0, (int) (p[1] - ry)), y1 = Math.min(height - 1, (int) (p[1] + ry) + 1);
        for (int y = y0; y <= y1; y++) {
            float dy = (y + 0.5f - p[1]) / ry;
            for (int x = x0; x <= x1; x++) {
                float dx = (x + 0.5f - p[0]) / rx;
                float d = dx * dx + dy * dy;
                if (d >= 1f) continue;
                float f = 1f - d;
                int a = (int) (64f * f * f);
                if (a > 0) out[y * width + x] = (a << 24) | SHADOW_RGB;
            }
        }
    }

    private void drawFace(SkinModel model, SkinModel.Face face, float focal, float lift) {
        float cx = width / 2f, cy = height / 2f;
        for (int i = 0; i < 4; i++) {
            float x = face.corners[i * 3], y = face.corners[i * 3 + 1], z = face.corners[i * 3 + 2];
            if (face.part >= 0) {
                float py = SkinModel.pivotY(face.part);
                float c = pc[face.part], s = ps[face.part];
                float dy = y - py;
                float ny = py + dy * c - z * s;
                z = dy * s + z * c;
                y = ny;
            }
            y -= model.centerY;
            float x1 = x * cosYaw + z * sinYaw;
            float z1 = -x * sinYaw + z * cosYaw;
            float y2 = y * cosPitch - z1 * sinPitch + lift;
            float z2 = y * sinPitch + z1 * cosPitch;
            float zc = CAMERA - z2;
            if (zc < 1f) return;
            float k = focal / zc;
            sx[i] = cx + x1 * k;
            sy[i] = cy - y2 * k;
            iz[i] = 1f / zc;
        }
        // Faces that look away from the camera run counter-clockwise on the screen.
        float area = 0;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            area += sx[i] * sy[j] - sx[j] * sy[i];
        }
        if (area <= 0f) return;

        int shade = 256;
        if (!face.flat) {
            float nx = face.nx, ny = face.ny, nz = face.nz;
            if (face.part >= 0) {
                float c = pc[face.part], s = ps[face.part];
                float rotY = ny * c - nz * s;
                nz = ny * s + nz * c;
                ny = rotY;
            }
            float nx1 = nx * cosYaw + nz * sinYaw;
            float nz1 = -nx * sinYaw + nz * cosYaw;
            float ny2 = ny * cosPitch - nz1 * sinPitch;
            float nz2 = ny * sinPitch + nz1 * cosPitch;
            float lit = (nx1 * LIGHT_X + ny2 * LIGHT_Y + nz2 * LIGHT_Z) / lightLength;
            shade = (int) (256f * (0.6f + 0.4f * Math.max(0f, lit)));
        }
        triangle(face, 0, 1, 2, shade);
        triangle(face, 0, 2, 3, shade);
    }

    private void triangle(SkinModel.Face face, int a, int b, int c, int shade) {
        float x0 = sx[a], y0 = sy[a], x1 = sx[b], y1 = sy[b], x2 = sx[c], y2 = sy[c];
        float area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0);
        if (area <= 0f) return;
        float inv = 1f / area;
        float iz0 = iz[a], iz1 = iz[b], iz2 = iz[c];
        float u0 = face.uv[a * 2] * iz0, v0 = face.uv[a * 2 + 1] * iz0;
        float u1 = face.uv[b * 2] * iz1, v1 = face.uv[b * 2 + 1] * iz1;
        float u2 = face.uv[c * 2] * iz2, v2 = face.uv[c * 2 + 1] * iz2;
        int minX = Math.max(0, (int) Math.floor(Math.min(x0, Math.min(x1, x2))));
        int maxX = Math.min(width - 1, (int) Math.ceil(Math.max(x0, Math.max(x1, x2))));
        int minY = Math.max(0, (int) Math.floor(Math.min(y0, Math.min(y1, y2))));
        int maxY = Math.min(height - 1, (int) Math.ceil(Math.max(y0, Math.max(y1, y2))));
        boolean blend = face.overlay;
        for (int y = minY; y <= maxY; y++) {
            float py = y + 0.5f;
            for (int x = minX; x <= maxX; x++) {
                float px = x + 0.5f;
                float w0 = ((x1 - px) * (y2 - py) - (x2 - px) * (y1 - py)) * inv;
                float w1 = ((x2 - px) * (y0 - py) - (x0 - px) * (y2 - py)) * inv;
                float w2 = 1f - w0 - w1;
                if (w0 < EDGE || w1 < EDGE || w2 < EDGE) continue;
                float z = w0 * iz0 + w1 * iz1 + w2 * iz2;
                int index = y * width + x;
                if (z <= depth[index]) continue;
                float back = 1f / z;
                int tx = (int) ((w0 * u0 + w1 * u1 + w2 * u2) * back);
                int ty = (int) ((w0 * v0 + w1 * v1 + w2 * v2) * back);
                if (tx < 0) tx = 0; else if (tx >= textureWidth) tx = textureWidth - 1;
                if (ty < 0) ty = 0; else if (ty >= textureHeight) ty = textureHeight - 1;
                int texel = texture[ty * textureWidth + tx];
                int alpha = blend ? texel >>> 24 : 255;
                if (alpha < 8) continue;
                int r = ((texel >> 16) & 255) * shade >> 8;
                int g = ((texel >> 8) & 255) * shade >> 8;
                int bl = (texel & 255) * shade >> 8;
                if (r > 255) r = 255;
                if (g > 255) g = 255;
                if (bl > 255) bl = 255;
                depth[index] = z;
                out[index] = alpha >= 250 ? 0xFF000000 | r << 16 | g << 8 | bl : over(out[index], alpha, r, g, bl);
            }
        }
    }

    /** A partly transparent source colour over whatever is already there (ARGB, not premultiplied). */
    private static int over(int below, int alpha, int r, int g, int b) {
        int da = below >>> 24;
        if (da == 0) return alpha << 24 | r << 16 | g << 8 | b;
        int keep = da * (255 - alpha) / 255;
        int total = alpha + keep;
        int br = (below >> 16) & 255, bg = (below >> 8) & 255, bb = below & 255;
        int or = (r * alpha + br * keep) / total;
        int og = (g * alpha + bg * keep) / total;
        int ob = (b * alpha + bb * keep) / total;
        return total << 24 | or << 16 | og << 8 | ob;
    }
}
