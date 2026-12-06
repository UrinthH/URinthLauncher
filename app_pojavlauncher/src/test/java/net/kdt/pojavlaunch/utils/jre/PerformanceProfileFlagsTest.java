package net.kdt.pojavlaunch.utils.jre;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.kdt.pojavlaunch.prefs.AdvancedPerformance;
import net.kdt.pojavlaunch.prefs.PerformanceProfile;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The fixed performance profile is not a label: it has to end up as real Java flags. */
public class PerformanceProfileFlagsTest {
    private static List<String> flags(String... typedByPlayer) {
        List<String> arguments = new ArrayList<>(Arrays.asList("-Xmx1024M", "-Xms512M"));
        arguments.addAll(Arrays.asList(typedByPlayer));
        AdvancedJvmArguments.addTo(arguments, PerformanceProfile.advanced(), false);
        PerformanceJvmArguments.addTo(arguments);
        return arguments;
    }

    private static int count(List<String> arguments, String prefix) {
        int n = 0;
        for (String argument : arguments) if (argument.startsWith(prefix)) n++;
        return n;
    }

    @Test
    public void theProfileBecomesShortPausesALargeReserveAndRoomForClassesAndCode() {
        List<String> list = flags();
        assertTrue(list.toString(), list.contains("-XX:MaxGCPauseMillis=20"));
        assertTrue(list.toString(), list.contains("-XX:G1ReservePercent=20"));
        assertTrue(list.toString(), list.contains("-XX:MetaspaceSize=256m"));
        assertTrue(list.toString(), list.contains("-XX:ReservedCodeCacheSize=256m"));
        // Each of them once: the baseline of Performance Mode must not add a second, different value.
        assertEquals(list.toString(), 1, count(list, "-XX:MaxGCPauseMillis"));
        assertEquals(list.toString(), 1, count(list, "-XX:G1ReservePercent"));
        assertEquals(list.toString(), 1, count(list, "-XX:MetaspaceSize"));
        assertEquals(list.toString(), 1, count(list, "-XX:ReservedCodeCacheSize"));
    }

    @Test
    public void theCollectorStaysG1AndTheCompilerStaysTheFullOne() {
        List<String> list = flags();
        assertTrue(list.toString(), list.contains("-XX:+UseG1GC"));
        assertFalse(list.toString(), list.contains("-XX:+UseParallelGC"));
        assertFalse(list.toString(), list.contains("-XX:+UseSerialGC"));
        assertFalse(list.toString(), list.contains("-XX:TieredStopAtLevel=1"));
        assertFalse(list.toString(), list.contains("-XX:+AlwaysPreTouch"));
        assertFalse(list.toString(), list.contains("-XX:+UseStringDeduplication"));
    }

    @Test
    public void theHeapStartsAtHalfTheMaximumLikePerformanceModeAlwaysDid() {
        assertEquals(512, AdvancedJvmArguments.initialHeapMb(PerformanceProfile.advanced(), true, 1024));
        assertEquals(256, AdvancedJvmArguments.initialHeapMb(PerformanceProfile.advanced(), true, 300));
    }

    @Test
    public void aFlagTheOwnerTypedInTheJavaArgumentsStillWins() {
        List<String> list = flags("-XX:MaxGCPauseMillis=80", "-XX:MetaspaceSize=512m");
        assertTrue(list.toString(), list.contains("-XX:MaxGCPauseMillis=80"));
        assertFalse(list.toString(), list.contains("-XX:MaxGCPauseMillis=20"));
        assertTrue(list.toString(), list.contains("-XX:MetaspaceSize=512m"));
        assertFalse(list.toString(), list.contains("-XX:MetaspaceSize=256m"));
        assertEquals(1, count(list, "-XX:MaxGCPauseMillis"));
        assertEquals(1, count(list, "-XX:MetaspaceSize"));
    }

    @Test
    public void aCollectorTypedInTheJavaArgumentsTurnsOffTheG1OnlyFlagsSoTheJvmStillStarts() {
        List<String> list = flags("-XX:+UseParallelGC");
        assertTrue(list.toString(), list.contains("-XX:+UseParallelGC"));
        assertFalse(list.toString(), list.contains("-XX:G1ReservePercent=20"));
        // The pause goal and the class and code sizes work with any of the tuned collectors.
        assertTrue(list.toString(), list.contains("-XX:MaxGCPauseMillis=20"));
        assertTrue(list.toString(), list.contains("-XX:MetaspaceSize=256m"));
    }

    @Test
    public void theFlagsNeverChangeTheScreenOrTheGameOptions() {
        for (String argument : flags()) {
            assertFalse(argument, argument.toLowerCase().contains("resolution"));
            assertFalse(argument, argument.toLowerCase().contains("options.txt"));
        }
        assertEquals(AdvancedPerformance.AUTO,
                PerformanceProfile.advanced().choice(AdvancedPerformance.KEY_REFRESH_RATE));
    }
}
