package dev.urinth.recordable;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.urinth.recordable.audio.GameAudio;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Record-able Lite: records gameplay without costing frames per second. This class only connects the game to the recorder: keys,
 * commands, the pause-menu buttons, the indicator and the hooks that run once per rendered frame. The work itself is in
 * {@link RecorderSession} (a recording, or the replay buffer's own capture) and {@link Replay} (the replay buffer and the clips).
 */
public final class RecordableLite implements ClientModInitializer {
    public static final String ID = "recordable_lite";
    public static final Logger LOG = LoggerFactory.getLogger("Record-able Lite");

    /** The GLFW code of the right square bracket key, which saves a clip by default. */
    private static final int CLIP_KEY = 93;
    /** How long a recording waits for the replay buffer to let go of the video encoder before it tries anyway. */
    private static final long HANDOVER_WAIT_NS = 4_000_000_000L;

    private static final ConcurrentLinkedQueue<String> MESSAGES = new ConcurrentLinkedQueue<>();
    /** Screens that already got their render hook (weak, so closed screens can be collected). */
    private static final Map<Screen, Boolean> HOOKED_SCREENS = Collections.synchronizedMap(new WeakHashMap<>());

    private static Settings settings = new Settings();
    private static Path settingsFile;
    private static Path gameDir;
    /** The running recording (render thread only). */
    private static RecorderSession session;
    /** A recording that was stopped and is still closing its file in the background. */
    private static RecorderSession finishing;
    /** A recording was asked for while the replay buffer still held the video encoder; it starts as soon as that is let go. */
    private static boolean startPending;
    private static long startPendingNs;
    private static Replay replay = new Replay(Path.of("."), s -> {
    });
    private static ReplayEvents events;
    private static KeyMapping toggleKey;
    private static KeyMapping pauseKey;
    private static KeyMapping settingsKey;
    private static KeyMapping clipKey;
    /** The pause menu's clip button, so its text can show what is going on. */
    private static Button clipButton;
    private static String clipButtonText = "";

    public static Settings settings() {
        return settings;
    }

    public static void saveSettings() {
        try {
            settings.save(settingsFile);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not save the settings", e);
        }
    }

    /** The player changed a setting: it is saved, and a replay buffer that gave up gets a new chance. */
    public static void settingsChanged() {
        saveSettings();
        replay.settingsChanged();
    }

    /** True if the pressed key is the one bound to the settings screen. */
    public static boolean isSettingsKey(int keyCode, int scanCode) {
        return settingsKey != null && settingsKey.matches(keyCode, scanCode);
    }

    public static boolean isRecording() {
        RecorderSession s = session;
        return s != null && s.isActive();
    }

    @Override
    public void onInitializeClient() {
        gameDir = FabricLoader.getInstance().getGameDir();
        replay = new Replay(gameDir, MESSAGES::add);
        String version = FabricLoader.getInstance().getModContainer(ID).map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("dev");
        Report.setHeader("Record-able Lite " + version);
        settingsFile = FabricLoader.getInstance().getConfigDir().resolve("recordable_lite.json");
        settings = Settings.load(settingsFile);
        checkCrashMarker();
        if (!GameAudio.configure(settings.recordSound, gameDir)) {
            settings.recordSound = false;                       // the last sound start did not finish: stay safe, say so, and save it
            saveSettings();
            MESSAGES.add("The game closed while its sound was being set up for recording last time, so sound recording is switched off "
                    + "now. You can turn it on again with F9 (it applies after the game is restarted).");
        }

        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.recordable_lite.toggle", InputConstants.Type.KEYSYM,
                InputConstants.KEY_MINUS, "key.categories.recordable_lite"));
        pauseKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.recordable_lite.pause", InputConstants.Type.KEYSYM,
                InputConstants.KEY_EQUALS, "key.categories.recordable_lite"));
        settingsKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.recordable_lite.settings", InputConstants.Type.KEYSYM,
                InputConstants.KEY_F9, "key.categories.recordable_lite"));
        clipKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.recordable_lite.clip", InputConstants.Type.KEYSYM,
                CLIP_KEY, "key.categories.recordable_lite"));

        HudRenderCallback.EVENT.register(RecordableLite::onHud);
        WorldRenderEvents.END.register(context -> onWorldEnd());
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof PauseScreen) {
                addPauseButtons(screen);
            }
            // A screen is set up again each time the window changes size; its render hook must be added only once
            if (HOOKED_SCREENS.put(screen, Boolean.TRUE) == null) {
                ScreenEvents.afterRender(screen).register(RecordableLite::onScreenRender);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(RecordableLite::onTick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(RecordableLite::onStopping);
        ClientCommandRegistrationCallback.EVENT.register(RecordableLite::registerCommands);
        try {
            events = new ReplayEvents(replay);
            events.register();                                   // the automatic clips; without them everything else still works
        } catch (Throwable t) {
            events = null;
            LOG.warn("The automatic clip detectors could not be set up", t);
        }
        LOG.info("Record-able Lite {} is loaded (keys: - start/stop, = pause, ] save clip, F9 settings; recordings go to Movies/Record-able or {})",
                version, gameDir.resolve("recordings"));
    }

    /**
     * If the game died while the video encoder was starting last time, the native encoder is the likely cause: switch it off, so the
     * player gets the backup format instead of another crash, and say so.
     */
    private static void checkCrashMarker() {
        Path marker = Settings.configDir(gameDir).resolve("encoder-starting.marker");
        if (Files.exists(marker)) {
            settings.hardwareEncoder = false;
            saveSettings();
            try {
                Files.deleteIfExists(marker);
            } catch (IOException ignored) {
                // it would only trigger this once more
            }
            MESSAGES.add("The game closed while the phone's video encoder was starting last time, so the hardware encoder is switched off "
                    + "now and the backup format is used. You can turn it on again with F9.");
        }
    }

    // ---- recording control (render thread) ------------------------------------------------------------------------------------

    public static void toggle(Minecraft mc) {
        if (isRecording()) {
            stopRecording("");
        } else {
            startRecording(mc);
        }
    }

    private static void startRecording(Minecraft mc) {
        if (isRecording() || startPending) {
            return;
        }
        if (finishing != null && !finishing.isDone()) {
            MESSAGES.add("The last recording is still being saved. Try again in a moment.");
            return;
        }
        finishing = null;
        // The replay buffer (if it is on) holds the phone's video encoder: save what waits for a clip, let it go, and start the recording
        // once it has (a few ticks). The recording then feeds the buffer itself.
        replay.handOver(settings, System.nanoTime());
        if (replay.busy()) {
            startPending = true;
            startPendingNs = System.nanoTime();
            return;
        }
        beginRecording(mc);
    }

    private static void beginRecording(Minecraft mc) {
        RenderTarget target = mc.getMainRenderTarget();
        try {
            session = RecorderSession.start(settings, gameDir, target.viewWidth, target.viewHeight, MESSAGES::add, replay.ringFor(settings));
        } catch (Throwable t) {
            LOG.error("Could not start recording", t);
            MESSAGES.add("Could not start recording: " + t);
            session = null;
        }
    }

    private static void continueStart(Minecraft mc, long now) {
        if (!replay.busy() || now - startPendingNs > HANDOVER_WAIT_NS) {
            startPending = false;
            beginRecording(mc);
        }
    }

    private static void stopRecording(String reason) {
        RecorderSession s = session;
        if (s != null) {
            s.stop(reason);
            finishing = s;
            session = null;
        }
    }

    private static void pauseOrResume() {
        RecorderSession s = session;
        if (s == null || !s.isActive()) {
            MESSAGES.add("Nothing is being recorded.");
        } else if (s.state() == RecorderSession.State.PAUSED) {
            s.resume();
        } else {
            s.pause();
        }
    }

    // ---- hooks ----------------------------------------------------------------------------------------------------------------

    /** The session that wants the picture of this frame: the recording, or else the replay buffer's own. */
    private static RecorderSession active() {
        RecorderSession s = session;
        return s != null ? s : replay.session();
    }

    /** The in-game HUD is drawn: the finished picture of the game is in the main render target. */
    private static void onHud(GuiGraphics graphics, DeltaTracker delta) {
        if (active() == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null) {
            frame(mc, graphics);
        }
    }

    /**
     * The world was drawn. With the HUD hidden (F1) the game skips the HUD completely, so {@link #onHud} never runs; this is then the last
     * point of the frame that is still ours. It does nothing in every other case, so no frame is captured twice.
     */
    private static void onWorldEnd() {
        if (active() == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null && mc.options.hideGui) {
            frame(mc, null);
        }
    }

    /** A screen was drawn on top of (or instead of) the game. */
    private static void onScreenRender(Screen screen, GuiGraphics graphics, int mouseX, int mouseY, float tickDelta) {
        if (screen instanceof PauseScreen) {
            updateClipButton();
        }
        if (active() == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == screen) {
            frame(mc, graphics);
        }
    }

    private static void frame(Minecraft mc, GuiGraphics graphics) {
        RecorderSession s = session;
        boolean forReplay = false;
        if (s == null) {
            s = replay.session();
            forReplay = true;
        }
        if (s == null) {
            return;
        }
        try {
            if (s.isActive()) {
                if (graphics != null) {
                    graphics.flush();                      // draw what the HUD has batched so far, so it is in the picture
                }
                RenderTarget target = mc.getMainRenderTarget();
                s.frame(target.frameBufferId, target.viewWidth, target.viewHeight);
            }
            if (!s.isActive()) {
                if (forReplay) {
                    replay.ended(s);                       // the buffer stopped by itself
                } else {
                    session = null;                        // the recorder stopped by itself
                    finishing = s;
                }
                return;
            }
            if (settings.showIndicator && graphics != null) {
                if (!forReplay) {
                    drawIndicator(mc, graphics, s);        // after the capture, so the dot is not in the video
                } else if (mc.screen == null) {
                    drawReplayIndicator(mc, graphics, s);
                }
            }
        } catch (Throwable t) {
            LOG.error("Recording hook failed", t);
            try {
                s.stop("internal error");
            } catch (Throwable ignored) {
                // nothing more can be done
            }
            if (forReplay) {
                replay.ended(s);
            } else {
                session = null;
                finishing = s;
            }
        }
    }

    private static void drawIndicator(Minecraft mc, GuiGraphics graphics, RecorderSession s) {
        boolean paused = s.state() == RecorderSession.State.PAUSED;
        boolean on = (System.currentTimeMillis() / 600) % 2 == 0;
        int dot = paused ? 0xFFFFB000 : on ? 0xFFE02020 : 0xFF8A1515;
        String text = (paused ? "PAUSED " : "REC ") + RecorderSession.clock(s.elapsedMs());
        if (!paused && s.currentFps() < settings.fps()) {
            text += " (" + s.currentFps() + " fps)";
        }
        drawBadge(mc, graphics, dot, text, 0xFFFFFFFF);
    }

    /** A quiet badge while the replay buffer runs: a blue dot and how many seconds are ready to be saved. */
    private static void drawReplayIndicator(Minecraft mc, GuiGraphics graphics, RecorderSession s) {
        boolean paused = s.state() == RecorderSession.State.PAUSED;
        long ready = Math.min(replay.bufferedMs() / 1000, Replay.bufferSeconds(settings));
        drawBadge(mc, graphics, paused ? 0xFF8A8A8A : 0xFF3FA9F5, "REPLAY " + ready + " s" + (paused ? " (paused)" : ""), 0xFFC8C8C8);
    }

    private static void drawBadge(Minecraft mc, GuiGraphics graphics, int dot, String text, int textColor) {
        float scale = settings.overlayScale / 100f;
        int margin = 3;
        float boxWidth = (mc.font.width(text) + 12) * scale;
        float boxHeight = 10 * scale;
        int corner = settings.overlayCorner;
        float x = corner % 2 == 0 ? margin : graphics.guiWidth() - boxWidth - margin;
        float y = corner < 2 ? margin : graphics.guiHeight() - boxHeight - margin;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0f);
        graphics.pose().scale(scale, scale, 1f);
        graphics.fill(0, 1, 6, 7, dot);
        graphics.drawString(mc.font, text, 11, 0, textColor, true);
        graphics.pose().popPose();
    }

    private static void onTick(Minecraft mc) {
        while (toggleKey.consumeClick()) {
            toggle(mc);
        }
        while (pauseKey.consumeClick()) {
            pauseOrResume();
        }
        while (clipKey.consumeClick()) {
            replay.clipNow(settings);
        }
        while (settingsKey.consumeClick()) {
            if (!(mc.screen instanceof SettingsScreen)) {
                mc.setScreen(new SettingsScreen(mc.screen));
            }
        }
        RecorderSession s = session;
        if (s != null && !s.isActive()) {
            session = null;
            finishing = s;
        }
        long now = System.nanoTime();
        if (startPending) {
            continueStart(mc, now);
        }
        tickReplay(mc, now);
        String message;
        while ((message = MESSAGES.poll()) != null) {
            mc.gui.getChat().addMessage(Component.literal("[Recorder] " + message));
        }
    }

    /** The replay buffer follows the game: it runs while the player is in a world, and never while a recording holds the encoder. */
    private static void tickReplay(Minecraft mc, long now) {
        try {
            boolean inWorld = mc.level != null && mc.player != null;
            boolean fileBusy = session != null || startPending || (finishing != null && !finishing.isDone());
            RenderTarget target = mc.getMainRenderTarget();
            replay.tick(inWorld, mc.isPaused(), fileBusy, target.viewWidth, target.viewHeight, settings, now);
            if (events != null) {
                events.tick(mc, settings, now);
            }
        } catch (Throwable t) {
            LOG.error("The replay buffer hit a problem (the game is not affected)", t);
        }
    }

    private static void onStopping(Minecraft mc) {
        startPending = false;
        RecorderSession s = session;
        if (s != null) {
            session = null;
            s.stopAndWait("the game was closed", 4000);
        }
        RecorderSession f = finishing;
        if (f != null) {
            f.awaitDone(4000);
        }
        replay.stopAndWait(3000);
    }

    // ---- pause menu -----------------------------------------------------------------------------------------------------------

    private static Component recordLabel() {
        return Component.literal(isRecording() ? "Stop recording" : "Start recording");
    }

    /** The text of the clip button: how much the buffer keeps, or what just happened to the last clip. */
    private static String clipLabel() {
        if (replay.writing() > 0) {
            return "Saving clip...";
        }
        if (replay.sinceLastResultMs() < 4000) {
            return replay.lastWasSaved() ? "Clip saved!" : "Clip failed (see chat)";
        }
        return Replay.enabled(settings) ? "Save clip (" + Replay.bufferSeconds(settings) + " s)" : "Save clip (buffer off)";
    }

    private static void updateClipButton() {
        Button b = clipButton;
        if (b != null) {
            String text = clipLabel();
            if (!text.equals(clipButtonText)) {
                clipButtonText = text;
                b.setMessage(Component.literal(text));
            }
        }
    }

    /** Touch screens have no - key at hand, so the pause menu gets the controls too. */
    private static void addPauseButtons(Screen screen) {
        Button record = Button.builder(recordLabel(), button -> {
            Minecraft mc = Minecraft.getInstance();
            boolean wasRecording = isRecording();
            toggle(mc);
            button.setMessage(recordLabel());
            if (!wasRecording && (isRecording() || startPending)) {
                mc.setScreen(null);                        // back to the game, the recording is running (or about to)
            }
        }).bounds(6, 6, 124, 20).build();
        Button options = Button.builder(Component.literal("Recorder settings"),
                button -> Minecraft.getInstance().setScreen(new SettingsScreen(screen))).bounds(6, 30, 124, 20).build();
        clipButtonText = clipLabel();
        Button clip = Button.builder(Component.literal(clipButtonText), button -> {
            replay.clipNow(settings);
            updateClipButton();
        }).bounds(6, 54, 124, 20).build();
        clipButton = clip;
        Screens.getButtons(screen).add(record);
        Screens.getButtons(screen).add(options);
        Screens.getButtons(screen).add(clip);
    }

    // ---- commands -------------------------------------------------------------------------------------------------------------

    private static void registerCommands(CommandDispatcher<FabricClientCommandSource> dispatcher, CommandBuildContext context) {
        dispatcher.register(ClientCommandManager.literal("recordable")
                .then(ClientCommandManager.literal("start").executes(c -> {
                    startRecording(c.getSource().getClient());
                    return 1;
                }))
                .then(ClientCommandManager.literal("stop").executes(c -> {
                    if (isRecording()) {
                        stopRecording("");
                    } else {
                        c.getSource().sendFeedback(Component.literal("Nothing is being recorded."));
                    }
                    return 1;
                }))
                .then(ClientCommandManager.literal("pause").executes(c -> {
                    pauseOrResume();
                    return 1;
                }))
                .then(ClientCommandManager.literal("clip").executes(c -> {
                    replay.clipNow(settings);
                    return 1;
                }))
                .then(ClientCommandManager.literal("replay")
                        .then(ClientCommandManager.argument("seconds", IntegerArgumentType.integer(0, 300)).executes(c -> {
                            settings.replaySeconds = IntegerArgumentType.getInteger(c, "seconds");
                            settingsChanged();
                            c.getSource().sendFeedback(Component.literal(settings.replaySeconds == 0
                                    ? "Replay buffer: " + (settings.autoClip ? "only for the automatic clips (" + Replay.AUTO_ONLY_SECONDS
                                    + " s)." : "off.")
                                    : "Replay buffer: it keeps the last " + settings.replaySeconds + " s while you are in a world. ] saves a clip."));
                            return 1;
                        })))
                .then(ClientCommandManager.literal("autoclip")
                        .then(ClientCommandManager.argument("on", BoolArgumentType.bool()).executes(c -> {
                            settings.autoClip = BoolArgumentType.getBool(c, "on");
                            settingsChanged();
                            c.getSource().sendFeedback(Component.literal(settings.autoClip
                                    ? "Automatic clips are on: a clip is saved after a death, a new dimension, an advancement or a kill."
                                    : "Automatic clips are off."));
                            return 1;
                        })))
                .then(ClientCommandManager.literal("settings").executes(c -> {
                    Minecraft mc = c.getSource().getClient();
                    mc.execute(() -> mc.setScreen(new SettingsScreen(null)));
                    return 1;
                }))
                .then(ClientCommandManager.literal("status").executes(c -> {
                    RecorderSession s = session;
                    String text = s != null && s.isActive()
                            ? "Recording " + RecorderSession.clock(s.elapsedMs()) + " at " + s.currentFps() + " fps: " + s.description()
                            : "Not recording. Preset " + settings.preset.id + " (" + settings.height() + "p, up to " + settings.fps()
                            + " fps), hardware encoder " + (settings.hardwareEncoder ? "on" : "off") + ", saves to "
                            + (settings.saveToGallery ? "Movies/Record-able" : "the game's recordings folder") + ". "
                            + GameAudio.status() + ".";
                    c.getSource().sendFeedback(Component.literal(text));
                    c.getSource().sendFeedback(Component.literal(replay.status(settings)));
                    return 1;
                }))
                .then(ClientCommandManager.literal("preset")
                        .then(ClientCommandManager.argument("name", StringArgumentType.word())
                                .suggests((ctx, builder) -> {
                                    for (Settings.Preset p : Settings.Preset.values()) {
                                        builder.suggest(p.id);
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(c -> {
                                    settings.preset = Settings.Preset.byId(StringArgumentType.getString(c, "name"));
                                    saveSettings();
                                    c.getSource().sendFeedback(Component.literal("Preset: " + settings.preset.id + " ("
                                            + settings.height() + "p, up to " + settings.fps() + " fps). It applies to the next recording."));
                                    return 1;
                                })))
                .then(ClientCommandManager.literal("report").executes(c -> {
                    Path recording = Report.fileFor(gameDir);
                    Path buffer = Report.replayFileFor(gameDir);
                    if (Files.isRegularFile(recording) || !Files.isRegularFile(buffer)) {
                        for (String line : Report.summary(recording)) {
                            c.getSource().sendFeedback(Component.literal(line));
                        }
                    }
                    if (Files.isRegularFile(buffer)) {
                        c.getSource().sendFeedback(Component.literal("--- replay buffer ---"));
                        for (String line : Report.summary(buffer)) {
                            c.getSource().sendFeedback(Component.literal(line));
                        }
                    }
                    c.getSource().sendFeedback(Component.literal(replay.status(settings)));
                    return 1;
                }))
                .then(ClientCommandManager.literal("fps")
                        .then(ClientCommandManager.argument("fps", IntegerArgumentType.integer(0, Governor.TIERS[0]))
                                .executes(c -> {
                                    settings.fpsCap = IntegerArgumentType.getInteger(c, "fps");
                                    saveSettings();
                                    c.getSource().sendFeedback(Component.literal("Frame rate limit: up to " + settings.fps()
                                            + " fps (0 = what the preset says). It applies to the next recording."));
                                    return 1;
                                }))));
    }
}
