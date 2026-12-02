package dev.ryanhcode.createkraken.entity.ai;

import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.TentacleSimulation;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import net.minecraft.util.Mth;
import dev.ryanhcode.createkraken.entity.TentacleCaptureManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class TentacleBrain {
    private static final int MAX_CANDIDATES = 16;
    private static final double SUPPORT_FLANK_RADIUS = 0.75;
    private static final double SUPPORT_ARRIVAL_DISTANCE = 0.45;
    private static final double MAX_ESTIMATED_TARGET_ACCELERATION = 0.06;
    private static final int MAX_INGRESS_POINTS = 32;
    private static final double ROUTE_POINT_MIN_DISTANCE = 0.45;
    private static final double ROUTE_ARRIVAL_DISTANCE_LINKS = 0.18;
    private static final int MIN_TARGET_COMMITMENT_TICKS = 30;
    private static final int WRAP_DURATION_TICKS = 42;
    private static final int WRAP_HANDOFF_SETTLE_TICKS = 16;
    private static final int LIFT_DURATION_TICKS = 24;
    private static final int WINDUP_DURATION_TICKS = 8;
    private static final int THROW_DURATION_TICKS = 10;
    private static final int THROW_RELEASE_TICK = 8;
    private static final int RECOVERY_DURATION_TICKS = 16;
    private static final int TIP_FOLLOW_THROUGH_TICKS = 4;
    private static final double TIP_FOLLOW_THROUGH_DISTANCE = 1.5;
    private static final double TARGET_HEIGHT_FROM_HITBOX_BASE_FRACTION = 0.70;
    private static final double PRE_WRAP_REACH_SAFETY_FACTOR = 0.95;
    private static final int SENSE_INTERVAL_TICKS = 1;
    private static final int MAX_TARGET_MEMORY_TICKS = 50;
    private static final int BLOCKED_RETRY_TICKS = 10;
    private static final int STALL_CHECK_TICKS = 16;
    private static final double TARGET_REPLAN_DISTANCE_SCALE = 0.35;
    private static final double MAX_ESTIMATED_TARGET_SPEED = 0.85;
    private static final double TARGET_LEAD_TICKS = 1.25;
    private static final double FINAL_APPROACH_START_DISTANCE_LINKS = 2.5;
    private static final double FINAL_APPROACH_FULL_STRENGTH_DISTANCE_LINKS = 1.5;
    private static final double FINAL_APPROACH_STEERING_STRENGTH = 0.58;

    private State state = State.SEARCHING;
    private LivingEntity target;
    private TaskRole taskRole = TaskRole.NONE;
    private Vec3 primaryBasePosition;
    private UUID navigationTargetId;
    private List<Vec3> navigationPath = List.of();
    private int navigationPathIndex;
    private final List<Vec3> ingressTrail = new ArrayList<>(16);
    private List<Vec3> retreatPath = List.of();
    private int retreatPathIndex;
    private Vec3 lastPlannedTargetPosition;
    private Vec3 lastObservedTargetPosition;
    private Vec3 estimatedTargetVelocity = Vec3.ZERO;
    private Vec3 estimatedTargetAcceleration = Vec3.ZERO;
    private Vec3 estimatedFacingDirection = Vec3.ZERO;
    private Vec3 lastVisibleTargetAnchor;
    private double observedTargetWidth = 0.6;
    private double observedTargetHeight = 1.8;
    private long lastObservedTick = Long.MIN_VALUE;
    private long targetAssignedTick = Long.MIN_VALUE;
    private long nextSenseTick = Long.MIN_VALUE;
    private Vec3 lastProgressTipPosition;
    private double lastProgressDistance = Double.POSITIVE_INFINITY;
    private long lastProgressTick = Long.MIN_VALUE;
    private int nextBlockedRetryTick;
    private boolean navigationBlocked;
    private Vec3 filteredNavigationGoal;
    private long capturePhaseStartTick;
    private long holdDurationTicks;
    private Vec3 captureStartPosition;
    private Vec3 liftedTargetPosition;
    private Vec3 throwDirection = new Vec3(1.0, 0.0, 0.0);
    private double liftHeight;
    private double backSwingDistance;
    private Vec3 windupTipStartPosition;
    private double recoveryWrapStartProgress;
    private AABB captureWrapStartBounds;
    private AABB releaseWrapBounds;
    private boolean captureClaimed;

    public List<TargetCandidate> findCandidates(final TentacleEntity tentacle) {
        final double maxReach = tentacle.simulation().maximumReach() * 0.90;
        final List<LivingEntity> nearby = tentacle.level().getEntitiesOfClass(
                LivingEntity.class,
                tentacle.getBoundingBox().inflate(maxReach),
                LivingEntity::isAlive
        );
        return this.findCandidates(tentacle, nearby);
    }

    public List<TargetCandidate> findCandidates(
            final TentacleEntity tentacle,
            final List<LivingEntity> nearbyEntities
    ) {
        final Level level = tentacle.level();
        final double averageLinkLength = averageLinkLength(tentacle);
        final double maxReach = tentacle.simulation().maximumReach() * 0.90;
        final Vec3 basePosition = tentacle.position();
        final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
        final Vec3[] sensorPoints = perceptionPoints(tentacle, tipPosition);
        final double maxReachSqr = maxReach * maxReach;
        final long gameTime = level.getGameTime();
        final List<TargetCandidate> candidates = new ArrayList<>();

        for (final LivingEntity living : nearbyEntities) {
            if (living.isRemoved() || !living.isAlive() || living.level() != level
                    || living instanceof Player player && player.isSpectator()
                    || TentacleCaptureManager.isCaptured(living)
                    && !TentacleCaptureManager.isCapturedBy(living, tentacle)) {
                continue;
            }

            final AABB livingBounds = living.getBoundingBox();
            if (basePosition.distanceToSqr(closestPoint(livingBounds, basePosition)) > maxReachSqr) {
                continue;
            }

            final Perception perception = findPerception(tentacle, livingBounds, sensorPoints);
            final boolean visible = perception != null;
            final boolean remembered = living == this.target
                    && (this.hasRecentTargetMemory(gameTime) || TentacleCaptureManager.isCaptured(living));
            if (!visible && !remembered) {
                continue;
            }

            final Vec3 perceivedAnchor = visible
                    ? perception.anchor()
                    : this.rememberedTargetAnchor(tipPosition, gameTime, 0.0);
            final double baseDistance = basePosition.distanceTo(perceivedAnchor);
            if (baseDistance * baseDistance > maxReachSqr) {
                continue;
            }

            final double approachDistance = visible
                    ? perception.distance()
                    : tipPosition.distanceTo(perceivedAnchor);
            final double memoryPenalty = visible ? 0.0 : averageLinkLength * 1.75;
            final double movementPenalty = visible
                    ? living.getDeltaMovement().length() * averageLinkLength * 0.06
                    : 0.0;
            candidates.add(new TargetCandidate(
                    living,
                    baseDistance + approachDistance * 0.16 + memoryPenalty + movementPenalty
            ));

            if (living == this.target && visible) {
                this.observeTarget(living, gameTime);
                this.lastVisibleTargetAnchor = perception.anchor();
            }
        }

        candidates.sort(Comparator.comparingDouble(TargetCandidate::score)
                .thenComparing(candidate -> candidate.target().getUUID().toString()));
        if (candidates.size() > MAX_CANDIDATES) {
            return List.copyOf(candidates.subList(0, MAX_CANDIDATES));
        }
        return List.copyOf(candidates);
    }

    public boolean assignTarget(final LivingEntity newTarget) {
        return this.assignTarget(
                newTarget,
                newTarget == null ? TaskRole.NONE : TaskRole.CAPTURE,
                null
        );
    }

    public boolean assignTarget(
            final LivingEntity newTarget,
            final TaskRole role,
            final Vec3 captureArmBase
    ) {
        final TaskRole requestedRole = newTarget == null ? TaskRole.NONE : role;
        if (this.target == newTarget && this.taskRole == requestedRole
                && (requestedRole != TaskRole.FLANK || java.util.Objects.equals(this.primaryBasePosition, captureArmBase))) {
            return false;
        }

        this.target = newTarget;
        this.taskRole = requestedRole;
        this.primaryBasePosition = requestedRole == TaskRole.FLANK ? captureArmBase : null;
        if (newTarget != null) {
            this.ingressTrail.clear();
            this.retreatPath = List.of();
            this.retreatPathIndex = 0;
        }
        this.targetAssignedTick = newTarget == null ? Long.MIN_VALUE : newTarget.level().getGameTime();
        this.resetNavigation();
        this.lastObservedTargetPosition = newTarget == null ? null : newTarget.position();
        this.estimatedTargetVelocity = Vec3.ZERO;
        this.estimatedTargetAcceleration = Vec3.ZERO;
        this.estimatedFacingDirection = Vec3.ZERO;
        this.lastVisibleTargetAnchor = null;
        this.lastObservedTick = newTarget == null ? Long.MIN_VALUE : newTarget.level().getGameTime();
        this.nextSenseTick = Long.MIN_VALUE;
        this.observedTargetWidth = newTarget == null ? 0.6 : newTarget.getBbWidth();
        this.observedTargetHeight = newTarget == null ? 1.8 : newTarget.getBbHeight();
        this.state = newTarget != null ? State.APPROACHING : State.SEARCHING;
        return true;
    }

    public TaskRole taskRole() {
        return this.taskRole;
    }

    public Vec3 primaryBasePosition() {
        return this.primaryBasePosition;
    }

    public void clearTarget() {
        this.assignTarget(null);
    }

    public boolean clearTargetBecauseAnotherTentacleCapturedIt() {
        if (this.target == null) {
            return false;
        }

        this.target = null;
        this.taskRole = TaskRole.NONE;
        this.primaryBasePosition = null;
        this.targetAssignedTick = Long.MIN_VALUE;
        this.resetNavigation();
        this.lastObservedTargetPosition = null;
        this.estimatedTargetVelocity = Vec3.ZERO;
        this.estimatedTargetAcceleration = Vec3.ZERO;
        this.estimatedFacingDirection = Vec3.ZERO;
        this.lastVisibleTargetAnchor = null;
        this.lastObservedTick = Long.MIN_VALUE;
        this.nextSenseTick = Long.MIN_VALUE;
        this.observedTargetWidth = 0.6;
        this.observedTargetHeight = 1.8;
        this.state = State.SEARCHING;
        return true;
    }

    public UUID targetId() {
        return this.target == null ? null : this.target.getUUID();
    }

    public LivingEntity target() {
        return this.target;
    }

    public boolean canSwitchTarget(final long gameTime) {
        return this.target == null
                || this.targetAssignedTick == Long.MIN_VALUE
                || gameTime - this.targetAssignedTick >= MIN_TARGET_COMMITMENT_TICKS;
    }

    public Vec3 facingFocusPosition(final TentacleEntity tentacle) {
        final long gameTime = tentacle.level().getGameTime();
        if (this.target != null && this.target.isAlive() && !this.target.isRemoved()
                && this.target.level() == tentacle.level()
                && this.hasRecentTargetMemory(gameTime)) {
            if (this.taskRole == TaskRole.FLANK) {
                return this.flankTargetAnchor(tentacle, gameTime, 0.0);
            }
            final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
            return this.lastVisibleTargetAnchor != null
                    && gameTime - this.lastObservedTick <= 2L
                    ? this.lastVisibleTargetAnchor
                    : this.rememberedTargetAnchor(tipPosition, gameTime, 0.0);
        }
        if (this.state == State.RETREATING && this.retreatPathIndex < this.retreatPath.size()) {
            return this.retreatPath.get(this.retreatPathIndex);
        }
        return null;
    }

    public State state() {
        return this.state;
    }

    public double steeringStrength(final TentacleEntity tentacle) {
        if (this.state == State.WINDUP || this.state == State.THROWING) {
            return 0.85;
        }
        if (this.state == State.RECOVERING && this.windupTipStartPosition != null
                && this.target != null
                && this.target.level().getGameTime() - this.capturePhaseStartTick < TIP_FOLLOW_THROUGH_TICKS) {
            return 0.85;
        }
        if (this.isCaptureSequence()) return 0.0;
        if (this.state == State.RETREATING) return 0.20;
        if (this.taskRole == TaskRole.FLANK && this.state == State.SUPPORTING) return 0.0;
        if (this.taskRole == TaskRole.FLANK) return 0.16;
        if (this.target == null) {
            return 0.0;
        }
        if (this.state != State.APPROACHING
                || !this.hasRecentTargetMemory(tentacle.level().getGameTime())) {
            return 0.16;
        }

        final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
        final Vec3 observedAnchor = this.rememberedTargetAnchor(
                tipPosition,
                tentacle.level().getGameTime(),
                TARGET_LEAD_TICKS
        );
        final double averageLinkLength = averageLinkLength(tentacle);
        final double startDistance = averageLinkLength * FINAL_APPROACH_START_DISTANCE_LINKS;
        final double fullStrengthDistance = averageLinkLength * FINAL_APPROACH_FULL_STRENGTH_DISTANCE_LINKS;
        final double progress = 1.0 - Mth.clamp(
                (tipPosition.distanceTo(observedAnchor) - fullStrengthDistance)
                        / (startDistance - fullStrengthDistance),
                0.0,
                1.0
        );
        return 0.16 + (FINAL_APPROACH_STEERING_STRENGTH - 0.16) * smoothStep(progress);
    }

    public AABB captureBounds() {
        if (this.state == State.RECOVERING) return this.releaseWrapBounds;
        if (this.state != State.WRAPPING && this.state != State.LIFTING
                && this.state != State.HOLDING && this.state != State.WINDUP
                && this.state != State.THROWING) {
            return null;
        }
        if (this.target == null) {
            return null;
        }

        final AABB bounds = this.captureWrapStartBounds == null
                ? this.target.getBoundingBox()
                : this.captureWrapStartBounds;
        final long age = Math.max(0L, this.target.level().getGameTime() - this.capturePhaseStartTick);
        if ((this.state == State.WINDUP || this.state == State.THROWING)
                && this.captureStartPosition != null && this.liftedTargetPosition != null) {
            final Vec3 phaseOffset = this.state == State.WINDUP
                    ? this.throwDirection.scale(-this.backSwingDistance
                    * smoothStep(age / (double) WINDUP_DURATION_TICKS))
                    : this.throwDirection.scale(-this.backSwingDistance
                    + (this.backSwingDistance + 0.65)
                    * smoothStep(age / (double) THROW_DURATION_TICKS));
            return bounds.move(this.liftedTargetPosition.subtract(this.captureStartPosition).add(phaseOffset));
        }

        final double liftOffset = switch (this.state) {
            case LIFTING -> this.liftHeight * smoothStep(age / (double) LIFT_DURATION_TICKS);
            case HOLDING -> this.liftHeight;
            default -> 0.0;
        };
        return liftOffset > 0.0 ? bounds.move(0.0, liftOffset, 0.0) : bounds;
    }

    public double wrapProgress(final long gameTime) {
        final long age = Math.max(0L, gameTime - this.capturePhaseStartTick);
        return switch (this.state) {
            case WRAPPING -> smoothStep(age / (double) WRAP_DURATION_TICKS);
            case LIFTING, HOLDING, WINDUP -> 1.0;
            case THROWING -> 1.0 - smoothStep(age / (double) THROW_DURATION_TICKS);
            case RECOVERING -> this.recoveryWrapStartProgress
                    * (1.0 - smoothStep(age / (double) RECOVERY_DURATION_TICKS));
            default -> 0.0;
        };
    }

    public Vec3 desiredTipPosition(final TentacleEntity tentacle) {
        if (this.state == State.RETREATING) {
            return this.tickRetreat(tentacle);
        }
        if (this.isCaptureSequence()) return this.tickCaptureSequence(tentacle);
        final long gameTime = tentacle.level().getGameTime();
        final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
        if (this.target == null || this.target.isRemoved() || !this.target.isAlive()
                || this.target.level() != tentacle.level()
                || this.target instanceof Player player && player.isSpectator()) {
            this.clearTarget();
            if (this.beginRetreat(tentacle)) {
                return this.tickRetreat(tentacle);
            }
            this.state = State.SEARCHING;
            return tipPosition;
        }
        boolean targetVisible = false;
        Perception currentPerception = null;
        if (gameTime >= this.nextSenseTick) {
            this.nextSenseTick = gameTime + SENSE_INTERVAL_TICKS;
            currentPerception = findPerception(
                    tentacle,
                    this.target.getBoundingBox(),
                    perceptionPoints(tentacle, tipPosition)
            );
            targetVisible = currentPerception != null;
            if (targetVisible) {
                this.observeTarget(this.target, gameTime);
                this.lastVisibleTargetAnchor = currentPerception.anchor();
            }
        }
        if (!this.hasRecentTargetMemory(gameTime)) {
            this.clearTarget();
            if (this.beginRetreat(tentacle)) {
                return this.tickRetreat(tentacle);
            }
            this.state = State.SEARCHING;
            return tipPosition;
        }
        this.recordIngressPoint(tipPosition);
        final Vec3 targetAnchor = this.taskRole == TaskRole.FLANK
                ? this.flankTargetAnchor(tentacle, gameTime, targetVisible ? TARGET_LEAD_TICKS : 0.0)
                : targetVisible
                ? currentPerception.anchor()
                : this.rememberedTargetAnchor(tipPosition, gameTime, 0.0);
        if (this.taskRole != TaskRole.FLANK
                && SegmentCollisionRig.instance().touchesTipSegment(
                        tentacle,
                        this.target.getBoundingBox()
                )) {
            this.beginWrapping(tentacle, gameTime);
            return tipPosition;
        }

        if (this.taskRole == TaskRole.FLANK) {
            if (tipPosition.distanceToSqr(targetAnchor)
                    <= SUPPORT_ARRIVAL_DISTANCE * SUPPORT_ARRIVAL_DISTANCE) {
                this.state = State.SUPPORTING;
                this.navigationPath = List.of();
                this.navigationPathIndex = 0;
                return tipPosition;
            }
            this.state = State.APPROACHING;
        }

        final NavigationDecision navigation = this.navigate(tentacle, targetAnchor);
        if (navigation.blocked()) {
            this.state = State.BLOCKED;
        } else if (navigation.usingWaypoint()) {
            this.state = State.NAVIGATING;
        } else {
            this.state = State.APPROACHING;
        }
        return navigation.blocked() ? tipPosition : this.smoothGoal(tentacle, navigation.goal());
    }

    private boolean isCaptureSequence() {
        return this.state == State.WRAPPING || this.state == State.LIFTING
                || this.state == State.HOLDING || this.state == State.WINDUP
                || this.state == State.THROWING || this.state == State.RECOVERING;
    }

    private Vec3 flankTargetAnchor(
            final TentacleEntity tentacle,
            final long gameTime,
            final double visibleLeadTicks
    ) {
        final Vec3 targetFeet = this.predictedTargetFeetPosition(gameTime, visibleLeadTicks);
        final Vec3 targetCenter = targetFeet.add(0.0, this.observedTargetHeight * 0.45, 0.0);
        Vec3 sideDirection = this.primaryBasePosition == null
                ? this.estimatedTargetVelocity
                : targetCenter.subtract(this.primaryBasePosition);
        sideDirection = new Vec3(sideDirection.x, 0.0, sideDirection.z);
        if (sideDirection.lengthSqr() < 1.0E-5) {
            sideDirection = new Vec3(
                    targetCenter.x - tentacle.getX(),
                    0.0,
                    targetCenter.z - tentacle.getZ()
            );
        }
        if (sideDirection.lengthSqr() < 1.0E-5) {
            sideDirection = new Vec3(0.0, 0.0, 1.0);
        }
        return targetCenter.add(sideDirection.normalize().scale(
                Math.max(SUPPORT_FLANK_RADIUS, this.observedTargetWidth * 0.5 + 0.45)
        ));
    }

    private Vec3 predictedTargetFeetPosition(final long gameTime, final double visibleLeadTicks) {
        final long age = this.lastObservedTick == Long.MIN_VALUE
                ? MAX_TARGET_MEMORY_TICKS
                : Math.max(0L, gameTime - this.lastObservedTick);
        final double predictionTicks = Math.min(3.0, age + visibleLeadTicks);
        final double confidence = 1.0 - Mth.clamp(age / (double) MAX_TARGET_MEMORY_TICKS, 0.0, 1.0);
        Vec3 prediction = this.lastObservedTargetPosition
                .add(this.estimatedTargetVelocity.scale(predictionTicks))
                .add(this.estimatedTargetAcceleration.scale(
                        0.5 * predictionTicks * predictionTicks * confidence
                ));
        final Vec3 horizontalVelocity = new Vec3(
                this.estimatedTargetVelocity.x,
                0.0,
                this.estimatedTargetVelocity.z
        );
        if (horizontalVelocity.lengthSqr() < 0.0064 && this.estimatedFacingDirection.lengthSqr() > 0.25) {
            prediction = prediction.add(this.estimatedFacingDirection.scale(
                    Math.min(0.18 * predictionTicks, 0.35) * confidence
            ));
        }
        return prediction;
    }

    private boolean beginRetreat(final TentacleEntity tentacle) {
        if (this.ingressTrail.size() < 2) {
            this.ingressTrail.clear();
            this.retreatPath = List.of();
            this.retreatPathIndex = 0;
            return false;
        }

        this.recordIngressPoint(tentacle.simulation().getTipWorldPosition(tentacle));
        final List<Vec3> reversed = new ArrayList<>(this.ingressTrail);
        java.util.Collections.reverse(reversed);
        this.retreatPath = List.copyOf(reversed);
        this.retreatPathIndex = 0;

        final Vec3 currentTip = tentacle.simulation().getTipWorldPosition(tentacle);
        final double arrivalDistance = Math.max(0.18, averageLinkLength(tentacle) * ROUTE_ARRIVAL_DISTANCE_LINKS);
        if (!this.retreatPath.isEmpty()
                && currentTip.distanceToSqr(this.retreatPath.getFirst()) <= arrivalDistance * arrivalDistance) {
            this.retreatPathIndex = 1;
        }
        this.navigationPath = List.of();
        this.navigationPathIndex = 0;
        this.filteredNavigationGoal = null;
        this.state = State.RETREATING;
        return this.retreatPathIndex < this.retreatPath.size();
    }

    private Vec3 tickRetreat(final TentacleEntity tentacle) {
        final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
        if (this.retreatPathIndex >= this.retreatPath.size()) {
            this.retreatPath = List.of();
            this.retreatPathIndex = 0;
            this.ingressTrail.clear();
            this.state = State.SEARCHING;
            this.filteredNavigationGoal = null;
            return tipPosition;
        }

        Vec3 waypoint = this.retreatPath.get(this.retreatPathIndex);
        final double arrivalDistance = Math.max(0.18, averageLinkLength(tentacle) * ROUTE_ARRIVAL_DISTANCE_LINKS);
        if (tipPosition.distanceToSqr(waypoint) <= arrivalDistance * arrivalDistance) {
            this.retreatPathIndex++;
            if (this.retreatPathIndex >= this.retreatPath.size()) {
                this.retreatPath = List.of();
                this.retreatPathIndex = 0;
                this.ingressTrail.clear();
                this.state = State.SEARCHING;
                this.filteredNavigationGoal = null;
                return tipPosition;
            }
            waypoint = this.retreatPath.get(this.retreatPathIndex);
        }

        if (this.isStalled(tipPosition, waypoint, tentacle.tickCount, averageLinkLength(tentacle))) {
            final List<Vec3> replacement = TentaclePathfinder.findPath(tentacle, tipPosition, waypoint);
            if (replacement == null || replacement.isEmpty()) {
                this.lastProgressTick = Long.MIN_VALUE;
                return tipPosition;
            }
            final List<Vec3> remaining = new ArrayList<>(replacement);
            remaining.addAll(this.retreatPath.subList(this.retreatPathIndex + 1, this.retreatPath.size()));
            this.retreatPath = List.copyOf(remaining);
            this.retreatPathIndex = 0;
            waypoint = this.retreatPath.getFirst();
            this.filteredNavigationGoal = null;
        }

        return this.smoothGoal(tentacle, waypoint);
    }

    private void recordIngressPoint(final Vec3 position) {
        if (!this.ingressTrail.isEmpty()
                && this.ingressTrail.getLast().distanceToSqr(position)
                < ROUTE_POINT_MIN_DISTANCE * ROUTE_POINT_MIN_DISTANCE) {
            return;
        }
        if (this.ingressTrail.size() >= MAX_INGRESS_POINTS) {
            final Vec3 first = this.ingressTrail.getFirst();
            final Vec3 last = this.ingressTrail.getLast();
            final List<Vec3> compacted = new ArrayList<>(MAX_INGRESS_POINTS / 2 + 1);
            compacted.add(first);
            for (int i = 2; i < this.ingressTrail.size() - 1; i += 2) {
                compacted.add(this.ingressTrail.get(i));
            }
            compacted.add(last);
            this.ingressTrail.clear();
            this.ingressTrail.addAll(compacted);
        }
        this.ingressTrail.add(position);
    }

    private void beginWrapping(final TentacleEntity tentacle, final long gameTime) {
        if (this.target == null || !TentacleCaptureManager.capture(this.target, tentacle)) {
            this.state = State.APPROACHING;
            return;
        }

        this.captureClaimed = true;
        this.captureStartPosition = this.target.position();
        this.captureWrapStartBounds = this.target.getBoundingBox();
        Vec3 outward = this.target.getBoundingBox().getCenter().subtract(tentacle.position());
        outward = new Vec3(outward.x, 0.0, outward.z);
        if (outward.lengthSqr() < 1.0E-6) {
            final double yaw = Math.toRadians(tentacle.getYRot());
            outward = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        }
        this.throwDirection = outward.normalize();
        this.liftHeight = calculateLiftHeight(tentacle, this.captureWrapStartBounds);
        this.liftedTargetPosition = null;
        this.backSwingDistance = averageLinkLength(tentacle) * 3.0;

        this.state = State.WRAPPING;
        this.capturePhaseStartTick = gameTime;
        this.filteredNavigationGoal = null;
    }

    private static double calculateLiftHeight(final TentacleEntity tentacle, final AABB targetBounds) {
        final AABB tentacleHitbox = tentacle.getBoundingBox();
        final double hitboxHeight = tentacleHitbox.getYsize();
        final double usableReach = tentacle.simulation().maximumReachBeforeTerminalWrap();
        if (hitboxHeight <= 1.0E-6 || usableReach <= 1.0E-6) {
            return 0.0;
        }

        final double desiredTargetFeetY = tentacleHitbox.minY
                + hitboxHeight * TARGET_HEIGHT_FROM_HITBOX_BASE_FRACTION;
        final double requestedLift = Math.max(0.0, desiredTargetFeetY - targetBounds.minY);

        final Vec3 targetCenter = targetBounds.getCenter();
        final double horizontalDistance = Math.hypot(
                targetCenter.x - tentacleHitbox.getCenter().x,
                targetCenter.z - tentacleHitbox.getCenter().z
        );
        final double safeReach = usableReach * PRE_WRAP_REACH_SAFETY_FACTOR;
        final double maximumSupportHeight = Math.sqrt(Math.max(
                0.0,
                safeReach * safeReach - horizontalDistance * horizontalDistance
        ));
        final double currentSupportHeight = targetBounds.minY - tentacleHitbox.minY;
        final double remainingReach = Math.max(0.0, maximumSupportHeight - currentSupportHeight);
        return Math.min(requestedLift, remainingReach);
    }

    private Vec3 tickCaptureSequence(final TentacleEntity tentacle) {
        final long gameTime = tentacle.level().getGameTime();
        final Vec3 tip = tentacle.simulation().getTipWorldPosition(tentacle);
        Vec3 desiredTip = tip;

        if (this.state == State.WRAPPING) {
            if (!this.isValidCaptureTarget(tentacle)) {
                this.finishCaptureSequence(tentacle, false);
            } else {
                final long wrapAge = gameTime - this.capturePhaseStartTick;
                final double transferProgress = smoothStep(wrapAge / (double) WRAP_DURATION_TICKS);
                final Vec3 supportPosition = this.getTerminalAttachmentFeetPosition(tentacle);
                final Vec3 transferPosition = this.getWrappingHandoffFeetPosition(
                        tentacle,
                        transferProgress
                );
                TentacleCaptureManager.setDesiredPosition(this.target, tentacle, transferPosition);

                final double settleDistance = Math.max(0.12, averageLinkLength(tentacle) * 0.16);
                final boolean handoffComplete = wrapAge >= WRAP_DURATION_TICKS
                        && this.target.position().distanceTo(supportPosition) <= settleDistance;
                if (handoffComplete) {
                    final long seed = this.target.getUUID().getMostSignificantBits()
                            ^ tentacle.getUUID().getLeastSignificantBits() ^ gameTime;
                    this.holdDurationTicks = 36L + Math.floorMod(seed, 21L);
                    this.liftedTargetPosition = supportPosition;
                    this.state = State.LIFTING;
                    this.capturePhaseStartTick = gameTime;
                } else if (wrapAge >= WRAP_DURATION_TICKS + WRAP_HANDOFF_SETTLE_TICKS) {
                    this.releaseFailedHandoff(tentacle, gameTime);
                }
            }
        } else if (this.state == State.LIFTING) {
            if (!this.isValidCaptureTarget(tentacle)) {
                this.finishCaptureSequence(tentacle, false);
            } else {
                final Vec3 attachmentPosition = this.getTerminalAttachmentFeetPosition(tentacle);
                TentacleCaptureManager.setDesiredPosition(
                        this.target,
                        tentacle,
                        attachmentPosition
                );
                if (gameTime - this.capturePhaseStartTick >= LIFT_DURATION_TICKS) {
                    this.liftedTargetPosition = attachmentPosition;
                    this.state = State.HOLDING;
                    this.capturePhaseStartTick = gameTime;
                }
            }
        } else if (this.state == State.HOLDING) {
            if (!this.isValidCaptureTarget(tentacle)) {
                this.finishCaptureSequence(tentacle, false);
            } else {
                this.liftedTargetPosition = this.getTerminalAttachmentFeetPosition(tentacle);
                TentacleCaptureManager.setDesiredPosition(
                        this.target,
                        tentacle,
                        this.liftedTargetPosition
                );
                if (gameTime - this.capturePhaseStartTick >= this.holdDurationTicks) {
                    this.windupTipStartPosition = tip;
                    this.state = State.WINDUP;
                    this.capturePhaseStartTick = gameTime;
                }
            }
        } else if (this.state == State.WINDUP) {
            if (!this.isValidCaptureTarget(tentacle)) {
                this.finishCaptureSequence(tentacle, false);
            } else {
                final double progress = smoothStep(
                        (gameTime - this.capturePhaseStartTick) / (double) WINDUP_DURATION_TICKS
                );
                final Vec3 lifted = this.liftedTargetPosition == null
                        ? this.target.position()
                        : this.liftedTargetPosition;
                TentacleCaptureManager.setDesiredPosition(
                        this.target,
                        tentacle,
                        lifted.subtract(this.throwDirection.scale(this.backSwingDistance * progress)),
                        1.0
                );
                if (this.windupTipStartPosition != null) {
                    desiredTip = this.windupTipStartPosition
                            .subtract(this.throwDirection.scale(this.backSwingDistance * progress));
                }
                if (gameTime - this.capturePhaseStartTick >= WINDUP_DURATION_TICKS) {
                    this.state = State.THROWING;
                    this.capturePhaseStartTick = gameTime;
                }
            }
        } else if (this.state == State.THROWING) {
            if (!this.isValidCaptureTarget(tentacle)) {
                this.finishCaptureSequence(tentacle, false);
            } else {
                final long throwAge = gameTime - this.capturePhaseStartTick;
                final double progress = smoothStep(throwAge / (double) THROW_DURATION_TICKS);
                final Vec3 lifted = this.liftedTargetPosition == null
                        ? this.target.position()
                        : this.liftedTargetPosition;
                final double forwardTravel = -this.backSwingDistance
                        + (this.backSwingDistance + 0.65) * progress;
                TentacleCaptureManager.setDesiredPosition(
                        this.target,
                        tentacle,
                        lifted.add(this.throwDirection.scale(forwardTravel)),
                        1.0
                );
                if (this.windupTipStartPosition != null) {
                    final double tipForwardTravel = -this.backSwingDistance
                            + (this.backSwingDistance + TIP_FOLLOW_THROUGH_DISTANCE) * progress;
                    desiredTip = this.windupTipStartPosition
                            .add(this.throwDirection.scale(tipForwardTravel));
                }
                if (throwAge >= THROW_RELEASE_TICK) {
                    this.recoveryWrapStartProgress = 1.0
                            - smoothStep(throwAge / (double) THROW_DURATION_TICKS);
                    final Vec3 inheritedVelocity = clampLength(
                            tentacle.simulation().getTipWorldVelocity(tentacle).scale(0.12),
                            0.25
                    );
                    final Vec3 throwVelocity = this.throwDirection.scale(2.25)
                            .add(0.0, 0.78, 0.0)
                            .add(inheritedVelocity);
                    TentacleCaptureManager.release(this.target, tentacle, throwVelocity);
                    this.releaseWrapBounds = this.target.getBoundingBox();
                    this.captureClaimed = false;
                    this.state = State.RECOVERING;
                    this.capturePhaseStartTick = gameTime;
                    if (this.windupTipStartPosition != null) {
                        desiredTip = this.windupTipStartPosition
                                .add(this.throwDirection.scale(TIP_FOLLOW_THROUGH_DISTANCE));
                    }
                }
            }
        } else if (this.state == State.RECOVERING) {
            final long recoveryAge = gameTime - this.capturePhaseStartTick;
            if (this.windupTipStartPosition != null && recoveryAge < TIP_FOLLOW_THROUGH_TICKS) {
                desiredTip = this.windupTipStartPosition
                        .add(this.throwDirection.scale(TIP_FOLLOW_THROUGH_DISTANCE));
            }
            if (recoveryAge >= RECOVERY_DURATION_TICKS) {
                this.finishCaptureSequence(tentacle, true);
            }
        }
        return desiredTip;
    }

    private void releaseFailedHandoff(final TentacleEntity tentacle, final long gameTime) {
        if (!this.isValidCaptureTarget(tentacle) || !this.captureClaimed) {
            this.finishCaptureSequence(tentacle, false);
            return;
        }

        this.recoveryWrapStartProgress = this.wrapProgress(gameTime);
        final Vec3 inheritedVelocity = clampLength(
                tentacle.simulation().getTipWorldVelocity(tentacle).scale(0.12),
                0.25
        );
        final Vec3 recoveryThrowVelocity = this.throwDirection.scale(2.25)
                .add(0.0, 0.78, 0.0)
                .add(inheritedVelocity);
        TentacleCaptureManager.release(this.target, tentacle, recoveryThrowVelocity);
        this.releaseWrapBounds = this.target.getBoundingBox();
        this.captureClaimed = false;
        this.state = State.RECOVERING;
        this.capturePhaseStartTick = gameTime;
    }

    private Vec3 getWrappingHandoffFeetPosition(
            final TentacleEntity tentacle,
            final double progress
    ) {
        final double t = Mth.clamp(progress, 0.0, 1.0);
        final double oneMinusT = 1.0 - t;
        final double targetHalfHeight = this.target.getBbHeight() * 0.5;
        final Vec3 start = this.captureStartPosition;
        final Vec3 tipGrip = tentacle.simulation()
                .getSegmentMidpointWorldPosition(tentacle, 9)
                .add(0.0, -targetHalfHeight, 0.0);
        final Vec3 secondLinkGrip = tentacle.simulation()
                .getSegmentMidpointWorldPosition(tentacle, 8)
                .add(0.0, -targetHalfHeight, 0.0);
        final Vec3 supportGrip = this.getTerminalAttachmentFeetPosition(tentacle);

        return start.scale(oneMinusT * oneMinusT * oneMinusT)
                .add(tipGrip.scale(3.0 * oneMinusT * oneMinusT * t))
                .add(secondLinkGrip.scale(3.0 * oneMinusT * t * t))
                .add(supportGrip.scale(t * t * t));
    }

    private Vec3 getTerminalAttachmentFeetPosition(final TentacleEntity tentacle) {
        final AABB anchorBounds = this.captureBounds();
        final Vec3 attachmentCenter = tentacle.simulation().getTerminalAttachmentWorldPosition(
                tentacle,
                anchorBounds == null ? this.target.getBoundingBox() : anchorBounds
        );
        return attachmentCenter.add(0.0, -this.target.getBbHeight() * 0.5, 0.0);
    }

    private boolean isValidCaptureTarget(final TentacleEntity tentacle) {
        return this.target != null && this.target.isAlive() && !this.target.isRemoved()
                && this.target.level() == tentacle.level();
    }

    private void finishCaptureSequence(final TentacleEntity tentacle, final boolean clearTarget) {
        if (this.captureClaimed && this.target != null) {
            TentacleCaptureManager.release(this.target, tentacle, Vec3.ZERO);
        }
        this.captureClaimed = false;
        this.releaseWrapBounds = null;
        this.captureStartPosition = null;
        this.liftedTargetPosition = null;
        this.captureWrapStartBounds = null;
        this.throwDirection = new Vec3(1.0, 0.0, 0.0);
        this.liftHeight = 0.0;
        this.backSwingDistance = 0.0;
        this.windupTipStartPosition = null;
        this.recoveryWrapStartProgress = 0.0;
        if (clearTarget || !this.isValidCaptureTarget(tentacle)) {
            this.target = null;
        }
        this.capturePhaseStartTick = 0L;
        this.holdDurationTicks = 0L;
        this.resetNavigation();
        if (this.target == null && this.beginRetreat(tentacle)) {
            return;
        }
        this.state = State.SEARCHING;
    }

    private Vec3 smoothGoal(final TentacleEntity tentacle, final Vec3 requestedGoal) {
        final Vec3 tip = tentacle.simulation().getTipWorldPosition(tentacle);
        if (this.filteredNavigationGoal == null) this.filteredNavigationGoal = tip;
        final Vec3 difference = requestedGoal.subtract(this.filteredNavigationGoal);
        final double maxStep = averageLinkLength(tentacle) * 0.36;
        this.filteredNavigationGoal = this.filteredNavigationGoal.add(clampLength(difference, maxStep));
        return this.filteredNavigationGoal;
    }

    private static double smoothStep(final double value) {
        final double t = Mth.clamp(value, 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    private static Vec3 clampLength(final Vec3 value, final double maximumLength) {
        final double length = value.length();
        return length > maximumLength && length > 1.0E-8 ? value.scale(maximumLength / length) : value;
    }

    private void observeTarget(final LivingEntity living, final long gameTime) {
        final Vec3 observedPosition = living.position();
        if (this.lastObservedTick == gameTime) {
            this.lastObservedTargetPosition = observedPosition;
            this.observedTargetWidth = living.getBbWidth();
            this.observedTargetHeight = living.getBbHeight();
            this.observeFacing(living);
            return;
        }

        if (this.lastObservedTargetPosition != null && this.lastObservedTick != Long.MIN_VALUE) {
            final long elapsedTicks = Math.max(1L, gameTime - this.lastObservedTick);
            Vec3 measuredVelocity = observedPosition.subtract(this.lastObservedTargetPosition)
                    .scale(1.0 / elapsedTicks);
            final Vec3 reportedVelocity = clampLength(
                    living.getDeltaMovement(),
                    MAX_ESTIMATED_TARGET_SPEED
            );
            if (reportedVelocity.lengthSqr() > 1.0E-6) {
                measuredVelocity = measuredVelocity.lerp(reportedVelocity, 0.45);
            }
            measuredVelocity = clampLength(measuredVelocity, MAX_ESTIMATED_TARGET_SPEED);
            final Vec3 measuredAcceleration = clampLength(
                    measuredVelocity.subtract(this.estimatedTargetVelocity).scale(1.0 / elapsedTicks),
                    MAX_ESTIMATED_TARGET_ACCELERATION
            );
            this.estimatedTargetAcceleration = this.estimatedTargetAcceleration.lerp(
                    measuredAcceleration,
                    0.25
            );
            this.estimatedTargetVelocity = this.estimatedTargetVelocity.lerp(measuredVelocity, 0.65);
        } else {
            this.estimatedTargetVelocity = Vec3.ZERO;
            this.estimatedTargetAcceleration = Vec3.ZERO;
        }

        this.observeFacing(living);
        this.lastObservedTargetPosition = observedPosition;
        this.observedTargetWidth = living.getBbWidth();
        this.observedTargetHeight = living.getBbHeight();
        this.lastObservedTick = gameTime;
    }

    private void observeFacing(final LivingEntity living) {
        if (!(living instanceof Player)) {
            return;
        }
        final Vec3 look = living.getLookAngle();
        final Vec3 horizontal = new Vec3(look.x, 0.0, look.z);
        if (horizontal.lengthSqr() < 1.0E-5) {
            return;
        }
        final Vec3 direction = horizontal.normalize();
        this.estimatedFacingDirection = this.estimatedFacingDirection.lengthSqr() < 1.0E-5
                ? direction
                : this.estimatedFacingDirection.lerp(direction, 0.25).normalize();
    }

    private boolean hasRecentTargetMemory(final long gameTime) {
        return this.lastObservedTargetPosition != null
                && this.lastObservedTick != Long.MIN_VALUE
                && gameTime - this.lastObservedTick <= MAX_TARGET_MEMORY_TICKS;
    }

    private Vec3 rememberedTargetAnchor(
            final Vec3 tipPosition,
            final long gameTime,
            final double visibleLeadTicks
    ) {
        final Vec3 prediction = this.predictedTargetFeetPosition(gameTime, visibleLeadTicks);
        final double halfWidth = this.observedTargetWidth * 0.5;
        final AABB rememberedBounds = new AABB(
                prediction.x - halfWidth,
                prediction.y,
                prediction.z - halfWidth,
                prediction.x + halfWidth,
                prediction.y + this.observedTargetHeight,
                prediction.z + halfWidth
        );
        return bodyAimPoint(rememberedBounds, tipPosition);
    }

    private NavigationDecision navigate(final TentacleEntity tentacle, final Vec3 targetPosition) {
        final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
        final int tick = tentacle.tickCount;
        final UUID targetId = this.target.getUUID();
        final double averageLinkLength = averageLinkLength(tentacle);
        final double replanDistance = Math.max(0.12, averageLinkLength * TARGET_REPLAN_DISTANCE_SCALE);
        final double arrivalDistance = Math.max(0.18, averageLinkLength * ROUTE_ARRIVAL_DISTANCE_LINKS);

        if (!targetId.equals(this.navigationTargetId)) {
            this.resetNavigation();
            this.navigationTargetId = targetId;
        }

        final boolean targetMoved = this.lastPlannedTargetPosition != null
                && this.lastPlannedTargetPosition.distanceToSqr(targetPosition) > replanDistance * replanDistance;
        if (targetMoved) {
            this.navigationPath = List.of();
            this.navigationPathIndex = 0;
            this.navigationBlocked = false;
            this.nextBlockedRetryTick = tick;
            this.lastProgressTick = Long.MIN_VALUE;
        }

        if (!this.navigationPath.isEmpty()) {
            final boolean directRoute = this.navigationPath.size() == 1;
            final Vec3 waypoint = directRoute
                    ? targetPosition
                    : this.navigationPath.get(this.navigationPathIndex);
            if (directRoute) {
                if (this.isStalled(tipPosition, waypoint, tick, averageLinkLength)) {
                    this.navigationPath = List.of();
                    this.navigationPathIndex = 0;
                    this.navigationBlocked = false;
                    this.nextBlockedRetryTick = tick;
                } else {
                    return new NavigationDecision(targetPosition, true, false, false);
                }
            } else if (tipPosition.distanceToSqr(waypoint) <= arrivalDistance * arrivalDistance) {
                this.recordIngressPoint(tipPosition);
                this.navigationPathIndex++;
                if (this.navigationPathIndex >= this.navigationPath.size()) {
                    this.navigationPath = List.of(targetPosition);
                    this.navigationPathIndex = 0;
                    this.navigationBlocked = false;
                    this.lastPlannedTargetPosition = targetPosition;
                    this.updateProgress(tipPosition, targetPosition, tick);
                    return new NavigationDecision(targetPosition, true, false, false);
                }
                final Vec3 nextWaypoint = this.navigationPath.get(this.navigationPathIndex);
                this.updateProgress(tipPosition, nextWaypoint, tick);
                return new NavigationDecision(nextWaypoint, false, true, false);
            } else if (this.isStalled(tipPosition, waypoint, tick, averageLinkLength)) {
                this.navigationPath = List.of();
                this.navigationPathIndex = 0;
                this.navigationBlocked = false;
                this.nextBlockedRetryTick = tick;
            } else {
                return new NavigationDecision(waypoint, false, true, false);
            }
        }

        if (this.navigationBlocked && tick < this.nextBlockedRetryTick) {
            return new NavigationDecision(tipPosition, false, false, true);
        }

        final List<Vec3> path = TentaclePathfinder.findPath(tentacle, tipPosition, targetPosition);
        this.lastPlannedTargetPosition = targetPosition;
        if (path == null || path.isEmpty()) {
            this.navigationBlocked = true;
            this.nextBlockedRetryTick = tick + BLOCKED_RETRY_TICKS;
            return new NavigationDecision(tipPosition, false, false, true);
        }

        this.navigationPath = path;
        this.navigationPathIndex = 0;
        this.navigationBlocked = false;
        if (path.size() == 1) {
            this.updateProgress(tipPosition, targetPosition, tick);
            return new NavigationDecision(targetPosition, true, false, false);
        }

        this.recordIngressPoint(tipPosition);
        this.updateProgress(tipPosition, path.getFirst(), tick);
        return new NavigationDecision(path.getFirst(), false, true, false);
    }

    private boolean isStalled(
            final Vec3 tipPosition,
            final Vec3 goal,
            final int tick,
            final double averageLinkLength
    ) {
        if (this.lastProgressTipPosition == null || this.lastProgressTick == Long.MIN_VALUE) {
            this.updateProgress(tipPosition, goal, tick);
            return false;
        }
        if (tick - this.lastProgressTick < STALL_CHECK_TICKS) {
            return false;
        }

        final double movement = tipPosition.distanceTo(this.lastProgressTipPosition);
        final double previousDistance = this.lastProgressDistance;
        final double currentDistance = tipPosition.distanceTo(goal);
        final boolean stalled = movement < averageLinkLength * 0.09
                && previousDistance - currentDistance < averageLinkLength * 0.06
                && currentDistance > averageLinkLength * 0.25;
        this.updateProgress(tipPosition, goal, tick);
        return stalled;
    }

    private void updateProgress(final Vec3 tipPosition, final Vec3 goal, final int tick) {
        this.lastProgressTipPosition = tipPosition;
        this.lastProgressDistance = tipPosition.distanceTo(goal);
        this.lastProgressTick = tick;
    }

    private static Vec3[] perceptionPoints(
            final TentacleEntity tentacle,
            final Vec3 tipPosition
    ) {
        return new Vec3[]{
                tipPosition,
                tentacle.simulation().getSegmentMidpointWorldPosition(tentacle, 9),
                tentacle.simulation().getSegmentMidpointWorldPosition(tentacle, 8),
                tentacle.simulation().getSegmentMidpointWorldPosition(tentacle, 7)
        };
    }

    private static Perception findPerception(
            final TentacleEntity tentacle,
            final AABB targetBounds,
            final Vec3[] sensorPoints
    ) {
        Perception nearest = null;
        for (final Vec3 sensorPoint : sensorPoints) {
            for (final Vec3 anchor : targetAimPoints(targetBounds, sensorPoint)) {
                if (!hasClearPath(tentacle, sensorPoint, anchor)) {
                    continue;
                }
                final double distance = sensorPoint.distanceTo(anchor);
                if (nearest == null || distance < nearest.distance()) {
                    nearest = new Perception(anchor, distance);
                }
            }
        }
        return nearest;
    }

    private static Vec3[] targetAimPoints(final AABB bounds, final Vec3 sensorPoint) {
        final Vec3 centerAim = bodyAimPoint(bounds, sensorPoint);
        final double lowerY = bounds.minY + bounds.getYsize() * 0.22;
        final double upperY = bounds.minY + bounds.getYsize() * 0.78;
        final Vec3 toSensor = new Vec3(
                sensorPoint.x - bounds.getCenter().x,
                0.0,
                sensorPoint.z - bounds.getCenter().z
        );
        final Vec3 tangent = toSensor.lengthSqr() < 1.0E-5
                ? new Vec3(1.0, 0.0, 0.0)
                : new Vec3(-toSensor.z, 0.0, toSensor.x).normalize();
        final double sideOffset = Math.min(0.28, Math.max(bounds.getXsize(), bounds.getZsize()) * 0.22);
        final double minX = bounds.minX + Math.min(bounds.getXsize() * 0.20, 0.22);
        final double maxX = bounds.maxX - Math.min(bounds.getXsize() * 0.20, 0.22);
        final double minZ = bounds.minZ + Math.min(bounds.getZsize() * 0.20, 0.22);
        final double maxZ = bounds.maxZ - Math.min(bounds.getZsize() * 0.20, 0.22);

        return new Vec3[]{
                centerAim,
                new Vec3(centerAim.x, lowerY, centerAim.z),
                new Vec3(centerAim.x, upperY, centerAim.z),
                new Vec3(
                        Mth.clamp(centerAim.x + tangent.x * sideOffset, minX, maxX),
                        centerAim.y,
                        Mth.clamp(centerAim.z + tangent.z * sideOffset, minZ, maxZ)
                ),
                new Vec3(
                        Mth.clamp(centerAim.x - tangent.x * sideOffset, minX, maxX),
                        centerAim.y,
                        Mth.clamp(centerAim.z - tangent.z * sideOffset, minZ, maxZ)
                )
        };
    }

    private static Vec3 closestPoint(final AABB bounds, final Vec3 point) {
        return new Vec3(
                Mth.clamp(point.x, bounds.minX, bounds.maxX),
                Mth.clamp(point.y, bounds.minY, bounds.maxY),
                Mth.clamp(point.z, bounds.minZ, bounds.maxZ)
        );
    }

    private static Vec3 bodyAimPoint(final AABB bounds, final Vec3 point) {
        final double insetX = Math.min(bounds.getXsize() * 0.20, 0.22);
        final double insetZ = Math.min(bounds.getZsize() * 0.20, 0.22);
        final double minX = bounds.minX + insetX;
        final double maxX = bounds.maxX - insetX;
        final double minZ = bounds.minZ + insetZ;
        final double maxZ = bounds.maxZ - insetZ;
        final double torsoHeight = bounds.minY + bounds.getYsize() * 0.40;

        return new Vec3(
                Mth.clamp(point.x, minX, maxX),
                torsoHeight,
                Mth.clamp(point.z, minZ, maxZ)
        );
    }

    private static boolean hasClearPath(
            final TentacleEntity tentacle,
            final Vec3 start,
            final Vec3 end
    ) {
        if (start.distanceToSqr(end) < 1.0E-8) {
            return true;
        }
        return raycast(tentacle, start, end).getType() == HitResult.Type.MISS
                && SegmentCollisionRig.instance().isSegmentClearThroughSubLevels(
                        tentacle,
                        start,
                        end,
                        0.035
                );
    }

    private static BlockHitResult raycast(
            final TentacleEntity tentacle,
            final Vec3 start,
            final Vec3 end
    ) {
        return tentacle.level().clip(new ClipContext(
                start,
                end,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                tentacle
        ));
    }

    private void resetNavigation() {
        this.filteredNavigationGoal = null;
        this.navigationTargetId = this.target == null ? null : this.target.getUUID();
        this.navigationPath = List.of();
        this.navigationPathIndex = 0;
        this.lastPlannedTargetPosition = null;
        this.lastProgressTipPosition = null;
        this.lastProgressDistance = Double.POSITIVE_INFINITY;
        this.lastProgressTick = Long.MIN_VALUE;
        this.nextBlockedRetryTick = 0;
        this.navigationBlocked = false;
    }

    private static double averageLinkLength(final TentacleEntity tentacle) {
        return tentacle.simulation().maximumReach() / TentacleSimulation.SEGMENT_COUNT;
    }

    public enum TaskRole {
        NONE,
        CAPTURE,
        FLANK
    }

    public enum State {
        SEARCHING,
        APPROACHING,
        NAVIGATING,
        BLOCKED,
        CONTACT,
        WRAPPING,
        LIFTING,
        HOLDING,
        WINDUP,
        THROWING,
        RECOVERING,
        RETREATING,
        SUPPORTING
    }

    private record Perception(Vec3 anchor, double distance) {
    }

    public record TargetCandidate(LivingEntity target, double score) {
    }

    private record NavigationDecision(
            Vec3 goal,
            boolean directPathClear,
            boolean usingWaypoint,
            boolean blocked
    ) {
    }
}
