package dev.urinth.sunflare.mixin;

import dev.urinth.sunflare.SkyLook;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogParameters;
import net.minecraft.client.renderer.FogRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The game's fog, in two parts that the "Sky Colors" and "Soft Fog" settings use:
 * <ul>
 *   <li>computeFogColor: the colour of the fog, which is also the colour of the empty space beyond the world, becomes the horizon colour of
 *   the coloured sky, so the world melts into the sky instead of into a grey-blue wall,</li>
 *   <li>setupFog: the terrain fog starts earlier and fades over a longer stretch (the end stays where the game put it).</li>
 * </ul>
 * Both return the game's own answer unchanged when the setting is off, under water, in lava, with a blindness or darkness effect and
 * outside the overworld.
 */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
    @Inject(method = "computeFogColor", at = @At("RETURN"), cancellable = true, require = 0)
    private static void urinth$horizonFogColour(Camera camera, float partialTick, ClientLevel level, int renderDistance, float darkenWorld,
                                                CallbackInfoReturnable<Vector4f> cir) {
        Vector4f color = SkyLook.fogColor(camera, level, darkenWorld);
        if (color != null) cir.setReturnValue(color);
    }

    @Inject(method = "setupFog", at = @At("RETURN"), cancellable = true, require = 0)
    private static void urinth$softerFog(Camera camera, FogRenderer.FogMode mode, Vector4f color, float renderDistance, boolean thick,
                                         float partialTick, CallbackInfoReturnable<FogParameters> cir) {
        FogParameters vanilla = cir.getReturnValue();
        FogParameters wanted = SkyLook.fogParameters(vanilla, camera, mode == FogRenderer.FogMode.FOG_TERRAIN, thick);
        if (wanted != vanilla) cir.setReturnValue(wanted);
    }
}
