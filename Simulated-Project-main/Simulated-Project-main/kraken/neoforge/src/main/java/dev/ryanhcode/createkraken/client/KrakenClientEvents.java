package dev.ryanhcode.createkraken.client;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.registry.KrakenEntityTypes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

@EventBusSubscriber(modid = CreateKraken.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class KrakenClientEvents {
    private KrakenClientEvents() {
    }

    @SubscribeEvent
    public static void registerRenderers(final EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(KrakenEntityTypes.TENTACLE.get(), TentacleRenderer::new);
    }

    @SubscribeEvent
    public static void registerKeyMappings(final RegisterKeyMappingsEvent event) {
        event.register(TentacleHitboxKeybind.TOGGLE);
    }
}
