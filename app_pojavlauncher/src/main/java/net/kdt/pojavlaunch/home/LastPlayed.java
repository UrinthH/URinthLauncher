package net.kdt.pojavlaunch.home;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Remembers which installation the home screen's Play button starts: the one played last, or the one picked in the
 * installation chooser. The same preference file and key the home screen has always used, so an earlier choice is kept.
 */
public final class LastPlayed {
    private static final String PREFS = "urinth_home";
    private static final String KEY_LAST_PLAYED = "last_played";

    private LastPlayed() {
    }

    /** The id of the remembered installation (older builds stored its name), or null if none was chosen yet. */
    public static String name(Context context) {
        try {
            return prefs(context).getString(KEY_LAST_PLAYED, null);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public static void remember(Context context, String key) {
        try {
            prefs(context).edit().putString(KEY_LAST_PLAYED, key).apply();
        } catch (RuntimeException ignored) {
            // The choice simply isn't remembered.
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
