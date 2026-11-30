package dev.ryanhcode.createkraken.neoforge;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.TentaclePhysicsHandler;
import dev.ryanhcode.createkraken.entity.TentaclePlayerCollisionEvents;
import dev.ryanhcode.createkraken.registry.KrakenEntityTypes;
import dev.ryanhcode.createkraken.registry.KrakenItems;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

@Mod(CreateKraken.MOD_ID)
public final class CreateKrakenNeoForge {
    public CreateKrakenNeoForge(final IEventBus modBus) {
        KrakenEntityTypes.ENTITY_TYPES.register(modBus);
        KrakenItems.ITEMS.register(modBus);
        NeoForge.EVENT_BUS.addListener(TentaclePlayerCollisionEvents::onPlayerTickPost);
        SableEventPlatform.INSTANCE.onPhysicsTick(TentaclePhysicsHandler::physicsTick);
    }
}
