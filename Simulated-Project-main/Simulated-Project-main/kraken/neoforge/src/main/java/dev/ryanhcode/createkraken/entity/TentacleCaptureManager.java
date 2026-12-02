package dev.ryanhcode.createkraken.entity;

import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

public final class TentacleCaptureManager {
    private static final double MAX_CAPTURE_MOVE_PER_TICK = 0.65;
    private static final double MAX_WHIP_MOVE_PER_TICK = 1.0;
    private static final Map<LivingEntity, CaptureData> CAPTURED = new WeakHashMap<>();
    private static final Map<LivingEntity, Vec3> PENDING_RELEASE_IMPULSES = new WeakHashMap<>();

    private TentacleCaptureManager() {
    }

    public static boolean capture(final LivingEntity target, final TentacleEntity holder) {
        if (target == null || holder == null || target.isRemoved() || !target.isAlive()
                || target.level().isClientSide || holder.level().isClientSide) {
            return false;
        }
        final CaptureData existing = CAPTURED.get(target);
        if (existing != null && existing.holder().isAlive()) {
            return existing.holder() == holder;
        }
        PENDING_RELEASE_IMPULSES.remove(target);
        CAPTURED.put(target, new CaptureData(holder, target.position()));
        if (target instanceof Player player) {
            holder.setCapturePassengerAnchor(target.position());
            holder.setCapturePassengerLocked(true);
            if (!player.startRiding(holder, true)) {
                holder.setCapturePassengerLocked(false);
                CAPTURED.remove(target);
                return false;
            }
            player.setShiftKeyDown(false);
            player.setPose(Pose.STANDING);
        }
        target.setDeltaMovement(Vec3.ZERO);
        target.hurtMarked = true;
        return true;
    }

    public static Vec3 getNextPosition(final LivingEntity target, final TentacleEntity holder) {
        final CaptureData data = getCaptureData(target);
        if (data == null || data.holder() != holder || data.desiredPosition == null) {
            return target == null ? Vec3.ZERO : target.position();
        }
        if (target instanceof Player) {
            return data.desiredPosition;
        }
        if (data.lastMovementTick == target.tickCount) {
            return target.position();
        }
        return target.position().add(clampLength(
                data.desiredPosition.subtract(target.position()),
                data.maxMovementPerTick
        ));
    }

    public static void setDesiredPosition(
            final LivingEntity target,
            final TentacleEntity holder,
            final Vec3 desiredPosition
    ) {
        setDesiredPosition(target, holder, desiredPosition, MAX_CAPTURE_MOVE_PER_TICK);
    }

    public static void setDesiredPosition(
            final LivingEntity target,
            final TentacleEntity holder,
            final Vec3 desiredPosition,
            final double maxMovementPerTick
    ) {
        final CaptureData data = getCaptureData(target);
        if (data != null && data.holder() == holder && desiredPosition != null) {
            data.desiredPosition = desiredPosition;
            data.maxMovementPerTick = Math.max(
                    MAX_CAPTURE_MOVE_PER_TICK,
                    Math.min(MAX_WHIP_MOVE_PER_TICK, maxMovementPerTick)
            );
            if (target instanceof Player) {
                holder.setCapturePassengerAnchor(desiredPosition);
            }
        }
    }

    public static Vec3 movementForMove(final LivingEntity target, final Vec3 requestedMovement) {
        final CaptureData data = getCaptureData(target);
        if (data == null) {
            return requestedMovement;
        }
        if (data.lastMovementTick == target.tickCount) {
            return Vec3.ZERO;
        }
        data.lastMovementTick = target.tickCount;
        return clampLength(data.desiredPosition.subtract(target.position()), data.maxMovementPerTick);
    }

    public static boolean isCaptured(final LivingEntity target) {
        return getCaptureData(target) != null;
    }

    public static boolean isCapturedBy(final LivingEntity target, final TentacleEntity holder) {
        final CaptureData data = getCaptureData(target);
        return data != null && data.holder() == holder;
    }

