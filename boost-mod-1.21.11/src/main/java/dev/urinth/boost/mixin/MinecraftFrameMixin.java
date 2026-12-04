package dev.urinth.boost.mixin;

import dev.urinth.boost.BoostGame;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The start of every pass of the game's main loop, which is one frame. Boost only reads the clock there, so it can see
 * the frame rate collapse within half a second instead of waiting for the game's own counter (renewed once a second).
 * The handler takes no arguments on purpose, so a changed signature of the game's method cannot break it. When the hook
 * does not apply on some game version, Boost keeps working on the once-a-second counter, as before.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftFrameMixin {
    @Inject(method = "runTick", at = @At("HEAD"), require = 0)
    private void urinth$frame(CallbackInfo ci) {
        BoostGame.frame();
    }
}
