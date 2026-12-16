package net.kdt.pojavlaunch.game.renderer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The log lines below are copied from a real game log of this launcher on a Mali-G57 phone (MobileGlues 2.0.0),
 * so the report is checked against what MobileGlues really prints and not against what it is imagined to print.
 */
public class MobileGluesReportTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /** MobileGlues' start-up block when it did not know the launcher: every setting forced to its default. */
    private static final String UNSUPPORTED = ""
            + "Added renderer env: MG_COUNT_LAUNCH=1\n"
            + "Initializing MobileGlues ...\n"
            + "The Open Source License of MobileGlues: \n"
            + "  GNU LGPL-2.1 License\n"
            + "MG_DIR_PATH = /sdcard/MG\n"
            + "Unsupported launcher detected, force using default config.\n"
            + "[MobileGlues] Setting: enableAngle                 = false\n"
            + "[MobileGlues] Setting: ignoreError                 = 0\n"
            + "[MobileGlues] Setting: enableExtComputeShader      = false\n"
            + "[MobileGlues] Setting: enableExtTimerQuery         = true\n"
            + "[MobileGlues] Setting: enableExtDirectStateAccess  = true\n"
            + "[MobileGlues] Setting: maxGlslCacheSize            = 0\n"
            + "[MobileGlues] Setting: angleDepthClearFixMode      = 0\n"
            + "[MobileGlues] Setting: bufferCoherentAsFlush       = 1\n"
            + "[MobileGlues] Setting: customGLVersion             = 4.6.0\n"
            + "[MobileGlues] Setting: fsr1Setting                 = 0\n"
            + "[MobileGlues] Setting: hideMGEnvLevel              = 0\n"
            + "OpenGL ES Version: OpenGL ES 3.2 (320)\n"
            + "Not Detected GL_EXT_multi_draw_indirect!\n"
            + "[MobileGlues] multidrawOrderArrays               = unroll\n"
            + "[MobileGlues] multidrawOrderElements             = unroll > indirect\n"
            + "[MobileGlues] multidrawOrderElementsBaseVertex   = basevertex > indirect > compute > unroll\n"
            + "[MobileGlues] multidrawOrderArraysIndirect       = indirect\n"
            + "[MobileGlues] multidrawOrderElementsIndirect     = indirect\n"
            + "[18:17:27] [Render thread/INFO]: OpenGL Vendor: Swung0x48, BZLZHH, Tungsten\n"
            + "[18:17:27] [Render thread/INFO]: OpenGL Renderer: Mali-G57 | OpenGL ES 3.2\n"
            + "[18:17:27] [Render thread/INFO]: OpenGL Version: 4.6.0 §4§l(4.0.0) MobileGlues§r 2.0.0\n";

    /** The same start when the launcher's file was read: the launcher's own line first, then MobileGlues' numbers. */
    private static String accepted(int cacheMb) {
        return "[MGConfig] settings written to /storage/emulated/0/Android/data/app/files/mobileglues: OpenGL 4.6, "
                + "ANGLE off if possible, errors automatic, compute off, timer query on, DSA on, shader cache "
                + (cacheMb == 0 ? "off" : cacheMb + " MB") + ", FSR1 off, hide env off, multi-draw automatic\n"
                + UNSUPPORTED.replace("Unsupported launcher detected, force using default config.\n", "")
                        .replace("MG_DIR_PATH = /sdcard/MG", "MG_DIR_PATH = /storage/emulated/0/Android/data/app/files/mobileglues")
                        .replace("maxGlslCacheSize            = 0", "maxGlslCacheSize            = " + cacheMb);
    }

    private static MobileGluesReport read(String log) throws IOException {
        return MobileGluesReport.fromLines(new BufferedReader(new StringReader(log)));
    }

    @Test
    public void aLauncherThatMobileGluesDidNotRecogniseIsReportedAsIgnored() throws IOException {
        MobileGluesReport report = read(UNSUPPORTED);
        assertEquals(MobileGluesReport.Verdict.IGNORED_LAUNCHER_SETTINGS, report.verdict);
        // The shader cache falling back to 0 is the slowdown the report exists to show.
        assertEquals(0, report.shaderCacheMb());
        assertTrue(report.mobileGluesRan());
    }

    @Test
    public void aStartWhereTheSettingsArrivedIsReportedAsUsed() throws IOException {
        MobileGluesReport report = read(accepted(256));
        assertEquals(MobileGluesReport.Verdict.USED_LAUNCHER_SETTINGS, report.verdict);
        assertEquals(256, report.shaderCacheMb());
        assertTrue(report.launcherNote, report.launcherNote.startsWith("settings written to "));
        assertEquals("2.0.0", report.version);
        assertEquals("Mali-G57", report.gpu);
        assertEquals("4.6.0", report.glVersion());
        assertTrue(report.multiDrawIndirectMissing);
        assertFalse(report.cacheDamaged);
    }

    @Test
    public void theDrawMethodForTerrainIsTheFirstOneOfItsOrder() throws IOException {
        MobileGluesReport report = read(accepted(256));
        assertEquals("basevertex > indirect > compute > unroll", report.orders.get("multidrawOrderElementsBaseVertex"));
        assertEquals("basevertex", report.terrainDrawMethod());
        assertEquals("unroll", report.orders.get("multidrawOrderArrays"));
        assertEquals(5, report.orders.size());
    }

    @Test
    public void everySettingMobileGluesPrintedIsKeptUnderItsOwnName() throws IOException {
        MobileGluesReport report = read(accepted(64));
        assertEquals(11, report.settings.size());
        assertEquals("false", report.settings.get("enableAngle"));
        assertEquals("true", report.settings.get("enableExtDirectStateAccess"));
        assertEquals("1", report.settings.get("bufferCoherentAsFlush"));
        assertEquals("0", report.settings.get("fsr1Setting"));
        assertEquals(64, report.shaderCacheMb());
    }

    @Test
    public void aCacheSizeDifferentFromTheOneTheLauncherWroteMeansTheFileWasNotTaken() throws IOException {
        // The launcher wrote 256, MobileGlues says 0: whatever the reason, the player's choice did not arrive.
        String log = accepted(256).replace("maxGlslCacheSize            = 256", "maxGlslCacheSize            = 0");
        MobileGluesReport report = read(log);
        assertEquals(MobileGluesReport.Verdict.IGNORED_LAUNCHER_SETTINGS, report.verdict);
    }

    @Test
    public void aCacheTheLauncherSwitchedOffIsNotACacheThatWasIgnored() throws IOException {
        MobileGluesReport report = read(accepted(0));
        assertEquals(MobileGluesReport.Verdict.USED_LAUNCHER_SETTINGS, report.verdict);
        assertEquals(0, report.shaderCacheMb());
    }

    @Test
    public void aGameThatDidNotRunOnMobileGluesIsNotReportedAsOne() throws IOException {
        String log = "Info: Selected renderer: opengles3_ltw (OpenLTW)\n"
                + "[18:17:27] [Render thread/INFO]: OpenGL Renderer: Mali-G57 | OpenGL ES 3.2\n"
                + "[18:17:27] [Render thread/INFO]: OpenGL Version: 3.0 LTW\n";
        MobileGluesReport report = read(log);
        assertEquals(MobileGluesReport.Verdict.NOT_USED, report.verdict);
        assertFalse(report.mobileGluesRan());
        assertNull(report.version);
        assertEquals(-1, report.shaderCacheMb());
    }

    @Test
    public void aLogWithNothingInItIsNoLog() throws IOException {
        assertEquals(MobileGluesReport.Verdict.NO_LOG, read("").verdict);
        assertEquals(MobileGluesReport.Verdict.NO_LOG, MobileGluesReport.noLog().verdict);
        assertEquals(MobileGluesReport.Verdict.NO_LOG, MobileGluesReport.fromFile(null).verdict);
        assertEquals(MobileGluesReport.Verdict.NO_LOG,
                MobileGluesReport.fromFile(new File(folder.getRoot(), "missing.txt")).verdict);
        File empty = folder.newFile("empty.txt");
        assertEquals(MobileGluesReport.Verdict.NO_LOG, MobileGluesReport.fromFile(empty).verdict);
    }

    @Test
    public void aDamagedCacheMobileGluesClearedIsNoted() throws IOException {
        MobileGluesReport report = read(accepted(256) + "Error while loading glsl cache file. Clearing it...\n");
        assertTrue(report.cacheDamaged);
        assertEquals(MobileGluesReport.Verdict.USED_LAUNCHER_SETTINGS, report.verdict);
    }

    @Test
    public void theVersionIsFoundWhetherOrNotMobileGluesDressesItUp() throws IOException {
        MobileGluesReport plain = read("Initializing MobileGlues ...\n"
                + "[10:00:00] [Render thread/INFO]: OpenGL Version: 4.0.0 MobileGlues 2.0.0\n");
        assertEquals("2.0.0", plain.version);
        // "Hide MobileGlues" replaces the name with random letters: no version, but it still ran.
        MobileGluesReport hidden = read("Initializing MobileGlues ...\n"
                + "[10:00:00] [Render thread/INFO]: OpenGL Version: 4.6 §cP§6e§er§af§bo\n");
        assertNull(hidden.version);
        assertTrue(hidden.mobileGluesRan());
    }

    @Test
    public void aDefaultGlVersionIsNotReportedAsANumber() throws IOException {
        MobileGluesReport report = read("Initializing MobileGlues ...\n"
                + "[MobileGlues] Setting: customGLVersion             = (default)\n");
        assertNull(report.glVersion());
    }

    @Test
    public void aMissingOrdersLineMeansNoTerrainMethod() throws IOException {
        MobileGluesReport report = read("Initializing MobileGlues ...\n"
                + "[MobileGlues] Setting: maxGlslCacheSize            = 32\n");
        assertNull(report.terrainDrawMethod());
        assertEquals(32, report.shaderCacheMb());
    }

    @Test
    public void veryLongLinesAndHugeLogsAreHandled() throws IOException {
        StringBuilder log = new StringBuilder(accepted(256));
        StringBuilder longLine = new StringBuilder("-Djava.class.path=");
        for (int i = 0; i < 5000; i++) longLine.append("/storage/lib").append(i).append(".jar:");
        log.append(longLine).append('\n');
        for (int i = 0; i < MobileGluesReport.MAX_LINES + 100; i++) log.append("[Render thread/INFO]: filler\n");
        MobileGluesReport report = read(log.toString());
        assertEquals(MobileGluesReport.Verdict.USED_LAUNCHER_SETTINGS, report.verdict);
    }

    @Test
    public void aLogFileOnDiskIsReadAsUtf8() throws IOException {
        File log = folder.newFile("latestlog.txt");
        Files.write(log.toPath(), accepted(256).getBytes(StandardCharsets.UTF_8));
        MobileGluesReport report = MobileGluesReport.fromFile(log);
        assertEquals(MobileGluesReport.Verdict.USED_LAUNCHER_SETTINGS, report.verdict);
        assertEquals("2.0.0", report.version);
    }
}
