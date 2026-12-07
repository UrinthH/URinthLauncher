package net.kdt.pojavlaunch.home;

/**
 * Decides how the hero photo is cropped. The photo is wider than the card, so some of it is cut off. The
 * logo and its tagline sit in the middle left of the picture, with sky above them, so the crop is taken
 * from the top. How much depends on the card's shape: the logo must not be cut, and the tagline should
 * end above the Play controls at the bottom. All sizes are in the same unit (pixels).
 */
public final class HeroCrop {
    /** Where the logo block starts and ends, as fractions of the bundled photo's height. */
    public static final float LOGO_TOP = 0.33f;
    public static final float LOGO_BOTTOM = 0.64f;

    private HeroCrop() {}

    /** The scale that makes the image cover the card. */
    public static float scale(float viewWidth, float viewHeight, float imageWidth, float imageHeight) {
        return Math.max(viewWidth / imageWidth, viewHeight / imageHeight);
    }

    /**
     * How far down the scaled image the top of the card sits (0 or more). {@code marginTop} is the space wanted
     * above the logo; {@code controlsHeight} is the strip at the bottom of the card that the controls cover.
     * When both cannot be met, keeping the logo whole wins.
     */
    public static float top(float viewHeight, float scaledHeight, float logoTop, float logoBottom,
                            float marginTop, float controlsHeight) {
        float cropRoom = Math.max(0f, scaledHeight - viewHeight);
        if (cropRoom == 0f) return 0f;
        float lowest = logoBottom * scaledHeight + controlsHeight - viewHeight;
        float highest = logoTop * scaledHeight - marginTop;
        float wanted = lowest <= highest ? (lowest + highest) / 2f : highest;
        return Math.max(0f, Math.min(cropRoom, wanted));
    }
}
