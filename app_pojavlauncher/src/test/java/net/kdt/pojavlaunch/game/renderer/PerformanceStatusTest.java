package net.kdt.pojavlaunch.game.renderer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PerformanceStatusTest {
    @Test
    public void vulkanWinsWhateverElseIsTrue() {
        assertEquals(PerformanceStatus.VULKAN, PerformanceStatus.resolve(true, true, false));
        assertEquals(PerformanceStatus.VULKAN, PerformanceStatus.resolve(true, false, false));
        assertEquals(PerformanceStatus.VULKAN, PerformanceStatus.resolve(true, true, true));
    }

    @Test
    public void withoutAPluginTheGameUsesLtw() {
        assertEquals(PerformanceStatus.PLUGIN_MISSING, PerformanceStatus.resolve(false, false, false));
        // A failed-launch note means nothing when the plugin cannot run anyway.
        assertEquals(PerformanceStatus.PLUGIN_MISSING, PerformanceStatus.resolve(false, false, true));
    }

    @Test
    public void aFailedLaunchPausesMobileGlues() {
        assertEquals(PerformanceStatus.PAUSED, PerformanceStatus.resolve(false, true, true));
    }

    @Test
    public void otherwiseMobileGluesIsUsed() {
        assertEquals(PerformanceStatus.MOBILEGLUES, PerformanceStatus.resolve(false, true, false));
    }
}
