package dev.ryanhcode.createkraken.entity;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

public final class TentacleCaptureManager {
    private static final double MAX_CAPTURE_MOVE_PER_TICK = 0.85;
    private static final double THROW_HORIZONTAL_DRAG = 0.98;
    private static final double THROW_GRAVITY = 0.08;
    private static final Map<LivingEntity, CaptureData> CAPTURED = new WeakHashMap<>();
    private static final Map<LivingEntity, ThrowData> THROWN = new WeakHashMap<>();

    private TentacleCaptureManager() {
    }

    public static boolean capture(final LivingEntity target, final TentacleEntity holder) {
        if (target == null || holder == null || target.isRemoved() || !target.isAlive()
                || target.level().isClientSide || holder.level().isClientSide || getThrowData(target) != null) {
            return false;
        }
        final CaptureData existing = getCaptureData(target);
        if (existing != null) {
            return existing.holder() == holder;
        }
        if (target instanceof Player && (target.isPassenger() || !holder.getPassengers().isEmpty())) {
            return false;
        }
        final CaptureData capture = new CaptureData(holder, target.position());
        CAPTURED.put(target, capture);
        if (target instanceof Player && !target.startRiding(holder, true)) {
            CAPTURED.remove(target);
            return false;
        }
        target.setDeltaMovement(Vec3.ZERO);
        target.hurtMarked = true;
        return true;
    }

    public static void setDesiredPosition(
            final LivingEntity target,
            final TentacleEntity holder,
            final Vec3 desiredPosition
    ) {
        final CaptureData data = getCaptureData(target);
        if (data != null && data.holder() == holder && desiredPosition != null) {
            data.desiredPosition = desiredPosition;
        }
    }

    public static Vec3 positionForRider(final LivingEntity target, final TentacleEntity holder) {
        final CaptureData capture = getCaptureData(target);
        if (capture != null && capture.holder() == holder) {
            return capture.desiredPosition;
        }
        final ThrowData thrown = getThrowData(target);
        if (thrown != null && thrown.holder() == holder) {
            return target.position().add(thrown.velocity);
        }
        return null;
    }

    public static Vec3 movementForMove(final LivingEntity target, final Vec3 requestedMovement) {
        final CaptureData capture = getCaptureData(target);
        if (capture != null) {
            if (capture.lastMovementTick == target.tickCount) {
                return Vec3.ZERO;
            }
            capture.lastMovementTick = target.tickCount;
            capture.lastMovementStart = target.position();
            capture.lastRequestedMovement = clampLength(
                    capture.desiredPosition.subtract(target.position()),
                    MAX_CAPTURE_MOVE_PER_TICK
            );
            return capture.lastRequestedMovement;
        }

        final ThrowData thrown = getThrowData(target);
        if (thrown == null) {
            return requestedMovement;
        }
        if (thrown.lastMovementTick == target.tickCount) {
            return Vec3.ZERO;
        }
        thrown.lastMovementTick = target.tickCount;
        thrown.lastMovementStart = target.position();
        thrown.lastRequestedMovement = thrown.velocity;
        return thrown.velocity;
    }

    public static void afterMove(final LivingEntity target) {
        final CaptureData capture = getCaptureData(target);
        if (capture != null && capture.lastMovementTick == target.tickCount) {
            target.setDeltaMovement(Vec3.ZERO);
            return;
        }

        final ThrowData thrown = getThrowData(target);
        if (thrown == null || thrown.lastMovementTick != target.tickCount
                || thrown.lastUpdateTick == target.tickCount) {
            return;
        }

        thrown.lastUpdateTick = target.tickCount;
        final Vec3 actualMovement = target.position().subtract(thrown.lastMovementStart);
        final double nextX = Math.abs(actualMovement.x - thrown.lastRequestedMovement.x) > 0.04
                ? 0.0 : thrown.velocity.x * THROW_HORIZONTAL_DRAG;
        final double nextZ = Math.abs(actualMovement.z - thrown.lastRequestedMovement.z) > 0.04
                ? 0.0 : thrown.velocity.z * THROW_HORIZONTAL_DRAG;
        final double nextY = Math.abs(actualMovement.y - thrown.lastRequestedMovement.y) > 0.04
                ? 0.0 : thrown.velocity.y - THROW_GRAVITY;

        thrown.velocity = new Vec3(nextX, nextY, nextZ);
        thrown.remainingTicks--;
        target.setDeltaMovement(thrown.velocity);
        target.hurtMarked = true;

        if (thrown.remainingTicks <= 0
                || thrown.velocity.horizontalDistanceSqr() < 0.0025 && Math.abs(thrown.velocity.y) < 0.05) {
            THROWN.remove(target);
            if (target.getVehicle() == thrown.holder()) {
                target.stopRiding();
            }
            target.setDeltaMovement(Vec3.ZERO);
        }
    }

