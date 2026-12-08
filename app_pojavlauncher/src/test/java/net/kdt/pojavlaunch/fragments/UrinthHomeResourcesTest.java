package net.kdt.pojavlaunch.fragments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import net.kdt.pojavlaunch.testutil.TestRes;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Keeps the home screen's code, layouts and styles in step. A view id that the code asks for but the layout does
 * not have makes the home screen crash when it opens; a missing string, drawable or style does the same when
 * the layout is inflated. None of that shows up at build time, so it is checked here.
 */
public class UrinthHomeResourcesTest {
    private static final String[] LAYOUTS = {
            "view_urinth_home.xml", "item_urinth_installation.xml", "item_urinth_activity.xml"};
    private static final String[] SOURCES = {
            "java/net/kdt/pojavlaunch/fragments/UrinthHomeController.java",
            "java/net/kdt/pojavlaunch/fragments/UrinthHomeTheme.java"};

    private static List<String> used(String type) throws IOException {
        List<String> names = new ArrayList<>();
        // Not preceded by a name or a dot, so android.R.string.cancel (a system resource) is left out.
        Pattern pattern = Pattern.compile("(?<![A-Za-z0-9_.])R\\." + type + "\\.([A-Za-z0-9_]+)");
        for (String source : SOURCES) {
            Matcher m = pattern.matcher(TestRes.text(source));
            while (m.find()) names.add(m.group(1));
        }
        return names;
    }

    @Test
    public void everyIdTheCodeUsesIsInAHomeLayout() throws IOException {
        Set<String> declared = TestRes.declaredIds(LAYOUTS);
        List<String> ids = used("id");
        assertTrue("the code should look views up", ids.size() > 20);
        for (String id : ids) assertTrue("R.id." + id + " is not declared in the home layouts", declared.contains(id));
    }

    @Test
    public void everyOtherResourceTheCodeUsesExists() throws IOException {
        Set<String> strings = TestRes.valueNames("string");
        for (String name : used("string")) assertTrue("R.string." + name, strings.contains(name));
        Set<String> drawables = TestRes.fileNames("drawable");
        drawables.addAll(TestRes.valueNames("drawable"));
        for (String name : used("drawable")) assertTrue("R.drawable." + name, drawables.contains(name));
        Set<String> colours = TestRes.fileNames("color");
        colours.addAll(TestRes.valueNames("color"));
        for (String name : used("color")) assertTrue("R.color." + name, colours.contains(name));
        Set<String> styles = TestRes.valueNames("style");
        for (String name : used("style")) assertTrue("R.style." + name, styles.contains(name));
        Set<String> layouts = TestRes.fileNames("layout");
        for (String name : used("layout")) assertTrue("R.layout." + name, layouts.contains(name));
    }

    /** Every @type/name reference in the home layouts, the new styles and the new drawables points at something. */
    @Test
    public void resourceReferencesInTheHomeFilesResolve() throws IOException {
        List<File> files = new ArrayList<>();
        for (String layout : LAYOUTS) files.add(new File(TestRes.res(), "layout/" + layout));
        files.add(new File(TestRes.res(), "values/urinth_styles.xml"));
        files.add(new File(TestRes.res(), "values/urinth_tokens.xml"));
        for (String folder : new String[] {"drawable", "color"}) {
            File[] found = new File(TestRes.res(), folder).listFiles(
                    (dir, name) -> name.startsWith("urinth_") && name.endsWith(".xml"));
            if (found != null) for (File file : found) files.add(file);
        }

        Set<String> strings = TestRes.valueNames("string");
        Set<String> dimens = TestRes.valueNames("dimen");
        Set<String> styles = TestRes.valueNames("style");
        Set<String> colours = TestRes.fileNames("color");
        colours.addAll(TestRes.valueNames("color"));
        Set<String> drawables = TestRes.fileNames("drawable");
        drawables.addAll(TestRes.valueNames("drawable"));
        Set<String> animators = TestRes.fileNames("animator");
        Set<String> interpolators = TestRes.fileNames("interpolator");
        Set<String> anims = TestRes.fileNames("anim");

        Pattern reference = Pattern.compile("@(string|color|drawable|dimen|style|animator|interpolator|anim)/([A-Za-z0-9_.]+)");
        int checked = 0;
        for (File file : files) {
            Matcher m = reference.matcher(TestRes.text(file));
            while (m.find()) {
                String name = m.group(2).replace('.', '_');
                Set<String> known;
                switch (m.group(1)) {
                    case "string": known = strings; break;
                    case "color": known = colours; break;
                    case "drawable": known = drawables; break;
                    case "dimen": known = dimens; break;
                    case "style": known = styles; break;
                    case "animator": known = animators; break;
                    case "interpolator": known = interpolators; break;
                    default: known = anims; break;
                }
                assertTrue(file.getName() + " uses @" + m.group(1) + "/" + m.group(2) + ", which does not exist",
                        known.contains(name));
                checked++;
            }
        }
        assertTrue("expected many references, found " + checked, checked > 100);
    }

