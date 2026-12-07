package net.kdt.pojavlaunch.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class InstallationLabelsTest {
    @Test
    public void findsTheMinecraftVersion() {
        assertEquals("1.21.4", InstallationLabels.minecraftVersion("fabric-loader-0.17.3-1.21.4"));
        assertEquals("1.20.1", InstallationLabels.minecraftVersion("1.20.1-forge-47.2.0"));
        assertEquals("1.21.4", InstallationLabels.minecraftVersion("1.21.4-OptiFine_HD_U_J1"));
        assertEquals("1.20.1", InstallationLabels.minecraftVersion("quilt-loader-0.26.0-1.20.1"));
        assertEquals("1.8.9", InstallationLabels.minecraftVersion("1.8.9"));
    }

    @Test
    public void fallsBackToTheWholeId() {
        assertEquals("neoforge-21.1.5", InstallationLabels.minecraftVersion("neoforge-21.1.5"));
        assertEquals("24w36a", InstallationLabels.minecraftVersion("24w36a"));
    }

    @Test
    public void noIdGivesNull() {
        assertNull(InstallationLabels.minecraftVersion(null));
        assertNull(InstallationLabels.minecraftVersion("  "));
    }

    @Test
    public void subtitleShowsVersionAndId() {
        assertEquals("1.21.4 \u00b7 fabric-loader-0.17.3-1.21.4", InstallationLabels.subtitle("fabric-loader-0.17.3-1.21.4"));
        assertEquals("1.8.9", InstallationLabels.subtitle("1.8.9"));
        assertEquals("neoforge-21.1.5", InstallationLabels.subtitle("neoforge-21.1.5"));
        assertNull(InstallationLabels.subtitle(null));
    }

    @Test
    public void displayNameNeverBlank() {
        assertEquals("Fabric", InstallationLabels.displayName(" Fabric ", "1.21.4", "Installation"));
        assertEquals("1.21.4", InstallationLabels.displayName(null, "1.21.4", "Installation"));
        assertEquals("1.21.4", InstallationLabels.displayName("  ", "1.21.4", "Installation"));
        assertEquals("Installation", InstallationLabels.displayName(null, null, "Installation"));
    }
    @Test
    public void loaderIsNamedInTheVersionId() {
        assertEquals("Fabric", InstallationLabels.loader("fabric-loader-0.17.3-1.21.4"));
        assertEquals("Forge", InstallationLabels.loader("1.20.1-forge-47.2.0"));
        assertEquals("NeoForge", InstallationLabels.loader("neoforge-21.1.5"));
        assertEquals("Quilt", InstallationLabels.loader("quilt-loader-0.26.0-1.20.1"));
        assertEquals("OptiFine", InstallationLabels.loader("1.21.4-OptiFine_HD_U_J1"));
        assertNull(InstallationLabels.loader("1.21.4"));
        assertNull(InstallationLabels.loader("24w36a"));
        assertNull(InstallationLabels.loader(null));
    }

    @Test
    public void summaryNamesLoaderAndVersion() {
        assertEquals("Fabric \u00b7 1.21.4", InstallationLabels.summary("fabric-loader-0.17.3-1.21.4"));
        assertEquals("Forge \u00b7 1.20.1", InstallationLabels.summary("1.20.1-forge-47.2.0"));
        assertEquals("1.21.11", InstallationLabels.summary("1.21.11"));
        assertEquals("24w36a", InstallationLabels.summary("24w36a"));
        assertNull(InstallationLabels.summary(null));
        assertNull(InstallationLabels.summary(" "));
    }

    @Test
    public void chooserTextDoesNotRepeatTheVersion() {
        assertEquals("Fabric 1.21.4", InstallationLabels.chooserText("Fabric 1.21.4", "1.21.4"));
        assertEquals("BoholMC \u00b7 1.21.11", InstallationLabels.chooserText("BoholMC", "1.21.11"));
        assertEquals("Vanilla", InstallationLabels.chooserText("Vanilla", null));
        assertEquals("Vanilla", InstallationLabels.chooserText("Vanilla", ""));
    }
}
