package net.kdt.pojavlaunch.prefs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.kdt.pojavlaunch.game.renderer.MobileGluesConfig;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The performance setup is one fixed list, so the list itself is what these tests pin down. */
public class PerformanceProfileTest {
    @Test
    public void performanceModeIsAlwaysOn() {
        assertTrue(PerformanceProfile.PERFORMANCE_MODE);
    }

    @Test
    public void onlyTheGarbageCollectionAndMemorySizesDifferFromAuto() {
        AdvancedPerformance profile = PerformanceProfile.advanced();
        // In the order of the table: class data, code space, pause goal, reserve.
        assertEquals(Arrays.asList(
                AdvancedPerformance.KEY_METASPACE + "=256",
                AdvancedPerformance.KEY_CODE_CACHE + "=256",
                AdvancedPerformance.KEY_PAUSE_GOAL + "=20",
                AdvancedPerformance.KEY_G1_RESERVE + "=20"), profile.changed());
        assertEquals(20, profile.number(AdvancedPerformance.KEY_PAUSE_GOAL));
        assertEquals(20, profile.number(AdvancedPerformance.KEY_G1_RESERVE));
        assertEquals(256, profile.number(AdvancedPerformance.KEY_METASPACE));
        assertEquals(256, profile.number(AdvancedPerformance.KEY_CODE_CACHE));
    }

    @Test
    public void everyValueOfTheProfileIsOneTheTableAccepts() {
        // A typo in a value would silently fall back to "auto" in AdvancedPerformance.fromMap.
        AdvancedPerformance profile = PerformanceProfile.advanced();
        for (Map.Entry<String, Object> entry : PerformanceProfile.advancedValues().entrySet()) {
            AdvancedPerformance.Spec spec = AdvancedPerformance.specFor(entry.getKey());
            assertTrue(entry.getKey(), spec != null);
            String expected = String.valueOf(entry.getValue());
            String actual = spec.isSwitch ? String.valueOf(profile.on(spec.key)) : profile.choice(spec.key);
            assertEquals(entry.getKey(), expected, actual);
        }
    }

    @Test
    public void theGuardsAreAllOn() {
        AdvancedPerformance profile = PerformanceProfile.advanced();
        for (AdvancedPerformance.Spec spec : AdvancedPerformance.ANTI_CRASH_SPECS) {
            assertTrue(spec.key, profile.on(spec.key));
        }
        assertTrue(profile.on(AdvancedPerformance.KEY_THERMAL_GUARD));
        assertTrue(profile.on(AdvancedPerformance.KEY_REFRESH_WATCH));
        assertTrue(profile.on(AdvancedPerformance.KEY_GAME_STATE));
        assertTrue(profile.on(AdvancedPerformance.KEY_HELPER_THREADS));
        assertTrue(profile.on(AdvancedPerformance.KEY_IGNORE_SYSTEM_GC));
        assertTrue(profile.on(AdvancedPerformance.KEY_PARALLEL_REFS));
    }

    @Test
    public void nothingThatCostsMemoryUpFrontOrHoldsTheCpuBackIsSwitchedOn() {
        AdvancedPerformance profile = PerformanceProfile.advanced();
        // Touching the whole heap at start would use memory a 3 GB phone does not have.
        assertFalse(profile.on(AdvancedPerformance.KEY_PRE_TOUCH));
        assertFalse(profile.on(AdvancedPerformance.KEY_STRING_DEDUP));
        // The simple compiler and a thread cap would slow the game down for the sake of heat.
        assertEquals(AdvancedPerformance.AUTO, profile.choice(AdvancedPerformance.KEY_JIT));
        assertEquals(AdvancedPerformance.AUTO, profile.choice(AdvancedPerformance.KEY_CORES));
        assertEquals(AdvancedPerformance.AUTO, profile.choice(AdvancedPerformance.KEY_JIT_THREADS));
        assertEquals(AdvancedPerformance.AUTO, profile.choice(AdvancedPerformance.KEY_REFRESH_RATE));
    }