    public static boolean isCaptured(final LivingEntity target) {
        return getCaptureData(target) != null;
    }

    public static boolean isThrown(final LivingEntity target) {
        return getThrowData(target) != null;
    }

    public static boolean isControlled(final LivingEntity target) {
        return isCaptured(target) || isThrown(target);
    }

    public static void release(final LivingEntity target, final TentacleEntity holder, final Vec3 velocity) {
        final CaptureData data = getCaptureData(target);
        if (data == null || data.holder() != holder) {
            return;
        }
        CAPTURED.remove(target);
        if (target.getVehicle() == holder) {
            target.stopRiding();
        }
        if (target.isAlive() && !target.isRemoved()) {
            target.setDeltaMovement(velocity);
            target.hurtMarked = true;
            target.hasImpulse = true;
        }
    }

    public static void throwEntity(
            final LivingEntity target,
            final TentacleEntity holder,
            final Vec3 velocity,
            final int durationTicks
    ) {
        final CaptureData data = getCaptureData(target);
        if (data == null || data.holder() != holder || velocity == null || durationTicks <= 0) {
            return;
        }
        CAPTURED.remove(target);
        THROWN.put(target, new ThrowData(holder, velocity, durationTicks));
        target.setDeltaMovement(velocity);
        target.hurtMarked = true;
        target.hasImpulse = true;
    }

    public static void releaseAll(final TentacleEntity holder) {
        if (holder == null) {
            return;
        }
        final Iterator<Map.Entry<LivingEntity, CaptureData>> iterator = CAPTURED.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<LivingEntity, CaptureData> entry = iterator.next();
            if (entry.getValue().holder() == holder) {
                final LivingEntity target = entry.getKey();
                iterator.remove();
                if (target != null) {
                    if (target.getVehicle() == holder) {
                        target.stopRiding();
                    }
                    if (target.isAlive() && !target.isRemoved()) {
                        target.setDeltaMovement(Vec3.ZERO);
                        target.hurtMarked = true;
                    }
                }
            }
        }

        final Iterator<Map.Entry<LivingEntity, ThrowData>> thrownIterator = THROWN.entrySet().iterator();
        while (thrownIterator.hasNext()) {
            final Map.Entry<LivingEntity, ThrowData> entry = thrownIterator.next();
            if (entry.getValue().holder() == holder) {
                final LivingEntity target = entry.getKey();
                thrownIterator.remove();
                if (target != null && target.getVehicle() == holder) {
                    target.stopRiding();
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

    private static ThrowData getThrowData(final LivingEntity target) {
        if (target == null) {
            return null;
        }
        final ThrowData data = THROWN.get(target);
        if (data == null) {
            return null;
        }
        if (target.isRemoved() || !target.isAlive()) {
            THROWN.remove(target);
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
        private Vec3 lastMovementStart = Vec3.ZERO;
        private Vec3 lastRequestedMovement = Vec3.ZERO;
        private int lastMovementTick = Integer.MIN_VALUE;

        private CaptureData(final TentacleEntity holder, final Vec3 initialPosition) {
            this.holder = holder;
            this.desiredPosition = initialPosition;
        }

        private TentacleEntity holder() {
            return this.holder;
        }
    }

    private static final class ThrowData {
        private final TentacleEntity holder;
        private Vec3 velocity;
        private Vec3 lastMovementStart = Vec3.ZERO;
        private Vec3 lastRequestedMovement = Vec3.ZERO;
        private int remainingTicks;
        private int lastMovementTick = Integer.MIN_VALUE;
        private int lastUpdateTick = Integer.MIN_VALUE;

        private ThrowData(final TentacleEntity holder, final Vec3 velocity, final int durationTicks) {
            this.holder = holder;
            this.velocity = velocity;
            this.remainingTicks = durationTicks;
        }

        private TentacleEntity holder() {
            return this.holder;
        }
    }
}