package dev.ryanhcode.createkraken.neoforge;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.TentaclePhysicsHandler;
import dev.ryanhcode.createkraken.registry.KrakenEntityTypes;
import dev.ryanhcode.createkraken.registry.KrakenItems;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.fml.common.Mod;

@Mod(CreateKraken.MOD_ID)
public final class CreateKrakenNeoForge {
    public CreateKrakenNeoForge(final IEventBus modBus) {
        KrakenEntityTypes.ENTITY_TYPES.register(modBus);
        KrakenItems.ITEMS.register(modBus);
        SableEventPlatform.INSTANCE.onPhysicsTick(TentaclePhysicsHandler::physicsTick);
        NeoForge.EVENT_BUS.addListener(TentaclePlayerCaptureEvents::onPlayerTickPost);
    }
}
