package dev.ryanhcode.createkraken.entity;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import dev.ryanhcode.createkraken.entity.TentacleCaptureManager;
import dev.ryanhcode.createkraken.entity.ai.TentacleBrain;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import org.joml.Quaternionf;
import org.joml.Vector3f;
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

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

public final class TentacleEntity extends Entity {
    private static final EntityDataAccessor<Boolean> CAPTURE_PASSENGER_LOCK =
            SynchedEntityData.defineId(TentacleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<CompoundTag> CAPTURE_PASSENGER_ANCHOR =
            SynchedEntityData.defineId(TentacleEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> RELEASED_PLAYER_COLLISION_GRACE =
            SynchedEntityData.defineId(TentacleEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final int RELEASE_COLLISION_GRACE_TICKS = 12;
    private static final EntityDataAccessor<CompoundTag> CHAIN_STATE =
            SynchedEntityData.defineId(TentacleEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private final TentacleSimulation simulation;
    private final float modelScale;
    private final TentacleBrain brain = new TentacleBrain();
    private final Quaternionf prevRot = new Quaternionf();
    private final Quaternionf currentRot = new Quaternionf();
    private AABB renderCullingBounds;
    private boolean rotationInitialized;
    private long lastAppliedSyncSequence = Long.MIN_VALUE;
    private int lastSyncReceiveClientTick;
    private int syncInterpolationDurationTicks = 1;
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
        final CompoundTag initialChainState = new TentacleSimulation(TentacleModelScale.BIG_SCALE).writeSyncState();
        writeRotation(initialChainState, new Quaternionf());
        initialChainState.putLong("SyncSequence", -1L);
        builder.define(CHAIN_STATE, initialChainState);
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
            final CompoundTag synchronizedState = this.entityData.get(CHAIN_STATE);
            this.readClientSyncState(synchronizedState);
            this.renderCullingBounds = SegmentCollisionRig.instance().cullingBounds(this);
        } else {
            final long tickStartedNanos = System.nanoTime();
            TentaclePhysicsHandler.track(this);

            final long rotationStartedNanos = System.nanoTime();
            this.updateBaseRotation();
            this.simulation.rebaseRootRotation(this.prevRot, this.currentRot);
            final long rotationMicros = (System.nanoTime() - rotationStartedNanos) / 1_000L;

            final long brainStartedNanos = System.nanoTime();
            final Vec3 desiredTipPosition = this.brain.desiredTipPosition(this);
            final double steeringStrength = this.brain.steeringStrength(this);
            final AABB captureBounds = this.brain.captureBounds(this);
            final double wrapProgress = this.brain.wrapProgress(this.level().getGameTime());
            final boolean restoreIdlePose = this.brain.shouldRestoreIdlePose();
            final long brainMicros = (System.nanoTime() - brainStartedNanos) / 1_000L;

            final long solverStartedNanos = System.nanoTime();
            this.simulation.tick(
                    this,
                    desiredTipPosition,
                    steeringStrength,
                    captureBounds,
                    wrapProgress,
                    restoreIdlePose
            );
            final long solverMicros = (System.nanoTime() - solverStartedNanos) / 1_000L;

            final long syncStartedNanos = System.nanoTime();
            final CompoundTag synchronizedState = this.simulation.writeSyncState();
            writeRotation(synchronizedState, this.currentRot);
            synchronizedState.putLong("SyncSequence", this.level().getGameTime());
            this.entityData.set(CHAIN_STATE, synchronizedState);
            final long syncMicros = (System.nanoTime() - syncStartedNanos) / 1_000L;

            final long snapshotStartedNanos = System.nanoTime();
            this.collisionSnapshot = SegmentCollisionRig.instance().snapshotHitboxes(this);
            final long snapshotMicros = (System.nanoTime() - snapshotStartedNanos) / 1_000L;

            if (this.tickCount % 20 == 0 || brainMicros >= 5_000L || solverMicros >= 5_000L) {
                final long totalMicros = (System.nanoTime() - tickStartedNanos) / 1_000L;
                CreateKraken.LOGGER.info(
                        "[Create Kraken entity tick timing] tentacle={} tick={} state={} target={} totalMicros={} rotationMicros={} rootRotationDeltaRadians={} brainMicros={} solverMicros={} maxNodeDisplacement={} maxLinkError={} maxBendError={} syncMicros={} snapshotMicros={} cachedBlockShapes={}",
                        this.getUUID(),
                        this.tickCount,
                        this.brain.state(),
                        this.brain.targetId(),
                        totalMicros,
                        rotationMicros,
                        this.getRotationDeltaRadians(),
                        brainMicros,
                        solverMicros,
                        this.simulation.lastMaxNodeDisplacement(),
                        this.simulation.lastMaxLinkError(),
                        this.simulation.lastMaxBendError(),
                        syncMicros,
                        snapshotMicros,
                        this.simulation.cachedBlockCollisionShapeCount()
                );
            }
        }
    }

    private void readClientSyncState(final CompoundTag synchronizedState) {
        this.simulation.updateRenderClientTick(this.tickCount);
        if (!synchronizedState.contains("SyncSequence")) {
            this.readSynchronizedRotation(synchronizedState);
            this.simulation.readSyncState(synchronizedState);
            return;
        }

        final long sequence = synchronizedState.getLong("SyncSequence");
        if (sequence == this.lastAppliedSyncSequence) {
            return;
        }

        final int elapsedClientTicks = this.lastAppliedSyncSequence == Long.MIN_VALUE
                ? 1
                : this.tickCount - this.lastSyncReceiveClientTick;
        final int interpolationDuration = Math.max(1, Math.min(4, elapsedClientTicks));
        final float displayedInterpolation = this.getSyncInterpolation(0.0F);

        if (!this.simulation.readSyncState(
                synchronizedState,
                this.tickCount,
                interpolationDuration,
                displayedInterpolation
        )) {
            return;
        }
        if (!this.readSynchronizedRotation(synchronizedState, displayedInterpolation)) {
            return;
        }

        this.lastAppliedSyncSequence = sequence;
        this.lastSyncReceiveClientTick = this.tickCount;
        this.syncInterpolationDurationTicks = interpolationDuration;
    }

    private float getSyncInterpolation(final float partialTick) {
        final double elapsedTicks = this.tickCount - this.lastSyncReceiveClientTick + partialTick;
        return Mth.clamp(
                (float) (elapsedTicks / this.syncInterpolationDurationTicks),
                0.0F,
                1.0F
        );
    }

    private void updateBaseRotation() {
        this.prevRot.set(this.currentRot);

        final TentacleBrain.State state = this.brain.state();
        if (state == TentacleBrain.State.WRAPPING || state == TentacleBrain.State.LIFTING
                || state == TentacleBrain.State.HOLDING || state == TentacleBrain.State.EXTRACTING
                || state == TentacleBrain.State.WINDUP || state == TentacleBrain.State.THROWING
                || state == TentacleBrain.State.RECOVERING || state == TentacleBrain.State.RETURNING) {
            return;
        }

        final float maxTurnRadiansPerTick = this.brain.rotationTurnRateRadians();
        final Vec3 focusPosition = this.brain.facingFocusPosition(this);
        if (focusPosition == null) {
            this.rotateTowards(new Quaternionf(), maxTurnRadiansPerTick);
            return;
        }
        final Vec3 direction = focusPosition.subtract(this.position());
        if (direction.lengthSqr() <= 1.0E-6) {
            return;
        }

        this.tickRotation(new Vector3f(
                (float) direction.x,
                (float) direction.y,
                (float) direction.z
        ), maxTurnRadiansPerTick);
    }

    private void tickRotation(final Vector3f targetDir, final float maxTurnRadiansPerTick) {
        if (targetDir.lengthSquared() < 1.0E-6F) {
            return;
        }

        final Vec3 restDirection = this.simulation.getRestDirection(0);
        final Vector3f currentForward = new Vector3f(
                (float) restDirection.x,
                (float) restDirection.y,
                (float) restDirection.z
        ).normalize().rotate(this.currentRot);
        final Vector3f desiredForward = new Vector3f(targetDir).normalize();
        final Quaternionf delta = new Quaternionf().rotationTo(currentForward, desiredForward);
        final Quaternionf targetRotation = new Quaternionf(delta).mul(this.currentRot).normalize();
        this.rotateTowards(targetRotation, maxTurnRadiansPerTick);
    }

    private void rotateTowards(final Quaternionf requestedTarget, final float maxTurnRadiansPerTick) {
        final Quaternionf targetRotation = new Quaternionf(requestedTarget).normalize();
        if (this.currentRot.dot(targetRotation) < 0.0F) {
            targetRotation.set(
                    -targetRotation.x(),
                    -targetRotation.y(),
                    -targetRotation.z(),
                    -targetRotation.w()
            );
        }

        final float dot = Math.max(0.0F, Math.min(1.0F, this.currentRot.dot(targetRotation)));
        final float angularDistance = 2.0F * (float) Math.acos(dot);
        if (angularDistance <= 1.0E-6F) {
            this.currentRot.set(targetRotation);
            return;
        }
        final float interpolation = Math.min(1.0F, maxTurnRadiansPerTick / angularDistance);
        this.currentRot.slerp(targetRotation, interpolation).normalize();
    }

    private static void writeRotation(final CompoundTag tag, final Quaternionf rotation) {
        tag.putFloat("RootRotationX", rotation.x());
        tag.putFloat("RootRotationY", rotation.y());
        tag.putFloat("RootRotationZ", rotation.z());
        tag.putFloat("RootRotationW", rotation.w());
    }

    private static CompoundTag writeRotationTag(final Quaternionf rotation) {
        final CompoundTag tag = new CompoundTag();
        writeRotation(tag, rotation);
        return tag;
    }

    private void readSynchronizedRotation(final CompoundTag tag) {
        this.readSynchronizedRotation(tag, 1.0F);
    }

    private boolean readSynchronizedRotation(final CompoundTag tag, final float previousInterpolation) {
        if (!tag.contains("RootRotationX") || !tag.contains("RootRotationY")
                || !tag.contains("RootRotationZ") || !tag.contains("RootRotationW")) {
            return false;
        }

        final Quaternionf received = new Quaternionf(
                tag.getFloat("RootRotationX"),
                tag.getFloat("RootRotationY"),
                tag.getFloat("RootRotationZ"),
                tag.getFloat("RootRotationW")
        );
        final float lengthSquared = received.lengthSquared();
        if (!Float.isFinite(lengthSquared) || lengthSquared < 1.0E-8F) {
            return false;
        }
        received.normalize();

        if (!this.rotationInitialized) {
            this.prevRot.set(received);
            this.currentRot.set(received);
            this.rotationInitialized = true;
            return true;
        }

        final float safeInterpolation = Mth.clamp(previousInterpolation, 0.0F, 1.0F);
        this.prevRot.slerp(this.currentRot, safeInterpolation).normalize();
        if (this.prevRot.dot(received) < 0.0F) {
            received.set(-received.x(), -received.y(), -received.z(), -received.w());
        }
        this.currentRot.set(received);
        return true;
    }

    public Quaternionf getSimulationRotation() {
        return new Quaternionf(this.currentRot);
    }

    public Quaternionf getRenderRotation(final float partialTick) {
        return new Quaternionf(this.prevRot)
                .slerp(this.currentRot, this.getSyncInterpolation(partialTick))
                .normalize();
    }

    public double getRotationDeltaRadians() {
        final double dot = Math.min(1.0, Math.abs(this.prevRot.dot(this.currentRot)));
        return 2.0 * Math.acos(dot);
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
        tag.put("TentacleRootRotation", writeRotationTag(this.currentRot));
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
        if (tag.contains("TentacleRootRotation")) {
            this.readSynchronizedRotation(tag.getCompound("TentacleRootRotation"));
        }
        this.krakenOwnerId = tag.hasUUID("KrakenOwner") ? tag.getUUID("KrakenOwner") : null;
        this.mountIndex = tag.contains("KrakenMount") ? tag.getInt("KrakenMount") : -1;
    }

    @Override
    public void remove(final RemovalReason removalReason) {
        if (!this.level().isClientSide) {
            this.brain.dispose(this);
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
        this.simulation.applyExternalImpulse(hit.hitbox().segmentIndex(), impulse, this.getSimulationRotation());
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
        if (this.krakenOwnerId != null) {
            return this.krakenOwnerId;
        }
        return this.getTags().stream()
                .filter(tag -> tag.startsWith("kraken-team:") && tag.length() > "kraken-team:".length())
                .sorted()
                .findFirst()
                .map(tag -> UUID.nameUUIDFromBytes(
                        ("create_kraken/team/" + tag.substring("kraken-team:".length()))
                                .getBytes(StandardCharsets.UTF_8)
                ))
                .orElseGet(() -> UUID.nameUUIDFromBytes(
                        ("create_kraken/default-standalone/" + this.level().dimension().location())
                                .getBytes(StandardCharsets.UTF_8)
                ));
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
