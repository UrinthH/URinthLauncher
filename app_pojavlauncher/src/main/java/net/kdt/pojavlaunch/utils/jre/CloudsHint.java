package net.kdt.pojavlaunch.utils.jre;

import java.util.Locale;

/**
 * The sentence the launcher adds to the "[Options]" line of the game log when the player's render distance makes the game draw no clouds
 * at all. Plain Java, unit tested.
 *
 * <p>Minecraft 1.21.4 answers "no clouds" whenever the render distance is below 4, whatever the Clouds setting says (checked in the 1.21.4
 * game code; 1.21.11 has no such rule). On a phone, with a render distance of 2, that looks like clouds that "do not work".
 */
final class CloudsHint {
    /** The render distance below which Minecraft 1.21.4 draws no clouds. */
    static final int MIN_RENDER_DISTANCE = 4;

    private CloudsHint() {
    }

    /**
     * The note to append (it starts with a space), or an empty string when there is nothing to explain: another game version, a render
     * distance that is not below 4 or not a number, or clouds the player switched off.
     *
     * @param renderClouds the options.txt value: "true" is Fancy, "fast" is Fast, "false" is Off; null means the default, Fancy
     */
    static String forOptions(String versionId, String renderDistance, String renderClouds) {
        if (versionId == null || !versionId.contains("1.21.4")) return "";
        if (renderDistance == null) return "";
        int distance;
        try {
            distance = Integer.parseInt(renderDistance.trim());
        } catch (NumberFormatException e) {
            return "";
        }
        if (distance >= MIN_RENDER_DISTANCE) return "";
        if (renderClouds != null && stripQuotes(renderClouds).toLowerCase(Locale.ROOT).equals("false")) return "";
        return " | note: Minecraft 1.21.4 draws no clouds below render distance " + MIN_RENDER_DISTANCE
                + " whatever Clouds says; the URinth sun flare mod's Cloud Fix keeps them on in Fabric 1.21.4";
    }

    private static String stripQuotes(String value) {
        String text = value.trim();
        if (text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"")) text = text.substring(1, text.length() - 1);
        return text;
    }
}
