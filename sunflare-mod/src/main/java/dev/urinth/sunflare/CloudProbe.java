package dev.urinth.sunflare;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * SCRATCH ONLY, never part of a release. Runs only when the game is started with -Durinth.cloudprobe=true. Joins a test world, then
 * for each step sets the render distance, the cloud mode, which halves of Cloud Fix are on and where the camera looks, waits for a few
 * frames, reads the picture and compares it with the same view with the clouds off.
 */
public final class CloudProbe implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("urinth_cloudprobe");
    private static final int TW = 256;
    private static final int TH = 144;

    private record Step(String name, int rd, CloudStatus status, boolean reach, boolean keep, float pitch, boolean png) {}

    private final List<Step> steps = new ArrayList<>();
    private final Map<String, int[]> refs = new HashMap<>();
    private int ticks;
    private int frames;
    private int joinedTick = -1;
    private int index = -1;
    private int appliedTick;
    private int appliedFrames;
    private int extraWait;
    private int lastRd = -1;
    private boolean finished;

    @Override
    public void onInitializeClient() {
        if (System.getProperty("urinth.cloudprobe") == null) return;
        build();
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
        WorldRenderEvents.END.register(context -> frames++);
        LOG.info("[Probe] armed: {} steps", steps.size());
    }

    private void build() {
        int[] distances = {2, 3, 4, 6};
        float[] pitches = {0f, -30f, -90f};
        CloudStatus[] modes = {CloudStatus.FANCY, CloudStatus.FAST};
        for (int rd : distances) {
            for (float pitch : pitches) {
                String view = "rd" + rd + "_pitch" + (int) pitch;
                boolean refPng = (rd == 2 || rd == 4) && pitch != -90f;
                steps.add(new Step(view + "_OFF", rd, CloudStatus.OFF, true, true, pitch, refPng));
                for (CloudStatus mode : modes) {
                    // V0 = the game as it is, V1 = clouds kept on only, V2 = both halves of Cloud Fix
                    boolean[][] variants = rd == 2 ? new boolean[][] {{false, false}, {false, true}, {true, true}}
                        : new boolean[][] {{false, false}, {true, true}};
                    for (boolean[] v : variants) {
                        String tag = !v[0] && !v[1] ? "V0" : (!v[0] ? "V1" : "V2");
                        boolean png;
                        if (rd == 2) png = pitch != -90f || (mode == CloudStatus.FANCY && v[0]);
                        else png = pitch == -30f && mode == CloudStatus.FANCY;
                        steps.add(new Step(view + "_" + mode.name() + "_" + tag, rd, mode, v[0], v[1], pitch, png));
                    }
                }
            }
        }
    }

    private void tick() {
        ticks++;
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        if (ticks > 40000) {
            LOG.info("[Probe] TIMEOUT at tick {} in step {}", ticks, index);
            finish(mc);
            return;
        }
        if (mc.player == null || mc.level == null) return;
        if (joinedTick < 0) {
            joinedTick = ticks;
            LOG.info("[Probe] joined at tick {}: dimension {}, y {}, canSeeSky {}, cloudHeight {}, dayTime {}, raining {}, effectiveRd {}, cloudsType {}",
                ticks, mc.level.dimension().location(), mc.player.getY(), mc.level.canSeeSky(mc.player.blockPosition()),
                mc.level.effects().getCloudHeight(), mc.level.getDayTime(), mc.level.isRaining(),
                mc.options.getEffectiveRenderDistance(), mc.options.getCloudsType());
            return;
        }
        if (ticks - joinedTick < 240) return;
        if (index >= 0 && !ready()) return;
        if (index >= 0) shoot(mc);
        index++;
        if (index >= steps.size()) {
            LOG.info("[Probe] DONE after {} steps", steps.size());
            finish(mc);
            return;
        }
        apply(mc, steps.get(index));
    }

    private boolean ready() {
        int waited = ticks - appliedTick;
        if (waited > 600) return true;
        return waited >= 8 + extraWait && frames - appliedFrames >= 4;
    }

    private void apply(Minecraft mc, Step s) {
        mc.options.renderDistance().set(s.rd());
        mc.options.cloudStatus().set(s.status());
        CloudFar.setHalves(s.reach(), s.keep());
        mc.player.setXRot(s.pitch());
        mc.player.xRotO = s.pitch();
        mc.player.setYRot(0f);
        mc.player.yRotO = 0f;
        extraWait = s.rd() != lastRd ? 100 : 0;
        lastRd = s.rd();
        appliedTick = ticks;
        appliedFrames = frames;
    }

    private void shoot(Minecraft mc) {
        Step s = steps.get(index);
        int[] px = capture(mc);
        String key = s.rd() + "/" + (int) s.pitch();
        String diff = "n/a";
        if (px == null) {
            diff = "capture-failed";
        } else if (s.status() == CloudStatus.OFF) {
            refs.put(key, px);
            diff = "reference";
        } else {
            int[] ref = refs.get(key);
            if (ref != null) diff = String.format("%.2f%%", differing(ref, px));
        }
        LOG.info("[Probe] step {}/{} {} rd={} effectiveRd={} gameSays={} reach={} keep={} pitch={} y={} canSeeSky={} frames={} diff={}",
            index + 1, steps.size(), s.name(), s.rd(), mc.options.getEffectiveRenderDistance(), mc.options.getCloudsType(),
            s.reach(), s.keep(), s.pitch(), mc.player.getY(), mc.level.canSeeSky(mc.player.blockPosition()), frames, diff);
        if (px != null && s.png()) printPng(s.name(), px);
    }

    private static double differing(int[] a, int[] b) {
        int n = 0;
        for (int i = 0; i < a.length; i++) {
            int dr = Math.abs(((a[i] >> 16) & 255) - ((b[i] >> 16) & 255));
            int dg = Math.abs(((a[i] >> 8) & 255) - ((b[i] >> 8) & 255));
            int db = Math.abs((a[i] & 255) - (b[i] & 255));
            if (dr + dg + db > 30) n++;
        }
        return 100.0 * n / a.length;
    }

    private static int[] capture(Minecraft mc) {
        try {
            RenderTarget target = mc.getMainRenderTarget();
            int w = target.width;
            int h = target.height;
            ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
            int previous = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
            GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previous);
            int[] out = new int[TW * TH];
            for (int ty = 0; ty < TH; ty++) {
                int y0 = ty * h / TH;
                int y1 = Math.max(y0 + 1, (ty + 1) * h / TH);
                for (int tx = 0; tx < TW; tx++) {
                    int x0 = tx * w / TW;
                    int x1 = Math.max(x0 + 1, (tx + 1) * w / TW);
                    long r = 0;
                    long g = 0;
                    long b = 0;
                    int n = 0;
                    for (int y = y0; y < y1; y++) {
                        int base = (h - 1 - y) * w * 4;
                        for (int x = x0; x < x1; x++) {
                            int i = base + x * 4;
                            r += buf.get(i) & 255;
                            g += buf.get(i + 1) & 255;
                            b += buf.get(i + 2) & 255;
                            n++;
                        }
                    }
                    out[ty * TW + tx] = ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (b / n);
                }
            }
            return out;
        } catch (Throwable t) {
            LOG.info("[Probe] capture failed: {}", t.toString());
            return null;
        }
    }

    private static void printPng(String name, int[] px) {
        try {
            BufferedImage img = new BufferedImage(TW, TH, BufferedImage.TYPE_INT_RGB);
            img.setRGB(0, 0, TW, TH, px, 0, TW);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            String b64 = Base64.getEncoder().encodeToString(out.toByteArray());
            int parts = (b64.length() + 179) / 180;
            for (int i = 0; i < parts; i++) {
                LOG.info("PNG|{}|{}|{}", name, i, b64.substring(i * 180, Math.min(b64.length(), (i + 1) * 180)));
            }
            LOG.info("PNG-END|{}|{}", name, parts);
        } catch (Throwable t) {
            LOG.info("[Probe] png failed: {}", t.toString());
        }
    }

    private void finish(Minecraft mc) {
        finished = true;
        LOG.info("[Probe] finished");
        mc.stop();
        Thread killer = new Thread(() -> {
            try {
                Thread.sleep(15000);
            } catch (InterruptedException ignored) {
                // exit anyway
            }
            System.exit(0);
        });
        killer.setDaemon(true);
        killer.start();
    }
}
