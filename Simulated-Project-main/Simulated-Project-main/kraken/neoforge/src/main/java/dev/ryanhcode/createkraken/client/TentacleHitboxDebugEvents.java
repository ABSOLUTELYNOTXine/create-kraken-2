package dev.ryanhcode.createkraken.client;

import dev.ryanhcode.createkraken.CreateKraken;
import net.minecraft.network.chat.Component;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = CreateKraken.MOD_ID, value = Dist.CLIENT)
public final class TentacleHitboxDebugEvents {
    private TentacleHitboxDebugEvents() {
    }

    @SubscribeEvent
    public static void onClientTick(final ClientTickEvent.Post event) {
        while (TentacleHitboxKeybind.TOGGLE.consumeClick()) {
            final boolean enabled = TentacleHitboxDebug.toggle();
            final Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(
                        Component.translatable(enabled
                                ? "message.create_kraken.hitboxes_enabled"
                                : "message.create_kraken.hitboxes_disabled"),
                        true
                );
            }
        }
    }
}