    @Test
    public void theMobileGluesFileKeepsTheResolutionAndTheUpscalerAlone() {
        MobileGluesConfig config = PerformanceProfile.mobileGlues();
        assertEquals(0, config.fsr1);
        assertEquals(256, config.glslCacheMb);
        assertEquals(MobileGluesConfig.DEFAULT_GL_VERSION, config.glVersion);
        assertEquals(MobileGluesConfig.DEFAULT_ANGLE, config.angle);
        assertEquals(MobileGluesConfig.DEFAULT_NO_ERROR, config.noError);
        assertEquals("", config.order(0));
        String json = config.toJson();
        assertTrue(json, json.contains("\"maxGlslCacheSize\": 256"));
        assertTrue(json, json.contains("\"fsr1Setting\": 0"));
        assertFalse(json, json.contains("multidraw"));
    }

    @Test
    public void everyKeyOfTheRemovedScreensIsRetired() {
        for (String key : AdvancedPerformance.allKeys()) assertTrue(key, PerformanceProfile.isRetired(key));
        for (String key : Arrays.asList("performanceMode", "performanceModeDefaultOn", "perfMobileGlues",
                "rendererBeforePerformanceMode", "advQuickSetup",
                MobileGluesConfig.KEY_GL_VERSION, MobileGluesConfig.KEY_ANGLE, MobileGluesConfig.KEY_NO_ERROR,
                MobileGluesConfig.KEY_COMPUTE_SHADER, MobileGluesConfig.KEY_TIMER_QUERY,
                MobileGluesConfig.KEY_DIRECT_STATE_ACCESS, MobileGluesConfig.KEY_GLSL_CACHE_MB,
                MobileGluesConfig.KEY_ANGLE_DEPTH_FIX, MobileGluesConfig.KEY_FSR1, MobileGluesConfig.KEY_HIDE_ENV)) {
            assertTrue(key, PerformanceProfile.isRetired(key));
        }
        for (String key : MobileGluesConfig.ORDER_KEYS) assertTrue(key, PerformanceProfile.isRetired(key));
    }

    @Test
    public void theSettingsThatStillExistAreNeverRetired() {
        // The resolution and the rest of what the player still controls must survive the clean-up.
        for (String key : Arrays.asList("resolutionRatio", "renderer", "allocation", "javaArgs", "sustainedPerformance",
                "bigCoreAffinity", "alternate_surface", "force_vsync", "use_angle", "ignoreNotch", "buttonscale",
                "currentInstance", "ui_accent", "ui_compact", "ui_reduce_motion", "renderer_last_opengl",
                "perf_mobileglues_get", "mg", "adv", "")) {
            assertFalse(key, PerformanceProfile.isRetired(key));
        }
        assertFalse(PerformanceProfile.isRetired(null));
    }

    @Test
    public void staleKeysPicksOutOnlyTheRetiredOnesInTheOrderGiven() {
        Map<String, Object> stored = new HashMap<>();
        stored.put("resolutionRatio", 70);
        stored.put("renderer", "opengles3_ltw");
        stored.put("advGc", "serial");
        stored.put("mgFsr1", "2");
        stored.put("performanceMode", true);
        List<String> stale = PerformanceProfile.staleKeys(Arrays.asList("resolutionRatio", "advGc", "renderer",
                "mgFsr1", "performanceMode"));
        assertEquals(Arrays.asList("advGc", "mgFsr1", "performanceMode"), stale);
        assertTrue(PerformanceProfile.staleKeys(stored.keySet()).containsAll(stale));
        assertFalse(PerformanceProfile.staleKeys(stored.keySet()).contains("resolutionRatio"));
        assertTrue(PerformanceProfile.staleKeys(null).isEmpty());
        assertTrue(PerformanceProfile.staleKeys(Collections.<String>emptyList()).isEmpty());
    }
}
