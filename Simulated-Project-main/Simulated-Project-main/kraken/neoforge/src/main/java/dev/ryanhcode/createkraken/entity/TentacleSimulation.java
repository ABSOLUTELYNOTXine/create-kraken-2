package dev.ryanhcode.createkraken.entity;

import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import dev.ryanhcode.createkraken.entity.TentacleModelScale;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public final class TentacleSimulation {
    public static final int SEGMENT_COUNT = 10;

    private static final int SUBSTEPS = 4;
    private static final int SOLVER_ITERATIONS = 10;
    private static final double GRAVITY = 0.08;
    private static final double AIR_DAMPING = 0.86;
    private static final double WATER_DAMPING = 0.84;
    private static final double WATER_GRAVITY_SCALE = 0.18;
    private static final double DISTANCE_COMPLIANCE = 0.0004;
    private static final double BEND_COMPLIANCE = 0.025;
    private static final double IDLE_MUSCLE_STRENGTH = 0.024;
    private static final double IDLE_RESTORE_MUSCLE_STRENGTH = 0.16;
    private static final double IDLE_RESTORE_DAMPING = 0.70;
    private static final double IDLE_RESTORE_GRAVITY_COMPENSATION = 0.92;
    private static final int IDLE_RESTORE_RAMP_TICKS = 36;
    private static final double TARGET_MUSCLE_STRENGTH = 0.14;
    private static final double TARGET_VELOCITY_DAMPING = 0.34;
    private static final double MAX_TARGET_ACCELERATION = 0.75;
    private static final double MAX_NODE_STEP_SPEED_FACTOR = 0.075;
    private static final int FIRST_WRAP_NODE = 7;
    private static final double WRAP_MUSCLE_STRENGTH = 2.8;
    private static final double CONTACT_FRICTION = 0.16;
    private static final double CONTACT_RESTITUTION = 0.025;
    private static final double EXTERNAL_IMPULSE_MULTIPLIER = 3.5;

    private static final double[][] MODEL_PIVOTS = {
            {0.0, -20.0, 2.0},
            {0.0, 34.0, 2.0},
            {-4.0, 88.0, 2.0},
            {-7.0, 142.0, 2.0},
            {-7.0, 196.0, 2.0},
            {-9.0, 250.0, 2.0},
            {-9.0, 304.0, 2.0},
            {-12.0, 358.0, 2.0},
            {-12.0, 406.0, 2.0},
            {-16.5, 450.0, 2.0},
            {-16.5, 485.0, 2.0}
    };

    private final float modelScale;
    private double idleRestoreProgress;
    private final Vec3[] restNodes;
    private final double[] restLengths;
    private final double[] restBendLengths;
    private final double wrapBaseHalfLength;
    private final double wrapApexOffset;
    private final double wrapApexHeight;
    private final Vec3[] positions;
    private final Vec3[] previousPositions;
    private final Vec3[] renderPreviousPositions;
    private final Map<Entity, EntityImpact> pendingEntityImpacts = new IdentityHashMap<>();
    private final Map<BlockPos, List<AABB>> blockCollisionShapeCache = new HashMap<>();
    private int renderSyncStartClientTick;
    private int renderSyncDurationTicks = 1;
    private int renderClientTick;
    private double lastMaxNodeDisplacement;
    private double lastMaxLinkError;
    private double lastMaxBendError;

    public TentacleSimulation(final float modelScale) {
        this.modelScale = modelScale;
        this.restNodes = createRestNodes(modelScale);
        this.restLengths = createRestLengths(this.restNodes);
        this.restBendLengths = createRestBendLengths(this.restNodes);

        final double sideA = this.restLengths[FIRST_WRAP_NODE];
        final double sideB = this.restLengths[FIRST_WRAP_NODE + 1];
        final double sideC = this.restLengths[FIRST_WRAP_NODE + 2];
        this.wrapBaseHalfLength = sideA * 0.5;
        final double apexFromFirst = (sideA * sideA + sideC * sideC - sideB * sideB)
                / (2.0 * sideA);
        this.wrapApexOffset = apexFromFirst - this.wrapBaseHalfLength;
        this.wrapApexHeight = Math.sqrt(Math.max(
                0.0,
                sideC * sideC - apexFromFirst * apexFromFirst
        ));

        this.positions = this.restNodes.clone();
        this.previousPositions = this.restNodes.clone();
        this.renderPreviousPositions = this.restNodes.clone();
    }

    public void rebaseRootRotation(
            final Quaternionf previousRootRotation,
            final Quaternionf currentRootRotation
    ) {
        final Quaternionf previousRotation = new Quaternionf(previousRootRotation).normalize();
        final Quaternionf nextRotation = new Quaternionf(currentRootRotation).normalize();
        if (Math.abs(previousRotation.dot(nextRotation)) >= 0.9999999F) {
            return;
        }

        final Quaternionf worldToNextLocal = new Quaternionf(nextRotation).invert();
        for (int i = 1; i <= SEGMENT_COUNT; i++) {
            this.positions[i] = rotate(rotate(this.positions[i], previousRotation), worldToNextLocal);
            this.previousPositions[i] = rotate(
                    rotate(this.previousPositions[i], previousRotation),
                    worldToNextLocal
            );
            this.renderPreviousPositions[i] = rotate(
                    rotate(this.renderPreviousPositions[i], previousRotation),
                    worldToNextLocal
            );
        }
        this.pinBase();
    }

    public void tick(final TentacleEntity entity) {
        this.tick(entity, null, 0.0);
    }

    public void tick(final TentacleEntity entity, final Vec3 desiredTipPosition) {
        this.tick(entity, desiredTipPosition, TARGET_MUSCLE_STRENGTH);
    }

    public void tick(final TentacleEntity entity, final Vec3 desiredTipPosition, final double steeringStrength) {
        this.tick(entity, desiredTipPosition, steeringStrength, null, 0.0);
    }

    public void tick(
            final TentacleEntity entity,
            final Vec3 desiredTipPosition,
            final double steeringStrength,
            final AABB wrapBounds,
            final double wrapProgress
    ) {
        this.tick(entity, desiredTipPosition, steeringStrength, wrapBounds, wrapProgress, false);
    }

    public void tick(
            final TentacleEntity entity,
            final Vec3 desiredTipPosition,
            final double steeringStrength,
            final AABB wrapBounds,
            final double wrapProgress,
            final boolean restoreIdlePose
    ) {
        if (restoreIdlePose) {
            this.idleRestoreProgress = Math.min(
                    1.0,
                    this.idleRestoreProgress + 1.0 / IDLE_RESTORE_RAMP_TICKS
            );
        } else {
            this.idleRestoreProgress = Math.max(0.0, this.idleRestoreProgress - 0.20);
        }

        final long seed = entity.getUUID().getLeastSignificantBits();
        final double phase = ((seed >>> 12) & 0xFFFFL) / 65535.0 * Math.PI * 2.0;

        this.pendingEntityImpacts.clear();
        this.blockCollisionShapeCache.clear();
        System.arraycopy(this.positions, 0, this.renderPreviousPositions, 0, this.positions.length);

        for (int substep = 0; substep < SUBSTEPS; substep++) {
            final double deltaTime = 1.0 / SUBSTEPS;
            final double time = (entity.tickCount + (substep + 1.0) / SUBSTEPS) / 20.0;
            final double[] distanceLambdas = new double[SEGMENT_COUNT];
            final double[] bendLambdas = new double[SEGMENT_COUNT - 1];

            this.integrate(entity, time, phase, deltaTime, desiredTipPosition, steeringStrength, wrapBounds, wrapProgress, this.idleRestoreProgress);

            for (int iteration = 0; iteration < SOLVER_ITERATIONS; iteration++) {
                this.solveDistanceConstraints(deltaTime, distanceLambdas);
                this.solveBendConstraints(deltaTime, bendLambdas, wrapProgress);

                if (iteration == 1 || iteration == 3) {
                    SegmentCollisionRig.instance().resolveBlockContacts(entity, this, this.blockCollisionShapeCache);
                }

                if (iteration == SOLVER_ITERATIONS - 1) {
                    SegmentCollisionRig.instance().resolveFinalContacts(entity, this, this.blockCollisionShapeCache);
                }

                this.pinBase();
            }
        }

        this.pinBase();
        this.applyPendingEntityImpacts();
        this.measureConstraintDiagnostics();
    }

    private void measureConstraintDiagnostics() {
        double maxNodeDisplacement = 0.0;
        double maxLinkError = 0.0;
        double maxBendError = 0.0;
        for (int i = 1; i <= SEGMENT_COUNT; i++) {
            maxNodeDisplacement = Math.max(
                    maxNodeDisplacement,
                    this.positions[i].distanceTo(this.renderPreviousPositions[i])
            );
        }
        for (int i = 0; i < SEGMENT_COUNT; i++) {
            maxLinkError = Math.max(
                    maxLinkError,
                    Math.abs(this.positions[i].distanceTo(this.positions[i + 1]) - this.restLengths[i])
            );
        }
        for (int i = 0; i < SEGMENT_COUNT - 1; i++) {
            maxBendError = Math.max(
                    maxBendError,
                    Math.abs(this.positions[i].distanceTo(this.positions[i + 2]) - this.restBendLengths[i])
            );
        }
        this.lastMaxNodeDisplacement = maxNodeDisplacement;
        this.lastMaxLinkError = maxLinkError;
        this.lastMaxBendError = maxBendError;
    }

    public double lastMaxNodeDisplacement() {
        return this.lastMaxNodeDisplacement;
    }

    public double lastMaxLinkError() {
        return this.lastMaxLinkError;
    }

    public double lastMaxBendError() {
        return this.lastMaxBendError;
    }

    private void integrate(
            final TentacleEntity entity,
            final double time,
            final double phase,
            final double deltaTime,
            final Vec3 desiredTipPosition,
            final double steeringStrength,
            final AABB wrapBounds,
            final double wrapProgress,
            final double idleRestoreProgress
    ) {
        final double restoreProgress = Mth.clamp(idleRestoreProgress, 0.0, 1.0);
        final double restoreBlend = restoreProgress * restoreProgress * (3.0 - 2.0 * restoreProgress);
        final Quaternionf worldRotation = entity.getSimulationRotation();
        final Quaternionf worldToLocal = new Quaternionf(worldRotation).invert();

        final Vec3 targetSteeringError;
        if (desiredTipPosition == null) {
            targetSteeringError = Vec3.ZERO;
        } else {
            final Vec3 localTarget = rotate(desiredTipPosition.subtract(entity.position()), worldToLocal);
            final Vec3 error = localTarget.subtract(this.positions[SEGMENT_COUNT]);
            final double maxSteeringError = this.maximumReach() * 0.55;
            targetSteeringError = error.length() > maxSteeringError
                    ? error.normalize().scale(maxSteeringError)
                    : error;
        }

        for (int i = 1; i <= SEGMENT_COUNT; i++) {
            final Vec3 current = this.positions[i];
            Vec3 velocity = current.subtract(this.previousPositions[i]);
            final double movementSpeedFactor = steeringStrength >= 0.5
                    ? 0.18
                    : steeringStrength >= 0.1
                    ? 0.11
                    : MAX_NODE_STEP_SPEED_FACTOR;
            velocity = clampLength(
                    velocity,
                    this.restLengths[i - 1] * movementSpeedFactor
            );
            this.previousPositions[i] = current;

            final Vec3 worldPosition = entity.position().add(rotate(current, worldRotation));
            final boolean inWater = entity.level().getFluidState(BlockPos.containing(worldPosition)).is(FluidTags.WATER);
            final double nominalDamping = inWater ? WATER_DAMPING : AIR_DAMPING;
            final double damping = Math.pow(
                    nominalDamping + (IDLE_RESTORE_DAMPING - nominalDamping) * restoreBlend,
                    deltaTime
            );
            final double gravityScale = inWater ? WATER_GRAVITY_SCALE : 1.0;

            final double weight = i / (double) SEGMENT_COUNT;
            final double weightSquared = weight * weight;
            final double xWave = Math.sin(time * 0.76 - i * 0.43 + phase) * 1.35 * this.modelScale * weightSquared;
            final double zWave = Math.cos(time * 0.63 - i * 0.35 + phase * 1.17) * 0.90 * this.modelScale * weightSquared;
            final Vec3 proceduralTarget = this.restNodes[i].add(xWave, 0.0, zWave);
            final double muscleStrength = IDLE_MUSCLE_STRENGTH
                    + (IDLE_RESTORE_MUSCLE_STRENGTH - IDLE_MUSCLE_STRENGTH) * restoreBlend;
            final Vec3 muscleAcceleration = proceduralTarget.subtract(current).scale(muscleStrength);
            final double targetInfluence = weight * (0.35 + 0.65 * weight);
            final Vec3 tipVelocity = this.positions[SEGMENT_COUNT]
                    .subtract(this.previousPositions[SEGMENT_COUNT]);
            final Vec3 targetAcceleration = clampLength(
                    targetSteeringError.scale(steeringStrength)
                            .subtract(tipVelocity.scale(TARGET_VELOCITY_DAMPING)),
                    MAX_TARGET_ACCELERATION
            ).scale(targetInfluence);
            final Vec3 environmentalAcceleration = rotate(
                    new Vec3(0.0, -GRAVITY * gravityScale, 0.0),
                    worldToLocal
            ).scale(1.0 - restoreBlend * IDLE_RESTORE_GRAVITY_COMPENSATION);
            Vec3 wrapAcceleration = Vec3.ZERO;
            if (wrapBounds != null && wrapProgress > 0.001 && i >= FIRST_WRAP_NODE) {
                final Vec3 wrapWorld = this.wrapNodeWorldPosition(entity, wrapBounds, i);
                final Vec3 wrapLocal = rotate(wrapWorld.subtract(entity.position()), worldToLocal);
                final double normalizedNode = (i - FIRST_WRAP_NODE + 1.0)
                        / (SEGMENT_COUNT - FIRST_WRAP_NODE + 1.0);
                final double nodeInfluence = 0.40 + normalizedNode * 0.60;
                final Vec3 desiredWrapNode = current.lerp(wrapLocal, Mth.clamp(wrapProgress, 0.0, 1.0));
                wrapAcceleration = desiredWrapNode.subtract(current)
                        .scale(WRAP_MUSCLE_STRENGTH * nodeInfluence);
            }
            final double idleScale = wrapProgress > 0.01 ? 1.0 - wrapProgress * 0.88 : 1.0;
            final Vec3 acceleration = environmentalAcceleration
                    .add(muscleAcceleration.scale(idleScale))
                    .add(targetAcceleration)
                    .add(wrapAcceleration);

            this.positions[i] = current
                    .add(velocity.scale(damping))
                    .add(acceleration.scale(deltaTime * deltaTime));
        }
    }

    private void solveDistanceConstraints(final double deltaTime, final double[] lambdas) {
        for (int i = 0; i < SEGMENT_COUNT; i++) {
            this.solveConstraint(i, i + 1, this.restLengths[i], DISTANCE_COMPLIANCE, deltaTime, lambdas, i);
        }
    }

    private void solveBendConstraints(
            final double deltaTime,
            final double[] lambdas,
            final double wrapProgress
    ) {
        for (int i = 0; i < SEGMENT_COUNT - 1; i++) {
            final double progress = Mth.clamp(wrapProgress, 0.0, 1.0);
            final double terminalSoftening = i == FIRST_WRAP_NODE - 1
                    ? progress * 0.35
                    : i >= FIRST_WRAP_NODE
                    ? 8.0 * progress * progress
                    : 0.0;
            this.solveConstraint(
                    i,
                    i + 2,
                    this.restBendLengths[i],
                    BEND_COMPLIANCE + terminalSoftening,
                    deltaTime,
                    lambdas,
                    i
            );
        }
    }

    private void solveConstraint(
            final int firstIndex,
            final int secondIndex,
            final double restDistance,
            final double compliance,
            final double deltaTime,
            final double[] lambdas,
            final int constraintIndex
    ) {
        final Vec3 first = this.positions[firstIndex];
        final Vec3 second = this.positions[secondIndex];
        final Vec3 difference = second.subtract(first);
        final double distance = difference.length();

        if (distance < 1.0E-8) {
            return;
        }

        final double firstWeight = inverseMass(firstIndex);
        final double secondWeight = inverseMass(secondIndex);
        final double totalWeight = firstWeight + secondWeight;

        if (totalWeight <= 0.0) {
            return;
        }

        final double constraint = distance - restDistance;
        final double alpha = compliance / (deltaTime * deltaTime);
        final double deltaLambda = (-constraint - alpha * lambdas[constraintIndex]) / (totalWeight + alpha);
        final Vec3 direction = difference.scale(1.0 / distance);

        lambdas[constraintIndex] += deltaLambda;
        this.positions[firstIndex] = first.subtract(direction.scale(firstWeight * deltaLambda));
        this.positions[secondIndex] = second.add(direction.scale(secondWeight * deltaLambda));
    }

    public void applyBlockContact(
            final int segmentIndex,
            final Vec3 worldNormal,
            final double penetrationDepth,
            final Quaternionf rootRotation
    ) {
        if (segmentIndex < 0 || segmentIndex >= SEGMENT_COUNT || penetrationDepth <= 0.0) {
            return;
        }

        final Quaternionf worldToLocal = new Quaternionf(rootRotation).invert();
        final Vec3 localNormal = rotate(worldNormal, worldToLocal).normalize();
        final double correctionDepth = Math.min(penetrationDepth + 0.002, 0.35 * this.modelScale);
        final Vec3 correction = localNormal.scale(correctionDepth);

        if (segmentIndex == 0) {
            this.applyNodeContact(1, correction.scale(2.0), localNormal);
        } else {
            this.applyNodeContact(segmentIndex, correction, localNormal);
            this.applyNodeContact(segmentIndex + 1, correction, localNormal);
        }

        this.pinBase();
    }

    public void applyExternalImpulse(
            final int segmentIndex,
            final Vec3 worldImpulse,
            final Quaternionf rootRotation
    ) {
        if (segmentIndex < 0 || segmentIndex >= SEGMENT_COUNT || worldImpulse.lengthSqr() < 1.0E-10) {
            return;
        }

        final Quaternionf worldToLocal = new Quaternionf(rootRotation).invert();
        final Vec3 localImpulse = rotate(worldImpulse.scale(EXTERNAL_IMPULSE_MULTIPLIER), worldToLocal);

        if (segmentIndex == 0) {
            this.applyNodeVelocityImpulse(1, localImpulse);
            return;
        }

        this.applyNodeVelocityImpulse(segmentIndex, localImpulse.scale(0.45));
        this.applyNodeVelocityImpulse(segmentIndex + 1, localImpulse.scale(0.55));
    }

    public void queueEntityImpact(final Entity target, final Vec3 normal, final double penetrationDepth) {
        if (target == null || !target.isAlive() || penetrationDepth <= 0.0) {
            return;
        }

        final EntityImpact previous = this.pendingEntityImpacts.get(target);
        if (previous == null || penetrationDepth > previous.penetrationDepth()) {
            this.pendingEntityImpacts.put(target, new EntityImpact(normal.normalize(), penetrationDepth));
        }
    }

    private void applyPendingEntityImpacts() {
        for (final Map.Entry<Entity, EntityImpact> entry : this.pendingEntityImpacts.entrySet()) {
            final Entity target = entry.getKey();
            if (!target.isAlive() || target.isRemoved()) {
                continue;
            }

            final EntityImpact impact = entry.getValue();
            final Vec3 pushDirection = impact.normal().scale(-1.0);
            final double strength = Mth.clamp(
                    0.10 + impact.penetrationDepth() * 0.30,
                    0.10,
                    0.28
            );
            target.push(
                    pushDirection.x * strength,
                    pushDirection.y * strength,
                    pushDirection.z * strength
            );
        }

        this.pendingEntityImpacts.clear();
    }

    private void applyNodeContact(final int nodeIndex, final Vec3 correction, final Vec3 normal) {
        if (nodeIndex <= 0 || nodeIndex > SEGMENT_COUNT) {
            return;
        }

        this.positions[nodeIndex] = this.positions[nodeIndex].add(correction);
        this.previousPositions[nodeIndex] = this.previousPositions[nodeIndex].add(correction);

        final Vec3 velocity = this.positions[nodeIndex].subtract(this.previousPositions[nodeIndex]);
        final double normalVelocity = velocity.dot(normal);
        final Vec3 tangentVelocity = velocity.subtract(normal.scale(normalVelocity))
                .scale(1.0 - CONTACT_FRICTION);
        final Vec3 resolvedNormalVelocity = normal.scale(
                normalVelocity < 0.0 ? -normalVelocity * CONTACT_RESTITUTION : normalVelocity
        );
        final Vec3 resolvedVelocity = tangentVelocity.add(resolvedNormalVelocity);

        this.previousPositions[nodeIndex] = this.positions[nodeIndex].subtract(resolvedVelocity);
    }

    private void applyNodeVelocityImpulse(final int nodeIndex, final Vec3 impulse) {
        if (nodeIndex <= 0 || nodeIndex > SEGMENT_COUNT) {
            return;
        }

        this.previousPositions[nodeIndex] = this.previousPositions[nodeIndex]
                .subtract(impulse.scale(inverseMass(nodeIndex)));
    }

    private static double inverseMass(final int nodeIndex) {
        if (nodeIndex == 0) {
            return 0.0;
        }

        final double tipWeight = nodeIndex / (double) SEGMENT_COUNT;
        return 0.65 + tipWeight * 0.75;
    }

    private void pinBase() {
        this.positions[0] = this.restNodes[0];
        this.previousPositions[0] = this.restNodes[0];
    }

    public CompoundTag writeSyncState() {
        final CompoundTag tag = new CompoundTag();
        tag.putInt("NodeCount", SEGMENT_COUNT + 1);

        for (int i = 0; i <= SEGMENT_COUNT; i++) {
            final Vec3 position = this.positions[i];
            tag.putFloat("X" + i, (float) position.x);
            tag.putFloat("Y" + i, (float) position.y);
            tag.putFloat("Z" + i, (float) position.z);
        }

        return tag;
    }

    public void readSyncState(final CompoundTag tag) {
        if (tag.getInt("NodeCount") != SEGMENT_COUNT + 1) {
            return;
        }

        final Vec3[] synchronizedPositions = new Vec3[SEGMENT_COUNT + 1];
        for (int i = 0; i <= SEGMENT_COUNT; i++) {
            final Vec3 synchronizedPosition = new Vec3(
                    tag.getFloat("X" + i),
                    tag.getFloat("Y" + i),
                    tag.getFloat("Z" + i)
            );
            if (!isFinite(synchronizedPosition)) {
                return;
            }
            synchronizedPositions[i] = synchronizedPosition;
        }

        for (int i = 0; i <= SEGMENT_COUNT; i++) {
            this.renderPreviousPositions[i] = synchronizedPositions[i];
            this.positions[i] = synchronizedPositions[i];
            this.previousPositions[i] = synchronizedPositions[i];
        }

        this.renderSyncStartClientTick = this.renderClientTick;
        this.renderSyncDurationTicks = 1;
        this.pinBase();
    }

    public boolean readSyncState(
            final CompoundTag tag,
            final int clientTick,
            final int interpolationDurationTicks,
            final float previousInterpolation
    ) {
        if (tag.getInt("NodeCount") != SEGMENT_COUNT + 1) {
            return false;
        }

        final Vec3[] synchronizedPositions = new Vec3[SEGMENT_COUNT + 1];
        for (int i = 0; i <= SEGMENT_COUNT; i++) {
            final Vec3 synchronizedPosition = new Vec3(
                    tag.getFloat("X" + i),
                    tag.getFloat("Y" + i),
                    tag.getFloat("Z" + i)
            );
            if (!isFinite(synchronizedPosition)) {
                return false;
            }
            synchronizedPositions[i] = synchronizedPosition;
        }

        final float safePreviousInterpolation = Mth.clamp(previousInterpolation, 0.0F, 1.0F);
        for (int i = 0; i <= SEGMENT_COUNT; i++) {
            this.renderPreviousPositions[i] = this.renderPreviousPositions[i].lerp(
                    this.positions[i],
                    safePreviousInterpolation
            );
            this.positions[i] = synchronizedPositions[i];
            this.previousPositions[i] = synchronizedPositions[i];
        }

        this.renderSyncStartClientTick = clientTick;
        this.renderSyncDurationTicks = Math.max(1, Math.min(4, interpolationDurationTicks));
        this.renderClientTick = clientTick;
        this.pinBase();
        return true;
    }

    public void updateRenderClientTick(final int clientTick) {
        this.renderClientTick = clientTick;
    }

    private static boolean isFinite(final Vec3 position) {
        return Double.isFinite(position.x) && Double.isFinite(position.y) && Double.isFinite(position.z);
    }

    private float getRenderInterpolation(final float partialTick) {
        final double elapsedTicks = this.renderClientTick - this.renderSyncStartClientTick + partialTick;
        return Mth.clamp(
                (float) (elapsedTicks / this.renderSyncDurationTicks),
                0.0F,
                1.0F
        );
    }

    public int cachedBlockCollisionShapeCount() {
        return this.blockCollisionShapeCache.size();
    }

    public Vec3 getNode(final int index, final float partialTick) {
        final int safeIndex = Mth.clamp(index, 0, SEGMENT_COUNT);
        return this.renderPreviousPositions[safeIndex].lerp(
                this.positions[safeIndex],
                this.getRenderInterpolation(partialTick)
        );
    }

    public Vec3 getTipWorldPosition(final TentacleEntity entity) {
        final Quaternionf worldRotation = entity.getSimulationRotation();
        return entity.position().add(rotate(this.positions[SEGMENT_COUNT], worldRotation));
    }

    public Vec3 getRestTipWorldPosition(final TentacleEntity entity, final Vec3 localOffset) {
        final Quaternionf worldRotation = entity.getSimulationRotation();
        return entity.position().add(rotate(this.restNodes[SEGMENT_COUNT].add(localOffset), worldRotation));
    }

    public Vec3 getTipWorldVelocity(final TentacleEntity entity) {
        final Vec3 localVelocity = this.positions[SEGMENT_COUNT]
                .subtract(this.previousPositions[SEGMENT_COUNT]).scale(SUBSTEPS);
        final Quaternionf worldRotation = entity.getSimulationRotation();
        return rotate(localVelocity, worldRotation);
    }

    public double maximumReach() {
        double reach = 0.0;
        for (final double restLength : this.restLengths) {
            reach += restLength;
        }
        return reach;
    }

    public double maximumReachBeforeTerminalWrap() {
        double reach = 0.0;
        for (int i = 0; i < FIRST_WRAP_NODE; i++) {
            reach += this.restLengths[i];
        }
        return reach;
    }

    public Vec3 getTerminalAttachmentWorldPosition(
            final TentacleEntity entity,
            final AABB targetBounds
    ) {
        final Quaternionf worldRotation = entity.getSimulationRotation();
        final Vec3 first = entity.position().add(rotate(
                this.getNode(FIRST_WRAP_NODE, 1.0F),
                worldRotation
        ));
        final Vec3 second = entity.position().add(rotate(
                this.getNode(FIRST_WRAP_NODE + 1, 1.0F),
                worldRotation
        ));
        final Vec3 supportMidpoint = first.add(second).scale(0.5);
        final double supportClearance = Math.max(0.04, this.modelScale * 0.12);
        return new Vec3(
                supportMidpoint.x,
                supportMidpoint.y + targetBounds.getYsize() * 0.5 + supportClearance,
                supportMidpoint.z
        );
    }

    public Vec3 getSegmentMidpointWorldPosition(
            final TentacleEntity entity,
            final int segmentIndex
    ) {
        final int safeIndex = Mth.clamp(segmentIndex, 0, SEGMENT_COUNT - 1);
        final Vec3 localMidpoint = this.getNode(safeIndex, 1.0F)
                .add(this.getNode(safeIndex + 1, 1.0F))
                .scale(0.5);
        final Quaternionf worldRotation = entity.getSimulationRotation();
        return entity.position().add(rotate(localMidpoint, worldRotation));
    }

    public Vec3 getRestDirection(final int segmentIndex) {
        final int safeIndex = Mth.clamp(segmentIndex, 0, SEGMENT_COUNT - 1);
        return this.restNodes[safeIndex + 1].subtract(this.restNodes[safeIndex]);
    }

    public SegmentPose getSegmentPose(final int segmentIndex, final float partialTick) {
        final int safeIndex = Mth.clamp(segmentIndex, 0, SEGMENT_COUNT - 1);
        final Vec3 start = this.getNode(safeIndex, partialTick);
        final Vec3 end = this.getNode(safeIndex + 1, partialTick);
        final Vec3 currentDirection = end.subtract(start);
        final Vec3 restDirection = this.getRestDirection(safeIndex);

        final Quaternionf rotation = new Quaternionf();
        if (currentDirection.lengthSqr() > 1.0E-8 && restDirection.lengthSqr() > 1.0E-8) {
            rotation.rotationTo(
                    new Vector3f((float) restDirection.x, (float) restDirection.y, (float) restDirection.z).normalize(),
                    new Vector3f((float) currentDirection.x, (float) currentDirection.y, (float) currentDirection.z).normalize()
            );
        }

        return new SegmentPose(start, end, rotation);
    }

    private static Vec3[] createRestNodes(final float modelScale) {
        final Vec3[] result = new Vec3[SEGMENT_COUNT + 1];
        final double baseX = MODEL_PIVOTS[0][0];
        final double baseY = MODEL_PIVOTS[0][1];
        final double baseZ = MODEL_PIVOTS[0][2];

        for (int i = 0; i <= SEGMENT_COUNT; i++) {
            result[i] = new Vec3(
                    (MODEL_PIVOTS[i][0] - baseX) / 16.0 * modelScale,
                    (MODEL_PIVOTS[i][1] - baseY) / 16.0 * modelScale,
                    (MODEL_PIVOTS[i][2] - baseZ) / 16.0 * modelScale
            );
        }

        return result;
    }

    private static double[] createRestLengths(final Vec3[] nodes) {
        final double[] result = new double[SEGMENT_COUNT];
        for (int i = 0; i < SEGMENT_COUNT; i++) result[i] = nodes[i].distanceTo(nodes[i + 1]);
        return result;
    }

    private static double[] createRestBendLengths(final Vec3[] nodes) {
        final double[] result = new double[SEGMENT_COUNT - 1];
        for (int i = 0; i < SEGMENT_COUNT - 1; i++) result[i] = nodes[i].distanceTo(nodes[i + 2]);
        return result;
    }

    public double getTerminalWrapClosureError(
            final TentacleEntity entity,
            final AABB targetBounds
    ) {
        final Quaternionf worldRotation = entity.getSimulationRotation();
        double maximumError = 0.0;
        for (int nodeIndex = FIRST_WRAP_NODE; nodeIndex <= SEGMENT_COUNT; nodeIndex++) {
            final Vec3 actual = entity.position().add(rotate(this.positions[nodeIndex], worldRotation));
            final Vec3 expected = this.wrapNodeWorldPosition(entity, targetBounds, nodeIndex);
            maximumError = Math.max(maximumError, actual.distanceTo(expected));
        }
        return maximumError;
    }

    private Vec3 wrapNodeWorldPosition(
            final TentacleEntity entity,
            final AABB targetBounds,
            final int nodeIndex
    ) {
        final Vec3 center = targetBounds.getCenter();
        Vec3 towardBase = entity.position().subtract(center);
        towardBase = new Vec3(towardBase.x, 0.0, towardBase.z);
        if (towardBase.lengthSqr() < 1.0E-8) {
            final Vector3f forward = new Vector3f(0.0F, 0.0F, 1.0F)
                    .rotate(entity.getSimulationRotation());
            towardBase = new Vec3(forward.x, forward.y, forward.z);
        }
        towardBase = towardBase.normalize();
        final Vec3 supportAxis = new Vec3(-towardBase.z, 0.0, towardBase.x);
        final double supportY = targetBounds.minY - this.modelScale * 0.08;
        final double leftX = center.x - supportAxis.x * this.wrapBaseHalfLength;
        final double leftZ = center.z - supportAxis.z * this.wrapBaseHalfLength;
        final double rightX = center.x + supportAxis.x * this.wrapBaseHalfLength;
        final double rightZ = center.z + supportAxis.z * this.wrapBaseHalfLength;

        return switch (nodeIndex) {
            case FIRST_WRAP_NODE -> new Vec3(leftX, supportY, leftZ);
            case FIRST_WRAP_NODE + 1 -> new Vec3(rightX, supportY, rightZ);
            case FIRST_WRAP_NODE + 2 -> new Vec3(
                    center.x + supportAxis.x * this.wrapApexOffset,
                    supportY + this.wrapApexHeight,
                    center.z + supportAxis.z * this.wrapApexOffset
            );
            default -> new Vec3(leftX, supportY, leftZ);
        };
    }

    private static Vec3 clampLength(final Vec3 value, final double maximumLength) {
        final double length = value.length();
        return length > maximumLength && length > 1.0E-8 ? value.scale(maximumLength / length) : value;
    }

    private static Vec3 rotate(final Vec3 vector, final Quaternionf rotation) {
        final Vector3f transformed = new Vector3f(
                (float) vector.x,
                (float) vector.y,
                (float) vector.z
        );
        rotation.transform(transformed);
        return new Vec3(transformed.x, transformed.y, transformed.z);
    }

    private record EntityImpact(Vec3 normal, double penetrationDepth) {
    }
}
