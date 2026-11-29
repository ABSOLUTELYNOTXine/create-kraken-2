package dev.ryanhcode.createkraken.entity.hitbox;

import net.minecraft.world.phys.Vec3;

public record AccurateHitbox(int partIndex, PartKind kind, Vec3 min, Vec3 max) {
    public enum PartKind {
        BODY,
        DETAIL
    }
}
