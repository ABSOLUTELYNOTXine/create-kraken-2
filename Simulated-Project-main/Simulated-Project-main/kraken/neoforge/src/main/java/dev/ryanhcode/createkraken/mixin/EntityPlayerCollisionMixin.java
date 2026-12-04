package dev.ryanhcode.createkraken.mixin;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.TentacleCaptureManager;
import dev.ryanhcode.createkraken.entity.TentaclePhysicsHandler;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;

@Mixin(Entity.class)
public abstract class EntityPlayerCollisionMixin {
    @Unique
    private static final int CREATE_KRAKEN$MAX_SAT_CORRECTION_PASSES = 4;
    @Unique
    private static final double CREATE_KRAKEN$SAT_CORRECTION_EPSILON = 1.0E-4;
    @Unique
    private static final Map<Player, Integer> CREATE_KRAKEN$LAST_PLAYER_COLLIDER_PROBE_TICK = new WeakHashMap<>();
    @Unique
    private static final Map<Player, Integer> CREATE_KRAKEN$LAST_PLAYER_SAT_PROBE_TICK = new WeakHashMap<>();

    @Inject(method = "collectColliders", at = @At("RETURN"), cancellable = true, remap = false)
    private static void create_kraken$addTentacleColliders(
            final Entity movingEntity,
            final Level level,
            final List<VoxelShape> existingColliders,
            final AABB movementBounds,
            final CallbackInfoReturnable<List<VoxelShape>> cir
    ) {
        if (create_kraken$isTentaclePassenger(movingEntity)) {
            return;
        }
        if (movingEntity instanceof LivingEntity living && TentacleCaptureManager.isCaptured(living)) {
            return;
        }
        if (!(movingEntity instanceof Player player) || !player.isAlive() || player.isSpectator()) {
            return;
        }

        final Set<TentacleEntity> tentacles = create_kraken$findTentacles(
                player,
                movementBounds
        );
        if (tentacles.isEmpty()) {
            return;
        }

        final AABB queryBounds = movementBounds.inflate(1.0E-4);
        final List<VoxelShape> collisions = new ArrayList<>(cir.getReturnValue());
        int addedShapes = 0;
        final SegmentCollisionRig rig = SegmentCollisionRig.instance();

        for (final TentacleEntity tentacle : tentacles) {
            if (tentacle.isRemoved() || !tentacle.isAlive()
                    || TentacleCaptureManager.shouldSkipTentaclePlayerCollision(player, tentacle)) {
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
                    && CREATE_KRAKEN$LAST_PLAYER_COLLIDER_PROBE_TICK.getOrDefault(
                    player,
                    Integer.MIN_VALUE
            ) != player.tickCount) {
                CREATE_KRAKEN$LAST_PLAYER_COLLIDER_PROBE_TICK.put(player, player.tickCount);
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

    @Inject(method = "setShiftKeyDown", at = @At("HEAD"), cancellable = true, remap = false)
    private void create_kraken$preventCapturedPlayerCrouchInput(
            final boolean shiftKeyDown,
            final CallbackInfo ci
    ) {
        final Entity entity = (Entity) (Object) this;
        if (shiftKeyDown && create_kraken$isCaptureLockedPlayer(entity)) {
            ci.cancel();
        }
    }

    @Inject(method = "isShiftKeyDown", at = @At("HEAD"), cancellable = true, remap = false)
    private void create_kraken$hideCapturedPlayerShiftState(final CallbackInfoReturnable<Boolean> cir) {
        final Entity entity = (Entity) (Object) this;
        if (create_kraken$isCaptureLockedPlayer(entity)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isCrouching", at = @At("HEAD"), cancellable = true, remap = false)
    private void create_kraken$keepCapturedPlayerOutOfCrouchingPose(
            final CallbackInfoReturnable<Boolean> cir
    ) {
        final Entity entity = (Entity) (Object) this;
        if (create_kraken$isCaptureLockedPlayer(entity)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "setPose", at = @At("HEAD"), cancellable = true, remap = false)
    private void create_kraken$forceCapturedPlayerStanding(
            final Pose requestedPose,
            final CallbackInfo ci
    ) {
        final Entity entity = (Entity) (Object) this;
        if (requestedPose == Pose.CROUCHING && create_kraken$isCaptureLockedPlayer(entity)) {
            entity.setPose(Pose.STANDING);
            ci.cancel();
        }
    }

    @Unique
    private static boolean create_kraken$isCaptureLockedPlayer(final Entity entity) {
        return entity instanceof Player player
                && player.getVehicle() instanceof TentacleEntity tentacle
                && tentacle.isCapturePassengerLocked();
    }

    @Inject(method = "stopRiding", at = @At("HEAD"), cancellable = true, remap = false)
    private void create_kraken$preventCapturedPlayerDismount(final CallbackInfo ci) {
        final Entity entity = (Entity) (Object) this;
        if (!(entity instanceof Player player)
                || !(player.getVehicle() instanceof TentacleEntity tentacle)) {
            return;
        }
        if (entity.level().isClientSide) {
            tentacle.beginReleasedPlayerCollisionGrace(player);
        } else if (tentacle.isCapturePassengerLocked()) {
            ci.cancel();
        }
    }

    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false)
    private Vec3 create_kraken$moveCapturedEntity(final Vec3 requestedMovement) {
        final Entity movedEntity = (Entity) (Object) this;
        if (movedEntity instanceof LivingEntity living
                && !living.level().isClientSide
                && TentacleCaptureManager.isCaptured(living)) {
            return TentacleCaptureManager.movementForMove(living, requestedMovement);
        }
        return requestedMovement;
    }

    @Inject(method = "move", at = @At("TAIL"), remap = false)
    private void create_kraken$resolveTentacleCornerPenetration(
            final MoverType moverType,
            final Vec3 requestedMovement,
            final CallbackInfo ci
    ) {
        final Entity movedEntity = (Entity) (Object) this;
        if (movedEntity instanceof LivingEntity living && TentacleCaptureManager.isCaptured(living)) {
            living.setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (create_kraken$isTentaclePassenger(movedEntity)) {
            return;
        }
        if (!(movedEntity instanceof Player player) || !player.isAlive() || player.isSpectator()) {
            return;
        }

        final Level level = player.level();
        final Set<TentacleEntity> tentacles = create_kraken$findTentacles(
                player,
                player.getBoundingBox()
        );
        if (tentacles.isEmpty()) {
            return;
        }

        final SegmentCollisionRig rig = SegmentCollisionRig.instance();
        final Map<TentacleEntity, List<SegmentCollisionRig.WorldHitbox>> collisionHitboxes =
                new IdentityHashMap<>();
        for (final TentacleEntity tentacle : tentacles) {
            if (!tentacle.isRemoved() && tentacle.isAlive()) {
                collisionHitboxes.put(tentacle, rig.transform(tentacle, 1.0F));
            }
        }

        int correctionPasses = 0;
        int blockedCandidates = 0;
        double correctionDistance = 0.0;

        for (int pass = 0; pass < CREATE_KRAKEN$MAX_SAT_CORRECTION_PASSES; pass++) {
            final AABB playerBounds = player.getBoundingBox();
            PenetrationCorrection bestCorrection = null;

            for (final Map.Entry<TentacleEntity, List<SegmentCollisionRig.WorldHitbox>> entry
                    : collisionHitboxes.entrySet()) {
                final TentacleEntity tentacle = entry.getKey();
                if (tentacle.isRemoved() || !tentacle.isAlive()
                        || TentacleCaptureManager.shouldSkipTentaclePlayerCollision(player, tentacle)) {
                    continue;
                }
                for (final SegmentCollisionRig.WorldHitbox hitbox : entry.getValue()) {
                    if (!hitbox.bounds().intersects(playerBounds)) {
                        continue;
                    }

                    final Optional<SegmentCollisionRig.Penetration> overlap =
                            hitbox.penetration(playerBounds);
                    if (overlap.isEmpty()
                            || overlap.get().depth() <= CREATE_KRAKEN$SAT_CORRECTION_EPSILON) {
                        continue;
                    }

                    // The SAT normal points from the player toward the hitbox; move in the opposite direction.
                    final Vec3 outward = overlap.get().normal().scale(
                            -(overlap.get().depth() + CREATE_KRAKEN$SAT_CORRECTION_EPSILON)
                    );
                    final AABB candidateBounds = playerBounds.move(outward);
                    if (!level.noCollision(player, candidateBounds)) {
                        blockedCandidates++;
                        continue;
                    }

                    if (bestCorrection == null
                            || overlap.get().depth() > bestCorrection.depth()) {
                        bestCorrection = new PenetrationCorrection(
                                overlap.get().normal(),
                                outward,
                                overlap.get().depth()
                        );
                    }
                }
            }

            if (bestCorrection == null) {
                break;
            }

            player.setPos(
                    player.getX() + bestCorrection.offset().x,
                    player.getY() + bestCorrection.offset().y,
                    player.getZ() + bestCorrection.offset().z
            );

            final Vec3 velocity = player.getDeltaMovement();
            final double velocityIntoHitbox = velocity.dot(bestCorrection.normal());
            if (velocityIntoHitbox > 0.0) {
                player.setDeltaMovement(
                        velocity.subtract(bestCorrection.normal().scale(velocityIntoHitbox))
                );
            }

            correctionPasses++;
            correctionDistance += bestCorrection.offset().length();
        }

        if (!level.isClientSide && player.tickCount % 20 == 0
                && CREATE_KRAKEN$LAST_PLAYER_SAT_PROBE_TICK.getOrDefault(
                player,
                Integer.MIN_VALUE
        ) != player.tickCount) {
            CREATE_KRAKEN$LAST_PLAYER_SAT_PROBE_TICK.put(player, player.tickCount);
            final int remainingContacts = create_kraken$countPlayerOverlaps(player, tentacles, rig);
            CreateKraken.LOGGER.info(
                    "[Create Kraken player SAT resolver] player={} nearbyTentacles={} correctionPasses={} blockedCandidates={} correctionDistance={} remainingContacts={}",
                    player.getGameProfile().getName(),
                    tentacles.size(),
                    correctionPasses,
                    blockedCandidates,
                    correctionDistance,
                    remainingContacts
            );
        }
    }

    @Unique
    private static boolean create_kraken$isTentaclePassenger(final Entity entity) {
        return entity instanceof Player player && player.getVehicle() instanceof TentacleEntity;
    }

    @Unique
    private static Set<TentacleEntity> create_kraken$findTentacles(
            final Player player,
            final AABB collisionBounds
    ) {
        final AABB entitySearchBounds = collisionBounds.inflate(40.0);
        final Set<TentacleEntity> tentacles = Collections.newSetFromMap(new IdentityHashMap<>());
        tentacles.addAll(TentaclePhysicsHandler.getTracked(player.level()));
        tentacles.addAll(player.level().getEntitiesOfClass(TentacleEntity.class, entitySearchBounds));
        final SegmentCollisionRig rig = SegmentCollisionRig.instance();
        tentacles.removeIf(tentacle -> {
            if (tentacle.isRemoved() || !tentacle.isAlive()) {
                return true;
            }
            final double broadphaseReach = tentacle.simulation().maximumReach()
                    + rig.maximumPartBoundingRadius(tentacle)
                    + tentacle.simulation().maximumReach() * 0.10;
            return !tentacle.getBoundingBox().inflate(broadphaseReach).intersects(collisionBounds);
        });
        return tentacles;
    }

    @Unique
    private static int create_kraken$countPlayerOverlaps(
            final Player player,
            final Set<TentacleEntity> tentacles,
            final SegmentCollisionRig rig
    ) {
        final AABB playerBounds = player.getBoundingBox();
        int contacts = 0;

        for (final TentacleEntity tentacle : tentacles) {
            if (tentacle.isRemoved() || !tentacle.isAlive()
                    || TentacleCaptureManager.shouldSkipTentaclePlayerCollision(player, tentacle)) {
                continue;
            }
            for (final SegmentCollisionRig.WorldHitbox hitbox : rig.transform(tentacle, 1.0F)) {
                if (hitbox.bounds().intersects(playerBounds)
                        && hitbox.penetration(playerBounds).isPresent()) {
                    contacts++;
                }
            }
        }

        return contacts;
    }

    private record PenetrationCorrection(Vec3 normal, Vec3 offset, double depth) {
    }
}
