package dev.reverie.client.hud;

import dev.reverie.client.ReverieRuntime;
import dev.reverie.client.camera.CameraController;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** Small in-world status chip (freecam / playback) and the latest toast message. */
public final class ReverieHud {

    private ReverieHud() {
    }

    public static void register() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("reverie", "status"), ReverieHud::render);
    }

    private static void render(GuiGraphicsExtractor g, net.minecraft.client.DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        ReverieRuntime rt = ReverieRuntime.get();
        if (rt == null) {
            return;
        }
        int w = g.guiWidth();
        String toast = rt.toastText();
        if (toast != null) {
            g.centeredText(mc.font, toast, w / 2, 14, 0xFFE8A55F);
        }
        if (!rt.settings().hudHints) {
            return;
        }
        String chip = switch (CameraController.mode()) {
            case FREECAM -> "REVERIE  freecam   F8 exit   F9 keyframe   scroll: speed";
            case PLAYBACK -> "REVERIE  playing   F10 stop";
            default -> null;
        };
        if (chip != null) {
            int tw = mc.font.width(chip);
            int x = (w - tw) / 2;
            g.fill(x - 6, 2, x + tw + 6, 13, 0xA0000000);
            g.text(mc.font, chip, x, 4, 0xFFF0C674, true);
        }
    }
}
