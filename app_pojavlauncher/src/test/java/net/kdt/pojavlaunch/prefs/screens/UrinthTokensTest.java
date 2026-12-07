package net.kdt.pojavlaunch.prefs.screens;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import net.kdt.pojavlaunch.testutil.TestRes;

import org.junit.Test;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * res/values/urinth_tokens.xml is what the layouts use, SettingsStyle is what Settings draws with. They must
 * be the same palette, or the home screen and Settings drift into two different looks.
 */
public class UrinthTokensTest {
    private static Map<String, Integer> colours() throws IOException {
        Map<String, Integer> colours = new HashMap<>();
        Matcher m = Pattern.compile("<color name=\"([a-z_]+)\">#([0-9A-Fa-f]{8})</color>")
                .matcher(TestRes.text("res/values/urinth_tokens.xml"));
        while (m.find()) colours.put(m.group(1), (int) Long.parseLong(m.group(2), 16));
        return colours;
    }

    private static int token(String name) throws IOException {
        Integer value = colours().get(name);
        assertNotNull("missing colour token " + name, value);
        return value;
    }

    @Test
    public void neutralColoursMatchSettings() throws IOException {
        assertEquals(SettingsStyle.PAGE, token("urinth_page"));
        assertEquals(SettingsStyle.CARD, token("urinth_surface"));
        assertEquals(SettingsStyle.BORDER, token("urinth_border"));
        assertEquals(SettingsStyle.DIVIDER, token("urinth_divider"));
        assertEquals(SettingsStyle.TEXT, token("urinth_text"));
        assertEquals(SettingsStyle.HEADING, token("urinth_text_secondary"));
        assertEquals(SettingsStyle.MUTED, token("urinth_text_muted"));
        assertEquals(SettingsStyle.TEXT_DISABLED, token("urinth_text_disabled"));
        assertEquals(SettingsStyle.DANGER, token("urinth_danger"));
    }

    @Test
    public void defaultAccentIsTheOneSettingsStartsWith() throws IOException {
        assertEquals("emerald", SettingsStyle.DEFAULT_ACCENT);
        assertEquals(SettingsStyle.accentColor(SettingsStyle.DEFAULT_ACCENT), token("urinth_accent"));
    }

    @Test
    public void accentShadesAreWhatAccentShadesWouldWorkOut() throws IOException {
        int accent = token("urinth_accent");
        assertEquals(AccentShades.fill(accent), token("urinth_accent_fill"));
        assertEquals(AccentShades.tint(accent), token("urinth_accent_tint"));
        assertEquals(AccentShades.text(accent), token("urinth_accent_text"));
    }

    @Test
    public void textPairsReadAtFourPointFiveToOne() throws IOException {
        int[] backgrounds = {token("urinth_surface"), token("urinth_page")};
        for (String name : new String[] {"urinth_text", "urinth_text_secondary", "urinth_text_muted"}) {
            for (int background : backgrounds) {
                double ratio = SettingsStyle.contrast(token(name), background);
                assertTrue(name + " is " + ratio, ratio >= 4.5);
            }
        }
        assertTrue(SettingsStyle.contrast(token("urinth_accent_text"), token("urinth_accent_tint")) >= 4.5);
        assertTrue(SettingsStyle.contrast(token("urinth_accent_text"), token("urinth_surface")) >= 4.5);
        assertTrue(SettingsStyle.contrast(token("urinth_on_accent"), token("urinth_accent_fill")) >= 4.5);
    }
}
