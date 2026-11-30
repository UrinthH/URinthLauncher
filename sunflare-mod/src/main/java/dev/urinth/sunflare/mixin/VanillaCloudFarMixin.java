package dev.urinth.sunflare.mixin;

import dev.urinth.sunflare.CloudReach;
import net.minecraft.client.renderer.CloudRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * The same longer cloud reach for the game's own clouds, which draw when Sodium is not there. The game's CloudRenderer.render takes
 * the model view matrix first and the projection second (render(color, status, height, modelView, projection, camera, ticks)), so the
 * projection is the second matrix. If that were not so, the matrix would not look like a perspective projection and CloudReach would
 * leave it alone.
 */
@Mixin(CloudRenderer.class)
public abstract class VanillaCloudFarMixin {
    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, ordinal = 1, require = 0)
    private Matrix4f urinth$longerCloudReach(Matrix4f projection) {
        return CloudReach.widen(projection);
    }
}
