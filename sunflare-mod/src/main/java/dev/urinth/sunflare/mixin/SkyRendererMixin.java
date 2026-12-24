package dev.urinth.sunflare.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.urinth.sunflare.SkyLook;
import net.minecraft.client.renderer.FogParameters;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.SkyRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The game's sky, drawn in the "sky" pass in this order: the flat sky disc, the orange glow at sunrise and sunset, then the sun, the moon
 * and the stars. Three small hooks, none of which changes how the game draws when the setting is off:
 * <ul>
 *   <li>renderSkyDisc: when Sky Colors is on, the coloured dome is drawn instead of the flat disc,</li>
 *   <li>renderSunriseAndSunset: skipped when the dome was drawn (its horizon colour does that job),</li>
 *   <li>renderSunMoonAndStars: turned by the Sun Angle first, and the realistic clouds are drawn after it (in front of the sun).</li>
 * </ul>
 * All of them do nothing, and the game draws as before, if the game's sky code looks different from the 1.21.4 one this was written for
 * (require = 0), and the code behind them turns the feature off by itself if drawing ever throws.
 */
@Mixin(SkyRenderer.class)
public abstract class SkyRendererMixin {
    @Inject(method = "renderSkyDisc", at = @At("HEAD"), cancellable = true, require = 0)
    private void urinth$colouredSky(float red, float green, float blue, CallbackInfo ci) {
        if (SkyLook.drawDome()) ci.cancel();
    }

    @Inject(method = "renderSunriseAndSunset", at = @At("HEAD"), cancellable = true, require = 0)
    private void urinth$noFlatSunsetGlow(PoseStack poseStack, MultiBufferSource.BufferSource bufferSource, float sunAngle, int color, CallbackInfo ci) {
        if (SkyLook.skipsSunsetFan()) ci.cancel();
    }

    @Inject(method = "renderSunMoonAndStars", at = @At("HEAD"), require = 0)
    private void urinth$tiltTheSky(PoseStack poseStack, MultiBufferSource.BufferSource bufferSource, float timeOfDay, int moonPhase,
                                   float rainBrightness, float starBrightness, FogParameters fogParameters, CallbackInfo ci) {
        SkyLook.tiltBegin(poseStack);
    }

    @Inject(method = "renderSunMoonAndStars", at = @At("RETURN"), require = 0)
    private void urinth$cloudsAfterTheSun(PoseStack poseStack, MultiBufferSource.BufferSource bufferSource, float timeOfDay, int moonPhase,
                                          float rainBrightness, float starBrightness, FogParameters fogParameters, CallbackInfo ci) {
        SkyLook.tiltEnd(poseStack);
        SkyLook.drawClouds();
    }
}
