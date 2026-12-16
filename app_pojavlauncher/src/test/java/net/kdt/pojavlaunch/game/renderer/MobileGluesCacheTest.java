package net.kdt.pojavlaunch.game.renderer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

public class MobileGluesCacheTest {
    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private File write(String name, int bytes) throws IOException {
        File file = new File(temp.getRoot(), name);
        Files.write(file.toPath(), new byte[bytes]);
        return file;
    }

    @Test
    public void theFileNamesAreTheOnesMobileGluesUses() {
        // config.cpp: glsl_cache_file_path = <MG_DIR_PATH>/glsl_cache.tmp, written through a ".new" sibling.
        assertEquals("glsl_cache.tmp", MobileGluesCache.FILE_NAME);
        assertEquals("glsl_cache.tmp.new", MobileGluesCache.PARTIAL_NAME);
    }

    @Test
    public void theSizeIsTheSizeOfTheCacheFile() throws IOException {
        assertEquals(0, MobileGluesCache.sizeBytes(null));
        assertEquals(0, MobileGluesCache.sizeBytes(temp.getRoot()));
        write("glsl_cache.tmp", 2048);
        write("config.json", 500);
        assertEquals(2048, MobileGluesCache.sizeBytes(temp.getRoot()));
    }

    @Test
    public void clearingDeletesTheCacheAndTheHalfWrittenCopyButNothingElse() throws IOException {
        File cache = write("glsl_cache.tmp", 100);
        File partial = write("glsl_cache.tmp.new", 40);
        File config = write("config.json", 10);
        File log = write("latest.log", 10);
        assertTrue(MobileGluesCache.clear(temp.getRoot()));
        assertFalse(cache.exists());
        assertFalse(partial.exists());
        assertTrue(config.exists());
        assertTrue(log.exists());
        assertEquals(0, MobileGluesCache.sizeBytes(temp.getRoot()));
    }

    @Test
    public void clearingWhenThereIsNothingToDeleteSucceeds() {
        assertTrue(MobileGluesCache.clear(temp.getRoot()));
        assertTrue(MobileGluesCache.clear(null));
    }

    @Test
    public void sizesAreWrittenTheWaySettingsShowThem() {
        assertEquals("0 KB", MobileGluesCache.sizeText(0));
        assertEquals("0 KB", MobileGluesCache.sizeText(-5));
        assertEquals("1 KB", MobileGluesCache.sizeText(1));
        assertEquals("812 KB", MobileGluesCache.sizeText(812L * 1024));
        assertEquals("1.0 MB", MobileGluesCache.sizeText(1024L * 1024));
        assertEquals("12.4 MB", MobileGluesCache.sizeText((long) (12.4 * 1024 * 1024)));
        assertEquals("100 MB", MobileGluesCache.sizeText(100L * 1024 * 1024));
        assertEquals("256 MB", MobileGluesCache.sizeText(256L * 1024 * 1024));
    }
}
