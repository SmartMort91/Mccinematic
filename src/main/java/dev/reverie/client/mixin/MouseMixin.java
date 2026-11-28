package dev.reverie.client.mixin;

import dev.reverie.client.camera.CameraController;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** In freecam the mouse wheel sets flight speed instead of cycling the hotbar. */
@Mixin(MouseHandler.class)
public abstract class MouseMixin {

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void reverie$scrollSpeed(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (CameraController.mode() != CameraController.Mode.FREECAM) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui.screen() != null) {
            return; // let open GUIs (including REVERIE's) handle the wheel themselves
        }
        CameraController.adjustSpeed(vertical);
        ci.cancel();
    }
}
