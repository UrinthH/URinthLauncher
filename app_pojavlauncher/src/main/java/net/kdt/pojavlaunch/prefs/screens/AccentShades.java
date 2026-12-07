package net.kdt.pojavlaunch.prefs.screens;

/**
 * The three shades the home screen derives from the accent colour chosen in Settings, so every accent
 * stays readable: a button fill that carries white text, a pale tint for selected backgrounds, and a
 * dark shade for text and icons that sit on that tint. Plain colour arithmetic, unit-tested for all
 * the accents.
 */
public final class AccentShades {
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;
    /** WCAG contrast for normal-size text. */
    private static final double READABLE = 4.5;
    /** Each darkening step moves the colour this far towards black. */
    private static final float STEP = 0.06f;
    private static final int MAX_STEPS = 30;

    private AccentShades() {}

    /** The accent, darkened until white text on it reads at 4.5:1. */
    public static int fill(int accent) {
        int color = accent;
        for (int i = 0; i < MAX_STEPS && SettingsStyle.contrast(WHITE, color) < READABLE; i++) {
            color = SettingsStyle.mix(color, BLACK, STEP);
        }
        return color;
    }

    /** A pale background: 12% accent on white. */
    public static int tint(int accent) {
        return SettingsStyle.mix(WHITE, accent, 0.12f);
    }

    /** The accent, darkened until it reads at 4.5:1 on {@link #tint}. */
    public static int text(int accent) {
        int background = tint(accent);
        int color = accent;
        for (int i = 0; i < MAX_STEPS && SettingsStyle.contrast(color, background) < READABLE; i++) {
            color = SettingsStyle.mix(color, BLACK, STEP);
        }
        return color;
    }
}
