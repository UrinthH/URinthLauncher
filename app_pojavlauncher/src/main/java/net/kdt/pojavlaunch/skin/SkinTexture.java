package net.kdt.pojavlaunch.skin;

/**
 * A Minecraft skin as raw ARGB pixels: 64 pixels wide per unit of scale, either 64x64 or the old 64x32 layout,
 * plus the arm model it was made for.
 */
public final class SkinTexture {
    private static final int LARGEST = 1024;

    public final int[] pixels;
    public final int width;
    public final int height;
    /** True when the skin was made for the slim (3 pixel) arms. */
    public final boolean slim;

    private SkinTexture(int[] pixels, int width, int height, boolean slim) {
        this.pixels = pixels;
        this.width = width;
        this.height = height;
        this.slim = slim;
    }

    /** Wraps decoded pixels, or returns null when the picture is not the size of a skin. */
    public static SkinTexture of(int[] pixels, int width, int height) {
        if (pixels == null || !isSkinSize(width, height) || pixels.length < width * height) return null;
        return new SkinTexture(pixels, width, height, inferSlim(pixels, width, height));
    }

    public static boolean isSkinSize(int width, int height) {
        return width >= 64 && width <= LARGEST && width % 64 == 0 && (height == width || height * 2 == width);
    }

    /** How many pixels of this picture make one skin pixel (1 for 64 wide, 2 for the 128 wide HD skins). */
    public int scale() {
        return width / 64;
    }

    /** The old 64x32 layout: no second layer, and the left arm and leg reuse the right ones. */
    public boolean legacy() {
        return height * 2 == width;
    }

    /**
     * A slim skin leaves the fourth column of each arm empty. The picture alone cannot say for certain, so this
     * is the usual check: all four of those areas contain transparent pixels. Old skins never are slim.
     */
    static boolean inferSlim(int[] pixels, int width, int height) {
        if (height * 2 == width) return false;
        int s = width / 64;
        return hasTransparency(pixels, width, 50 * s, 16 * s, 2 * s, 4 * s)
                && hasTransparency(pixels, width, 54 * s, 20 * s, 2 * s, 12 * s)
                && hasTransparency(pixels, width, 42 * s, 48 * s, 2 * s, 4 * s)
                && hasTransparency(pixels, width, 46 * s, 52 * s, 2 * s, 12 * s);
    }

    private static boolean hasTransparency(int[] pixels, int width, int x, int y, int w, int h) {
        for (int j = y; j < y + h; j++) {
            for (int i = x; i < x + w; i++) {
                if ((pixels[j * width + i] >>> 24) < 255) return true;
            }
        }
        return false;
    }
}
