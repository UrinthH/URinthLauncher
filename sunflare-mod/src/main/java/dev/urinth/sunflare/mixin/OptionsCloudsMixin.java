package dev.urinth.sunflare.mixin;

import dev.urinth.sunflare.CloudFar;
import dev.urinth.sunflare.SkyLook;
import dev.urinth.sunflare.SunFlareMod;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The game asks Options.getCloudsType whether and how to draw the clouds, and below render distance 4 it answers OFF whatever the
 * player chose (the 1.21.4 code is: if the effective render distance is at least 4 the chosen status, otherwise OFF). On render
 * distance 2 that means no clouds ever, with Fast or with Fancy. When the answer is OFF but the player chose Fast or Fancy, this gives
 * the player's choice back. A player who chose Off keeps Off. Sodium asks the same question, so it follows.
 *
 * <p>While the realistic clouds are on they replace both, so the answer is OFF for the game and for Sodium; the realistic clouds read the
 * player's own choice (Off hides them too).
 */
@Mixin(Options.class)
public abstract class OptionsCloudsMixin {
    @Shadow
    public abstract OptionInstance<CloudStatus> cloudStatus();

    @Shadow
    public abstract int getEffectiveRenderDistance();

    @Inject(method = "getCloudsType", at = @At("RETURN"), cancellable = true, require = 0)
    private void urinth$cloudsBelowRenderDistanceFour(CallbackInfoReturnable<CloudStatus> cir) {
        // the realistic clouds are drawn by the sky code instead (SkyLook), so neither the game's clouds nor Sodium's are drawn
        if (SkyLook.replacesGameClouds()) {
            cir.setReturnValue(CloudStatus.OFF);
            return;
        }
        CloudStatus chosen = cloudStatus().get();
        if (!CloudFar.switchBackOn(cir.getReturnValue() == CloudStatus.OFF, chosen != CloudStatus.OFF)) return;
        cir.setReturnValue(chosen);
        String line = CloudFar.reportKeptOn(getEffectiveRenderDistance(), chosen.name());
        if (line != null) SunFlareMod.note(line);
    }
}
