package dev.ryanhcode.createkraken.entity;

import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

public final class TentacleCaptureManager {
    private static final double MAX_CAPTURE_MOVE_PER_TICK = 1.25;
    private static final int PLAYER_POSITION_SYNC_INTERVAL = 4;
    private static final ThreadLocal<Boolean> PLAYER_MOVE_CONTEXT = ThreadLocal.withInitial(() -> false);
    private static final Map<LivingEntity, CaptureData> CAPTURED = new WeakHashMap<>();
    private TentacleCaptureManager() {}

    public static boolean capture(final LivingEntity target, final TentacleEntity holder) {
        if (target == null || holder == null || target.isRemoved() || !target.isAlive()
                || target.level().isClientSide || holder.level().isClientSide) return false;
        final CaptureData existing = getCaptureData(target);
        if (existing != null) return existing.holder() == holder;
        CAPTURED.put(target, new CaptureData(holder, target.position()));
        target.setDeltaMovement(Vec3.ZERO);
        target.hurtMarked = true;
        return true;
    }

    public static void setDesiredPosition(final LivingEntity target, final TentacleEntity holder, final Vec3 position) {
        final CaptureData data = getCaptureData(target);
        if (data != null && data.holder() == holder && position != null) data.desiredPosition = position;
    }

    public static boolean isApplyingPlayerMovement() { return PLAYER_MOVE_CONTEXT.get(); }

    public static void movePlayer(final Player player) {
        final CaptureData capture = getCaptureData(player);
        if (capture == null) return;
        final Vec3 displacement = clampLength(capture.desiredPosition.subtract(player.position()), MAX_CAPTURE_MOVE_PER_TICK);
        if (displacement.lengthSqr() > 1.0E-8) {
            final boolean previous = PLAYER_MOVE_CONTEXT.get();
            PLAYER_MOVE_CONTEXT.set(true);
            try {
                player.move(MoverType.PLAYER, displacement);
            } finally {
                PLAYER_MOVE_CONTEXT.set(previous);
            }
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
    }

    public static boolean shouldSyncPlayerPosition(final Player player) {
        final CaptureData capture = getCaptureData(player);
        if (capture == null || (capture.lastPositionSyncTick != Integer.MIN_VALUE
                && player.tickCount - capture.lastPositionSyncTick < PLAYER_POSITION_SYNC_INTERVAL)) return false;
        capture.lastPositionSyncTick = player.tickCount;
        return true;
    }

    public static Vec3 movementForMove(final LivingEntity target, final Vec3 requested) {
        final CaptureData capture = getCaptureData(target);
        if (capture == null) return requested;
        if (capture.lastMovementTick == target.tickCount) return Vec3.ZERO;
        capture.lastMovementTick = target.tickCount;
        return clampLength(capture.desiredPosition.subtract(target.position()), MAX_CAPTURE_MOVE_PER_TICK);
    }

    public static void afterMove(final LivingEntity target) {
        final CaptureData capture = getCaptureData(target);
        if (capture != null && capture.lastMovementTick == target.tickCount) target.setDeltaMovement(Vec3.ZERO);
    }

    public static boolean isCaptured(final LivingEntity target) { return getCaptureData(target) != null; }
    public static boolean isControlled(final LivingEntity target) { return isCaptured(target); }

    public static void release(final LivingEntity target, final TentacleEntity holder, final Vec3 velocity) {
        final CaptureData data = getCaptureData(target);
        if (data == null || data.holder() != holder) return;
        CAPTURED.remove(target);
        if (target.isAlive() && !target.isRemoved()) applyLaunchVelocity(target, velocity);
    }

    public static void launchEntity(final LivingEntity target, final TentacleEntity holder, final Vec3 velocity) {
        final CaptureData data = getCaptureData(target);
        if (data == null || data.holder() != holder || velocity == null) return;
        CAPTURED.remove(target);
        if (target.isAlive() && !target.isRemoved()) applyLaunchVelocity(target, velocity);
    }

    private static void applyLaunchVelocity(final LivingEntity target, final Vec3 velocity) {
        target.setDeltaMovement(velocity);
        target.hasImpulse = true;
        target.hurtMarked = true;
        if (target instanceof ServerPlayer player) player.connection.send(new ClientboundSetEntityMotionPacket(player));
    }

    public static void releaseAll(final TentacleEntity holder) {
        if (holder == null) return;
        final Iterator<Map.Entry<LivingEntity, CaptureData>> iterator = CAPTURED.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<LivingEntity, CaptureData> entry = iterator.next();
            if (entry.getValue().holder() == holder) {
                final LivingEntity target = entry.getKey();
                iterator.remove();
                if (target != null && target.isAlive() && !target.isRemoved()) {
                    target.setDeltaMovement(Vec3.ZERO);
                    target.hurtMarked = true;
                }
            }
        }
    }

    private static CaptureData getCaptureData(final LivingEntity target) {
        if (target == null) return null;
        final CaptureData data = CAPTURED.get(target);
        if (data == null) return null;
        if (target.isRemoved() || !target.isAlive() || data.holder().isRemoved() || !data.holder().isAlive()) {
            CAPTURED.remove(target);
            return null;
        }
        return data;
    }

    private static Vec3 clampLength(final Vec3 value, final double maximum) {
        final double length = value.length();
        return length > maximum && length > 1.0E-8 ? value.scale(maximum / length) : value;
    }

    private static final class CaptureData {
        private final TentacleEntity holder;
        private Vec3 desiredPosition;
        private int lastMovementTick = Integer.MIN_VALUE;
        private int lastPositionSyncTick = Integer.MIN_VALUE;
        private CaptureData(final TentacleEntity holder, final Vec3 initial) {
            this.holder = holder;
            this.desiredPosition = initial;
        }
        private TentacleEntity holder() { return this.holder; }
    }
}