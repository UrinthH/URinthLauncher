package net.kdt.pojavlaunch.testutil;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the app's source and resource files from a unit test, and lists which resources are defined.
 * Used by tests that keep layouts, styles and code in step, because a missing resource or id only shows
 * up as a crash when the screen opens on a phone.
 */
public final class TestRes {
    private TestRes() {}

    /** The module's src/main folder, wherever the tests are started from. */
    public static File main() {
        for (String path : new String[] {"src/main", "app_pojavlauncher/src/main"}) {
            File dir = new File(path);
            if (new File(dir, "res/values").isDirectory()) return dir;
        }
        throw new AssertionError("cannot find src/main from " + new File(".").getAbsolutePath());
    }

    public static File res() {
        return new File(main(), "res");
    }

    public static String text(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    public static String text(String pathUnderMain) throws IOException {
        return text(new File(main(), pathUnderMain));
    }

    /** Names defined in any res/values* folder for this tag ("string", "color", "dimen", "style", ...). */
    public static Set<String> valueNames(String tag) throws IOException {
        Set<String> names = new HashSet<>();
        Pattern element = Pattern.compile("<" + tag + "\\s[^>]*?name=\"([^\"]+)\"");
        Pattern typed = Pattern.compile("<item\\s[^>]*?name=\"([^\"]+)\"[^>]*?type=\"" + tag + "\"");
        File[] folders = res().listFiles((dir, name) -> name.startsWith("values"));
        if (folders == null) return names;
        for (File folder : folders) {
            File[] files = folder.listFiles((dir, name) -> name.endsWith(".xml"));
            if (files == null) continue;
            for (File file : files) {
                String xml = text(file);
                Matcher m = element.matcher(xml);
                while (m.find()) names.add(m.group(1).replace('.', '_'));
                m = typed.matcher(xml);
                while (m.find()) names.add(m.group(1).replace('.', '_'));
            }
        }
        return names;
    }

    /** File names (without extension) in every res folder that starts with this prefix ("drawable", "layout", "color", ...). */
    public static Set<String> fileNames(String folderPrefix) {
        Set<String> names = new HashSet<>();
        File[] folders = res().listFiles((dir, name) -> name.equals(folderPrefix) || name.startsWith(folderPrefix + "-"));
        if (folders == null) return names;
        for (File folder : folders) {
            File[] files = folder.listFiles();
            if (files == null) continue;
            for (File file : files) {
                String name = file.getName();
                int dot = name.indexOf('.');
                names.add(dot < 0 ? name : name.substring(0, dot));
            }
        }
        return names;
    }

    /** Ids declared with @+id/ in the given layout files (names relative to res/layout). */
    public static Set<String> declaredIds(String... layouts) throws IOException {
        Set<String> ids = new HashSet<>();
        Pattern id = Pattern.compile("@\\+id/([A-Za-z0-9_]+)");
        for (String layout : layouts) {
            Matcher m = id.matcher(text(new File(res(), "layout/" + layout)));
            while (m.find()) ids.add(m.group(1));
        }
        return ids;
    }
}
