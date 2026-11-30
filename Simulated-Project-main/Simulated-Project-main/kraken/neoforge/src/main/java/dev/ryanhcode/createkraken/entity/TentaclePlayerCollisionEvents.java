package dev.ryanhcode.createkraken.entity;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

@EventBusSubscriber(modid = CreateKraken.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class TentaclePlayerCollisionEvents {
    private static final Map<Player, Map<UUID, Integer>> CRUSH_TICKS = new WeakHashMap<>();

    private TentaclePlayerCollisionEvents() {
    }

    @SubscribeEvent
    public static void onPlayerTickPost(final PlayerTickEvent.Post event) {
        final Player player = event.getEntity();
        if (player.level().isClientSide || !player.isAlive() || player.isSpectator()) {
            return;
        }

        final Map<UUID, Integer> previousCrushes = CRUSH_TICKS.getOrDefault(player, Map.of());
        final Map<UUID, Integer> activeCrushes = new HashMap<>();
        final SegmentCollisionRig rig = SegmentCollisionRig.instance();

        for (final TentacleEntity tentacle : TentaclePhysicsHandler.getTracked(player.level())) {
            if (tentacle.isRemoved() || !tentacle.isAlive()) {
                continue;
            }

            final var penetration = rig.deepestPenetration(tentacle, player.getBoundingBox());
            if (penetration.isEmpty()) {
                continue;
            }

            final Vec3 outward = penetration.get().normal().scale(-1.0);
            final double separationDistance = Mth.clamp(
                    penetration.get().depth() + 0.025,
                    0.04,
                    0.60
            );
            final Vec3 previousPosition = player.position();
            player.move(MoverType.SELF, outward.scale(separationDistance));

            final double actualSeparation = player.position().subtract(previousPosition).dot(outward);
            final boolean movementBlocked = actualSeparation < separationDistance * 0.65;
            final boolean stillOverlapping = rig.intersects(tentacle, player.getBoundingBox());

            if (movementBlocked && stillOverlapping) {
                final int crushTicks = previousCrushes.getOrDefault(tentacle.getUUID(), 0) + 1;
                activeCrushes.put(tentacle.getUUID(), crushTicks);
                if (crushTicks >= 10 && crushTicks % 10 == 0) {
                    player.hurt(player.damageSources().cramming(), 6.0F);
                }
            }

            final double pushStrength = Mth.clamp(
                    0.24 + penetration.get().depth() * 0.45,
                    0.24,
                    0.46
            );
            player.push(
                    outward.x * pushStrength,
                    outward.y * pushStrength,
                    outward.z * pushStrength
            );
        }

        if (activeCrushes.isEmpty()) {
            CRUSH_TICKS.remove(player);
        } else {
            CRUSH_TICKS.put(player, activeCrushes);
        }
    }
}
