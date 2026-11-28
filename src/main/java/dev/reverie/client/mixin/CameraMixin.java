package dev.reverie.client.mixin;

import dev.reverie.client.camera.CameraController;
import dev.reverie.core.camera.CameraSample;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces the camera pose after vanilla has computed it, while freecam or path playback is active. */
@Mixin(Camera.class)
public abstract class CameraMixin {

    @Invoker("setPosition")
    protected abstract void reverie$setPosition(double x, double y, double z);

    @Invoker("setRotation")
    protected abstract void reverie$setRotation(float yaw, float pitch);

    @Inject(method = "update", at = @At("TAIL"))
    private void reverie$override(DeltaTracker deltaTracker, CallbackInfo ci) {
        CameraSample pose = CameraController.update();
        if (pose == null) {
            return;
        }
        reverie$setPosition(pose.pos().x(), pose.pos().y(), pose.pos().z());
        reverie$setRotation((float) pose.yaw(), (float) pose.pitch());
    }
}
