package dev.ryanhcode.createkraken.entity;

import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import dev.ryanhcode.createkraken.entity.TentacleCaptureManager;
import dev.ryanhcode.createkraken.entity.ai.TentacleBrain;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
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
    private static final float TARGET_YAW_FOLLOW_FACTOR = 0.08F;
    private static final float MAX_TARGET_YAW_STEP = 30.0F;
    private static final EntityDataAccessor<Boolean> CAPTURE_PASSENGER_LOCK =
            SynchedEntityData.defineId(TentacleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<CompoundTag> CAPTURE_PASSENGER_ANCHOR =
            SynchedEntityData.defineId(TentacleEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> RELEASED_PLAYER_COLLISION_GRACE =
            SynchedEntityData.defineId(TentacleEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final int RELEASE_COLLISION_GRACE_TICKS = 12;
    private static final float SEARCH_SWEEP_ARC = 48.0F;
    private static final long SEARCH_SWEEP_PERIOD_TICKS = 180L;
    private static final EntityDataAccessor<CompoundTag> CHAIN_STATE =
            SynchedEntityData.defineId(TentacleEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private final TentacleSimulation simulation;
    private final float modelScale;
    private final TentacleBrain brain = new TentacleBrain();
    private AABB renderCullingBounds;
    private boolean searchYawSweepInitialized;
    private float searchYawSweepCenter;
    private long searchYawSweepStartTick;
    private final double searchYawSweepPhase;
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
        this.searchYawSweepPhase = Math.floorMod(this.getUUID().getLeastSignificantBits(), 10000L)
                / 10000.0 * Math.PI * 2.0;
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(final SynchedEntityData.Builder builder) {
        builder.define(CHAIN_STATE, new TentacleSimulation(TentacleModelScale.BIG_SCALE).writeSyncState());
        builder.define(CAPTURE_PASSENGER_LOCK, false);
        builder.define(CAPTURE_PASSENGER_ANCHOR, new CompoundTag());
        builder.define(RELEASED_PLAYER_COLLISION_GRACE, new CompoundTag());
    }

    @Override
    public void tick() {
        super.tick();
        this.setNoGravity(true);
        this.noPhysics = true;
        this.setDeltaMovement(Vec3.ZERO);
        if (this.level().isClientSide) {
            this.simulation.readSyncState(this.entityData.get(CHAIN_STATE));
            this.renderCullingBounds = SegmentCollisionRig.instance().cullingBounds(this);
        } else {
            TentaclePhysicsHandler.track(this);
            this.updateBaseRotation();
            this.simulation.tick(this, this.brain.desiredTipPosition(this), this.brain.steeringStrength(this),
                    this.brain.captureBounds(), this.brain.wrapProgress(this.level().getGameTime()));
            this.entityData.set(CHAIN_STATE, this.simulation.writeSyncState());
            this.collisionSnapshot = SegmentCollisionRig.instance().scan(this);
        }
    }

    private void updateBaseRotation() {
        final TentacleBrain.State state = this.brain.state();
        if (state == TentacleBrain.State.WRAPPING || state == TentacleBrain.State.LIFTING
                || state == TentacleBrain.State.HOLDING || state == TentacleBrain.State.WINDUP
                || state == TentacleBrain.State.THROWING || state == TentacleBrain.State.RECOVERING) {
            return;
        }

        final float currentYaw = this.getYRot();
        final var target = this.brain.target();
        final long gameTime = this.level().getGameTime();
        final Vec3 focusPosition = target != null && target.isAlive() && !target.isRemoved()
                ? target.getBoundingBox().getCenter()
                : this.brain.investigationPosition(gameTime);
        if (focusPosition == null) {
            this.updateSearchYaw(currentYaw, gameTime);
            return;
        }

        this.searchYawSweepInitialized = false;
        final Vec3 direction = focusPosition.subtract(this.position());
        if (direction.horizontalDistanceSqr() <= 1.0E-6) {
            return;
        }

        final float targetYaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
        final float yawDifference = Mth.clamp(
                Mth.wrapDegrees(targetYaw - currentYaw),
                -MAX_TARGET_YAW_STEP,
                MAX_TARGET_YAW_STEP
        );
        this.setYRot(currentYaw + yawDifference * TARGET_YAW_FOLLOW_FACTOR);
    }

    private void updateSearchYaw(final float currentYaw, final long gameTime) {
        if (!this.searchYawSweepInitialized) {
            this.searchYawSweepInitialized = true;
            this.searchYawSweepCenter = currentYaw;
            this.searchYawSweepStartTick = gameTime;
        }

        final double progress = (gameTime - this.searchYawSweepStartTick)
                / (double) SEARCH_SWEEP_PERIOD_TICKS;
        final double sweepPhase = progress * Math.PI * 2.0 + this.searchYawSweepPhase;
        final float desiredYaw = this.searchYawSweepCenter
                + (float) Math.sin(sweepPhase) * SEARCH_SWEEP_ARC;
        final float yawDifference = Mth.wrapDegrees(desiredYaw - currentYaw);
        this.setYRot(currentYaw + Mth.clamp(
                yawDifference,
                -MAX_TARGET_YAW_STEP,
                MAX_TARGET_YAW_STEP
        ) * TARGET_YAW_FOLLOW_FACTOR);
    }

    @Override
    protected boolean canAddPassenger(final Entity passenger) {
        return passenger instanceof Player && this.getPassengers().isEmpty();
    }

    @Override
    public Vec3 getPassengerRidingPosition(final Entity passenger) {
        if (passenger instanceof Player) {
            return this.getCapturePassengerAnchor().add(passenger.getVehicleAttachmentPoint(this));
        }
        return super.getPassengerRidingPosition(passenger);
    }

    @Override
    public Vec3 getDismountLocationForPassenger(final LivingEntity passenger) {
        // LivingEntity.stopRiding removes the passenger before asking the vehicle for this position.
        // Do not gate the saved world-space feet anchor on hasPassenger().
        if (passenger instanceof Player) {
            return this.getCapturePassengerAnchor();
        }
        return super.getDismountLocationForPassenger(passenger);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return this.renderCullingBounds != null
                ? this.renderCullingBounds
                : SegmentCollisionRig.instance().cullingBounds(this);
    }

    @Override
    public Vec3 getLightProbePosition(final float partialTick) {
        return this.getPosition(partialTick).add(0.0, Math.max(0.12, this.modelScale * 0.20), 0.0);
    }

    @Override
    public boolean isPushable() {
        return false;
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

    public void setCapturePassengerLocked(final boolean locked) {
        this.entityData.set(CAPTURE_PASSENGER_LOCK, locked);
    }

    public boolean isCapturePassengerLocked() {
        return this.entityData.get(CAPTURE_PASSENGER_LOCK);
    }

    public void setCapturePassengerAnchor(final Vec3 position) {
        if (position == null) {
            return;
        }
        final CompoundTag anchor = new CompoundTag();
        anchor.putDouble("X", position.x);
        anchor.putDouble("Y", position.y);
        anchor.putDouble("Z", position.z);
        this.entityData.set(CAPTURE_PASSENGER_ANCHOR, anchor);
    }

    public Vec3 getCapturePassengerAnchor() {
        final CompoundTag anchor = this.entityData.get(CAPTURE_PASSENGER_ANCHOR);
        return new Vec3(
                anchor.getDouble("X"),
                anchor.getDouble("Y"),
                anchor.getDouble("Z")
        );
    }

    public void beginReleasedPlayerCollisionGrace(final Player player) {
        if (player == null) {
            return;
        }
        final CompoundTag grace = new CompoundTag();
        grace.putUUID("Player", player.getUUID());
        grace.putLong("Until", this.level().getGameTime() + RELEASE_COLLISION_GRACE_TICKS);
        this.entityData.set(RELEASED_PLAYER_COLLISION_GRACE, grace);
    }

    public boolean isPlayerInReleaseCollisionGrace(final Player player) {
        if (player == null || player.isRemoved()) {
            return false;
        }
        final CompoundTag grace = this.entityData.get(RELEASED_PLAYER_COLLISION_GRACE);
        return grace.hasUUID("Player")
                && grace.getUUID("Player").equals(player.getUUID())
                && this.level().getGameTime() <= grace.getLong("Until");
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
