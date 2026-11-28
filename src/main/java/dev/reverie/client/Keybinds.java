package dev.reverie.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/** REVERIE key bindings (rebindable in Options > Controls). */
final class Keybinds {

    static KeyMapping openGui;
    static KeyMapping toggleFreecam;
    static KeyMapping addKeyframe;
    static KeyMapping playPath;

    private Keybinds() {
    }

    static void register() {
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("reverie", "main"));
        openGui = make("key.reverie.open_gui", InputConstants.KEY_F7, category);
        toggleFreecam = make("key.reverie.toggle_freecam", InputConstants.KEY_F8, category);
        addKeyframe = make("key.reverie.add_keyframe", InputConstants.KEY_F9, category);
        playPath = make("key.reverie.play_path", InputConstants.KEY_F10, category);
    }

    private static KeyMapping make(String id, int key, KeyMapping.Category category) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(id, InputConstants.Type.KEYSYM, key, category));
    }
}
