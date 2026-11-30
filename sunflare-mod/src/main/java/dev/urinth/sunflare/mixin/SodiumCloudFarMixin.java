package dev.urinth.sunflare.mixin;

import dev.urinth.sunflare.CloudReach;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Sodium draws the clouds in CloudRenderer.render and hands the camera's projection matrix straight to the draw call, which cuts off
 * everything beyond the camera's far plane (4 times the render distance: 128 blocks at render distance 2, where the clouds are 192
 * blocks up). The first matrix of that method is the projection; this replaces it, for that one call, with a copy whose far plane
 * reaches {@link dev.urinth.sunflare.CloudFar#REACH} blocks when the camera's is shorter. The game's own matrix is never changed, so
 * nothing else is drawn any farther. The target and the method are looked up by name, so without Sodium (or with a Sodium that changed
 * this) the game just draws the clouds as it did.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.immediate.CloudRenderer")
public abstract class SodiumCloudFarMixin {
    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 0)
    private Matrix4f urinth$longerCloudReach(Matrix4f projection) {
        return CloudReach.widen(projection);
    }
}
