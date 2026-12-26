package dev.urinth.sunflare;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.CoreShaders;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogParameters;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector4f;

/**
 * The MakeUp Ultra Fast look for the overworld sky, in four parts that can each be switched off (see {@link FlareConfig}):
 * <ul>
 *   <li><b>Sun Angle</b>: the sun, the moon and the stars travel on a tilted path ({@link SunPath}),</li>
 *   <li><b>Sky Colors</b>: the flat sky is replaced by a dome with a deep blue top and a pale horizon, warm sunsets and dark blue nights
 *   ({@link SkyColors}), and the fog and the empty space beyond the world take the colour of the horizon,</li>
 *   <li><b>Soft Fog</b>: the world fades out over a longer stretch instead of ending in a hard edge ({@link FogCurve}),</li>
 *   <li><b>Realistic Clouds</b>: soft volumetric clouds at the heights of the pack's clouds, instead of the blocky ones. They are worked
 *   out on a background thread as one picture of the whole sky ({@link CloudDome}, {@link CloudPicture}) and drawn on a dome.</li>
 * </ul>
 * The game's sky code calls into this class through the mixins {@code SkyRendererMixin} and {@code FogRendererMixin}. Everything that
 * draws is wrapped so that one error turns only that part off (and the game draws its own sky, fog or clouds again) instead of crashing.
 * The sky is drawn from a few hundred vertices; the cloud picture is made a few times a second on a background thread and then only drawn.
 */
public final class SkyLook {
    private SkyLook() {}

    private static volatile boolean domeFailed;
    private static volatile boolean cloudsFailed;
    private static volatile boolean fogFailed;
    private static volatile boolean tiltFailed;

    // used on the render thread only
    private static boolean domeDrawn;
    private static boolean tiltPushed;
    private static final SkyColors.Palette PALETTE = new SkyColors.Palette();
    private static long paletteTime = Long.MIN_VALUE;
    private static float paletteRain = -1f;
    private static float paletteThunder = -1f;
    private static int paletteMoon = -1;
    private static final long START_NANOS = System.nanoTime();

    /**
     * Whether the game's own clouds are hidden because the realistic ones are drawn in their place. Until the cloud picture is made
     * (a fraction of a second after the first sky) the game's own clouds stay.
     */
    public static boolean replacesGameClouds() {
        if (!SkySettings.realClouds() || cloudsFailed || CloudPicture.failed || !CloudPicture.ready()) return false;
        try {
            ClientLevel level = Minecraft.getInstance().level;
            return level != null && level.effects().skyType() == DimensionSpecialEffects.SkyType.OVERWORLD
                && !Float.isNaN(level.effects().getCloudHeight());
        } catch (Throwable t) {
            return false;
        }
    }

    // ---- sun angle ---------------------------------------------------------------------------------------------------------

    /**
     * Called when the game starts drawing the sun, the moon and the stars. The sky is turned by the tilt first, which tilts the whole
     * path of the sun, the moon and the stars (the sun is drawn as Y(-90) * X(angle); the tilt goes in front of that). The sunrise and
     * sunset points stay due east and west.
     */
    public static void tiltBegin(PoseStack poseStack) {
        tiltPushed = false;
        double tilt = SunPath.tilt();
        if (tiltFailed || !(tilt > 0.0)) {
            SunPath.markApplied(0.0);
            return;
        }
        try {
            poseStack.pushPose();
            poseStack.mulPose(Axis.XP.rotationDegrees((float) tilt));
            tiltPushed = true;
            SunPath.markApplied(tilt);
        } catch (Throwable t) {
            tiltFailed = true;
            SunPath.markApplied(0.0);
            SunFlareMod.LOG.error("[SunFlare] the sun angle turned itself off after an error", t);
        }
    }

    /** Called when the game has drawn the sun, the moon and the stars. */
    public static void tiltEnd(PoseStack poseStack) {
        if (!tiltPushed) return;
        tiltPushed = false;
        try {
            poseStack.popPose();
        } catch (Throwable t) {
            tiltFailed = true;
            SunPath.markApplied(0.0);
            SunFlareMod.LOG.error("[SunFlare] the sun angle turned itself off after an error", t);
        }
    }

