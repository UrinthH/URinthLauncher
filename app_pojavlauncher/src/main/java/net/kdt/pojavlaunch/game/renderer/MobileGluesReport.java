package net.kdt.pojavlaunch.game.renderer;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What MobileGlues said about itself in the game log of the last start, read back so Settings can show whether
 * it really took the launcher's settings.
 *
 * <p>MobileGlues prints one line per setting it ended up with ({@code [MobileGlues] Setting: maxGlslCacheSize
 * = 256}), the draw methods it picked for this phone's GPU, and, when it does not know the launcher that
 * started it, {@code Unsupported launcher detected, force using default config.}. Next to those the launcher
 * writes its own {@code [MGConfig]} line with the values it put into the config file. Comparing the two tells
 * whether the settings arrived: MobileGlues falls back to a shader cache of 0 (no cache at all) when it
 * rejects the launcher, and that is a slowdown a player cannot see from the game itself.
 *
 * <p>Plain Java and a plain log file, so it is tested without a device.
 */
public final class MobileGluesReport {
    /** What the last game start turned out to be. */
    public enum Verdict {
        /** There is no game log yet. */
        NO_LOG,
        /** The log is there, but the game did not run on MobileGlues. */
        NOT_USED,
        /** MobileGlues started with the settings the launcher wrote. */
        USED_LAUNCHER_SETTINGS,
        /** MobileGlues started but did not take the launcher's settings, so it used its built-in ones. */
        IGNORED_LAUNCHER_SETTINGS
    }

    /** MobileGlues prints these near the top of the log; this many lines is far more than needed. */
    static final int MAX_LINES = 4000;
    /** A longer line is cut before it is searched (Java class paths run to many thousand characters). */
    static final int MAX_LINE_CHARS = 800;

    private static final Pattern SETTING = Pattern.compile("\\[MobileGlues\\]\\s+Setting:\\s+(\\w+)\\s*=\\s*(.*?)\\s*$");
    private static final Pattern ORDER = Pattern.compile("\\[MobileGlues\\]\\s+(multidrawOrder\\w*)\\s*=\\s*(.*?)\\s*$");
    private static final Pattern VERSION = Pattern.compile("MobileGlues\\s+(\\d+(?:\\.\\d+)+)");
    private static final Pattern RENDERER = Pattern.compile("OpenGL Renderer:\\s*([^|]+?)\\s*(?:\\|.*)?$");
    private static final Pattern LAUNCHER_CACHE = Pattern.compile("shader cache (off|\\d+) ?(?:MB)?");
    /** The Minecraft colour codes MobileGlues puts into the version text when it hides itself. */
    private static final Pattern FORMAT_CODES = Pattern.compile("§.");

    /** The name of the draw call Sodium's terrain uses, the one that matters most for speed. */
    static final String TERRAIN_ORDER = "multidrawOrderElementsBaseVertex";

    public final Verdict verdict;
    /** The MobileGlues version from the OpenGL version line, or null (it is hidden by "Hide MobileGlues"). */
    public final String version;
    /** The GPU from the OpenGL renderer line, or null. */
    public final String gpu;
    /** The settings MobileGlues printed, by its own names, in the order it printed them. */
    public final Map<String, String> settings;
    /** The draw method orders MobileGlues printed for this GPU, such as {@code basevertex > indirect}. */
    public final Map<String, String> orders;
    /** True when this GPU has no multi-draw indirect, so MobileGlues sends the draws one at a time. */
    public final boolean multiDrawIndirectMissing;
    /** True when MobileGlues found its shader cache file damaged and cleared it. */
    public final boolean cacheDamaged;
    /** The launcher's own {@code [MGConfig]} line, or null. */
    public final String launcherNote;

    private MobileGluesReport(Verdict verdict, String version, String gpu, Map<String, String> settings,
                              Map<String, String> orders, boolean multiDrawIndirectMissing, boolean cacheDamaged,
                              String launcherNote) {
        this.verdict = verdict;
        this.version = version;
        this.gpu = gpu;
        this.settings = Collections.unmodifiableMap(settings);
        this.orders = Collections.unmodifiableMap(orders);
        this.multiDrawIndirectMissing = multiDrawIndirectMissing;
        this.cacheDamaged = cacheDamaged;
        this.launcherNote = launcherNote;
    }

    /** The report for a start that left no log. */
    public static MobileGluesReport noLog() {
        return new MobileGluesReport(Verdict.NO_LOG, null, null, new LinkedHashMap<String, String>(),
                new LinkedHashMap<String, String>(), false, false, null);
    }

