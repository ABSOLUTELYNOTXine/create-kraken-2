package dev.ryanhcode.createkraken.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

public final class TentacleHitboxKeybind {
    public static final KeyMapping TOGGLE = new KeyMapping(
            "key.create_kraken.toggle_hitboxes",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K,
            "key.categories.misc"
    );

    private TentacleHitboxKeybind() {
    }
}
