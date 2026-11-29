package dev.urinth.recordable;

import dev.urinth.recordable.replay.ClipWriter;
import dev.urinth.recordable.replay.ReplayRing;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * The replay buffer and the clips made from it.
 *
 * <p>While the player is in a world and the replay buffer is switched on, a session of its own captures and encodes the game like a
 * recording does, but keeps only the last seconds, in memory ({@link ReplayRing}). A key, a button or an automatic trigger (death, new
 * dimension, advancement, a kill) saves them as a normal .mp4 clip, written on a background thread. While a recording runs, the
 * recording feeds the same buffer, so clips can be saved then too. The buffer does not run, and costs nothing, while it is switched off.
 *
 * <p>Everything except {@link #saveClip} and the clip writer thread runs on the render thread (the client tick).
 */
public final class Replay {
    private static final Logger LOG = LoggerFactory.getLogger("Record-able Lite");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final long MB = 1024L * 1024L;
    /** The memory the buffer may use at most. */
    static final long MAX_BYTES = 48L * MB;
    /** Length of an automatic clip, counted back from the moment it is saved (which is the post-roll after the event). */
    static final long AUTO_CLIP_MS = 20_000;
    /** Two automatic clips are at least this far apart. */
    static final long MIN_GAP_NS = 8_000_000_000L;
    /** A clip that waits for what follows an event is saved at the latest this long after the first event. */
    static final long MAX_WAIT_NS = 10_000_000_000L;
    /** The length of the buffer when only automatic clips are on. */
    static final int AUTO_ONLY_SECONDS = 30;
    /** The buffer starts this long after the player joined a world, so it does not add to the load of the join. */
    static final long START_DELAY_NS = 3_000_000_000L;

    /** Starts the buffer's own session (replaceable, so the control logic can be tested without a phone). */
    @FunctionalInterface
    interface SessionStarter {
        RecorderSession start(Settings s, Path gameDir, int srcW, int srcH, Consumer<String> say, ReplayRing ring);
    }

    private final Path gameDir;
    private final Consumer<String> say;
    private final SessionStarter starter;
    private final ReplayRing ring = new ReplayRing();
    private final AtomicInteger writers = new AtomicInteger();
    private volatile long lastResultMs;
    private volatile boolean lastOk;

    // render thread only
    private RecorderSession session;
    private RecorderSession closing;
    private String runSignature = "";
    private boolean blocked;
    private String blockedWhy = "";
    private boolean inWorld;
    private boolean fileBusy;
    private boolean announced;
    private boolean toldNoEncoder;
    private long startNotBeforeNs;
    private String pendingReason;
    private long pendingFirstNs;
    private long pendingDueNs;
    private long lastAutoNs;

    public Replay(Path gameDir, Consumer<String> say) {
        this(gameDir, say, RecorderSession::startReplay);
    }

    Replay(Path gameDir, Consumer<String> say, SessionStarter starter) {
        this.gameDir = gameDir;
        this.say = say;
        this.starter = starter;
    }

    // ---- settings --------------------------------------------------------------------------------------------------------------

    /** True if the player wants the buffer to run (for manual clips or for automatic ones). */
    public static boolean enabled(Settings s) {
        return s.replaySeconds > 0 || s.autoClip;
    }

    /** How many seconds the buffer should hold. */
    public static int bufferSeconds(Settings s) {
        return s.replaySeconds > 0 ? s.replaySeconds : AUTO_ONLY_SECONDS;
    }

    /** The seconds the buffer can really hold in the memory it may use, at this video quality. */
    public static int possibleSeconds(Settings s) {
        long bytesPerSecond = Math.max(1, s.kbps() * 125L * 115 / 100);   // the video rate plus a little for the sound and gaps
        return (int) Math.min(Integer.MAX_VALUE, (MAX_BYTES - 4 * MB) / bytesPerSecond);
    }

    /** Settings that change how the buffer's session is built; when one changes, the session is rebuilt. */
    static String signature(Settings s) {
        return s.preset.id + "/" + s.fps() + "/" + s.swapChroma + "/" + s.recordSound;
    }

    /**
     * The buffer, emptied and ready for a recording that should feed it, or null if the replay buffer is not wanted. (A new video encoder
     * starts a new stream, so nothing that was in the buffer could be joined to it anyway.)
     */
    public ReplayRing ringFor(Settings s) {
        if (!enabled(s)) {
            return null;
        }
        ring.clear();
        ring.setLimits(bufferSeconds(s), MAX_BYTES);
        return ring;
    }

    ReplayRing ring() {
        return ring;
    }

    /** The player changed the settings (or joined a world): a buffer that gave up may try again. */
    public void settingsChanged() {
        blocked = false;
        blockedWhy = "";
        announced = false;
        toldNoEncoder = false;
    }

    // ---- the session -----------------------------------------------------------------------------------------------------------

    /** The session that captures for the buffer right now (render thread), or null. */
    public RecorderSession session() {
        return session;
    }

    /** True while the buffer's own session runs or is still closing. */
    public boolean busy() {
        return session != null || (closing != null && !closing.isDone());
    }

    private static boolean reached(long now, long at) {
        return at == 0 || now - at >= 0;
    }

    /**
     * Called every game tick. Starts the buffer's session when it should run, pauses it while the game is paused, and stops it when it
     * should not run.
     *
     * @param inWorld the player is in a world
     * @param gamePaused the game is paused (the pause menu in a single-player world): nothing happens, so nothing is kept
     * @param fileBusy a recording runs, is starting or is still closing its file (it feeds the buffer itself)
     * @param nowNs the clock ({@link System#nanoTime()})
     */
    public void tick(boolean inWorld, boolean gamePaused, boolean fileBusy, int srcW, int srcH, Settings s, long nowNs) {
        boolean wasIn = this.inWorld;
        this.inWorld = inWorld;
        this.fileBusy = fileBusy;
        if (inWorld && !wasIn) {
            settingsChanged();                                // a new world: a fresh start
            lastAutoNs = 0;
            startNotBeforeNs = nowNs + START_DELAY_NS;
            if (startNotBeforeNs == 0) {
                startNotBeforeNs = 1;
            }
        }
        if (closing != null && closing.isDone()) {
            closing = null;
        }
        RecorderSession cur = session;
        if (cur != null && !cur.isActive()) {
            ended(cur);
            cur = session;
        }
        boolean on = enabled(s);
        if (on && inWorld && !s.hardwareEncoder && !toldNoEncoder) {
            toldNoEncoder = true;
            say.accept("The replay buffer needs the phone's video chip. Switch \"Encoder\" back to the phone's video chip in the settings (F9).");
        }
        boolean want = on && inWorld && !fileBusy && !blocked && s.hardwareEncoder;
        if (cur != null && (!want || !signature(s).equals(runSignature))) {
            flushPending(s, nowNs);                           // a clip that was waiting for its post-roll is saved with what there is
            stopSession();
            cur = null;
        }
        if (cur != null && cur.isActive()) {
            if (gamePaused && cur.state() == RecorderSession.State.RECORDING) {
                cur.pause();
            } else if (!gamePaused && cur.state() == RecorderSession.State.PAUSED) {
                cur.resume();
            }
        }
        if (cur == null && want && !busy() && reached(nowNs, startNotBeforeNs) && srcW >= 16 && srcH >= 16) {
            start(s, srcW, srcH);
        }
        if (on && !ring.hasFailed()) {
            ring.setLimits(bufferSeconds(s), MAX_BYTES);
        }
        if (pendingReason != null) {
            boolean live = (session != null && session.isActive()) || fileBusy;
            if (nowNs - pendingDueNs >= 0 || !live || !inWorld) {
                flushPending(s, nowNs);
            }
        }
    }

    private void start(Settings s, int srcW, int srcH) {
        ring.setLimits(bufferSeconds(s), MAX_BYTES);
        RecorderSession ns;
        try {
            ns = starter.start(s, gameDir, srcW, srcH, say, ring);
        } catch (Throwable t) {
            LOG.error("Could not start the replay buffer", t);
            say.accept("The replay buffer could not start: " + t);
            ns = null;
        }
        if (ns == null) {
            blocked = true;
            blockedWhy = "it could not start";
            say.accept("The replay buffer stays off until you join a world again or change a setting (F9).");
            return;
        }
        session = ns;
        runSignature = signature(s);
        if (!announced) {
            announced = true;
            int seconds = bufferSeconds(s);
            int possible = possibleSeconds(s);
            StringBuilder b = new StringBuilder("Replay buffer is on: it keeps the last ").append(Math.min(seconds, possible)).append(" s");
            if (possible < seconds) {
                b.append(" (the memory limit allows no more at this quality; a lower quality in F9 keeps more)");
            }
            b.append(". Press ] or use the Save clip button in the pause menu to save them as a clip");
            if (s.autoClip) {
                b.append("; clips are also saved by themselves on a death, a new dimension, an advancement or a kill");
            }
            b.append('.');
            say.accept(b.toString());
        }
    }

    /** The session ended by itself (its picture hook saw it), or was found ended by {@link #tick}. */
    public void ended(RecorderSession s) {
        if (s != session) {
            return;
        }
        session = null;
        closing = s;
        String why = s.stopReason();
        if (!why.isEmpty()) {
            blocked = true;
            blockedWhy = why;
            say.accept("The replay buffer stopped because " + why + ". It stays off until you join a world again or change a setting (F9).");
        }
    }

    /** Stops the buffer's session; what it kept stays in memory (for a clip that is asked for). Render thread. */
    public void stopSession() {
        RecorderSession cur = session;
        if (cur != null) {
            session = null;
            closing = cur;
            cur.stop("");
        }
    }

    /** Stops the buffer's session and waits (at most this long) until it has let go of the encoder and the sound. */
    public boolean stopAndWait(long maxWaitMs) {
        RecorderSession c = session != null ? session : closing;
        stopSession();
        if (c != null) {
            c.awaitDone(maxWaitMs);
        }
        if (closing != null && closing.isDone()) {
            closing = null;
        }
        return !busy();
    }

    // ---- clips -----------------------------------------------------------------------------------------------------------------

    /** The player asked for a clip: saves the last seconds of the buffer, as many as the buffer is set to hold. */
    public void clipNow(Settings s) {
        if (!enabled(s)) {
            say.accept("The replay buffer is off. Switch it on in the settings (F9: Replay buffer), then ] saves the last seconds.");
            return;
        }
        saveClip("clip", bufferSeconds(s) * 1000L, s);
    }

    /**
     * Something worth keeping just happened. If automatic clips are on, the clip is saved after a short while (the post-roll), so that
     * what follows the event is in it too. Events that come close together make one clip, and two clips are never made within a few
     * seconds of each other.
     */
    public void trigger(String reason, long postRollMs, Settings s, long nowNs) {
        boolean live = (session != null && session.isActive()) || fileBusy;
        if (!s.autoClip || !inWorld || !live || ring.bufferedMs() < 1000) {
            return;
        }
        long due = nowNs + postRollMs * 1_000_000L;
        if (pendingReason != null) {
            long latest = pendingFirstNs + MAX_WAIT_NS;
            if (due - latest > 0) {
                due = latest;                                 // a fight that never ends must not hold the clip back for ever
            }
            if (due - pendingDueNs > 0) {
                pendingDueNs = due;                           // a later event moves the end of the clip
            }
            return;
        }
        if (lastAutoNs != 0 && nowNs - lastAutoNs < MIN_GAP_NS) {
            return;
        }
        pendingReason = reason;
        pendingFirstNs = nowNs == 0 ? 1 : nowNs;
        pendingDueNs = due;
    }

    /** True if an automatic clip is waiting for its post-roll. */
    boolean hasPending() {
        return pendingReason != null;
    }

    private void flushPending(Settings s, long nowNs) {
        if (pendingReason != null) {
            String reason = pendingReason;
            pendingReason = null;
            lastAutoNs = nowNs == 0 ? 1 : nowNs;
            saveClip(reason, AUTO_CLIP_MS, s, true);
        }
    }

    /**
     * A recording is about to start and will take over the video encoder: saves a clip that was waiting for its post-roll (the buffer
     * is emptied when the recording starts) and stops the buffer's own session. The recording feeds the buffer from then on.
     */
    public void handOver(Settings s, long nowNs) {
        flushPending(s, nowNs);
        stopSession();
    }

    /** Saves the last {@code wantMs} milliseconds on a background thread; the player is told what happened. */
    public void saveClip(String reason, long wantMs, Settings s) {
        saveClip(reason, wantMs, s, false);
    }

    /** @param quiet true for a clip the player did not ask for: there is no message when there is nothing to save */
    void saveClip(String reason, long wantMs, Settings s, boolean quiet) {
        ReplayRing.Clip clip = ring.snapshot(wantMs);
        if (clip == null) {
            if (quiet) {
                return;
            }
            say.accept(ring.hasFailed() ? "No clip saved: the replay buffer stopped (" + ring.failure() + ")."
                    : "No clip saved: the replay buffer holds nothing yet. It needs a second or two of play first, and it only runs "
                    + "while you are in a world.");
            return;
        }
        if (writers.get() >= 2) {
            say.accept("Clips are still being saved. Try again in a moment.");
            return;
        }
        writers.incrementAndGet();
        boolean gallery = s.saveToGallery;
        long minFree = s.minFreeMb * MB;
        String safeReason = reason.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
        Thread t = new Thread(() -> {
            try {
                write(clip, safeReason, gallery, minFree);
            } finally {
                writers.decrementAndGet();
            }
        }, "Record-able Lite clip writer");
        t.setDaemon(true);
        t.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
        t.start();
    }

    private void write(ReplayRing.Clip clip, String reason, boolean gallery, long minFree) {
        try {
            List<String> notes = new ArrayList<>();
            Path dir = OutputFolder.choose(gallery, gameDir, OutputFolder.galleryCandidates(), notes);
            if (dir == null) {
                failed("The clip could not be saved: no folder to save to (" + String.join("; ", notes) + ").");
                return;
            }
            long free = freeSpace(dir);
            if (free >= 0 && free - clip.bytes() < minFree) {
                failed("The clip was not saved: not enough free storage (" + (free / MB) + " MB left).");
                return;
            }
            String stamp = LocalDateTime.now().format(STAMP);
            Path file = dir.resolve("clip_" + stamp + "_" + reason + ".mp4");
            for (int n = 2; Files.exists(file) && n < 100; n++) {
                file = dir.resolve("clip_" + stamp + "_" + reason + "_" + n + ".mp4");
            }
            ClipWriter.Result r = ClipWriter.write(clip, file);
            String text = "Clip saved: " + file + " (" + RecorderSession.clock(r.durationMs) + ", " + Math.max(1, r.fileBytes / MB) + " MB"
                    + (r.withSound ? ", with sound" : ", no sound") + ")";
            lastOk = true;
            lastResultMs = System.currentTimeMillis();
            say.accept(text);
            LOG.info("{}", text);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not save the clip", e);
            failed("The clip could not be saved: " + e.getMessage());
        } catch (OutOfMemoryError e) {
            failed("The clip could not be saved: the game ran out of memory.");
        }
    }

    private void failed(String text) {
        lastOk = false;
        lastResultMs = System.currentTimeMillis();
        say.accept(text);
    }

    private static long freeSpace(Path dir) {
        try {
            return Files.getFileStore(dir).getUsableSpace();
        } catch (IOException | RuntimeException e) {
            return -1;
        }
    }

    /** Number of clips being written right now. */
    public int writing() {
        return writers.get();
    }

    /** How long ago the last clip was finished (saved or failed), in milliseconds; a very large number if there was none. */
    public long sinceLastResultMs() {
        long t = lastResultMs;
        return t == 0 ? Long.MAX_VALUE : Math.max(0, System.currentTimeMillis() - t);
    }

    /** True if the last finished clip was saved. */
    public boolean lastWasSaved() {
        return lastOk;
    }

    // ---- information -----------------------------------------------------------------------------------------------------------

    /** The replay buffer's state in a sentence, for the status command. */
    public String status(Settings s) {
        if (!enabled(s)) {
            return "Replay buffer: off (F9 switches it on).";
        }
        if (!s.hardwareEncoder) {
            return "Replay buffer: on, but it needs the phone's video chip (F9: Encoder).";
        }
        String run = session != null ? "running" : fileBusy ? "fed by the recording" : blocked ? "stopped (" + blockedWhy + ")"
                : inWorld ? "starting" : "waiting for a world";
        return "Replay: " + ring.describe() + " [" + run + "]" + (s.autoClip ? ", auto-clips on" : "") + ".";
    }

    /** Milliseconds of play in the buffer (for the on-screen indicator). */
    public long bufferedMs() {
        return ring.bufferedMs();
    }
}
