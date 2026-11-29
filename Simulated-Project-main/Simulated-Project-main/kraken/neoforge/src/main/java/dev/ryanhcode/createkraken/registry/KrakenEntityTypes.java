package dev.ryanhcode.createkraken.registry;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.TentacleEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class KrakenEntityTypes {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, CreateKraken.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<TentacleEntity>> TENTACLE =
            ENTITY_TYPES.register("tentacle", () -> EntityType.Builder
                    .of(TentacleEntity::new, MobCategory.MISC)
                    .sized(6.5F, 33.0F)
                    .clientTrackingRange(16)
                    .updateInterval(3)
                    .build(ResourceKey.create(
                            Registries.ENTITY_TYPE,
                            ResourceLocation.fromNamespaceAndPath(CreateKraken.MOD_ID, "tentacle")
                    )));

    private KrakenEntityTypes() {
    }
}
