package net.kdt.pojavlaunch.skin;

import java.util.ArrayList;
import java.util.List;

/**
 * The geometry of the Minecraft player model, or of a flat picture card, as quads that SkinRenderer draws.
 *
 * Model space: one unit is one skin pixel, +x is to the right of a viewer who faces the front of the player, +y is
 * up with the feet at y = 0, and +z points toward that viewer. Each face lists its four corners in the order
 * top-left, top-right, bottom-right, bottom-left as the face looks from outside, together with the same four
 * corners in skin pixels, so a texture is never mirrored.
 */
public final class SkinModel {
    public static final int NO_PART = -1;
    public static final int PART_HEAD = 0;
    public static final int PART_BODY = 1;
    public static final int PART_RIGHT_ARM = 2;
    public static final int PART_LEFT_ARM = 3;
    public static final int PART_RIGHT_LEG = 4;
    public static final int PART_LEFT_LEG = 5;

    /** One quad of the model. */
    public static final class Face {
        /** Four corners, x y z each. */
        public final float[] corners;
        /** The four corners in texture pixels, u v each. */
        public final float[] uv;
        /** Outward direction of the face. */
        public final float nx, ny, nz;
        public final int part;
        /** The second layer (hat, jacket, sleeves, pants), or a picture with its own transparency. */
        public final boolean overlay;
        /** Drawn without light and shade. */
        public final boolean flat;

        Face(float[] corners, float[] uv, float nx, float ny, float nz, int part, boolean overlay, boolean flat) {
            this.corners = corners;
            this.uv = uv;
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            this.part = part;
            this.overlay = overlay;
            this.flat = flat;
        }
    }

    /** Base layer faces first, then the overlay faces. */
    public final Face[] faces;
    public final int baseCount;
    /** The model height that is level with the middle of the picture. */
    public final float centerY;
    /** How much of the picture the model should fill, in model units. */
    public final float fitWidth;
    public final float fitHeight;
    /** Radius of the shadow on the floor (y = 0), in model units. */
    public final float shadowRadius;

    private SkinModel(List<Face> list, int baseCount, float centerY, float fitWidth, float fitHeight, float shadowRadius) {
        this.faces = list.toArray(new Face[0]);
        this.baseCount = baseCount;
        this.centerY = centerY;
        this.fitWidth = fitWidth;
        this.fitHeight = fitHeight;
        this.shadowRadius = shadowRadius;
    }

    /** Height of the hip and shoulder joints that the arms and legs swing around. */
    public static float pivotY(int part) {
        return part == PART_RIGHT_ARM || part == PART_LEFT_ARM ? 22f : 12f;
    }

    /** Which way a part swings when the player walks: arms and legs on the same side go opposite ways. */
    public static float swingDirection(int part) {
        switch (part) {
            case PART_RIGHT_ARM:
            case PART_LEFT_LEG:
                return 1f;
            case PART_LEFT_ARM:
            case PART_RIGHT_LEG:
                return -1f;
            default:
                return 0f;
        }
    }

