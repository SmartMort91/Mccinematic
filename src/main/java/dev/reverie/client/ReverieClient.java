package dev.reverie.client;

import dev.reverie.client.camera.CameraController;
import dev.reverie.client.gui.ReverieScreen;
import dev.reverie.client.hud.ReverieHud;
import dev.reverie.client.world.WorldController;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;

/** Client entrypoint: wires keybinds, the HUD, the per-tick update and clean shutdown. */
public final class ReverieClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        ReverieRuntime.init();
        Keybinds.register();
        ReverieHud.register();

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(ReverieRuntime.get()::shutdown);
    }

    private void onTick(Minecraft mc) {
        ReverieRuntime rt = ReverieRuntime.get();

        while (Keybinds.openGui.consumeClick()) {
            if (mc.gui.screen() == null) {
                mc.setScreenAndShow(new ReverieScreen());
            }
        }
        while (Keybinds.toggleFreecam.consumeClick()) {
            if (mc.gui.screen() == null) {
                CameraController.toggleFreecam(mc);
            }
        }
        while (Keybinds.addKeyframe.consumeClick()) {
            if (mc.gui.screen() == null) {
                rt.addKeyframe(mc);
            }
        }
        while (Keybinds.playPath.consumeClick()) {
            if (mc.gui.screen() == null) {
                rt.togglePathPlayback(mc);
            }
        }

        CameraController.tick(mc);
        rt.director().tick(mc);
        WorldController.tick(mc);
        rt.tick();
    }
}
