package net.kdt.pojavlaunch.prefs.screens;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AccentShadesTest {
    private static final int WHITE = 0xFFFFFFFF;

    @Test
    public void whiteTextReadsOnTheButtonFillForEveryAccent() {
        for (int i = 0; i < SettingsStyle.ACCENT_COLORS.length; i++) {
            int fill = AccentShades.fill(SettingsStyle.ACCENT_COLORS[i]);
            assertTrue(SettingsStyle.ACCENT_IDS[i] + ": white on fill is " + SettingsStyle.contrast(WHITE, fill),
                    SettingsStyle.contrast(WHITE, fill) >= 4.5);
        }
    }

    @Test
    public void accentTextReadsOnTheTintForEveryAccent() {
        for (int i = 0; i < SettingsStyle.ACCENT_COLORS.length; i++) {
            int accent = SettingsStyle.ACCENT_COLORS[i];
            double ratio = SettingsStyle.contrast(AccentShades.text(accent), AccentShades.tint(accent));
            assertTrue(SettingsStyle.ACCENT_IDS[i] + ": text on tint is " + ratio, ratio >= 4.5);
        }
    }

    @Test
    public void theTintIsPaleAndStaysClose() {
        for (int i = 0; i < SettingsStyle.ACCENT_COLORS.length; i++) {
            int tint = AccentShades.tint(SettingsStyle.ACCENT_COLORS[i]);
            // Close to white, so dark text on it keeps its contrast whichever accent is chosen.
            assertTrue(SettingsStyle.ACCENT_IDS[i] + ": tint is pale", SettingsStyle.contrast(WHITE, tint) < 1.25);
        }
    }

    @Test
    public void anAccentThatAlreadyReadsIsLeftAlone() {
        int graphite = SettingsStyle.accentColor("graphite");
        assertTrue(SettingsStyle.contrast(WHITE, graphite) >= 4.5);
        assertEquals(graphite, AccentShades.fill(graphite));
        assertEquals(graphite, AccentShades.text(graphite));
    }

    @Test
    public void aLightAccentIsDarkenedNotReplaced() {
        int accent = SettingsStyle.accentColor("emerald");
        int fill = AccentShades.fill(accent);
        assertTrue(SettingsStyle.contrast(WHITE, accent) < 4.5);
        // Darker than the accent, but still green: the green channel stays the strongest.
        assertTrue(((fill >> 8) & 0xFF) > ((fill >> 16) & 0xFF));
        assertTrue(((fill >> 8) & 0xFF) > (fill & 0xFF));
        assertTrue(((fill >> 8) & 0xFF) < ((accent >> 8) & 0xFF));
    }
}
