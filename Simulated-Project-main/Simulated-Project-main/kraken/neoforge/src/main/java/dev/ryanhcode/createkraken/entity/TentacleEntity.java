package dev.ryanhcode.createkraken.entity;

import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import dev.ryanhcode.createkraken.entity.TentacleCaptureManager;
import dev.ryanhcode.createkraken.entity.ai.TentacleBrain;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;
import java.util.UUID;

public final class TentacleEntity extends Entity {
    private static final EntityDataAccessor<CompoundTag> CHAIN_STATE =
            SynchedEntityData.defineId(TentacleEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private final TentacleSimulation simulation;
    private final float modelScale;
    private Vec3 syncedCaptureRiderPosition;
    private final TentacleBrain brain = new TentacleBrain();
    private UUID krakenOwnerId;
    private int mountIndex = -1;
    private SegmentCollisionRig.CollisionSnapshot collisionSnapshot =
            new SegmentCollisionRig.CollisionSnapshot(java.util.List.of(), java.util.List.of(), java.util.List.of());

    public TentacleEntity(final EntityType<? extends TentacleEntity> entityType, final Level level) {
        this(entityType, level, TentacleModelScale.BIG_SCALE);
    }

    public TentacleEntity(final EntityType<? extends TentacleEntity> entityType, final Level level, final float modelScale) {
        super(entityType, level);
        this.modelScale = modelScale;
        this.simulation = new TentacleSimulation(modelScale);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(final SynchedEntityData.Builder builder) {
        builder.define(CHAIN_STATE, new TentacleSimulation(TentacleModelScale.BIG_SCALE).writeSyncState());
    }

    @Override
    public void tick() {
        super.tick();
        this.setNoGravity(true);
        this.setDeltaMovement(Vec3.ZERO);
        if (this.level().isClientSide) {
            final CompoundTag syncedState = this.entityData.get(CHAIN_STATE);
            this.simulation.readSyncState(syncedState);
            this.syncedCaptureRiderPosition = syncedState.getBoolean("HasCaptureRider")
                    ? new Vec3(
                    syncedState.getDouble("CaptureRiderX"),
                    syncedState.getDouble("CaptureRiderY"),
                    syncedState.getDouble("CaptureRiderZ")
            ) : null;
        } else {
            TentaclePhysicsHandler.track(this);
            final long gameTime = this.level().getGameTime();
            this.simulation.tick(
                    this,
                    this.brain.desiredTipPosition(this),
                    this.brain.steeringStrength(),
                    this.brain.captureBounds(),
                    this.brain.wrapProgress(gameTime),
                    this.brain.armPoseOffset(gameTime)
            );
            final CompoundTag syncedState = this.simulation.writeSyncState();
            final Entity passenger = this.getFirstPassenger();
            if (passenger instanceof LivingEntity living) {
                final Vec3 riderPosition = TentacleCaptureManager.positionForRider(living, this);
                if (riderPosition != null) {
                    syncedState.putBoolean("HasCaptureRider", true);
                    syncedState.putDouble("CaptureRiderX", riderPosition.x);
                    syncedState.putDouble("CaptureRiderY", riderPosition.y);
                    syncedState.putDouble("CaptureRiderZ", riderPosition.z);
                }
            }
            this.entityData.set(CHAIN_STATE, syncedState);
            this.collisionSnapshot = SegmentCollisionRig.instance().scan(this);
        }
    }

    @Override
    protected void positionRider(final Entity passenger, final Entity.MoveFunction moveFunction) {
        if (passenger instanceof LivingEntity living && this.hasPassenger(passenger)) {
            if (this.level().isClientSide) {
                if (this.syncedCaptureRiderPosition != null) {
                    final Vec3 position = this.syncedCaptureRiderPosition;
                    moveFunction.accept(passenger, position.x, position.y, position.z);
                    return;
                }
            } else {
                final Vec3 desiredPosition = TentacleCaptureManager.positionForRider(living, this);
                if (desiredPosition != null) {
                    passenger.move(MoverType.PLAYER, desiredPosition.subtract(passenger.position()));
                    moveFunction.accept(passenger, passenger.getX(), passenger.getY(), passenger.getZ());
                    return;
                }
            }
        }
        super.positionRider(passenger, moveFunction);
    }

    @Override
    protected void addAdditionalSaveData(final CompoundTag tag) {
        tag.put("TentacleChain", this.simulation.writeSyncState());
        if (this.krakenOwnerId != null) {
            tag.putUUID("KrakenOwner", this.krakenOwnerId);
        }
        tag.putInt("KrakenMount", this.mountIndex);
    }

    @Override
    protected void readAdditionalSaveData(final CompoundTag tag) {
        if (tag.contains("TentacleChain")) {
            this.simulation.readSyncState(tag.getCompound("TentacleChain"));
        }
        this.krakenOwnerId = tag.hasUUID("KrakenOwner") ? tag.getUUID("KrakenOwner") : null;
        this.mountIndex = tag.contains("KrakenMount") ? tag.getInt("KrakenMount") : -1;
    }

    @Override
    public void remove(final RemovalReason removalReason) {
        if (!this.level().isClientSide) {
            TentacleCaptureManager.releaseAll(this);
            TentaclePhysicsHandler.untrack(this);
        }
        super.remove(removalReason);
    }

    @Override
    public boolean hurt(final DamageSource source, final float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    public Optional<SegmentCollisionRig.WorldHitboxHit> findDebugToolHit(
            final Vec3 start,
            final Vec3 end
    ) {
        final Optional<SegmentCollisionRig.WorldHitboxHit> hit = this.clipHitboxes(start, end, 1.0F);
        return hit.filter(result -> result.distance() <= 6.0);
    }

    public void applyDebugToolImpulse(
            final Player player,
            final SegmentCollisionRig.WorldHitboxHit hit
    ) {
        final Vec3 awayFromPlayer = hit.hitbox().center().subtract(player.position());
        Vec3 horizontalPush = new Vec3(awayFromPlayer.x, 0.0, awayFromPlayer.z);
        if (horizontalPush.lengthSqr() < 1.0E-6) {
            final Vec3 look = player.getLookAngle();
            horizontalPush = new Vec3(look.x, 0.0, look.z);
        }
        if (horizontalPush.lengthSqr() < 1.0E-6) {
            return;
        }

        final Vec3 impulse = horizontalPush.normalize().scale(0.42).add(0.0, 0.035, 0.0);
        this.simulation.applyExternalImpulse(hit.hitbox().segmentIndex(), impulse, this.getYRot());
    }

    public void playBlockBreakSound(final BlockPos position) {
        if (!this.level().isClientSide) {
            this.level().playSound(
                    null,
                    position,
                    SoundEvents.WITHER_BREAK_BLOCK,
                    SoundSource.HOSTILE,
                    1.0F,
                    0.88F + this.getRandom().nextFloat() * 0.24F
            );
        }
    }

    public float getModelScale() { return this.modelScale; }

    public TentacleSimulation simulation() {
        return this.simulation;
    }

    public TentacleBrain brain() {
        return this.brain;
    }

    public UUID getKrakenOwnerId() {
        return this.krakenOwnerId == null ? this.getUUID() : this.krakenOwnerId;
    }

    public int getMountIndex() {
        return this.mountIndex;
    }

    public void attachToKraken(final UUID ownerId, final int socketIndex) {
        if (ownerId == null || socketIndex < 0) {
            throw new IllegalArgumentException("A tentacle mount requires a Kraken UUID and non-negative socket index.");
        }
        this.krakenOwnerId = ownerId;
        this.mountIndex = socketIndex;
    }

    public void detachFromKraken() {
        this.krakenOwnerId = null;
        this.mountIndex = -1;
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