    // ---- fog ---------------------------------------------------------------------------------------------------------------

    /**
     * The colour of the fog and of the empty space beyond the world: the horizon colour of the sky, so the world melts into the sky.
     * Null leaves the game's own colour (the setting is off, the player is under water or in lava, a blindness or darkness effect
     * is on, or the dimension is not an overworld). The game darkens the fog far below the world and in boss fights; this does the same.
     */
    public static Vector4f fogColor(Camera camera, ClientLevel level, float darken) {
        if (!SkySettings.skyColors() || fogFailed || camera == null || level == null) return null;
        try {
            if (!openOverworld(camera, level)) return null;
            double[] c = new double[3];
            SkyColors.horizon(palette(level), c);
            float r = (float) c[0];
            float g = (float) c[1];
            float b = (float) c[2];
            float x = (float) (((float) camera.getPosition().y - level.getMinY()) * level.getLevelData().getClearColorScale());
            if (x < 1.0F) {
                if (x < 0.0F) x = 0.0F;
                x *= x;
                r *= x;
                g *= x;
                b *= x;
            }
            if (darken > 0.0F) {
                r = r * (1.0F - darken) + r * 0.7F * darken;
                g = g * (1.0F - darken) + g * 0.6F * darken;
                b = b * (1.0F - darken) + b * 0.6F * darken;
            }
            return new Vector4f(r, g, b, 1.0F);
        } catch (Throwable t) {
            fogFailed = true;
            SunFlareMod.LOG.error("[SunFlare] the sky fog colour turned itself off after an error", t);
            return null;
        }
    }

    /**
     * The terrain fog with a softer start (see {@link FogCurve}); everything else about it stays as the game made it. Only the plain
     * fog of an open overworld is changed: not the sky fog, not thick fog (boss fights, foggy biomes), water, lava, powder snow or the
     * fog of blindness and darkness.
     */
    public static FogParameters fogParameters(FogParameters vanilla, Camera camera, boolean terrain, boolean thick) {
        if (!SkySettings.softFog() || fogFailed || !terrain || thick || vanilla == null || vanilla == FogParameters.NO_FOG || camera == null) return vanilla;
        try {
            ClientLevel level = Minecraft.getInstance().level;
            if (level == null || !openOverworld(camera, level)) return vanilla;
            float end = vanilla.end();
            float start = FogCurve.start(end, vanilla.start(), level.getRainLevel(1.0f), palette(level).warmth);
            if (!(start < vanilla.start())) return vanilla;
            return new FogParameters(start, end, vanilla.shape(), vanilla.red(), vanilla.green(), vanilla.blue(), vanilla.alpha());
        } catch (Throwable t) {
            fogFailed = true;
            SunFlareMod.LOG.error("[SunFlare] the soft fog turned itself off after an error", t);
            return vanilla;
        }
    }

