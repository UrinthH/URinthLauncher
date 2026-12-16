package net.kdt.pojavlaunch.prefs;

import net.kdt.pojavlaunch.game.renderer.MobileGluesConfig;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The performance setup every game is started with.
 *
 * <p>Earlier builds spread it over a Performance Mode switch, a MobileGlues switch and a screen of 24 Advanced
 * options with three Anti Crash switches, all of it left to the player to tune. None of that is a choice any
 * more: Performance Mode is always on, MobileGlues is always the renderer when it can run, and the values below
 * are what the game gets. They are the ones that hold up best on a phone with little memory and a small CPU,
 * and every one is explained next to it. Anything not listed here stays at what Performance Mode itself does
 * ("auto").
 *
 * <p>The MobileGlues settings are the exception: they are back in Settings as the player's own choices, and
 * what the player has not touched is {@link MobileGluesConfig}'s default, which is already the tuned value
 * (see {@link #mobileGlues}).
 *
 * <p>Nothing here touches the render resolution or the game's own {@code options.txt}.
 *
 * <p>Plain Java with no Android code in it, so it is tested on a plain JVM.
 */
public final class PerformanceProfile {
    /** Performance Mode is permanent. Only a safe launch (after a crash on start) turns it off for that one launch. */
    public static final boolean PERFORMANCE_MODE = true;

    /**
     * The performance options that differ from "auto", as key and value pairs. The Anti Crash options and the
     * thermal guard, refresh-rate watch, Game State hint, helper threads, GC log and performance report are
     * switches that are already on by default, so they are on without being listed.
     */
    private static final String[] FIXED = {
            // Garbage collection. In the frame-time log of a real session (1494 hitches) the collector was inside
            // about 14% of the hitch time and the heap never came near its limit, so memory is not the main
            // cause of the stutter and is tuned only gently. A short pause goal makes G1 clean up in small steps,
            // and a larger reserve keeps it from running out of room to move objects in, which is what turns a
            // cleanup into the one long pause that shows up as a freeze.
            AdvancedPerformance.KEY_PAUSE_GOAL, "20",
            AdvancedPerformance.KEY_G1_RESERVE, "20",
            // Class data and compiled code. A game with over a hundred mods loads far more than the JVM's
            // default start sizes, and every time it grows past them the JVM stops to make room.
            AdvancedPerformance.KEY_METASPACE, "256",
            AdvancedPerformance.KEY_CODE_CACHE, "256",
    };

    /** The MobileGlues shader cache, in MB. Translated shaders are kept between runs instead of being rebuilt. */
    public static final int MOBILEGLUES_SHADER_CACHE_MB = MobileGluesConfig.DEFAULT_GLSL_CACHE_MB;

    /**
     * Preference keys that earlier builds stored for the screens and switches that are gone. They are not read by
     * anything any more; {@link #staleKeys} lists the ones still in a preferences file so they can be removed.
     * The MobileGlues keys are not here: those settings are back in Settings and are read at every launch.
     */
    private static final String[] RETIRED_KEYS = {
            "performanceMode", "performanceModeDefaultOn", "perfMobileGlues", "rendererBeforePerformanceMode",
            "advQuickSetup",
    };

    private PerformanceProfile() {}

    /** The fixed performance options, key to a Boolean for a switch or a String for a choice. */
    public static Map<String, Object> advancedValues() {
        Map<String, Object> values = new LinkedHashMap<>(AdvancedPerformance.defaultValues());
        for (int i = 0; i < FIXED.length; i += 2) {
            AdvancedPerformance.Spec spec = AdvancedPerformance.specFor(FIXED[i]);
            if (spec == null) throw new IllegalStateException("Unknown performance option " + FIXED[i]);
            values.put(spec.key, spec.isSwitch ? (Object) Boolean.valueOf(FIXED[i + 1]) : FIXED[i + 1]);
        }
        return Collections.unmodifiableMap(values);
    }

    /** The performance options the game is started with. */
    public static AdvancedPerformance advanced() {
        return AdvancedPerformance.fromMap(advancedValues());
    }

    /**
     * The MobileGlues settings the game is started with: what the player chose in Settings (the map the
     * preferences hand out), and for everything not chosen, damaged or out of range the default, which is the
     * tuned value (a 256 MB shader cache, the rest as MobileGlues itself would pick).
     */
    public static MobileGluesConfig mobileGlues(Map<String, ?> stored) {
        return MobileGluesConfig.fromMap(stored == null ? Collections.<String, Object>emptyMap() : stored);
    }

    /**
     * The keys of a preferences file that belong to settings which no longer exist: the Advanced options and the
     * Performance Mode switches.
     */
    public static List<String> staleKeys(Collection<String> storedKeys) {
        List<String> stale = new ArrayList<>();
        if (storedKeys == null) return stale;
        for (String key : storedKeys) {
            if (isRetired(key)) stale.add(key);
        }
        return stale;
    }

    /** True for a key that an earlier build stored for a setting that is gone. */
    public static boolean isRetired(String key) {
        if (key == null) return false;
        if (AdvancedPerformance.specFor(key) != null) return true;
        for (String retired : RETIRED_KEYS) {
            if (retired.equals(key)) return true;
        }
        return false;
    }
}
