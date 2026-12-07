package net.kdt.pojavlaunch.fragments;

import android.view.View;
import android.view.animation.DecelerateInterpolator;

import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.prefs.screens.SettingsStyle;

/**
 * The launcher's motion rules in one place. Screens appear with a short fade and rise, one part after
 * another, and pressed controls sink slightly (urinth_card_press). Nothing loops or runs in the
 * background, and everything here is skipped when "Reduce motion" is on in Settings.
 */
public final class UrinthMotion {
    public static final long ENTER_MS = 260L;
    public static final long STAGGER_MS = 45L;
    public static final int MAX_STAGGER_STEPS = 6;
    /** How long after the last part should have finished the views are forced into their final state. */
    private static final long SETTLE_MARGIN_MS = 400L;

    private UrinthMotion() {}

    /** How long part number {@code index} waits before it starts; the wait stops growing after a few parts. */
    public static long delayFor(int index) {
        return Math.min(Math.max(index, 0), MAX_STAGGER_STEPS) * STAGGER_MS;
    }

    /** When the last of {@code count} parts has finished, counted from the start of the first. */
    public static long totalFor(int count) {
        return delayFor(count - 1) + ENTER_MS;
    }

    /** Whether the player turned "Reduce motion" on under Settings > Appearance. */
    public static boolean reduced() {
        return SettingsStyle.reduceMotion(LauncherPreferences.DEFAULT_PREF);
    }

    /** Fades a part in while it moves from the given offset (in pixels) to its place. */
    public static void enter(View view, int index, float fromX, float fromY) {
        if (view == null) return;
        view.setAlpha(0f);
        view.setTranslationX(fromX);
        view.setTranslationY(fromY);
        view.animate()
                .alpha(1f)
                .translationX(0f)
                .translationY(0f)
                .setStartDelay(delayFor(index))
                .setDuration(ENTER_MS)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .start();
    }

    /**
     * A safety net for {@link #enter}: shortly after the entrance should have ended, puts the views in their
     * final state. A part can then never stay invisible, whatever happened to its animation.
     */
    public static void settleAfter(View anchor, int count, View... views) {
        anchor.postDelayed(() -> {
            for (View view : views) {
                if (view == null) continue;
                view.animate().cancel();
                view.setAlpha(1f);
                view.setTranslationX(0f);
                view.setTranslationY(0f);
            }
        }, totalFor(count) + SETTLE_MARGIN_MS);
    }

    /** Removes the sink-on-press animation from these controls (used when "Reduce motion" is on). */
    public static void removePressFeedback(View... views) {
        for (View view : views) {
            if (view != null) view.setStateListAnimator(null);
        }
    }
}
