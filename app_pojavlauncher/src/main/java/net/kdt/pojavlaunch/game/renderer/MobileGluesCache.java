package net.kdt.pojavlaunch.game.renderer;

import java.io.File;
import java.util.Locale;

/**
 * The shader cache file MobileGlues keeps in its folder, and what the launcher can do with it: say how big it
 * is and delete it. MobileGlues names it {@code glsl_cache.tmp} and rewrites the whole file, through a
 * {@code .new} sibling, whenever it has translated new shaders. Plain {@code java.io}, tested without a device.
 */
public final class MobileGluesCache {
    /** The cache MobileGlues reads at start-up and writes while the game runs. */
    static final String FILE_NAME = "glsl_cache.tmp";
    /** The copy MobileGlues writes first and then renames over the cache. */
    static final String PARTIAL_NAME = FILE_NAME + ".new";

    private MobileGluesCache() {}

    /** The size of the cache file in bytes; 0 when there is none or the folder is unknown. */
    public static long sizeBytes(File folder) {
        if (folder == null) return 0;
        File file = new File(folder, FILE_NAME);
        return file.isFile() ? Math.max(0, file.length()) : 0;
    }

    /**
     * Deletes the cache and a half-written copy of it. MobileGlues translates the shaders again the next time
     * the game needs them, so this only costs start-up time once.
     *
     * @return true when no cache file is left afterwards (also when there never was one)
     */
    public static boolean clear(File folder) {
        if (folder == null) return true;
        boolean gone = deleteIfThere(new File(folder, FILE_NAME));
        boolean partialGone = deleteIfThere(new File(folder, PARTIAL_NAME));
        return gone && partialGone;
    }

    private static boolean deleteIfThere(File file) {
        try {
            return !file.exists() || file.delete();
        } catch (SecurityException e) {
            return false;
        }
    }

    /** "0 KB", "812 KB", "12.4 MB": the size the way Settings shows it. */
    public static String sizeText(long bytes) {
        if (bytes <= 0) return "0 KB";
        if (bytes < 1024L * 1024L) return Math.max(1, Math.round(bytes / 1024f)) + " KB";
        double mb = bytes / (1024.0 * 1024.0);
        if (mb < 100) return String.format(Locale.ROOT, "%.1f MB", mb);
        return Math.round(mb) + " MB";
    }
}
