package dev.reverie.client.mixin;

import dev.reverie.client.camera.CameraController;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Redirects mouse look from the player's head to the detached camera. */
@Mixin(Entity.class)
public abstract class EntityMixin {

    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void reverie$redirectLook(double cursorDeltaX, double cursorDeltaY, CallbackInfo ci) {
        if (!CameraController.isActive()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client != null && (Entity) (Object) this == client.player) {
            CameraController.applyMouseDelta(cursorDeltaX, cursorDeltaY);
            ci.cancel();
        }
    }
}