    /** Reads the log file; {@link Verdict#NO_LOG} when it is missing or empty. */
    public static MobileGluesReport fromFile(File log) throws IOException {
        if (log == null || !log.isFile() || log.length() == 0) return noLog();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(log), StandardCharsets.UTF_8))) {
            return fromLines(reader);
        }
    }

    /** Reads up to {@link #MAX_LINES} lines of a log. */
    public static MobileGluesReport fromLines(BufferedReader reader) throws IOException {
        Map<String, String> settings = new LinkedHashMap<>();
        Map<String, String> orders = new LinkedHashMap<>();
        String version = null;
        String gpu = null;
        String launcherNote = null;
        boolean started = false;
        boolean unsupported = false;
        boolean noMultiDrawIndirect = false;
        boolean damaged = false;
        boolean any = false;
        String line;
        int count = 0;
        while ((line = reader.readLine()) != null && count < MAX_LINES) {
            count++;
            any = true;
            if (line.length() > MAX_LINE_CHARS) line = line.substring(0, MAX_LINE_CHARS);
            if (line.contains("[MGConfig]")) {
                if (launcherNote == null) launcherNote = line.substring(line.indexOf("[MGConfig]") + 10).trim();
                continue;
            }
            if (line.contains("Initializing MobileGlues")) started = true;
            if (line.contains("Unsupported launcher detected")) unsupported = true;
            if (line.contains("Not Detected GL_EXT_multi_draw_indirect")) noMultiDrawIndirect = true;
            if (line.contains("Error while loading glsl cache file")) damaged = true;
            if (line.contains("[MobileGlues]")) {
                Matcher setting = SETTING.matcher(line);
                if (setting.find()) {
                    settings.put(setting.group(1), setting.group(2));
                    started = true;
                    continue;
                }
                Matcher order = ORDER.matcher(line);
                if (order.find()) orders.put(order.group(1), order.group(2));
                continue;
            }
            if (line.contains("OpenGL Version:") && version == null) {
                Matcher found = VERSION.matcher(FORMAT_CODES.matcher(line).replaceAll(""));
                if (found.find()) {
                    version = found.group(1);
                    started = true;
                }
            } else if (line.contains("OpenGL Renderer:") && gpu == null) {
                Matcher found = RENDERER.matcher(FORMAT_CODES.matcher(line).replaceAll(""));
                if (found.find()) gpu = found.group(1);
            }
        }
        Verdict verdict;
        if (!any) {
            verdict = Verdict.NO_LOG;
        } else if (!started) {
            verdict = Verdict.NOT_USED;
        } else if (unsupported || cacheDiffers(settings, launcherNote)) {
            verdict = Verdict.IGNORED_LAUNCHER_SETTINGS;
        } else {
            verdict = Verdict.USED_LAUNCHER_SETTINGS;
        }
        return new MobileGluesReport(verdict, version, gpu, settings, orders, noMultiDrawIndirect, damaged,
                launcherNote);
    }

    /** True when the launcher wrote one shader cache size and MobileGlues says it is using another. */
    private static boolean cacheDiffers(Map<String, String> settings, String launcherNote) {
        int used = cacheMb(settings);
        int written = writtenCacheMb(launcherNote);
        return used >= 0 && written >= 0 && used != written;
    }

    private static int cacheMb(Map<String, String> settings) {
        String text = settings.get("maxGlslCacheSize");
        if (text == null) return -1;
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static int writtenCacheMb(String launcherNote) {
        if (launcherNote == null) return -1;
        Matcher found = LAUNCHER_CACHE.matcher(launcherNote);
        if (!found.find()) return -1;
        return "off".equals(found.group(1)) ? 0 : Integer.parseInt(found.group(1));
    }

    /** The shader cache MobileGlues used in MB (0 = none), or -1 when the log does not say. */
    public int shaderCacheMb() {
        return cacheMb(settings);
    }

    /** The OpenGL version MobileGlues showed the game, such as {@code 4.6.0}, or null. */
    public String glVersion() {
        String text = settings.get("customGLVersion");
        return text == null || text.startsWith("(") ? null : text;
    }

    /**
     * The draw method MobileGlues picked first for terrain (the {@code glMultiDrawElementsBaseVertex} call that
     * Sodium uses), such as {@code basevertex}; null when the log does not list it.
     */
    public String terrainDrawMethod() {
        String order = orders.get(TERRAIN_ORDER);
        if (order == null || order.isEmpty()) return null;
        int cut = order.indexOf('>');
        return (cut < 0 ? order : order.substring(0, cut)).trim();
    }

    /** True when MobileGlues ran at all, with or without the launcher's settings. */
    public boolean mobileGluesRan() {
        return verdict == Verdict.USED_LAUNCHER_SETTINGS || verdict == Verdict.IGNORED_LAUNCHER_SETTINGS;
    }
}