    @Test
    public void homeLayoutsUseNoHardCodedColours() throws IOException {
        Pattern hard = Pattern.compile("android:(textColor|tint|background|drawableTint|src)=\"#");
        for (String layout : LAYOUTS) {
            assertTrue(layout + " has a hard-coded colour; use a token from urinth_tokens.xml",
                    !hard.matcher(TestRes.text(new File(TestRes.res(), "layout/" + layout))).find());
        }
    }

    @Test
    public void noHomeTextIsSmallerThanEleven() throws IOException {
        Set<String> seen = new HashSet<>();
        List<String> texts = new ArrayList<>();
        for (String layout : LAYOUTS) texts.add(TestRes.text(new File(TestRes.res(), "layout/" + layout)));
        texts.add(TestRes.text("res/values/urinth_styles.xml"));
        Pattern size = Pattern.compile("textSize\"?[=>]\"?([0-9]+(?:\\.[0-9]+)?)sp");
        int count = 0;
        for (String text : texts) {
            Matcher m = size.matcher(text);
            while (m.find()) {
                double sp = Double.parseDouble(m.group(1));
                seen.add(m.group(1));
                assertTrue(sp + "sp is too small to read comfortably on a phone", sp >= 11.0);
                count++;
            }
        }
        assertTrue("expected text sizes to be found", count > 10);
        assertEquals(true, seen.contains("11"));
    }

    /** The kind of view (its tag without the package) declared under each id of a layout file. */
    private static Map<String, String> kindsOf(String layout) throws Exception {
        File file = new File(TestRes.res(), "layout/" + layout);
        NodeList all = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
                .getElementsByTagName("*");
        Map<String, String> kinds = new HashMap<>();
        for (int i = 0; i < all.getLength(); i++) {
            Element element = (Element) all.item(i);
            String id = element.getAttribute("android:id");
            if (!id.isEmpty()) {
                String tag = element.getTagName();
                kinds.put(id.substring(id.lastIndexOf('/') + 1), tag.substring(tag.lastIndexOf('.') + 1));
            }
        }
        return kinds;
    }

    private static void assertKind(Map<String, String> kinds, List<String> allowed, String... ids) {
        for (String id : ids) {
            String kind = kinds.get(id);
            assertTrue(id + " is not in the layout", kind != null);
            assertTrue(id + " is a " + kind + " but the code reads it as one of " + allowed,
                    allowed.contains(kind));
        }
    }

    /**
     * The controller reads some views as TextView, ImageView or LinearLayout. If the layout declares another kind
     * under the same id, findViewById throws a ClassCastException as soon as the home screen opens.
     */
    @Test
    public void viewsAreTheKindTheCodeReadsThemAs() throws Exception {
        List<String> text = Arrays.asList("TextView", "AppCompatTextView", "Button", "AppCompatButton");
        List<String> image = Arrays.asList("ImageView", "AppCompatImageView", "ImageButton");
        List<String> linear = Arrays.asList("LinearLayout");

        Map<String, String> home = kindsOf("view_urinth_home.xml");
        assertKind(home, text, "urinth_status_text", "urinth_play", "urinth_last_played_name", "urinth_brand",
                "urinth_account_name", "urinth_account_status", "urinth_installations_empty",
                "urinth_installations_count", "urinth_activity_empty", "urinth_perf_state",
                "urinth_perf_renderer_value", "urinth_perf_renderer_note", "urinth_perf_memory_value");
        assertKind(home, image, "urinth_account_avatar", "urinth_perf_icon", "urinth_hero_image");
        assertKind(home, linear, "urinth_installations_list", "urinth_activity_list");

        Map<String, String> installation = kindsOf("item_urinth_installation.xml");
        assertKind(installation, text, "urinth_row_name", "urinth_row_version");
        assertKind(installation, image, "urinth_row_icon");

        Map<String, String> activity = kindsOf("item_urinth_activity.xml");
        assertKind(activity, text, "urinth_activity_text", "urinth_activity_age");
        assertKind(activity, image, "urinth_activity_icon");
    }
}
