package net.kdt.pojavlaunch.fragments;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import net.kdt.pojavlaunch.home.HeroCrop;
import net.kdt.pojavlaunch.prefs.screens.AccentShades;

import git.artdeell.mojo.R;

/**
 * Colours the accent parts of the home screen with the accent chosen in Settings. The layout files
 * already carry the default (emerald) accent, so if anything in here fails the screen still looks right;
 * this only re-tints. It also holds the two layout rules that XML cannot express: how the hero photo is
 * cropped, and how long the installation button's text may be.
 */
final class UrinthHomeTheme {
    private static final String TAG = "UrinthHomeTheme";
    private static final int RIPPLE = 0x14101828;
    private static final int[] NAV_IDS = {R.id.urinth_nav_home, R.id.urinth_nav_news,
            R.id.urinth_nav_installations, R.id.urinth_nav_settings};
    private static final int[] CHIP_IDS = {R.id.urinth_perf_icon, R.id.urinth_installations_chip,
            R.id.urinth_skin_icon};
    /** The small labels in a card header (the number of installations, the account type on the skin card). */
    private static final int[] LABEL_IDS = {R.id.urinth_installations_count, R.id.urinth_skin_kind};

    private UrinthHomeTheme() {}

    /** Re-tints the accent parts of the home screen. Never throws. */
    static void apply(View root, int accent) {
        try {
            applyUnchecked(root, accent);
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not apply the accent colour; the default one stays", error);
        }
    }

    private static void applyUnchecked(View root, int accent) {
        Context context = root.getContext();
        float d = density(context);
        int fill = AccentShades.fill(accent);
        int tint = AccentShades.tint(accent);
        int text = AccentShades.text(accent);
        int muted = color(context, R.color.urinth_text_muted);
        int secondary = color(context, R.color.urinth_text_secondary);
        int neutral = color(context, R.color.urinth_divider);
        int off = color(context, R.color.urinth_text_disabled);

        View play = root.findViewById(R.id.urinth_play);
        if (play != null) {
            play.setBackground(ripple(0x40FFFFFF, rounded(fill, 12 * d), 12 * d));
        }

        ColorStateList navText = selectedOr(text, secondary);
        ColorStateList navIcon = selectedOr(text, muted);
        for (int id : NAV_IDS) {
            View item = root.findViewById(id);
            if (item == null) continue;
            item.setBackground(navBackground(tint, d));
            if (item instanceof ViewGroup) {
                ViewGroup row = (ViewGroup) item;
                for (int i = 0; i < row.getChildCount(); i++) {
                    View child = row.getChildAt(i);
                    if (child instanceof ImageView) ((ImageView) child).setImageTintList(navIcon);
                    else if (child instanceof TextView) ((TextView) child).setTextColor(navText);
                }
            }
        }

        for (int id : CHIP_IDS) {
            View chip = root.findViewById(id);
            if (chip instanceof ImageView) chip((ImageView) chip, accent, d);
        }

        for (int id : LABEL_IDS) {
            View label = root.findViewById(id);
            if (label instanceof TextView) {
                label.setBackground(rounded(tint, 8 * d));
                ((TextView) label).setTextColor(text);
            }
        }
        View add = root.findViewById(R.id.urinth_installations_new);
        if (add instanceof TextView) ((TextView) add).setTextColor(text);

        View state = root.findViewById(R.id.urinth_perf_state);
        if (state instanceof TextView) {
            TextView label = (TextView) state;
            label.setBackground(selectedBackground(rounded(tint, 20 * d), rounded(neutral, 20 * d)));
            label.setTextColor(selectedOr(text, muted));
            label.setCompoundDrawablesRelativeWithIntrinsicBounds(dot(accent, off, d), null, null, null);
        }
        View dot = root.findViewById(R.id.urinth_status_dot);
        if (dot != null) dot.setBackground(dot(accent, off, d));
    }

    /** Tints a header or list icon and the square behind it. */
    static void chip(ImageView view, int accent, float density) {
        view.setBackground(rounded(AccentShades.tint(accent), 8 * density));
        view.setImageTintList(ColorStateList.valueOf(AccentShades.text(accent)));
    }

    /** The "New installation" tile: a dashed outline in the accent colour, with a light ripple. */
    static Drawable newTile(Context context, int accent) {
        float d = density(context);
        GradientDrawable outline = new GradientDrawable();
        outline.setColor(Color.TRANSPARENT);
        outline.setCornerRadius(12 * d);
        outline.setStroke(Math.round(1.5f * d), (accent & 0x00FFFFFF) | 0x99000000, 6 * d, 4 * d);
        return ripple(RIPPLE, outline, 12 * d);
    }

    /** One row of a dialog list; the current choice gets the accent tint and an accent edge. */
    static Drawable dialogRow(Context context, int accent, boolean current) {
        float d = density(context);
        GradientDrawable shape = rounded(current ? AccentShades.tint(accent) : color(context, R.color.urinth_page), 12 * d);
        if (current) shape.setStroke(Math.round(1.5f * d), accent);
        return ripple(RIPPLE, shape, 12 * d);
    }

