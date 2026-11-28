package dev.reverie.client.mixin;

import dev.reverie.client.camera.CameraController;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the real player standing still while the camera is detached. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void reverie$cancelTravel(Vec3 movementInput, CallbackInfo ci) {
        if (!CameraController.isActive()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client != null && (LivingEntity) (Object) this == client.player) {
            ci.cancel();
        }
    }
}
