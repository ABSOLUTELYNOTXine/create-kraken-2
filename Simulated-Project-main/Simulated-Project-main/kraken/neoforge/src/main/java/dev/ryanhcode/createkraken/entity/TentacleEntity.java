package dev.ryanhcode.createkraken.entity;

import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

public final class TentacleEntity extends Entity {
    private final TentacleSimulation simulation = new TentacleSimulation();
    private SegmentCollisionRig.CollisionSnapshot collisionSnapshot =
            new SegmentCollisionRig.CollisionSnapshot(java.util.List.of(), java.util.List.of(), java.util.List.of());

    public TentacleEntity(final EntityType<? extends TentacleEntity> entityType, final Level level) {
        super(entityType, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(final SynchedEntityData.Builder builder) {
    }

    @Override
    public void tick() {
        super.tick();
        this.setNoGravity(true);
        this.setDeltaMovement(Vec3.ZERO);
        this.simulation.tick(this.tickCount, this.getUUID().getLeastSignificantBits());

        if (!this.level().isClientSide) {
            this.collisionSnapshot = SegmentCollisionRig.instance().scan(this);
        }
    }

    @Override
    protected void addAdditionalSaveData(final CompoundTag tag) {
    }

    @Override
    protected void readAdditionalSaveData(final CompoundTag tag) {
    }

    @Override
    public boolean hurt(final DamageSource source, final float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    public TentacleSimulation simulation() {
        return this.simulation;
    }

    public SegmentCollisionRig.CollisionSnapshot collisionSnapshot() {
        return this.collisionSnapshot;
    }

    public boolean intersectsHitboxes(final AABB targetBounds) {
        return SegmentCollisionRig.instance().intersects(this, targetBounds);
    }

    public Optional<SegmentCollisionRig.WorldHitboxHit> clipHitboxes(
            final Vec3 start,
            final Vec3 end,
            final float partialTick
    ) {
        return SegmentCollisionRig.instance().clip(this, start, end, partialTick);
    }
}