    public static boolean shouldSkipTentaclePlayerCollision(
            final Player player,
            final TentacleEntity tentacle
    ) {
        if (player == null || tentacle == null || player.isRemoved() || tentacle.isRemoved()) {
            return false;
        }
        if (tentacle.isPlayerInReleaseCollisionGrace(player)) {
            return true;
        }

        final Vec3 velocity = player.getDeltaMovement();
        final Vec3 horizontalVelocity = new Vec3(velocity.x, 0.0, velocity.z);
        if (horizontalVelocity.lengthSqr() < 1.44) {
            return false;
        }

        final Vec3 awayFromTentacle = new Vec3(
                player.getX() - tentacle.getX(),
                0.0,
                player.getZ() - tentacle.getZ()
        );
        if (awayFromTentacle.lengthSqr() < 0.04) {
            return false;
        }

        return horizontalVelocity.normalize().dot(awayFromTentacle.normalize()) > 0.70;
    }

    public static void release(final LivingEntity target, final TentacleEntity holder, final Vec3 velocity) {
        final CaptureData data = getCaptureData(target);
        if (data == null || data.holder() != holder) {
            return;
        }
        CAPTURED.remove(target);
        if (target instanceof Player player && player.getVehicle() == holder) {
            holder.beginReleasedPlayerCollisionGrace(player);
            holder.setCapturePassengerLocked(false);
            player.stopRiding();
        }
        if (target.isAlive() && !target.isRemoved()) {
            PENDING_RELEASE_IMPULSES.put(target, velocity);
        }
    }

    public static void applyPendingReleaseImpulse(final LivingEntity target) {
        if (target == null || target.isRemoved() || !target.isAlive()) {
            return;
        }
        final Vec3 velocity = PENDING_RELEASE_IMPULSES.remove(target);
        if (velocity == null) {
            return;
        }

        target.setDeltaMovement(velocity);
        target.hurtMarked = true;
        target.hasImpulse = true;
        if (target instanceof ServerPlayer serverPlayer) {
            serverPlayer.connection.send(new ClientboundSetEntityMotionPacket(serverPlayer));
        }
    }

    public static void releaseAll(final TentacleEntity holder) {
        if (holder == null) {
            return;
        }
        holder.setCapturePassengerLocked(false);
        final Iterator<Map.Entry<LivingEntity, CaptureData>> iterator = CAPTURED.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<LivingEntity, CaptureData> entry = iterator.next();
            if (entry.getValue().holder() == holder) {
                final LivingEntity target = entry.getKey();
                iterator.remove();
                PENDING_RELEASE_IMPULSES.remove(target);
                if (target instanceof Player player && player.getVehicle() == holder) {
                    player.stopRiding();
                }
                if (target != null && target.isAlive() && !target.isRemoved()) {
                    target.setDeltaMovement(Vec3.ZERO);
                    target.hurtMarked = true;
                }
            }
        }
    }

    private static CaptureData getCaptureData(final LivingEntity target) {
        if (target == null) {
            return null;
        }
        final CaptureData data = CAPTURED.get(target);
        if (data == null) {
            return null;
        }
        if (target.isRemoved() || !target.isAlive() || data.holder().isRemoved() || !data.holder().isAlive()) {
            CAPTURED.remove(target);
            return null;
        }
        return data;
    }

    private static Vec3 clampLength(final Vec3 value, final double maximumLength) {
        final double length = value.length();
        return length > maximumLength && length > 1.0E-8 ? value.scale(maximumLength / length) : value;
    }

    private static final class CaptureData {
        private final TentacleEntity holder;
        private Vec3 desiredPosition;
        private double maxMovementPerTick = MAX_CAPTURE_MOVE_PER_TICK;
        private int lastMovementTick = Integer.MIN_VALUE;

        private CaptureData(final TentacleEntity holder, final Vec3 initialPosition) {
            this.holder = holder;
            this.desiredPosition = initialPosition;
        }

        private TentacleEntity holder() {
            return this.holder;
        }
    }
}