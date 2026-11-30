package dev.ryanhcode.createkraken.mixin;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.TentaclePhysicsHandler;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

@Mixin(Entity.class)
public abstract class EntityPlayerCollisionMixin {
    @Unique
    private static final Map<Player, Integer> LAST_PLAYER_PROBE_TICK = new WeakHashMap<>();

    @Inject(method = "collectColliders", at = @At("RETURN"), cancellable = true, remap = false)
    private static void create_kraken$addTentacleColliders(
            final Entity movingEntity,
            final Level level,
            final List<VoxelShape> existingColliders,
            final AABB movementBounds,
            final CallbackInfoReturnable<List<VoxelShape>> cir
    ) {
        if (!(movingEntity instanceof Player player) || !player.isAlive() || player.isSpectator()) {
            return;
        }

        final Set<TentacleEntity> tentacles = Collections.newSetFromMap(new IdentityHashMap<>());
        tentacles.addAll(TentaclePhysicsHandler.getTracked(level));
        tentacles.addAll(level.getEntitiesOfClass(
                TentacleEntity.class,
                movementBounds.inflate(40.0)
        ));
        if (tentacles.isEmpty()) {
            return;
        }

        final AABB queryBounds = movementBounds.inflate(1.0E-4);
        final List<VoxelShape> collisions = new ArrayList<>(cir.getReturnValue());
        int addedShapes = 0;
        final SegmentCollisionRig rig = SegmentCollisionRig.instance();

        for (final TentacleEntity tentacle : tentacles) {
            if (tentacle.isRemoved() || !tentacle.isAlive()) {
                continue;
            }

            for (final SegmentCollisionRig.WorldHitbox hitbox : rig.transform(tentacle, 1.0F)) {
                final AABB blockLikeBounds = hitbox.bounds();
                if (!blockLikeBounds.intersects(queryBounds)) {
                    continue;
                }

                collisions.add(Shapes.create(blockLikeBounds));
                addedShapes++;
            }
        }

        if (addedShapes > 0) {
            cir.setReturnValue(collisions);
            if (!level.isClientSide && player.tickCount % 20 == 0
                    && LAST_PLAYER_PROBE_TICK.getOrDefault(player, Integer.MIN_VALUE) != player.tickCount) {
                LAST_PLAYER_PROBE_TICK.put(player, player.tickCount);
                CreateKraken.LOGGER.info(
                        "[Create Kraken player collision shapes] player={} nearbyTentacles={} addedVoxelShapes={} movementBounds={}",
                        player.getGameProfile().getName(),
                        tentacles.size(),
                        addedShapes,
                        movementBounds
                );
            }
        }
    }
}
