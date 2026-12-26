package dev.urinth.sunflare;

/**
 * A cloud noise field ({@link CloudField}) and its blurred, smaller copies (a mip pyramid), read smoothly at any point and any blur.
 * Reading a blurred copy where a spot of the sky is far away or seen from a long step keeps the clouds soft instead of grainy, which
 * is what a shader gets for free from a texture unit. The field repeats in every direction, so any position can be asked for. Plain
 * Java, no Minecraft classes. Not thread safe: one thread loads it and reads it.
 */
public final class CloudSampler {
    /** Levels in the pyramid: the field itself, then half the size, a quarter, and so on. */
    public static final int LEVELS = 6;

    private final int size;
    private final float[][] level = new float[LEVELS][];
    private final int[] width = new int[LEVELS];

    /** @param size width and height of the field in values, a power of two of at least {@code 2^(LEVELS-1)} */
    public CloudSampler(int size) {
        if (Integer.bitCount(size) != 1 || size < (1 << (LEVELS - 1))) throw new IllegalArgumentException("size must be a power of two of at least " + (1 << (LEVELS - 1)));
        this.size = size;
        int n = size;
        for (int l = 0; l < LEVELS; l++) {
            width[l] = n;
            level[l] = new float[n * n];
            n >>= 1;
        }
    }

    public int size() {
        return size;
    }

    /** Takes the values of a field (row after row, {@code size} x {@code size}) and makes the blurred copies. */
    public void load(float[] field) {
        if (field.length != size * size) throw new IllegalArgumentException("wrong field size");
        System.arraycopy(field, 0, level[0], 0, field.length);
        for (int l = 1; l < LEVELS; l++) {
            float[] from = level[l - 1];
            float[] to = level[l];
            int n = width[l];
            int fromWidth = width[l - 1];
            for (int y = 0; y < n; y++) {
                int a = (2 * y) * fromWidth;
                int b = a + fromWidth;
                for (int x = 0; x < n; x++) {
                    int i = 2 * x;
                    to[y * n + x] = 0.25f * (from[a + i] + from[a + i + 1] + from[b + i] + from[b + i + 1]);
                }
            }
        }
    }

    /** The value at one level, the whole picture being 1 x 1 (so {@code u} and {@code v} repeat every 1), blended between the four nearest values. */
    private float bilinear(int l, float u, float v) {
        float[] a = level[l];
        int n = width[l];
        int m = n - 1;
        float x = u * n - 0.5f;
        float y = v * n - 0.5f;
        int x0 = (int) x;
        if (x < x0) x0--;
        int y0 = (int) y;
        if (y < y0) y0--;
        float fx = x - x0;
        float fy = y - y0;
        int ya = (y0 & m) * n;
        int yb = ((y0 + 1) & m) * n;
        int xa = x0 & m;
        int xb = (x0 + 1) & m;
        float p = a[ya + xa];
        float q = a[ya + xb];
        float r = a[yb + xa];
        float s = a[yb + xb];
        float top = p + (q - p) * fx;
        float bottom = r + (s - r) * fx;
        return top + (bottom - top) * fy;
    }

    /**
     * The field at ({@code u}, {@code v}) as seen through a blur of {@code lod} levels: 0 is the sharp field, 1 the half size copy,
     * 1.5 halfway between that and the quarter size one, and so on. {@code u} and {@code v} should stay below a few thousand.
     */
    public float sample(float u, float v, float lod) {
        if (!(lod > 0.03f)) return bilinear(0, u, v);
        if (lod >= LEVELS - 1) return bilinear(LEVELS - 1, u, v);
        int l = (int) lod;
        float f = lod - l;
        float a = bilinear(l, u, v);
        if (f < 0.04f) return a;
        float b = bilinear(l + 1, u, v);
        return a + (b - a) * f;
    }
}
