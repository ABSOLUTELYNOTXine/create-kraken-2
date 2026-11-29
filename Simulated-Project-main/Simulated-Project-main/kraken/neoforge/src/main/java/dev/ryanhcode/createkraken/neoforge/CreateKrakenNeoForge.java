package dev.ryanhcode.createkraken.neoforge;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.registry.KrakenEntityTypes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(CreateKraken.MOD_ID)
public final class CreateKrakenNeoForge {
    public CreateKrakenNeoForge(final IEventBus modBus) {
        KrakenEntityTypes.ENTITY_TYPES.register(modBus);
    }
}
