package net.kdt.pojavlaunch.game.renderer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class SwapFailureStoreTest {
    private static final String BUILD = "justicia-20261117-[abc1234]-claude/fix-mesa-renderers";
    private static final long START = 5_000_000L;
    /** When the checks below ask, shortly after the recorded failure. */
    private static final long SOON = START + 58_000L + 60_000L;

    private static File freshDir() throws IOException {
        File dir = Files.createTempDirectory("swapstore").toFile();
        dir.deleteOnExit();
        return dir;
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void aLaunchWithTheSwapIsRememberedAndOneWithoutForgetsIt() throws IOException {
        File dir = freshDir();
        SwapFailureStore.markLaunch(dir, true, START);
        File started = new File(dir, SwapFailureStore.STARTED_NAME);
        assertTrue(started.isFile());
        assertEquals(Long.toString(START), read(started));
        SwapFailureStore.markLaunch(dir, false, START + 1L);
        assertFalse(started.exists());
    }

    @Test
    public void anErrorExitSoonAfterTheSwapIsRecordedForThisBuildOnly() throws IOException {
        File dir = freshDir();
        SwapFailureStore.markLaunch(dir, true, START);
        assertTrue(SwapFailureStore.onGameExit(dir, BUILD, START + 58_000L, -1, false));
        assertTrue(SwapFailureStore.lastSwapFailed(dir, BUILD, SOON));
        // A newer launcher build is not held back by what an older one saw.
        assertFalse(SwapFailureStore.lastSwapFailed(dir, BUILD + "-newer", SOON));
        assertFalse(SwapFailureStore.lastSwapFailed(dir, null, SOON));
        // The start time is used up.
        assertFalse(new File(dir, SwapFailureStore.STARTED_NAME).exists());
    }

    @Test
    public void aNormalExitASignalAndALateErrorAreNotRecorded() throws IOException {
        File dir = freshDir();
        SwapFailureStore.markLaunch(dir, true, START);
        assertFalse(SwapFailureStore.onGameExit(dir, BUILD, START + 40_000L, 0, false));
        SwapFailureStore.markLaunch(dir, true, START);
        assertFalse(SwapFailureStore.onGameExit(dir, BUILD, START + 40_000L, 9, true));
        SwapFailureStore.markLaunch(dir, true, START);
        assertFalse(SwapFailureStore.onGameExit(dir, BUILD,
                START + PerformanceMobileGlues.FAILURE_WINDOW_MS + 1L, 1, false));
        assertFalse(SwapFailureStore.lastSwapFailed(dir, BUILD, SOON));
    }

    @Test
    public void anErrorExitOfALaunchWithoutTheSwapIsNotBlamedOnIt() throws IOException {
        File dir = freshDir();
        SwapFailureStore.markLaunch(dir, true, START);
        // The next launch did not use the swap: the old start time must not be blamed for its crash.
        SwapFailureStore.markLaunch(dir, false, START + 10_000L);
        assertFalse(SwapFailureStore.onGameExit(dir, BUILD, START + 20_000L, 1, false));
        assertFalse(SwapFailureStore.lastSwapFailed(dir, BUILD, SOON));
        // And an exit with nothing recorded at all is no failure either.
        assertFalse(SwapFailureStore.onGameExit(freshDir(), BUILD, START, 1, false));
    }

    @Test
    public void aRecordedFailureHoldsForTwoHoursAndSurvivesALaterGoodExit() throws IOException {
        File dir = freshDir();
        long failedAt = START + 5_000L;
        SwapFailureStore.markLaunch(dir, true, START);
        assertTrue(SwapFailureStore.onGameExit(dir, BUILD, failedAt, 1, false));
        SwapFailureStore.markLaunch(dir, false, START + 100_000L);
        assertFalse(SwapFailureStore.onGameExit(dir, BUILD, START + 130_000L, 0, false));
        assertTrue(SwapFailureStore.lastSwapFailed(dir, BUILD, failedAt));
        assertTrue(SwapFailureStore.lastSwapFailed(dir, BUILD, failedAt + SwapFailureStore.HOLD_MS - 1L));
        // Nothing in the launcher lets the player clear it, so it clears itself: after two hours MobileGlues is tried again.
        assertFalse(SwapFailureStore.lastSwapFailed(dir, BUILD, failedAt + SwapFailureStore.HOLD_MS));
        assertFalse(SwapFailureStore.lastSwapFailed(dir, BUILD, failedAt + 10L * SwapFailureStore.HOLD_MS));
    }

    @Test
    public void aRecordFromTheFutureOrInTheOldFormatDoesNotHoldMobileGluesBack() throws IOException {
        File dir = freshDir();
        // The clock was moved back: the record would otherwise hold for as long as the move.
        SwapFailureStore.markLaunch(dir, true, START);
        assertTrue(SwapFailureStore.onGameExit(dir, BUILD, START + 5_000L, 1, false));
        assertFalse(SwapFailureStore.lastSwapFailed(dir, BUILD, START - 1L));
        // Earlier builds wrote only the build name, and had a switch that cleared it. This one has no switch.
        try (FileOutputStream out = new FileOutputStream(new File(dir, SwapFailureStore.FAILED_NAME))) {
            out.write(BUILD.getBytes(StandardCharsets.UTF_8));
        }
        assertFalse(SwapFailureStore.lastSwapFailed(dir, BUILD, SOON));
        try (FileOutputStream out = new FileOutputStream(new File(dir, SwapFailureStore.FAILED_NAME))) {
            out.write(("garbage|" + BUILD).getBytes(StandardCharsets.UTF_8));
        }
        assertFalse(SwapFailureStore.lastSwapFailed(dir, BUILD, SOON));
    }

    @Test
    public void garbageInTheStartedFileCountsAsNothingRecorded() throws IOException {
        File dir = freshDir();
        try (FileOutputStream out = new FileOutputStream(new File(dir, SwapFailureStore.STARTED_NAME))) {
            out.write("not a number".getBytes(StandardCharsets.UTF_8));
        }
        assertFalse(SwapFailureStore.onGameExit(dir, BUILD, START, 1, false));
        assertFalse(new File(dir, SwapFailureStore.STARTED_NAME).exists());
    }

    @Test
    public void aFolderThatDoesNotExistNeverThrows() throws IOException {
        File missing = new File(freshDir(), "nope/deeper");
        SwapFailureStore.markLaunch(missing, true, START);
        assertFalse(SwapFailureStore.onGameExit(missing, BUILD, START + 1L, 1, false));
        assertFalse(SwapFailureStore.lastSwapFailed(missing, BUILD, START));
    }

    @Test
    public void thePlayerCanClearAFailureAndMobileGluesIsUsedAgainAtOnce() throws IOException {
        File dir = freshDir();
        SwapFailureStore.markLaunch(dir, true, START);
        // A mod crashed the game a minute in: exit code 1, no signal.
        assertTrue(SwapFailureStore.onGameExit(dir, BUILD, SOON, 1, false));
        assertTrue(SwapFailureStore.lastSwapFailed(dir, BUILD, SOON + 1L));
        assertTrue(SwapFailureStore.clearFailure(dir));
        assertFalse(new File(dir, SwapFailureStore.FAILED_NAME).exists());
        assertFalse(SwapFailureStore.lastSwapFailed(dir, BUILD, SOON + 2L));
        // Clearing again, or when nothing was ever recorded, is fine too.
        assertTrue(SwapFailureStore.clearFailure(dir));
        assertTrue(SwapFailureStore.clearFailure(freshDir()));
    }

    @Test
    public void aFailureRecordedAfterTheClearHoldsMobileGluesBackAgain() throws IOException {
        File dir = freshDir();
        SwapFailureStore.markLaunch(dir, true, START);
        assertTrue(SwapFailureStore.onGameExit(dir, BUILD, SOON, 1, false));
        assertTrue(SwapFailureStore.clearFailure(dir));
        SwapFailureStore.markLaunch(dir, true, SOON + 10L);
        assertTrue(SwapFailureStore.onGameExit(dir, BUILD, SOON + 20_000L, 255, false));
        assertTrue(SwapFailureStore.lastSwapFailed(dir, BUILD, SOON + 30_000L));
    }
}
