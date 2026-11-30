package dev.ryanhcode.createkraken.entity;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

public final class TentaclePlayerCollisionEvents {
    private static final Map<Player, Map<UUID, Integer>> CRUSH_TICKS = new WeakHashMap<>();

    private TentaclePlayerCollisionEvents() {
    }

    public static void onPlayerTickPost(final PlayerTickEvent.Post event) {
        final Player player = event.getEntity();
        if (player.level().isClientSide || !player.isAlive() || player.isSpectator()) {
            return;
        }

        final Set<TentacleEntity> tentacles = Collections.newSetFromMap(new IdentityHashMap<>());
        final var tracked = TentaclePhysicsHandler.getTracked(player.level());
        tentacles.addAll(tracked);
        tentacles.addAll(player.level().getEntitiesOfClass(
                TentacleEntity.class,
                player.getBoundingBox().inflate(40.0)
        ));

        if (tentacles.isEmpty()) {
            CRUSH_TICKS.remove(player);
            if (player.tickCount % 100 == 0) {
                CreateKraken.LOGGER.info(
                        "[Create Kraken collision probe] PlayerTickEvent.Post received for player={} but no tracked or nearby tentacle entity was found.",
                        player.getGameProfile().getName()
                );
            }
            return;
        }

        final Map<UUID, Integer> previousCrushes = CRUSH_TICKS.getOrDefault(player, Map.of());
        final Map<UUID, Integer> activeCrushes = new HashMap<>();
        final SegmentCollisionRig rig = SegmentCollisionRig.instance();
        final AABB diagnosticBounds = player.getBoundingBox();
        final AABB nearbyDiagnosticBounds = diagnosticBounds.inflate(2.0);
        int nearbyHitboxes = 0;
        int aabbCandidates = 0;
        int satContacts = 0;
        double deepestObservedPenetration = 0.0;
        final Vec3 startingPlayerPosition = player.position();
        int separationPasses = 0;
        int blockedSeparationPasses = 0;
        double totalActualSeparation = 0.0;
        double remainingPenetration = 0.0;

        for (final TentacleEntity tentacle : tentacles) {
            if (tentacle.isRemoved() || !tentacle.isAlive()) {
                continue;
            }

            for (final SegmentCollisionRig.WorldHitbox hitbox : rig.transform(tentacle, 1.0F)) {
                if (hitbox.bounds().intersects(nearbyDiagnosticBounds)) {
                    nearbyHitboxes++;
                }
                if (hitbox.bounds().intersects(diagnosticBounds)) {
                    aabbCandidates++;
                    final var penetration = hitbox.penetration(diagnosticBounds);
                    if (penetration.isPresent()) {
                        satContacts++;
                        deepestObservedPenetration = Math.max(
                                deepestObservedPenetration,
                                penetration.get().depth()
                        );
                    }
                }
            }

            boolean crushedThisTick = false;
            double strongestContactDepth = 0.0;

            for (int pass = 0; pass < 4; pass++) {
                separationPasses++;
                final var penetration = rig.deepestPenetration(tentacle, player.getBoundingBox());
                if (penetration.isEmpty()) {
                    break;
                }

                strongestContactDepth = Math.max(strongestContactDepth, penetration.get().depth());
                final Vec3 outward = penetration.get().normal().scale(-1.0);
                final double separationDistance = Mth.clamp(
                        penetration.get().depth() + 0.035,
                        0.05,
                        0.75
                );
                final Vec3 previousPosition = player.position();
                player.move(MoverType.SELF, outward.scale(separationDistance));

                final double actualSeparation = player.position().subtract(previousPosition).dot(outward);
                totalActualSeparation += actualSeparation;
                final boolean movementBlocked = actualSeparation < separationDistance * 0.65;
                final boolean stillOverlapping = rig.intersects(tentacle, player.getBoundingBox());

                if (movementBlocked) {
                    blockedSeparationPasses++;
                }
                if (stillOverlapping) {
                    final var remaining = rig.deepestPenetration(tentacle, player.getBoundingBox());
                    if (remaining.isPresent()) {
                        remainingPenetration = Math.max(remainingPenetration, remaining.get().depth());
                    }
                }

                if (movementBlocked && stillOverlapping) {
                    crushedThisTick = true;
                    break;
                }

                if (!stillOverlapping) {
                    break;
                }
            }

            if (crushedThisTick) {
                final int crushTicks = previousCrushes.getOrDefault(tentacle.getUUID(), 0) + 1;
                activeCrushes.put(tentacle.getUUID(), crushTicks);
                if (crushTicks >= 10 && crushTicks % 10 == 0) {
                    player.hurt(player.damageSources().cramming(), 6.0F);
                }
            } else {
                final var remaining = rig.deepestPenetration(tentacle, player.getBoundingBox());
                if (remaining.isPresent()) {
                    final Vec3 outward = remaining.get().normal().scale(-1.0);
                    final double pushStrength = Mth.clamp(
                            0.24 + strongestContactDepth * 0.45,
                            0.24,
                            0.46
                    );
                    player.push(
                            outward.x * pushStrength,
                            outward.y * pushStrength,
                            outward.z * pushStrength
                    );
                }
            }
        }

        if (activeCrushes.isEmpty()) {
            CRUSH_TICKS.remove(player);
        } else {
            CRUSH_TICKS.put(player, activeCrushes);
        }

        if (player.tickCount % 20 == 0) {
            CreateKraken.LOGGER.info(
                    "[Create Kraken collision probe] player={} trackedTentacles={} nearbyLoadedTentacles={} totalTentacles={} nearbyOBBParts={} AABBCandidates={} SATContacts={} maxPenetration={} separationPasses={} blockedPasses={} movedDistance={} actualSeparation={} remainingPenetration={} pos={}",
                    player.getGameProfile().getName(),
                    tracked.size(),
                    tentacles.size() - tracked.size(),
                    tentacles.size(),
                    nearbyHitboxes,
                    aabbCandidates,
                    satContacts,
                    deepestObservedPenetration,
                    separationPasses,
                    blockedSeparationPasses,
                    player.position().distanceTo(startingPlayerPosition),
                    totalActualSeparation,
                    remainingPenetration,
                    player.position()
            );
        }
    }
}
