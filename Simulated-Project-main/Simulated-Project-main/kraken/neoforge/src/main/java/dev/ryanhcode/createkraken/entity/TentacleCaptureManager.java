package dev.ryanhcode.createkraken.entity;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

public final class TentacleCaptureManager {
    private static final Map<LivingEntity, TentacleEntity> CAPTURED = new WeakHashMap<>();

    private TentacleCaptureManager() {
    }

    public static boolean capture(final LivingEntity target, final TentacleEntity holder) {
        if (target == null || holder == null || target.isRemoved() || !target.isAlive()
                || target.level().isClientSide || holder.level().isClientSide) {
            return false;
        }
        final TentacleEntity existing = CAPTURED.get(target);
        if (existing != null && existing.isAlive()) {
            return existing == holder;
        }
        CAPTURED.put(target, holder);
        target.setDeltaMovement(Vec3.ZERO);
        target.hurtMarked = true;
        return true;
    }

    public static boolean isCaptured(final LivingEntity target) {
        if (target == null) {
            return false;
        }
        final TentacleEntity holder = CAPTURED.get(target);
        if (holder == null || holder.isRemoved() || !holder.isAlive()) {
            CAPTURED.remove(target);
            return false;
        }
        return true;
    }

    public static void release(final LivingEntity target, final TentacleEntity holder, final Vec3 velocity) {
        if (target == null || holder == null || CAPTURED.get(target) != holder) {
            return;
        }
        CAPTURED.remove(target);
        if (target.isAlive() && !target.isRemoved()) {
            target.setDeltaMovement(velocity);
            target.hurtMarked = true;
            target.hasImpulse = true;
        }
    }

    public static void releaseAll(final TentacleEntity holder) {
        if (holder == null) {
            return;
        }
        CAPTURED.entrySet().removeIf(entry -> {
            if (entry.getValue() != holder) {
                return false;
            }
            final LivingEntity target = entry.getKey();
            if (target != null && target.isAlive() && !target.isRemoved()) {
                target.setDeltaMovement(Vec3.ZERO);
                target.hurtMarked = true;
            }
            return true;
        });
    }
}