    private static boolean openOverworld(Camera camera, ClientLevel level) {
        if (level.effects().skyType() != DimensionSpecialEffects.SkyType.OVERWORLD) return false;
        if (camera.getFluidInCamera() != FogType.NONE) return false;
        Entity entity = camera.getEntity();
        return !(entity instanceof LivingEntity living && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS)));
    }

    private static SkyColors.Palette palette(ClientLevel level) {
        long time = level.getDayTime();
        float rain = level.getRainLevel(1.0f);
        float thunder = level.getThunderLevel(1.0f);
        int moon = level.getMoonPhase();
        if (time != paletteTime || rain != paletteRain || thunder != paletteThunder || moon != paletteMoon) {
            SkyColors.palette(time, moon, rain, thunder, PALETTE);
            paletteTime = time;
            paletteRain = rain;
            paletteThunder = thunder;
            paletteMoon = moon;
        }
        return PALETTE;
    }

    // ---- shapes, made once ---------------------------------------------------------------------------------------------------

    private static final int DOME_RINGS = SkyLayout.DOME_RINGS.length;
    private static final int DOME_SEGMENTS = SkyLayout.DOME_SEGMENTS;
    private static final float[][][] DOME_POS = new float[DOME_RINGS][DOME_SEGMENTS + 1][3];
    private static final double[] DOME_SIN = new double[DOME_RINGS];

    private static final int CLOUD_RINGS = SkyLayout.CLOUD_RINGS.length;
    private static final int CLOUD_SEGMENTS = SkyLayout.CLOUD_SEGMENTS;
    private static final double[][][] CLOUD_DIR = new double[CLOUD_RINGS][CLOUD_SEGMENTS][3];
    // used on the render thread only: where in the cloud picture every vertex of the dome reads it this frame
    private static final float[][] CLOUD_U = new float[CLOUD_RINGS][CLOUD_SEGMENTS];
    private static final float[][] CLOUD_V = new float[CLOUD_RINGS][CLOUD_SEGMENTS];
    private static final double[] CLOUD_UV = new double[2];

    static {
        for (int r = 0; r < DOME_RINGS; r++) {
            DOME_SIN[r] = Math.sin(Math.toRadians(SkyLayout.DOME_RINGS[r]));
            for (int s = 0; s <= DOME_SEGMENTS; s++) SkyLayout.domeVertex(r, s, DOME_POS[r][s]);
        }
        for (int r = 0; r < CLOUD_RINGS; r++) {
            for (int s = 0; s < CLOUD_SEGMENTS; s++) SkyLayout.direction(SkyLayout.CLOUD_RINGS[r], s, CLOUD_SEGMENTS, CLOUD_DIR[r][s]);
        }
    }

    // ---- sky colours: the dome ---------------------------------------------------------------------------------------------------

    /**
     * Draws the coloured dome in place of the game's flat sky disc. Returns true when it did (the caller then skips the disc), false when
     * the game should draw its own sky: the setting is off, the player is under water, a mob effect changes the sky, or an error turned
     * the dome off.
     */
    public static boolean drawDome() {
        domeDrawn = false;
        if (!SkySettings.skyColors() || domeFailed) return false;
        FogParameters previousFog = null;
        boolean stateChanged = false;
        try {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null) return false;
            Camera camera = mc.gameRenderer.getMainCamera();
            if (!openOverworld(camera, level)) return false;
            SkyColors.Palette p = palette(level);
            float[] cr = new float[DOME_RINGS];
            float[] cg = new float[DOME_RINGS];
            float[] cb = new float[DOME_RINGS];
            double[] c = new double[3];
            for (int r = 0; r < DOME_RINGS; r++) {
                SkyColors.sky(p, DOME_SIN[r], c);
                cr[r] = (float) c[0];
                cg[r] = (float) c[1];
                cb[r] = (float) c[2];
            }
            previousFog = RenderSystem.getShaderFog();
            stateChanged = true;
            RenderSystem.setShaderFog(FogParameters.NO_FOG);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            RenderSystem.setShader(CoreShaders.POSITION_COLOR);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (int r = 0; r < DOME_RINGS - 1; r++) {
                for (int s = 0; s < DOME_SEGMENTS; s++) {
                    domeVertex(buf, r, s, cr, cg, cb);
                    domeVertex(buf, r, s + 1, cr, cg, cb);
                    domeVertex(buf, r + 1, s + 1, cr, cg, cb);
                    domeVertex(buf, r + 1, s, cr, cg, cb);
                }
            }
            MeshData mesh = buf.build();
            if (mesh != null) BufferUploader.drawWithShader(mesh);
            endDraw(previousFog);
            domeDrawn = true;
            return true;
        } catch (Throwable t) {
            domeFailed = true;
            domeDrawn = false;
            if (stateChanged) endDraw(previousFog);
            SunFlareMod.LOG.error("[SunFlare] the sky colours turned themselves off after an error", t);
            return false;
        }
    }

    private static void domeVertex(BufferBuilder buf, int ring, int seg, float[] r, float[] g, float[] b) {
        float[] p = DOME_POS[ring][seg];
        buf.addVertex(p[0], p[1], p[2]).setColor(r[ring], g[ring], b[ring], 1.0f);
    }

    /** True when the dome was drawn in this frame: the game's own orange sunrise and sunset glow is then left out (the horizon colour does it). */
    public static boolean skipsSunsetFan() {
        return domeDrawn;
    }

    /** Puts the drawing state back the way the game expects it after a sky draw. */
    private static void endDraw(FogParameters previousFog) {
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableDepthTest();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        if (previousFog != null) RenderSystem.setShaderFog(previousFog);
    }

    // ---- realistic clouds ---------------------------------------------------------------------------------------------------------

    /**
     * Draws the realistic clouds, after the sun, the moon and the stars (so the sun goes behind a cloud). The clouds are drawn only where
     * the game would draw its own: the overworld, when the Clouds video setting is not Off, and when the player is not under water.
     * They are one picture of the whole sky ({@link CloudPicture}), drawn once on a dome around the player; every frame the picture is
     * slid a little ({@link CloudDome#warp}) to follow the wind and the player's steps, so the clouds move smoothly.
     */
    public static void drawClouds() {
        if (!SkySettings.realClouds()) {
            CloudPicture.freeIfUnused();
            return;
        }
        if (cloudsFailed || CloudPicture.failed) return;
        FogParameters previousFog = null;
        boolean stateChanged = false;
        try {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null || mc.options.cloudStatus().get() == CloudStatus.OFF) return;
            if (level.effects().skyType() != DimensionSpecialEffects.SkyType.OVERWORLD || Float.isNaN(level.effects().getCloudHeight())) return;
            Camera camera = mc.gameRenderer.getMainCamera();
            if (camera.getFluidInCamera() != FogType.NONE) return;

            net.minecraft.world.phys.Vec3 pos = camera.getPosition();
            double seconds = (System.nanoTime() - START_NANOS) / 1.0e9;
            CloudPicture.service(pos.x, pos.y, pos.z, seconds, SkySettings.cloudQuality(), level.getDayTime(), level.getMoonPhase(),
                level.getRainLevel(1.0f), level.getThunderLevel(1.0f));
            if (!CloudPicture.ready()) return;

            // where every vertex of the dome reads the picture now
            double[] stamp = CloudPicture.stamp();
            for (int r = 0; r < CLOUD_RINGS; r++) {
                for (int s = 0; s < CLOUD_SEGMENTS; s++) {
                    double[] d = CLOUD_DIR[r][s];
                    CloudDome.warp(d[0], d[1], d[2], pos.x, pos.y, pos.z, seconds, stamp, CLOUD_UV);
                    CLOUD_U[r][s] = edge(CLOUD_UV[0]);
                    CLOUD_V[r][s] = edge(CLOUD_UV[1]);
                }
            }

            previousFog = RenderSystem.getShaderFog();
            stateChanged = true;
            RenderSystem.setShaderFog(FogParameters.NO_FOG);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            // the picture holds colours already multiplied by their opacity
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.disableCull();
            RenderSystem.setShader(CoreShaders.POSITION_TEX_COLOR);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            RenderSystem.setShaderTexture(0, CloudPicture.textureId());
            drawCloudDome();
            endDraw(previousFog);
        } catch (Throwable t) {
            cloudsFailed = true;
            if (stateChanged) endDraw(previousFog);
            SunFlareMod.LOG.error("[SunFlare] the realistic clouds turned themselves off after an error", t);
        }
    }

    /** Keeps a coordinate of the picture off its very edge. */
    private static float edge(double c) {
        return (float) (c < 0.002 ? 0.002 : (c > 0.998 ? 0.998 : c));
    }

    /** The dome the picture is drawn on: rings from straight up down to where the clouds have faded out, one draw call. */
    private static void drawCloudDome() {
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int r = 0; r < CLOUD_RINGS - 1; r++) {
            for (int s = 0; s < CLOUD_SEGMENTS; s++) {
                int next = (s + 1) % CLOUD_SEGMENTS;
                cloudVertex(buf, r, s);
                cloudVertex(buf, r, next);
                cloudVertex(buf, r + 1, next);
                cloudVertex(buf, r + 1, s);
            }
        }
        MeshData mesh = buf.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    private static void cloudVertex(BufferBuilder buf, int ring, int seg) {
        double[] d = CLOUD_DIR[ring][seg];
        buf.addVertex((float) (d[0] * SkyLayout.DOME_RADIUS), (float) (d[1] * SkyLayout.DOME_RADIUS), (float) (d[2] * SkyLayout.DOME_RADIUS))
            .setUv(CLOUD_U[ring][seg], CLOUD_V[ring][seg])
            .setColor(1.0f, 1.0f, 1.0f, 1.0f);
    }
}