    public static SkinModel of(SkinTexture skin) {
        int s = skin.scale();
        boolean legacy = skin.legacy();
        float arm = skin.slim ? 3f : 4f;
        List<Face> list = new ArrayList<>();

        // Base layer
        box(list, SkinModel.PART_HEAD, false, -4, 24, -4, 4, 32, 4, 0, 0, 8, 8, 8, s, false);
        box(list, PART_BODY, false, -4, 12, -2, 4, 24, 2, 16, 16, 8, 12, 4, s, false);
        box(list, PART_RIGHT_ARM, false, -4 - arm, 12, -2, -4, 24, 2, 40, 16, (int) arm, 12, 4, s, false);
        if (legacy) box(list, PART_LEFT_ARM, false, 4, 12, -2, 4 + arm, 24, 2, 40, 16, (int) arm, 12, 4, s, true);
        else box(list, PART_LEFT_ARM, false, 4, 12, -2, 4 + arm, 24, 2, 32, 48, (int) arm, 12, 4, s, false);
        box(list, PART_RIGHT_LEG, false, -4, 0, -2, 0, 12, 2, 0, 16, 4, 12, 4, s, false);
        if (legacy) box(list, PART_LEFT_LEG, false, 0, 0, -2, 4, 12, 2, 0, 16, 4, 12, 4, s, true);
        else box(list, PART_LEFT_LEG, false, 0, 0, -2, 4, 12, 2, 16, 48, 4, 12, 4, s, false);
        int base = list.size();

        // Second layer, a little larger than the first. Old skins only have the hat.
        box(list, PART_HEAD, true, -4.5f, 23.5f, -4.5f, 4.5f, 32.5f, 4.5f, 32, 0, 8, 8, 8, s, false);
        if (!legacy) {
            box(list, PART_BODY, true, -4.25f, 11.75f, -2.25f, 4.25f, 24.25f, 2.25f, 16, 32, 8, 12, 4, s, false);
            box(list, PART_RIGHT_ARM, true, -4 - arm - 0.25f, 11.75f, -2.25f, -3.75f, 24.25f, 2.25f,
                    40, 32, (int) arm, 12, 4, s, false);
            box(list, PART_LEFT_ARM, true, 3.75f, 11.75f, -2.25f, 4 + arm + 0.25f, 24.25f, 2.25f,
                    48, 48, (int) arm, 12, 4, s, false);
            box(list, PART_RIGHT_LEG, true, -4.25f, -0.25f, -2.25f, 0.25f, 12.25f, 2.25f, 0, 32, 4, 12, 4, s, false);
            box(list, PART_LEFT_LEG, true, -0.25f, -0.25f, -2.25f, 4.25f, 12.25f, 2.25f, 0, 48, 4, 12, 4, s, false);
        }
        return new SkinModel(list, base, 16f, 26f, 41f, 8f);
    }

    /** A flat picture, a square 24 units wide hovering above the floor, for accounts that have no skin to show. */
    public static SkinModel card(int textureWidth, int textureHeight) {
        float half = 12f;
        float lift = 17f;
        List<Face> list = new ArrayList<>();
        list.add(new Face(
                new float[] {-half, lift + half, 0, half, lift + half, 0, half, lift - half, 0, -half, lift - half, 0},
                new float[] {0, 0, textureWidth, 0, textureWidth, textureHeight, 0, textureHeight},
                0, 0, 1, NO_PART, true, true));
        return new SkinModel(list, 0, 14f, 30f, 38f, 8f);
    }

    private static void box(List<Face> into, int part, boolean overlay,
                            float x0, float y0, float z0, float x1, float y1, float z1,
                            int u, int v, int w, int h, int d, int scale, boolean mirror) {
        // front (toward +z)
        add(into, part, overlay, new float[] {x0, y1, z1, x1, y1, z1, x1, y0, z1, x0, y0, z1}, 0, 0, 1,
                region(u + d, v + d, w, h, scale, mirror));
        // back
        add(into, part, overlay, new float[] {x1, y1, z0, x0, y1, z0, x0, y0, z0, x1, y0, z0}, 0, 0, -1,
                region(u + 2 * d + w, v + d, w, h, scale, mirror));
        // the player's right side (toward -x); a mirrored box takes the opposite side of the picture
        add(into, part, overlay, new float[] {x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0}, -1, 0, 0,
                region(mirror ? u + d + w : u, v + d, d, h, scale, mirror));
        // the player's left side (toward +x)
        add(into, part, overlay, new float[] {x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1}, 1, 0, 0,
                region(mirror ? u : u + d + w, v + d, d, h, scale, mirror));
        // top: its upper edge is the back of the box
        add(into, part, overlay, new float[] {x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1}, 0, 1, 0,
                region(u + d, v, w, d, scale, mirror));
        // bottom: its upper edge is the front of the box
        add(into, part, overlay, new float[] {x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0}, 0, -1, 0,
                region(u + d + w, v, w, d, scale, mirror));
    }

    private static void add(List<Face> into, int part, boolean overlay, float[] corners,
                            float nx, float ny, float nz, float[] uv) {
        into.add(new Face(corners, uv, nx, ny, nz, part, overlay, false));
    }

    /** The four corners (top-left, top-right, bottom-right, bottom-left) of a rectangle of the skin picture. */
    static float[] region(int u, int v, int w, int h, int scale, boolean flip) {
        float l = u * scale, t = v * scale, r = (u + w) * scale, b = (v + h) * scale;
        return flip ? new float[] {r, t, l, t, l, b, r, b} : new float[] {l, t, r, t, r, b, l, b};
    }
}