    // ---------------------------------------------------------------- navigation rail

    /**
     * Spreads the four items of the navigation rail over its height: as tall as the free space allows, between the
     * normal height and 60dp, so a tall screen has no large empty gap under Settings. Worked out again whenever the
     * rail changes size.
     */
    static void fitNavigation(View sidebar) {
        sidebar.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                spreadNavigation(sidebar));
        sidebar.post(() -> spreadNavigation(sidebar));
    }

    private static void spreadNavigation(View sidebar) {
        View status = sidebar.findViewById(R.id.urinth_status_text);
        if (status == null || !(status.getParent() instanceof View)) return;
        float d = density(sidebar.getContext());
        int footer = ((View) status.getParent()).getHeight() + Math.round(1 * d);
        int free = sidebar.getHeight() - sidebar.getPaddingTop() - sidebar.getPaddingBottom() - footer;
        int gaps = NAV_IDS.length * Math.round(2 * d);
        int each = (free - gaps) / NAV_IDS.length;
        each = Math.max(Math.round(44 * d), Math.min(Math.round(60 * d), each));
        for (int id : NAV_IDS) {
            View item = sidebar.findViewById(id);
            if (item == null) continue;
            ViewGroup.LayoutParams params = item.getLayoutParams();
            if (params != null && params.height != each) {
                params.height = each;
                item.setLayoutParams(params);
            }
        }
    }

    // ---------------------------------------------------------------- hero photo

    /**
     * Shows the photo from the top-left of the card and decides how far down it starts (HeroCrop). The crop is
     * worked out again whenever the card changes size.
     */
    static void cropHero(ImageView image) {
        image.setScaleType(ImageView.ScaleType.MATRIX);
        image.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                applyCrop(image));
        image.post(() -> applyCrop(image));
    }

    private static void applyCrop(ImageView image) {
        Drawable drawable = image.getDrawable();
        if (drawable == null) return;
        int viewWidth = image.getWidth();
        int viewHeight = image.getHeight();
        int imageWidth = drawable.getIntrinsicWidth();
        int imageHeight = drawable.getIntrinsicHeight();
        if (viewWidth <= 0 || viewHeight <= 0 || imageWidth <= 0 || imageHeight <= 0) return;
        float d = density(image.getContext());
        float scale = HeroCrop.scale(viewWidth, viewHeight, imageWidth, imageHeight);
        float top = HeroCrop.top(viewHeight, imageHeight * scale, HeroCrop.LOGO_TOP, HeroCrop.LOGO_BOTTOM,
                8 * d, 56 * d);
        Matrix matrix = new Matrix();
        matrix.setScale(scale, scale);
        matrix.postTranslate(0f, -top);
        image.setImageMatrix(matrix);
    }

    /**
     * Keeps Play and the installation button inside the hero on a narrow screen: the installation name gets
     * whatever width is left, up to a limit, and is cut with an ellipsis if it is longer.
     */
    static void fitHeroControls(View card, View play, TextView name) {
        card.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            float d = density(card.getContext());
            int available = card.getWidth() - Math.round(24 * d);
            int taken = play.getWidth() + Math.round(8 * d) + Math.round(44 * d);
            int limit = Math.max(Math.round(48 * d), Math.min(Math.round(190 * d), available - taken));
            if (name.getMaxWidth() != limit) name.setMaxWidth(limit);
        });
    }

    // ---------------------------------------------------------------- drawables

    private static Drawable navBackground(int tint, float d) {
        StateListDrawable states = selectedBackground(rounded(tint, 12 * d), rounded(Color.TRANSPARENT, 12 * d));
        return ripple(RIPPLE, states, 12 * d);
    }

    /** Fades between the selected and the normal look over 160 ms. */
    private static StateListDrawable selectedBackground(Drawable selected, Drawable normal) {
        StateListDrawable states = new StateListDrawable();
        states.setEnterFadeDuration(160);
        states.setExitFadeDuration(160);
        states.addState(new int[]{android.R.attr.state_selected}, selected);
        states.addState(new int[0], normal);
        return states;
    }

    private static Drawable dot(int accent, int off, float d) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_selected}, oval(accent, 6 * d));
        states.addState(new int[0], oval(off, 6 * d));
        return states;
    }

    private static ColorStateList selectedOr(int selected, int normal) {
        return new ColorStateList(
                new int[][]{{android.R.attr.state_selected}, new int[0]},
                new int[]{selected, normal});
    }

    private static RippleDrawable ripple(int rippleColor, Drawable content, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, rounded(Color.WHITE, radius));
    }

    private static GradientDrawable rounded(int color, float radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(radius);
        return shape;
    }

    private static GradientDrawable oval(int color, float size) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color);
        shape.setSize(Math.round(size), Math.round(size));
        return shape;
    }

    private static int color(Context context, int res) {
        return ContextCompat.getColor(context, res);
    }

    private static float density(Context context) {
        return context.getResources().getDisplayMetrics().density;
    }
}
