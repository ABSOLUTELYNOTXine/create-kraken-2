package dev.ryanhcode.createkraken.registry;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.TentacleModelScale;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class KrakenEntityTypes {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, CreateKraken.MOD_ID);

    // Keep the original registry ID working as the large variant for existing worlds/commands.
    public static final DeferredHolder<EntityType<?>, EntityType<TentacleEntity>> TENTACLE =
            registerTentacle("tentacle", TentacleModelScale.BIG_SCALE, 2.6F, 20.0F);

    public static final DeferredHolder<EntityType<?>, EntityType<TentacleEntity>> TENTACLE_BIG =
            registerTentacle("tentacle_big", TentacleModelScale.BIG_SCALE, 2.6F, 20.0F);

    public static final DeferredHolder<EntityType<?>, EntityType<TentacleEntity>> TENTACLE_SMALL =
            registerTentacle("tentacle_small", TentacleModelScale.SMALL_SCALE, 2.1F, 15.8F);

    private static DeferredHolder<EntityType<?>, EntityType<TentacleEntity>> registerTentacle(
            final String id,
            final float scale,
            final float width,
            final float height
    ) {
        return ENTITY_TYPES.register(id, () -> EntityType.Builder
                .<TentacleEntity>of((type, level) -> new TentacleEntity(type, level, scale), MobCategory.MISC)
                .sized(width, height)
                .clientTrackingRange(16)
                .updateInterval(3)
                .build(id));
    }

    private KrakenEntityTypes() {
    }
}
