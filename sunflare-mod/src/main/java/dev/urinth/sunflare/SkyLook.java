package dev.urinth.sunflare;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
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
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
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
 *   <li><b>Realistic Clouds</b>: soft, shaded clouds with depth, drawn as a few stacked slices of a cloud slab ({@link CloudField}) at the
 *   heights of the pack's clouds, instead of the blocky ones.</li>
 * </ul>
 * The game's sky code calls into this class through the mixins {@code SkyRendererMixin} and {@code FogRendererMixin}. Everything that
 * draws is wrapped so that one error turns only that part off (and the game draws its own sky, fog or clouds again) instead of crashing.
 * The sky is drawn from a few hundred vertices; the cloud slices are made once on a background thread and then only drawn as pictures.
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
     * Whether the game's own clouds are hidden because the realistic ones are drawn in their place. Until the cloud pictures are made
     * (a fraction of a second after the first sky) the game's own clouds stay.
     */
    public static boolean replacesGameClouds() {
        if (!SkySettings.realClouds() || cloudsFailed || CloudPictures.failed || !CloudPictures.ready()) return false;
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
    /** How far out a flat layer is seen at a ring, per block of height above the player (the cotangent of the ring's height). */
    private static final double[] CLOUD_COT = new double[CLOUD_RINGS];
    private static final double[] CLOUD_COS = new double[CLOUD_SEGMENTS + 1];
    private static final double[] CLOUD_SINA = new double[CLOUD_SEGMENTS + 1];
    private static final double[][][] CLOUD_DIR = new double[CLOUD_RINGS][CLOUD_SEGMENTS][3];
    private static final double[] CLOUD_SIN = new double[CLOUD_RINGS];
    // used on the render thread only: the colour of every cloud vertex (the same for all slices) and how much each ring shows
    private static final float[][][] CLOUD_COL = new float[CLOUD_RINGS][CLOUD_SEGMENTS][3];
    private static final float[] CLOUD_FADE = new float[CLOUD_RINGS];

    static {
        for (int r = 0; r < DOME_RINGS; r++) {
            DOME_SIN[r] = Math.sin(Math.toRadians(SkyLayout.DOME_RINGS[r]));
            for (int s = 0; s <= DOME_SEGMENTS; s++) SkyLayout.domeVertex(r, s, DOME_POS[r][s]);
        }
        for (int r = 0; r < CLOUD_RINGS; r++) {
            CLOUD_SIN[r] = Math.sin(Math.toRadians(SkyLayout.CLOUD_RINGS[r]));
            CLOUD_COT[r] = SkyLayout.reach(1.0, SkyLayout.CLOUD_RINGS[r]);
            for (int s = 0; s < CLOUD_SEGMENTS; s++) SkyLayout.direction(SkyLayout.CLOUD_RINGS[r], s, CLOUD_SEGMENTS, CLOUD_DIR[r][s]);
        }
        for (int s = 0; s <= CLOUD_SEGMENTS; s++) {
            double a = s * (2.0 * Math.PI / CLOUD_SEGMENTS);
            CLOUD_COS[s] = Math.cos(a);
            CLOUD_SINA[s] = Math.sin(a);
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
     * They are a few flat slices of a cloud slab at the real cloud heights, each one picture. The highest slice is drawn first and the
     * lower ones over it, so you look up at the flat underside of the clouds and see their tops over the edges.
     */
    public static void drawClouds() {
        if (!SkySettings.realClouds()) {
            CloudPictures.freeIfUnused();
            return;
        }
        if (cloudsFailed || CloudPictures.failed) return;
        FogParameters previousFog = null;
        boolean stateChanged = false;
        try {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null || mc.options.cloudStatus().get() == CloudStatus.OFF) return;
            if (level.effects().skyType() != DimensionSpecialEffects.SkyType.OVERWORLD || Float.isNaN(level.effects().getCloudHeight())) return;
            Camera camera = mc.gameRenderer.getMainCamera();
            if (camera.getFluidInCamera() != FogType.NONE) return;

            float rain = level.getRainLevel(1.0f);
            double overcast = SunMath.smoothstep(0.05, 0.85, rain);
            CloudPictures.service(overcast > 0.005, SkySettings.cloudDepth());
            if (!CloudPictures.ready()) return;
            boolean heavyReady = overcast > 0.005 && CloudPictures.heavyReady();
            float heavyWeight = heavyReady ? (float) overcast : 0.0f;
            float clearWeight = heavyReady ? (float) (1.0 - overcast) : 1.0f;

            SkyColors.Palette p = palette(level);
            double[] tint = new double[3];
            SkyColors.cloudTint(p, tint);
            double dim = 1.0 - 0.3 * level.getThunderLevel(1.0f);
            double[] horizon = new double[3];
            SkyColors.horizon(p, horizon);
            double[] sun = new double[3];
            SunMath.sunDirection(level.getDayTime(), sun);
            double sunUp = SkyLayout.sunUp(sun[1]);
            net.minecraft.world.phys.Vec3 pos = camera.getPosition();
            double[] phase = new double[2];
            SkyLayout.picturePhase(pos.x, pos.z, (System.nanoTime() - START_NANOS) / 1.0e9, phase);

            // colour of every vertex: the same for all slices and both pictures (only the alpha differs)
            for (int r = 0; r < CLOUD_RINGS; r++) {
                CLOUD_FADE[r] = (float) SkyLayout.cloudFade(CLOUD_SIN[r]);
                double haze = SkyLayout.cloudHaze(CLOUD_SIN[r]);
                for (int s = 0; s < CLOUD_SEGMENTS; s++) {
                    double[] d = CLOUD_DIR[r][s];
                    double glow = SkyLayout.silverLining(d[0] * sun[0] + d[1] * sun[1] + d[2] * sun[2], sunUp);
                    for (int k = 0; k < 3; k++) {
                        double base = SkyLayout.BASE_LIGHT * tint[k] * dim;
                        double light = base + (1.0 - base) * glow * tint[k];
                        CLOUD_COL[r][s][k] = (float) (light + (horizon[k] * 0.95 - light) * haze);
                    }
                }
            }

            previousFog = RenderSystem.getShaderFog();
            stateChanged = true;
            RenderSystem.setShaderFog(FogParameters.NO_FOG);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.disableCull();
            RenderSystem.setShader(CoreShaders.POSITION_TEX_COLOR);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            if (clearWeight > 0.005f) drawStack(CloudPictures.clearTextures(), clearWeight, pos.y, phase);
            if (heavyWeight > 0.005f) drawStack(CloudPictures.heavyTextures(), heavyWeight, pos.y, phase);
            endDraw(previousFog);
        } catch (Throwable t) {
            cloudsFailed = true;
            if (stateChanged) endDraw(previousFog);
            SunFlareMod.LOG.error("[SunFlare] the realistic clouds turned themselves off after an error", t);
        }
    }

    /** One set of slices, the highest first: a slice closer than {@link SkyLayout#MIN_GAP} above the player is left out. */
    private static void drawStack(DynamicTexture[] textures, float weight, double playerY, double[] phase) {
        double[] heights = CloudPictures.heights();
        int count = Math.min(textures.length, heights.length);
        for (int k = count - 1; k >= 0; k--) {
            if (textures[k] == null) continue;
            double gap = SkyLayout.sliceY(heights[k]) - playerY;
            if (gap < SkyLayout.MIN_GAP) continue;
            drawSlice(textures[k], weight, gap, phase);
        }
    }

    private static void drawSlice(DynamicTexture texture, float weight, double gap, double[] phase) {
        RenderSystem.setShaderTexture(0, texture.getId());
        float u0 = (float) phase[0];
        float v0 = (float) phase[1];
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int r = 0; r < CLOUD_RINGS - 1; r++) {
            for (int s = 0; s < CLOUD_SEGMENTS; s++) {
                int next = (s + 1) % CLOUD_SEGMENTS;
                cloudVertex(buf, r, s, s, gap, u0, v0, weight);
                cloudVertex(buf, r, s + 1, next, gap, u0, v0, weight);
                cloudVertex(buf, r + 1, s + 1, next, gap, u0, v0, weight);
                cloudVertex(buf, r + 1, s, s, gap, u0, v0, weight);
            }
        }
        MeshData mesh = buf.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    /**
     * A vertex of a slice: the point of the flat layer {@code gap} blocks above the player that lies in the direction of the ring and
     * segment, drawn at {@link SkyLayout#CLOUD_SCALE} of its real size, with the picture's coordinate there.
     */
    private static void cloudVertex(BufferBuilder buf, int ring, int seg, int colorSeg, double gap, float u0, float v0, float weight) {
        double reach = gap * CLOUD_COT[ring];
        double dx = reach * CLOUD_COS[seg];
        double dz = reach * CLOUD_SINA[seg];
        float[] c = CLOUD_COL[ring][colorSeg];
        buf.addVertex((float) (dx * SkyLayout.CLOUD_SCALE), (float) (gap * SkyLayout.CLOUD_SCALE), (float) (dz * SkyLayout.CLOUD_SCALE))
            .setUv(u0 + (float) (dx / CloudField.TILE_BLOCKS), v0 + (float) (dz / CloudField.TILE_BLOCKS))
            .setColor(c[0], c[1], c[2], CLOUD_FADE[ring] * weight);
    }

    /**
     * The cloud pictures: made on a background thread (a fraction of a second of work), turned into game textures on the render thread,
     * one slice per frame so the game does not stutter. The pictures for a sunny sky are made first; the heavier ones for rain only when
     * it rains. When the cloud depth setting changes they are made again with the new number of slices.
     */
    private static final class CloudPictures {
        private static final long SEED = 20261222L;

        static volatile boolean failed;

        private static volatile int generation;
        private static int depth;
        private static double[] heights = new double[0];
        private static volatile float[] field;
        private static final PictureSet CLEAR = new PictureSet("clouds_clear", CloudField.CLEAR_UMBRAL, false);
        private static final PictureSet HEAVY = new PictureSet("clouds_rain", CloudField.RAIN_UMBRAL, true);

        /** One set of slices (for sunny weather or for rain). */
        private static final class PictureSet {
            final String name;
            final double umbral;
            final boolean rainy;
            /** Handed over by the worker (guarded by this); [slice][mip level]. */
            NativeImage[][] images;
            DynamicTexture[] textures = new DynamicTexture[0];
            final ResourceLocation[] ids = new ResourceLocation[SkyLayout.MAX_SLICES];
            int uploaded;
            boolean started;
            volatile boolean ready;

            PictureSet(String name, double umbral, boolean rainy) {
                this.name = name;
                this.umbral = umbral;
                this.rainy = rainy;
            }

            ResourceLocation id(int k) {
                if (ids[k] == null) ids[k] = ResourceLocation.fromNamespaceAndPath("urinth_sunflare", name + "_" + k);
                return ids[k];
            }

            /** Forgets everything, giving back the textures (render thread). */
            void drop() {
                NativeImage[][] pending;
                synchronized (this) {
                    pending = images;
                    images = null;
                }
                close(pending);
                for (int k = 0; k < textures.length; k++) {
                    if (textures[k] != null) Minecraft.getInstance().getTextureManager().release(id(k));
                }
                textures = new DynamicTexture[0];
                uploaded = 0;
                started = false;
                ready = false;
            }
        }

        static boolean ready() {
            return CLEAR.ready;
        }

        static boolean heavyReady() {
            return HEAVY.ready;
        }

        static double[] heights() {
            return heights;
        }

        static DynamicTexture[] clearTextures() {
            return CLEAR.textures;
        }

        static DynamicTexture[] heavyTextures() {
            return HEAVY.textures;
        }

        /** Every frame the clouds are drawn: starts the work, takes a finished slice, notices a changed depth. Render thread. */
        static void service(boolean needHeavy, int wanted) {
            if (failed) return;
            if (wanted != depth) reset(wanted);
            serve(CLEAR);
            if (needHeavy && CLEAR.ready) serve(HEAVY);
        }

        /** The clouds are switched off: give the memory back (once). */
        static void freeIfUnused() {
            if (depth != 0) reset(0);
        }

        private static void reset(int wanted) {
            generation++;
            CLEAR.drop();
            HEAVY.drop();
            depth = wanted;
            heights = wanted > 0 ? SkyLayout.sliceHeights(wanted) : new double[0];
        }

        private static void serve(PictureSet set) {
            if (set.ready || depth == 0) return;
            NativeImage[][] images;
            synchronized (set) {
                images = set.images;
            }
            if (images != null) {
                int k = set.uploaded;
                if (k < images.length && images[k] != null) {
                    set.textures[k] = upload(images[k], set.id(k));
                    images[k] = null;
                    set.uploaded = k + 1;
                }
                if (set.uploaded >= images.length) {
                    synchronized (set) {
                        set.images = null;
                    }
                    set.ready = true;
                }
                return;
            }
            if (!set.started) {
                set.started = true;
                set.textures = new DynamicTexture[depth];
                start(set, generation, depth, heights);
            }
        }

        private static void start(PictureSet set, int gen, int slices, double[] sliceHeights) {
            Thread worker = new Thread(() -> {
                NativeImage[][] made = null;
                try {
                    float[] f = field;
                    if (f == null) {
                        synchronized (CloudPictures.class) {
                            if (field == null) field = CloudField.field(CloudField.SIZE, SEED);
                            f = field;
                        }
                    }
                    byte[][] base = CloudField.slices(f, CloudField.SIZE, set.umbral, set.rainy, sliceHeights);
                    made = new NativeImage[slices][];
                    for (int k = 0; k < slices; k++) {
                        made[k] = levels(base[k]);
                        base[k] = null;
                    }
                    boolean current;
                    synchronized (set) {
                        current = gen == generation;
                        if (current) set.images = made;
                    }
                    if (!current) close(made);
                } catch (Throwable t) {
                    failed = true;
                    close(made);
                    SunFlareMod.LOG.error("[SunFlare] the cloud pictures could not be made, the game's own clouds are used", t);
                }
            }, "urinth-clouds");
            worker.setDaemon(true);
            worker.setPriority(Thread.MIN_PRIORITY);
            worker.start();
        }

        /** The picture and its smaller mip levels, as game images. */
        private static NativeImage[] levels(byte[] base) {
            NativeImage[] images = new NativeImage[CloudField.MIP_LEVELS + 1];
            byte[] bytes = base;
            int size = CloudField.SIZE;
            for (int level = 0; level <= CloudField.MIP_LEVELS; level++) {
                images[level] = image(bytes, size);
                if (level < CloudField.MIP_LEVELS) {
                    bytes = CloudField.halve(bytes, size);
                    size /= 2;
                }
            }
            return images;
        }

        private static void close(NativeImage[][] sets) {
            if (sets == null) return;
            for (NativeImage[] levels : sets) close(levels);
        }

        private static void close(NativeImage[] levels) {
            if (levels == null) return;
            for (NativeImage image : levels) {
                if (image == null) continue;
                try {
                    image.close();
                } catch (Throwable ignored) {
                    // already closed or never allocated
                }
            }
        }

        /** Level 0 first, then the smaller levels; the texture repeats, so the picture tiles over the whole sky. */
        private static DynamicTexture upload(NativeImage[] levels, ResourceLocation id) {
            int n = CloudField.SIZE;
            DynamicTexture texture = new DynamicTexture(levels[0]);
            TextureUtil.prepareImage(texture.getId(), CloudField.MIP_LEVELS, n, n);
            texture.upload();
            for (int level = 1; level <= CloudField.MIP_LEVELS; level++) {
                texture.bind();
                levels[level].upload(level, 0, 0, true);
                levels[level] = null;
            }
            levels[0] = null;
            texture.setFilter(true, true);
            Minecraft.getInstance().getTextureManager().register(id, texture);
            return texture;
        }

        private static NativeImage image(byte[] rgba, int size) {
            NativeImage image = new NativeImage(NativeImage.Format.RGBA, size, size, false);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int o = (y * size + x) * 4;
                    image.setPixel(x, y, ((rgba[o + 3] & 0xFF) << 24) | ((rgba[o] & 0xFF) << 16) | ((rgba[o + 1] & 0xFF) << 8) | (rgba[o + 2] & 0xFF));
                }
            }
            return image;
        }
    }
}
