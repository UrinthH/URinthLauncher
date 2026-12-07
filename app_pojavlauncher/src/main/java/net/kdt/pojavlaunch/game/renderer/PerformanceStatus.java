package net.kdt.pojavlaunch.game.renderer;

/**
 * What the next launch uses for graphics under the always-on performance profile. The Settings row and the
 * home screen's Performance card both ask this, so they can never disagree. It is plain logic with no
 * Android calls, so it is unit-tested.
 */
public enum PerformanceStatus {
    /** Vulkan is the chosen graphics API: the game runs on Zink and MobileGlues is not involved. */
    VULKAN,
    /** OpenGL, but the MobileGlues plugin app is missing or this phone cannot run it: the game uses LTW. */
    PLUGIN_MISSING,
    /** OpenGL and the plugin works, but the last launch with it ended with an error soon after starting: LTW for a while. */
    PAUSED,
    /** OpenGL on MobileGlues, for Minecraft 1.17 and newer. */
    MOBILEGLUES;

    public static PerformanceStatus resolve(boolean vulkan, boolean pluginUsable, boolean lastSwapFailed) {
        if (vulkan) return VULKAN;
        if (!pluginUsable) return PLUGIN_MISSING;
        return lastSwapFailed ? PAUSED : MOBILEGLUES;
    }
}
