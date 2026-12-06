package net.kdt.pojavlaunch.prefs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class LaunchFingerprintTest {
    private static Map<String, Object> stored() {
        Map<String, Object> prefs = new HashMap<>();
        prefs.put("allocation", 2048);
        prefs.put("javaArgs", "-XX:+UseG1GC");
        prefs.put("renderer", "opengles3_ltw");
        return prefs;
    }

    @Test
    public void theSameSettingsGiveTheSameFingerprint() {
        assertTrue(LaunchFingerprint.of(stored()).differences(LaunchFingerprint.of(stored())).isEmpty());
    }

    @Test
    public void settingsThatDoNotDecideHowTheGameStartsAreNotPartOfIt() {
        Map<String, Object> other = stored();
        other.put("buttonscale", 150);
        other.put("mousespeed", 40);
        other.put("selectedInstance", "PVP");
        other.put("tuningDefaultsUndoneV1", true);
        assertTrue(LaunchFingerprint.of(stored()).differences(LaunchFingerprint.of(other)).isEmpty());
    }

    /** For every tracked setting, a value that differs from stored(). */
    private static final Object[][] CHANGES = {
            {"allocation", 4096}, {"javaArgs", "-Xmn128m"}, {"renderer", "vulkan_zink"},
            {"sustainedPerformance", true}, {"bigCoreAffinity", true},
            {"alternate_surface", true}, {"force_vsync", true}, {"use_angle", true}, {"resolutionRatio", 60},
            {"java_sandbox", false}, {"zinkPreferSystemDriver", true}, {"freedrenoSysmem", true},
            {"ubwcWorkaround", true}, {"alsoftForceOpenSL", true},
    };

    @Test
    public void everyTrackedSettingChangesIt() {
        LaunchFingerprint before = LaunchFingerprint.of(stored());
        List<String> covered = new java.util.ArrayList<>();
        for (Object[] change : CHANGES) {
            String key = (String) change[0];
            covered.add(key);
            Map<String, Object> changed = stored();
            changed.put(key, change[1]);
            assertEquals(key, Collections.singletonList(key), before.differences(LaunchFingerprint.of(changed)));
        }
        // A setting added to the class without a row here would go untested.
        assertEquals(new java.util.TreeSet<>(LaunchFingerprint.trackedKeys()), new java.util.TreeSet<>(covered));
    }

    @Test
    public void theFixedPerformanceProfileIsNotPartOfIt() {
        // The profile is the same for every launch of a build, and the settings it replaced are no longer read.
        Map<String, Object> retired = stored();
        retired.put("performanceMode", false);
        retired.put("perfMobileGlues", false);
        retired.put(AdvancedPerformance.KEY_GC, "serial");
        retired.put("mgFsr1", "3");
        assertTrue(LaunchFingerprint.of(stored()).differences(LaunchFingerprint.of(retired)).isEmpty());
    }

    @Test
    public void aSettingThatWasNeverStoredAndOneSetToItsDefaultAreTheSame() {
        Map<String, Object> explicit = stored();
        explicit.put("javaArgs", "-XX:+UseG1GC");
        explicit.put("bigCoreAffinity", false);
        explicit.put("java_sandbox", true);
        assertTrue(LaunchFingerprint.of(stored()).differences(LaunchFingerprint.of(explicit)).isEmpty());
    }

    @Test
    public void aNullMapIsTheSameAsAnEmptyOne() {
        assertTrue(LaunchFingerprint.of(null).differences(LaunchFingerprint.of(new HashMap<String, Object>())).isEmpty());
    }

    @Test
    public void textRoundTripKeepsEverySettingEvenWhenItHoldsLinesAndBackslashes() {
        Map<String, Object> prefs = stored();
        prefs.put("javaArgs", "-Dfoo=bar\n-Dpath=C:\\games\\mc\r\n-Xshare:auto");
        LaunchFingerprint before = LaunchFingerprint.of(prefs);
        LaunchFingerprint after = LaunchFingerprint.decode(before.encode());
        assertNotNull(after);
        assertTrue(before.differences(after).isEmpty());
        assertEquals(before.encode(), after.encode());
    }

    @Test
    public void textThatHoldsNoSettingIsNotAFingerprint() {
        assertNull(LaunchFingerprint.decode(null));
        assertNull(LaunchFingerprint.decode(""));
        assertNull(LaunchFingerprint.decode("\n\n"));
        assertNull(LaunchFingerprint.decode("no equals sign here"));
        assertNull(LaunchFingerprint.decode("=value without a key"));
    }

    @Test
    public void aSettingMissingFromOneSideIsADifference() {
        LaunchFingerprint full = LaunchFingerprint.of(stored());
        LaunchFingerprint partial = LaunchFingerprint.decode("allocation=2048\n");
        assertNotNull(partial);
        assertFalse(full.differences(partial).isEmpty());
        assertTrue(full.differences(null).size() >= 10);
    }

    @Test
    public void changedKeysAreNamedByGroupInAFixedOrder() {
        assertEquals(LaunchFingerprint.Group.MEMORY, LaunchFingerprint.groupOf("allocation"));
        assertEquals(LaunchFingerprint.Group.JAVA_ARGUMENTS, LaunchFingerprint.groupOf("javaArgs"));
        assertEquals(LaunchFingerprint.Group.RENDERER, LaunchFingerprint.groupOf("renderer"));
        assertEquals(LaunchFingerprint.Group.PERFORMANCE, LaunchFingerprint.groupOf("sustainedPerformance"));
        assertEquals(LaunchFingerprint.Group.PERFORMANCE, LaunchFingerprint.groupOf("bigCoreAffinity"));
        assertEquals(LaunchFingerprint.Group.OTHER, LaunchFingerprint.groupOf("force_vsync"));
        assertEquals(LaunchFingerprint.Group.OTHER, LaunchFingerprint.groupOf("somethingNew"));
        assertEquals(LaunchFingerprint.Group.OTHER, LaunchFingerprint.groupOf(null));
        assertEquals(Arrays.asList(LaunchFingerprint.Group.MEMORY, LaunchFingerprint.Group.RENDERER,
                        LaunchFingerprint.Group.PERFORMANCE),
                LaunchFingerprint.groups(Arrays.asList("bigCoreAffinity", "renderer", "allocation")));
        assertTrue(LaunchFingerprint.groups(null).isEmpty());
    }

    @Test
    public void everyTrackedKeyHasAGroupAndIsInTheFingerprint() {
        String text = LaunchFingerprint.of(stored()).encode();
        for (String key : LaunchFingerprint.trackedKeys()) {
            assertTrue(key, text.contains("\n" + key + "=") || text.startsWith(key + "="));
            assertNotNull(LaunchFingerprint.groupOf(key));
        }
    }
}
