package dev.ryanhcode.createkraken.entity.ai;

import dev.ryanhcode.createkraken.CreateKraken;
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
    private static final int EXTRACTION_RETRY_TICKS = 10;
    private static final int MAX_EXTRACTION_FAILURES = 4;
    private static final int EXTRACTION_STALL_TIMEOUT_TICKS = 35;
    private static final int MAX_EXTRACTION_DURATION_TICKS = 120;
    private static final int EXTRACTION_TARGET_COOLDOWN_TICKS = 60;
    private static final double EXTRACTION_PROGRESS_DISTANCE = 0.18;
    private static final double EXTRACTION_ARRIVAL_DISTANCE = 0.45;
    private static final double EXTRACTION_OPEN_HORIZONTAL_ROOM = 0.20;
    private static final double EXTRACTION_OPEN_VERTICAL_ROOM = 0.15;
    private static final double SUPPORT_FLANK_RADIUS = 0.75;
    private static final double SUPPORT_ARRIVAL_DISTANCE = 0.45;
    private static final double MAX_ESTIMATED_TARGET_ACCELERATION = 0.06;
    private static final int MAX_INGRESS_POINTS = 32;
    private static final double ROUTE_POINT_MIN_DISTANCE = 0.45;
    private static final double ROUTE_ARRIVAL_DISTANCE_LINKS = 0.18;
    private static final int MIN_TARGET_COMMITMENT_TICKS = 80;
    private static final int WRAP_DURATION_TICKS = 30;
    private static final int MAX_WRAP_DURATION_TICKS = 84;
    private static final int LIFT_DURATION_TICKS = 20;
    private static final int MAX_LIFT_DURATION_TICKS = 48;
    private static final int WINDUP_DURATION_TICKS = 8;
    private static final int THROW_DURATION_TICKS = 10;
    private static final int THROW_RELEASE_TICK = 8;
    private static final int RECOVERY_DURATION_TICKS = 16;
    private static final int TIP_FOLLOW_THROUGH_TICKS = 4;
    private static final double TIP_FOLLOW_THROUGH_DISTANCE = 1.5;
    private static final double TARGET_HEIGHT_FROM_HITBOX_BASE_FRACTION = 0.75;
    private static final int SENSE_INTERVAL_TICKS = 1;
    private static final long MAX_PERCEPTION_EVALUATION_NANOS = 1_500_000L;
    private static final int MAX_TARGET_MEMORY_TICKS = 100;
    private static final int BLOCKED_RETRY_TICKS = 6;
    private static final int TARGET_REPLAN_INTERVAL_TICKS = 6;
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
    private TentaclePathfinder.PathRequest navigationRequest;
    private Vec3 navigationRequestGoalPosition;
    private TentaclePathfinder.PathRequest retreatRequest;
    private List<Vec3> navigationPath = List.of();
    private int navigationPathIndex;
    private int nextNavigationValidationTick;
    private final List<Vec3> ingressTrail = new ArrayList<>(16);
    private List<Vec3> retreatPath = List.of();
    private int retreatPathIndex;
    private int nextRetreatRetryTick;
    private int nextRetreatValidationTick;
    private boolean retreatAwaitingRetry;
    private TentaclePathfinder.EntityPathRequest extractionRequest;
    private List<Vec3> extractionPath = List.of();
    private int extractionPathIndex;
    private Vec3 extractionGoalCenter;
    private long nextExtractionRetryTick;
    private long extractionStartedTick = Long.MIN_VALUE;
    private long extractionLastProgressTick = Long.MIN_VALUE;
    private Vec3 extractionLastProgressCenter;
    private int extractionFailureCount;
    private UUID extractionRejectedTargetId;
    private long extractionRetryAfterTick = Long.MIN_VALUE;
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
    private long targetPerceptionTick = Long.MIN_VALUE;
    private boolean targetVisibleAtPerceptionTick;
    private Vec3 targetPerceptionAnchor;
    private double targetPerceptionDistance = Double.POSITIVE_INFINITY;
    private Vec3 targetPerceptionTargetPosition;
    private double targetPerceptionWidth;
    private double targetPerceptionHeight;
    private Vec3[] targetPerceptionSensorPoints;
    private Vec3 lastProgressTipPosition;
    private double lastProgressDistance = Double.POSITIVE_INFINITY;
    private long lastProgressTick = Long.MIN_VALUE;
    private int nextBlockedRetryTick;
    private int nextTargetReplanTick;
    private boolean navigationBlocked;
    private Vec3 filteredNavigationGoal;
    private long capturePhaseStartTick;
    private Vec3 captureStartPosition;
    private Vec3 liftedTargetPosition;
    private Vec3 throwDirection = new Vec3(1.0, 0.0, 0.0);
    private double liftTargetFeetY;
    private double backSwingDistance;
    private Vec3 windupTipStartPosition;
    private double recoveryWrapStartProgress;
    private AABB captureWrapStartBounds;
    private AABB releaseWrapBounds;
    private boolean captureClaimed;
    private int captureContactSegment = TentacleSimulation.SEGMENT_COUNT - 1;
    private int wallReapproachCount;
    private boolean targetLossRecoveryPending;
    private Vec3 returnGoalPosition;
    private int nextReturnRetryTick;
    private int nextReturnValidationTick;

    public List<TargetCandidate> findCandidates(final TentacleEntity tentacle) {
        if (this.isCaptureSequence()) {
            return List.of();
        }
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
        if (this.isCaptureSequence()) {
            return List.of();
        }
        final Level level = tentacle.level();
        final double averageLinkLength = averageLinkLength(tentacle);
        final double maxReach = tentacle.simulation().maximumReach() * 0.90;
        final Vec3 basePosition = tentacle.position();
        final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
        final Vec3[] sensorPoints = perceptionPoints(tentacle, tipPosition);
        final double maxReachSqr = maxReach * maxReach;
        final long gameTime = level.getGameTime();
        final List<TargetCandidate> candidates = new ArrayList<>();
        final List<LivingEntity> orderedEntities = new ArrayList<>(MAX_CANDIDATES);
        final double[] orderedDistances = new double[MAX_CANDIDATES];
        for (final LivingEntity living : nearbyEntities) {
            if (living.isRemoved() || !living.isAlive() || living.level() != level
                    || living instanceof Player player && player.isSpectator()
                    || TentacleCaptureManager.isCaptured(living)
                    && !TentacleCaptureManager.isCapturedBy(living, tentacle)) {
                continue;
            }

            final double distanceSqr = basePosition.distanceToSqr(
                    closestPoint(living.getBoundingBox(), basePosition)
            );
            if (distanceSqr > maxReachSqr) {
                continue;
            }

            if (orderedEntities.size() < MAX_CANDIDATES) {
                orderedEntities.add(living);
                orderedDistances[orderedEntities.size() - 1] = distanceSqr;
                continue;
            }

            int farthestIndex = -1;
            double farthestDistance = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < orderedEntities.size(); i++) {
                if (orderedEntities.get(i) == this.target) {
                    continue;
                }
                if (orderedDistances[i] > farthestDistance) {
                    farthestDistance = orderedDistances[i];
                    farthestIndex = i;
                }
            }
            if (farthestIndex >= 0 && (living == this.target || distanceSqr < farthestDistance)) {
                orderedEntities.set(farthestIndex, living);
                orderedDistances[farthestIndex] = distanceSqr;
            }
        }
        orderedEntities.sort(Comparator.comparingDouble(living ->
                basePosition.distanceToSqr(closestPoint(living.getBoundingBox(), basePosition))
        ));
        if (this.target != null && orderedEntities.remove(this.target)) {
            orderedEntities.add(0, this.target);
        }
        final long perceptionDeadlineNanos = System.nanoTime() + MAX_PERCEPTION_EVALUATION_NANOS;

        for (final LivingEntity living : orderedEntities) {
            if (System.nanoTime() - perceptionDeadlineNanos >= 0L) {
                break;
            }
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

            final Perception perception;
            if (living == this.target
                    && this.hasCachedTargetPerception(living, gameTime, sensorPoints)) {
                perception = this.targetVisibleAtPerceptionTick
                        ? new Perception(this.targetPerceptionAnchor, this.targetPerceptionDistance)
                        : null;
            } else {
                final PerceptionEvaluation evaluation = findPerception(
                        tentacle,
                        livingBounds,
                        sensorPoints,
                        perceptionDeadlineNanos
                );
                perception = evaluation.perception();
                if (living == this.target) {
                    this.rememberTargetPerception(living, gameTime, sensorPoints, evaluation);
                }
            }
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

        if (newTarget == null && this.target != null) {
            this.targetLossRecoveryPending = true;
        } else if (newTarget != null) {
            this.targetLossRecoveryPending = false;
        }
        this.returnGoalPosition = null;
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
        this.targetPerceptionTick = Long.MIN_VALUE;
        this.targetVisibleAtPerceptionTick = false;
        this.targetPerceptionAnchor = null;
        this.targetPerceptionDistance = Double.POSITIVE_INFINITY;
        this.targetPerceptionTargetPosition = null;
        this.targetPerceptionWidth = 0.0;
        this.targetPerceptionHeight = 0.0;
        this.targetPerceptionSensorPoints = null;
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

    public void dispose(final TentacleEntity tentacle) {
        KrakenMind.releasePassage(tentacle);
        if (this.extractionRequest != null) {
            this.extractionRequest.cancel();
        }
        this.extractionRequest = null;
        this.target = null;
        this.taskRole = TaskRole.NONE;
        this.primaryBasePosition = null;
        this.targetLossRecoveryPending = false;
        this.returnGoalPosition = null;
        this.retreatAwaitingRetry = false;
        this.retreatPath = List.of();
        this.retreatPathIndex = 0;
        this.ingressTrail.clear();
        this.extractionPath = List.of();
        this.extractionPathIndex = 0;
        this.extractionGoalCenter = null;
        this.resetNavigation();
        this.state = State.SEARCHING;
    }

    public void clearTarget() {
        this.assignTarget(null);
    }

    public boolean clearTarget(final TentacleEntity tentacle) {
        if (this.target == null) {
            return false;
        }
        if (this.isCaptureSequence()) {
            this.finishCaptureSequence(tentacle, true, true);
            return true;
        }
        return this.assignTarget(null);
    }

    public boolean clearTargetBecauseAnotherTentacleCapturedIt() {
        return this.assignTarget(null);
    }

    public boolean clearTargetBecauseAnotherTentacleCapturedIt(final TentacleEntity tentacle) {
        return this.clearTarget(tentacle);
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

    public boolean hasTargetMemory(final long gameTime) {
        return this.target != null && this.hasRecentTargetMemory(gameTime);
    }

    public boolean isExtractionCoolingDown(final UUID targetId, final long gameTime) {
        return targetId != null
                && targetId.equals(this.extractionRejectedTargetId)
                && gameTime < this.extractionRetryAfterTick;
    }

    public boolean isCaptureSequenceActive() {
        return this.isCaptureSequence();
    }

    public Vec3 facingFocusPosition(final TentacleEntity tentacle) {
        if (this.state == State.NAVIGATING && this.navigationPathIndex < this.navigationPath.size()) {
            return this.navigationPath.get(this.navigationPathIndex);
        }
        if (this.state == State.RETREATING && this.retreatPathIndex < this.retreatPath.size()) {
            return this.retreatPath.get(this.retreatPathIndex);
        }
        if (this.state == State.EXTRACTING && this.extractionPathIndex < this.extractionPath.size()) {
            return this.extractionPath.get(this.extractionPathIndex);
        }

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
        return null;
    }

    public float rotationTurnRateRadians() {
        return switch (this.state) {
            case NAVIGATING, RETREATING, BLOCKED -> (float) Math.toRadians(7.0);
            default -> this.taskRole == TaskRole.FLANK
                    ? (float) Math.toRadians(6.0)
                    : (float) Math.toRadians(2.4);
        };
    }

    public State state() {
        return this.state;
    }

    public boolean shouldRestoreIdlePose() {
        return (this.state == State.SEARCHING || this.state == State.RETURNING) && this.target == null;
    }

    public double steeringStrength(final TentacleEntity tentacle) {
        if (this.state == State.WINDUP || this.state == State.THROWING
                || this.state == State.EXTRACTING) {
            return 0.85;
        }
        if (this.state == State.RECOVERING && this.windupTipStartPosition != null
                && this.target != null
                && this.target.level().getGameTime() - this.capturePhaseStartTick < TIP_FOLLOW_THROUGH_TICKS) {
            return 0.85;
        }
        if (this.isCaptureSequence()) return 0.0;
        if (this.state == State.RETREATING || this.state == State.RETURNING) return 0.62;
        if (this.state == State.NAVIGATING) return 0.68;
        if (this.state == State.BLOCKED) return 0.0;
        if (this.taskRole == TaskRole.FLANK && this.state == State.SUPPORTING) return 0.0;
        if (this.taskRole == TaskRole.FLANK) return 0.62;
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

    public AABB captureBounds(final TentacleEntity tentacle) {
        if (this.state == State.RECOVERING) return this.releaseWrapBounds;
        if (this.state != State.WRAPPING && this.state != State.LIFTING
                && this.state != State.HOLDING && this.state != State.EXTRACTING
                && this.state != State.WINDUP && this.state != State.THROWING) {
            return null;
        }
        if (this.target == null || this.captureStartPosition == null) {
            return null;
        }

        final AABB bounds = this.captureWrapStartBounds == null
                ? this.target.getBoundingBox()
                : this.captureWrapStartBounds;
        final Vec3 desiredPosition = TentacleCaptureManager.getNextPosition(this.target, tentacle);
        return bounds.move(desiredPosition.subtract(this.captureStartPosition));
    }

    public double wrapProgress(final long gameTime) {
        final long age = Math.max(0L, gameTime - this.capturePhaseStartTick);
        return switch (this.state) {
            case WRAPPING -> smoothStep(age / (double) WRAP_DURATION_TICKS);
            case LIFTING, HOLDING, EXTRACTING, WINDUP -> 1.0;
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
        if (this.state == State.RETURNING) {
            return this.tickReturnToNeutral(tentacle);
        }
        if (this.targetLossRecoveryPending) {
            return this.tickTargetLossRecovery(tentacle);
        }
        if (this.isCaptureSequence()) return this.tickCaptureSequence(tentacle);
        final long gameTime = tentacle.level().getGameTime();
        final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
        if (this.taskRole == TaskRole.FLANK && this.target != null
                && TentacleCaptureManager.isCaptured(this.target)
                && !TentacleCaptureManager.isCapturedBy(this.target, tentacle)) {
            this.state = State.SUPPORTING;
            return tentacle.simulation().getTipWorldPosition(tentacle);
        }
        if (this.target == null || this.target.isRemoved() || !this.target.isAlive()
                || this.target.level() != tentacle.level()
                || this.target instanceof Player player && player.isSpectator()) {
            this.clearTarget();
            return this.tickTargetLossRecovery(tentacle);
        }
        boolean targetVisible = false;
        Perception currentPerception = null;
        if (gameTime >= this.nextSenseTick) {
            this.nextSenseTick = gameTime + SENSE_INTERVAL_TICKS;
            final Vec3[] currentSensorPoints = perceptionPoints(tentacle, tipPosition);
            if (this.hasCachedTargetPerception(this.target, gameTime, currentSensorPoints)) {
                targetVisible = this.targetVisibleAtPerceptionTick;
                if (targetVisible) {
                    currentPerception = new Perception(
                            this.targetPerceptionAnchor,
                            this.targetPerceptionDistance
                    );
                }
            } else {
                final PerceptionEvaluation evaluation = findPerception(
                        tentacle,
                        this.target.getBoundingBox(),
                        currentSensorPoints,
                        System.nanoTime() + MAX_PERCEPTION_EVALUATION_NANOS
                );
                currentPerception = evaluation.perception();
                targetVisible = currentPerception != null;
                this.rememberTargetPerception(this.target, gameTime, currentSensorPoints, evaluation);
            }
            if (targetVisible && currentPerception != null) {
                this.observeTarget(this.target, gameTime);
                this.lastVisibleTargetAnchor = currentPerception.anchor();
            }
        }
        if (!this.hasRecentTargetMemory(gameTime)) {
            this.clearTarget();
            return this.tickTargetLossRecovery(tentacle);
        }
        this.recordIngressPoint(tipPosition);
        final Vec3 targetAnchor = this.taskRole == TaskRole.FLANK
                ? this.flankTargetAnchor(tentacle, gameTime, targetVisible ? TARGET_LEAD_TICKS : 0.0)
                : targetVisible
                ? currentPerception.anchor()
                : this.rememberedTargetAnchor(tipPosition, gameTime, 0.0);
        final int contactSegment = this.taskRole == TaskRole.FLANK
                ? -1
                : SegmentCollisionRig.instance().terminalContactSegment(
                        tentacle,
                        this.target.getBoundingBox()
                );
        if (contactSegment >= 7) {
            KrakenMind.releasePassage(tentacle);
            this.beginWrapping(tentacle, gameTime, contactSegment);
            return tipPosition;
        }

        if (this.taskRole == TaskRole.FLANK) {
            if (tipPosition.distanceToSqr(targetAnchor)
                    <= SUPPORT_ARRIVAL_DISTANCE * SUPPORT_ARRIVAL_DISTANCE) {
                KrakenMind.releasePassage(tentacle);
                this.state = State.SUPPORTING;
                this.navigationPath = List.of();
                this.navigationPathIndex = 0;
                return tipPosition;
            }
            this.state = State.APPROACHING;
        }

        final NavigationDecision navigation = this.navigate(tentacle, targetAnchor);
        if (this.state == State.RETREATING) {
            return this.tickRetreat(tentacle);
        }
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
                || this.state == State.HOLDING || this.state == State.EXTRACTING
                || this.state == State.WINDUP || this.state == State.THROWING
                || this.state == State.RECOVERING;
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

    private boolean beginWallReapproach(final TentacleEntity tentacle) {
        if (this.target == null || this.wallReapproachCount >= 2) {
            return false;
        }
        this.wallReapproachCount++;
        return this.beginRetreat(tentacle);
    }

    private boolean beginRetreat(final TentacleEntity tentacle) {
        final Vec3 fallbackAnchor = this.target != null
                && this.hasRecentTargetMemory(tentacle.level().getGameTime())
                ? this.lastVisibleTargetAnchor != null
                ? this.lastVisibleTargetAnchor
                : this.rememberedTargetAnchor(
                        tentacle.simulation().getTipWorldPosition(tentacle),
                        tentacle.level().getGameTime(),
                        0.0
                )
                : null;
        return this.beginRetreat(tentacle, fallbackAnchor);
    }

    private boolean beginRetreat(final TentacleEntity tentacle, final Vec3 fallbackAnchor) {
        KrakenMind.releasePassage(tentacle);
        if (this.navigationRequest != null) this.navigationRequest.cancel();
        this.navigationRequest = null;
        this.navigationRequestGoalPosition = null;
        if (this.retreatRequest != null) this.retreatRequest.cancel();
        this.retreatRequest = null;
        this.nextRetreatRetryTick = tentacle.tickCount;
        this.nextRetreatValidationTick = tentacle.tickCount;
        this.retreatAwaitingRetry = false;
        if (this.ingressTrail.size() < 2) {
            this.ingressTrail.clear();
            final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
            if (fallbackAnchor == null) {
                this.retreatPath = List.of();
                this.retreatPathIndex = 0;
                return false;
            }
            Vec3 away = tipPosition.subtract(fallbackAnchor);
            if (away.lengthSqr() < 1.0E-6) {
                away = tipPosition.subtract(tentacle.position());
            }
            if (away.lengthSqr() < 1.0E-6) {
                away = tentacle.simulation().getRestDirection(TentacleSimulation.SEGMENT_COUNT - 1);
            }
            if (away.lengthSqr() < 1.0E-6) {
                this.retreatPath = List.of();
                this.retreatPathIndex = 0;
                return false;
            }
            final Vec3 backoffGoal = tipPosition.add(
                    away.normalize().scale(averageLinkLength(tentacle) * 2.25)
            );
            this.retreatPath = List.of(backoffGoal);
            this.retreatPathIndex = 0;
            if (!TentaclePathfinder.hasClearSegment(tentacle, tipPosition, backoffGoal)) {
                this.retreatRequest = TentaclePathfinder.beginPathRequest(
                        tentacle, tipPosition, backoffGoal
                );
                this.nextRetreatValidationTick = tentacle.tickCount + BLOCKED_RETRY_TICKS;
            } else {
                this.nextRetreatValidationTick = tentacle.tickCount + 2;
            }
            this.navigationPath = List.of();
            this.navigationPathIndex = 0;
            this.filteredNavigationGoal = null;
            this.state = State.RETREATING;
            return true;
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
        this.nextRetreatValidationTick = tentacle.tickCount;
        this.state = State.RETREATING;
        return this.retreatPathIndex < this.retreatPath.size();
    }

    private void finishRetreat(final TentacleEntity tentacle) {
        this.retreatAwaitingRetry = false;
        this.retreatPath = List.of();
        this.retreatPathIndex = 0;
        this.ingressTrail.clear();
        this.filteredNavigationGoal = null;
        this.lastPlannedTargetPosition = null;
        this.navigationBlocked = false;
        this.nextBlockedRetryTick = tentacle.tickCount;
        if (this.target == null) {
            this.beginReturnToNeutral(tentacle);
        } else {
            this.state = State.APPROACHING;
        }
    }

    private Vec3 tickRetreat(final TentacleEntity tentacle) {
        final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
        if (this.retreatPathIndex >= this.retreatPath.size()) {
            this.finishRetreat(tentacle);
            return tipPosition;
        }

        Vec3 waypoint = this.retreatPath.get(this.retreatPathIndex);
        if (this.retreatAwaitingRetry) {
            if (tentacle.tickCount < this.nextRetreatRetryTick) {
                return tipPosition;
            }
            this.retreatAwaitingRetry = false;
            this.retreatRequest = TentaclePathfinder.beginPathRequest(
                    tentacle,
                    tipPosition,
                    waypoint
            );
            this.retreatRequest.advance();
            this.nextRetreatRetryTick = tentacle.tickCount + BLOCKED_RETRY_TICKS;
            this.nextRetreatValidationTick = tentacle.tickCount + BLOCKED_RETRY_TICKS;
            return tipPosition;
        }
        final double arrivalDistance = Math.max(0.18, averageLinkLength(tentacle) * ROUTE_ARRIVAL_DISTANCE_LINKS);
        if (tipPosition.distanceToSqr(waypoint) <= arrivalDistance * arrivalDistance) {
            this.retreatPathIndex++;
            if (this.retreatPathIndex >= this.retreatPath.size()) {
                this.finishRetreat(tentacle);
                return tipPosition;
            }
            waypoint = this.retreatPath.get(this.retreatPathIndex);
            this.nextRetreatValidationTick = tentacle.tickCount;
        }

        if (this.retreatRequest != null) {
            this.retreatRequest.advance();
            if (!this.retreatRequest.isDone()) {
                return tipPosition;
            }
            final List<Vec3> replacement = this.retreatRequest.result();
            this.retreatRequest = null;
            this.nextRetreatRetryTick = tentacle.tickCount + BLOCKED_RETRY_TICKS;
            if (replacement == null || replacement.isEmpty()) {
                this.lastProgressTick = tentacle.tickCount;
                this.retreatAwaitingRetry = true;
                this.nextRetreatRetryTick = tentacle.tickCount + BLOCKED_RETRY_TICKS;
                this.nextRetreatValidationTick = this.nextRetreatRetryTick;
                return tipPosition;
            }
            final List<Vec3> remaining = new ArrayList<>(replacement);
            remaining.addAll(this.retreatPath.subList(this.retreatPathIndex + 1, this.retreatPath.size()));
            this.retreatPath = List.copyOf(remaining);
            this.retreatPathIndex = 0;
            this.retreatAwaitingRetry = false;
            waypoint = this.retreatPath.getFirst();
            this.filteredNavigationGoal = null;
            this.nextRetreatValidationTick = tentacle.tickCount;
        } else if (tentacle.tickCount >= this.nextRetreatRetryTick
                && this.isStalled(tipPosition, waypoint, tentacle.tickCount, averageLinkLength(tentacle))) {
            this.retreatRequest = TentaclePathfinder.beginPathRequest(tentacle, tipPosition, waypoint);
            this.retreatRequest.advance();
            this.nextRetreatRetryTick = tentacle.tickCount + BLOCKED_RETRY_TICKS;
            this.nextRetreatValidationTick = tentacle.tickCount + BLOCKED_RETRY_TICKS;
            return tipPosition;
        }

        if (tentacle.tickCount >= this.nextRetreatValidationTick) {
            this.nextRetreatValidationTick = tentacle.tickCount + 2;
            if (!TentaclePathfinder.hasClearSegment(tentacle, tipPosition, waypoint)) {
                this.retreatRequest = TentaclePathfinder.beginPathRequest(
                        tentacle,
                        tipPosition,
                        waypoint
                );
                this.retreatRequest.advance();
                this.nextRetreatRetryTick = tentacle.tickCount + BLOCKED_RETRY_TICKS;
                this.nextRetreatValidationTick = tentacle.tickCount + BLOCKED_RETRY_TICKS;
                return tipPosition;
            }
        }

        return this.smoothGoal(tentacle, waypoint);
    }

    private Vec3 tickTargetLossRecovery(final TentacleEntity tentacle) {
        if (!this.targetLossRecoveryPending) {
            return tentacle.simulation().getTipWorldPosition(tentacle);
        }

        this.targetLossRecoveryPending = false;
        if (this.ingressTrail.size() >= 2 && this.beginRetreat(tentacle, null)) {
            return this.tickRetreat(tentacle);
        }

        this.beginReturnToNeutral(tentacle);
        return this.tickReturnToNeutral(tentacle);
    }

    private void beginReturnToNeutral(final TentacleEntity tentacle) {
        KrakenMind.releasePassage(tentacle);
        this.retreatAwaitingRetry = false;
        this.resetNavigation();
        this.retreatPath = List.of();
        this.retreatPathIndex = 0;
        this.returnGoalPosition = tentacle.simulation().getRestTipWorldPosition(
                tentacle,
                tentacle.simulation().getRestDirection(TentacleSimulation.SEGMENT_COUNT - 1).scale(-1.0)
        );
        this.nextReturnRetryTick = tentacle.tickCount;
        this.nextReturnValidationTick = tentacle.tickCount;
        this.filteredNavigationGoal = null;
        this.ingressTrail.clear();
        this.updateProgress(
                tentacle.simulation().getTipWorldPosition(tentacle),
                this.returnGoalPosition,
                tentacle.tickCount
        );
        this.state = State.RETURNING;
    }

    private Vec3 tickReturnToNeutral(final TentacleEntity tentacle) {
        final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
        if (this.target != null) {
            this.state = State.APPROACHING;
            return tipPosition;
        }
        if (this.returnGoalPosition == null) {
            this.returnGoalPosition = tentacle.simulation().getRestTipWorldPosition(
                tentacle,
                tentacle.simulation().getRestDirection(TentacleSimulation.SEGMENT_COUNT - 1).scale(-1.0)
        );
        }

        final int tick = tentacle.tickCount;
        final double averageLinkLength = averageLinkLength(tentacle);
        final double arrivalDistance = Math.max(0.20, averageLinkLength * 0.22);
        final double arrivalDistanceSqr = arrivalDistance * arrivalDistance;
        if (tipPosition.distanceToSqr(this.returnGoalPosition) <= arrivalDistanceSqr) {
            this.finishReturnToNeutral(tentacle);
            return tipPosition;
        }

        if (this.retreatPath.isEmpty()) {
            if (this.retreatRequest == null) {
                if (tick < this.nextReturnRetryTick) {
                    return tipPosition;
                }
                this.retreatRequest = TentaclePathfinder.beginPathRequest(
                        tentacle,
                        tipPosition,
                        this.returnGoalPosition
                );
                this.nextReturnRetryTick = tick + BLOCKED_RETRY_TICKS;
            }

            if (this.retreatRequest != null) {
                this.retreatRequest.advance();
                if (!this.retreatRequest.isDone()) {
                    return tipPosition;
                }
                final List<Vec3> replacement = this.retreatRequest.result();
                this.retreatRequest = null;
                if (replacement == null || replacement.isEmpty()) {
                    this.nextReturnRetryTick = tick + BLOCKED_RETRY_TICKS;
                    return tipPosition;
                }
                this.retreatPath = replacement;
                this.retreatPathIndex = 0;
                this.filteredNavigationGoal = null;
                this.updateProgress(tipPosition, this.retreatPath.getFirst(), tick);
            }
        }

        if (this.retreatPathIndex >= this.retreatPath.size()) {
            this.retreatPath = List.of();
            this.retreatPathIndex = 0;
            this.filteredNavigationGoal = null;
            this.nextReturnRetryTick = tick + BLOCKED_RETRY_TICKS;
            return tipPosition;
        }

        final List<Vec3> remainingPath = this.retreatPath.subList(
                this.retreatPathIndex,
                this.retreatPath.size()
        );
        if (!KrakenMind.tryReservePassage(tentacle, tipPosition, remainingPath)) {
            this.updateProgress(tipPosition, this.retreatPath.get(this.retreatPathIndex), tick);
            return tipPosition;
        }

        Vec3 waypoint = this.retreatPath.get(this.retreatPathIndex);
        if (tipPosition.distanceToSqr(waypoint) <= arrivalDistanceSqr) {
            this.retreatPathIndex++;
            if (this.retreatPathIndex >= this.retreatPath.size()) {
                if (tipPosition.distanceToSqr(this.returnGoalPosition) <= arrivalDistanceSqr) {
                    this.finishReturnToNeutral(tentacle);
                } else {
                    this.retreatPath = List.of();
                    this.retreatPathIndex = 0;
                    this.filteredNavigationGoal = null;
                    this.nextReturnRetryTick = tick + BLOCKED_RETRY_TICKS;
                }
                return tipPosition;
            }
            waypoint = this.retreatPath.get(this.retreatPathIndex);
            this.updateProgress(tipPosition, waypoint, tick);
        }

        if (tick >= this.nextReturnValidationTick) {
            this.nextReturnValidationTick = tick + 2;
            if (!TentaclePathfinder.hasClearSegment(tentacle, tipPosition, waypoint)) {
                KrakenMind.releasePassage(tentacle);
                this.retreatPath = List.of();
                this.retreatPathIndex = 0;
                this.filteredNavigationGoal = null;
                this.nextReturnRetryTick = tick + BLOCKED_RETRY_TICKS;
                return tipPosition;
            }
        }

        if (this.isStalled(tipPosition, waypoint, tick, averageLinkLength)) {
            KrakenMind.releasePassage(tentacle);
            this.retreatPath = List.of();
            this.retreatPathIndex = 0;
            this.filteredNavigationGoal = null;
            this.nextReturnRetryTick = tick + BLOCKED_RETRY_TICKS;
            return tipPosition;
        }

        return this.smoothGoal(tentacle, waypoint);
    }

    private void finishReturnToNeutral(final TentacleEntity tentacle) {
        KrakenMind.releasePassage(tentacle);
        if (this.retreatRequest != null) {
            this.retreatRequest.cancel();
        }
        this.retreatRequest = null;
        this.retreatPath = List.of();
        this.retreatPathIndex = 0;
        this.returnGoalPosition = null;
        this.filteredNavigationGoal = null;
        this.ingressTrail.clear();
        this.lastProgressTipPosition = null;
        this.lastProgressDistance = Double.POSITIVE_INFINITY;
        this.lastProgressTick = Long.MIN_VALUE;
        this.state = State.SEARCHING;
    }

    private void recordIngressPoint(final Vec3 position) {
        if (!this.ingressTrail.isEmpty()
                && this.ingressTrail.getLast().distanceToSqr(position)
                < ROUTE_POINT_MIN_DISTANCE * ROUTE_POINT_MIN_DISTANCE) {
            return;
        }
        if (this.ingressTrail.size() >= MAX_INGRESS_POINTS) {
            this.ingressTrail.remove(1);
        }
        this.ingressTrail.add(position);
    }

    private void beginWrapping(
            final TentacleEntity tentacle,
            final long gameTime,
            final int contactSegment
    ) {
        if (this.navigationRequest != null) this.navigationRequest.cancel();
        this.navigationRequest = null;
        this.navigationRequestGoalPosition = null;
        this.navigationPath = List.of();
        this.navigationPathIndex = 0;
        if (this.target == null || !TentacleCaptureManager.capture(this.target, tentacle)) {
            this.state = State.APPROACHING;
            return;
        }

        this.captureClaimed = true;
        this.captureContactSegment = Mth.clamp(contactSegment, 7, TentacleSimulation.SEGMENT_COUNT - 1);
        this.wallReapproachCount = 0;
        this.captureStartPosition = this.target.position();
        this.captureWrapStartBounds = this.target.getBoundingBox();
        this.extractionPath = List.of();
        this.extractionPathIndex = 0;
        this.extractionGoalCenter = null;
        this.nextExtractionRetryTick = 0L;
        this.extractionStartedTick = Long.MIN_VALUE;
        this.extractionLastProgressTick = Long.MIN_VALUE;
        this.extractionLastProgressCenter = null;
        this.extractionFailureCount = 0;
        Vec3 outward = this.target.getBoundingBox().getCenter().subtract(tentacle.position());
        outward = new Vec3(outward.x, 0.0, outward.z);
        if (outward.lengthSqr() < 1.0E-6) {
            final Vec3 rest = tentacle.simulation().getRestDirection(0);
            final org.joml.Vector3f forward = new org.joml.Vector3f(
                    (float) rest.x, (float) rest.y, (float) rest.z
            ).rotate(tentacle.getSimulationRotation());
            outward = new Vec3(forward.x, 0.0, forward.z);
        }
        this.throwDirection = outward.lengthSqr() < 1.0E-6
                ? new Vec3(1.0, 0.0, 0.0)
                : outward.normalize();
        this.liftTargetFeetY = calculateLiftTargetFeetY(tentacle, this.captureWrapStartBounds);
        this.liftedTargetPosition = null;
        this.backSwingDistance = averageLinkLength(tentacle) * 3.0;

        this.state = State.WRAPPING;
        this.capturePhaseStartTick = gameTime;
        this.filteredNavigationGoal = null;
    }

    private static double calculateLiftTargetFeetY(
            final TentacleEntity tentacle,
            final AABB targetBounds
    ) {
        final AABB tentacleHitbox = tentacle.getBoundingBox();
        final double hitboxHeight = tentacleHitbox.getYsize();
        final double usableReach = tentacle.simulation().maximumReachBeforeTerminalWrap();
        if (hitboxHeight <= 1.0E-6 || usableReach <= 1.0E-6) {
            return targetBounds.minY;
        }

        final double requestedFeetY = tentacleHitbox.minY
                + hitboxHeight * TARGET_HEIGHT_FROM_HITBOX_BASE_FRACTION;
        // Keep the specified 75% lift as the actual target. Reach and support
        // stability are checked against the live chain during LIFTING; silently
        // lowering the target here made ordinary captures fail the height test.
        return Math.max(targetBounds.minY, requestedFeetY);
    }
    private void beginAfterWrap(final TentacleEntity tentacle, final long gameTime) {
        final AABB candidateBounds = this.captureBounds(tentacle);
        final AABB movingBounds = candidateBounds == null ? this.target.getBoundingBox() : candidateBounds;
        this.liftTargetFeetY = calculateLiftTargetFeetY(tentacle, movingBounds);
        final double requiredLift = Math.max(4.0, this.liftTargetFeetY - movingBounds.minY);
        final TentaclePathfinder.OpenSpaceAssessment assessment =
                TentaclePathfinder.assessEntityOpenSpace(
                        tentacle,
                        movingBounds.getCenter(),
                        movingBounds,
                        requiredLift
                );
        final boolean openSpace = assessment.open();
        CreateKraken.LOGGER.info(
                "[Create Kraken capture] tentacle={} target={} phase=SPACE_ASSESSMENT result={} liftFraction={}",
                tentacle.getUUID(),
                this.target.getUUID(),
                openSpace ? "OPEN_SKIP_EXTRACTION" : "ENCLOSED_EXTRACT_FIRST",
                TARGET_HEIGHT_FROM_HITBOX_BASE_FRACTION
        );
        CreateKraken.LOGGER.info(
                "[Create Kraken capture] tentacle={} target={} phase=SPACE_PROBES clearHorizontal={}/8 clearAbove={} queryAvailable={} decision={}",
                tentacle.getUUID(),
                this.target.getUUID(),
                assessment.clearHorizontal(),
                assessment.clearAbove(),
                assessment.queryAvailable(),
                openSpace ? "LIFT_DIRECT" : "EXTRACT"
        );
        if (openSpace) {
            this.liftTargetFeetY = calculateLiftTargetFeetY(tentacle, movingBounds);
            this.liftedTargetPosition = this.target.position();
            this.state = State.LIFTING;
            this.capturePhaseStartTick = gameTime;
        } else {
            this.beginExtraction(tentacle, gameTime);
        }
    }

    private boolean beginWindup(
            final TentacleEntity tentacle,
            final long gameTime,
            final Vec3 currentTip
    ) {
        if (!this.isValidCaptureTarget(tentacle)) {
            return false;
        }
        final Vec3 targetCenter = this.target.getBoundingBox().getCenter();
        Vec3 preferred = new Vec3(
                targetCenter.x - tentacle.getX(),
                0.0,
                targetCenter.z - tentacle.getZ()
        );
        if (preferred.lengthSqr() < 1.0E-5) {
            preferred = this.throwDirection;
        }
        if (preferred.lengthSqr() < 1.0E-5) {
            preferred = new Vec3(1.0, 0.0, 0.0);
        }
        preferred = preferred.normalize();

        final double maximumSwing = averageLinkLength(tentacle) * 3.0;
        final double[] swingDistances = {
                maximumSwing,
                maximumSwing * 0.75,
                maximumSwing * 0.50
        };
        final TentaclePathfinder.ThrowStroke stroke = TentaclePathfinder.findClearThrowStroke(
                tentacle,
                targetCenter,
                this.target.getBoundingBox(),
                preferred,
                swingDistances
        );
        if (stroke == null) {
            return false;
        }

        this.throwDirection = stroke.direction();
        this.backSwingDistance = stroke.backSwingDistance();
        this.liftedTargetPosition = this.target.position();
        this.windupTipStartPosition = currentTip;
        this.state = State.WINDUP;
        this.capturePhaseStartTick = gameTime;
        CreateKraken.LOGGER.info(
                "[Create Kraken capture] tentacle={} target={} phase=WINDUP direction={} backSwing={}",
                tentacle.getUUID(),
                this.target.getUUID(),
                this.throwDirection,
                this.backSwingDistance
        );
        return true;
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
                final double triangleTolerance = Math.max(0.35, averageLinkLength(tentacle) * 0.30);
                final double triangleError = tentacle.simulation().getTerminalWrapClosureError(
                        tentacle,
                        this.captureBounds(tentacle)
                );
                final boolean alreadyOnSupportLink = this.captureContactSegment <= 7;
                final boolean handoffComplete = wrapAge >= WRAP_DURATION_TICKS
                        && (alreadyOnSupportLink
                        || this.target.position().distanceTo(supportPosition) <= settleDistance)
                        && triangleError <= triangleTolerance;
                if (wrapAge == WRAP_DURATION_TICKS) {
                    CreateKraken.LOGGER.info(
                            "[Create Kraken capture] tentacle={} target={} phase=WRAP_SETTLE triangleError={} tolerance={} supportDistance={}",
                            tentacle.getUUID(),
                            this.target.getUUID(),
                            triangleError,
                            triangleTolerance,
                            this.target.position().distanceTo(supportPosition)
                    );
                }
                if (handoffComplete) {
                    this.liftedTargetPosition = this.target.position();
                    this.liftTargetFeetY = calculateLiftTargetFeetY(tentacle, this.target.getBoundingBox());
                    CreateKraken.LOGGER.info(
                            "[Create Kraken capture] tentacle={} target={} phase=TRIANGLE_CLOSED triangleError={} next=SPACE_ASSESSMENT",
                            tentacle.getUUID(),
                            this.target.getUUID(),
                            triangleError
                    );
                    this.beginAfterWrap(tentacle, gameTime);
                } else if (wrapAge >= MAX_WRAP_DURATION_TICKS) {
                    this.abortExtraction(tentacle, gameTime, "TRIANGLE_CLOSURE_TIMEOUT");
                }
            }
        } else if (this.state == State.LIFTING) {
            if (!this.isValidCaptureTarget(tentacle)) {
                this.finishCaptureSequence(tentacle, false);
            } else {
                final long liftAge = gameTime - this.capturePhaseStartTick;
                final Vec3 liftStart = this.liftedTargetPosition == null
                        ? this.target.position()
                        : this.liftedTargetPosition;
                final double liftProgress = smoothStep(liftAge / (double) LIFT_DURATION_TICKS);
                final double requestedFeetY = Mth.lerp(
                        liftProgress,
                        liftStart.y,
                        this.liftTargetFeetY
                );
                // Bring the captured body over the tentacle root while lifting.
                // This removes the horizontal reach penalty that made the 75%
                // vertical target geometrically unreachable for offset captures.
                final Vec3 rootCenter = tentacle.getBoundingBox().getCenter();
                final Vec3 liftFeet = new Vec3(
                        Mth.lerp(liftProgress, liftStart.x, rootCenter.x),
                        requestedFeetY,
                        Mth.lerp(liftProgress, liftStart.z, rootCenter.z)
                );
                if (!this.isCapturedMoveClear(tentacle, liftFeet)) {
                    CreateKraken.LOGGER.warn(
                            "[Create Kraken extraction] tentacle={} target={} result=REPLAN reason=LIFT_CORRIDOR_BLOCKED action=EXTRACT",
                            tentacle.getUUID(),
                            this.target.getUUID()
                    );
                    this.beginExtraction(tentacle, gameTime);
                    return tip;
                }
                TentacleCaptureManager.setDesiredPosition(this.target, tentacle, liftFeet, 1.0);

                final double triangleError = tentacle.simulation().getTerminalWrapClosureError(
                        tentacle,
                        this.captureBounds(tentacle)
                );
                final double triangleTolerance = Math.max(0.40, averageLinkLength(tentacle) * 0.35);
                final boolean heightReached = Math.abs(this.target.getY() - this.liftTargetFeetY) <= 0.45;
                if ((liftAge >= LIFT_DURATION_TICKS || heightReached)
                        && heightReached && triangleError <= triangleTolerance) {
                    if (!this.beginWindup(tentacle, gameTime, tip)) {
                        this.abortExtraction(tentacle, gameTime, "NO_CLEAR_THROW_STROKE");
                    }
                } else if (liftAge >= MAX_LIFT_DURATION_TICKS) {
                    this.abortExtraction(tentacle, gameTime, "LIFT_HEIGHT_NOT_REACHED");
                }
            }
        } else if (this.state == State.HOLDING) {
            if (!this.isValidCaptureTarget(tentacle)) {
                this.finishCaptureSequence(tentacle, false);
            } else if (this.extractionStartedTick != Long.MIN_VALUE
                    && gameTime - this.extractionStartedTick >= MAX_EXTRACTION_DURATION_TICKS) {
                this.abortExtraction(tentacle, gameTime, "EXTRACTION_RETRY_TIMEOUT");
            } else if (gameTime >= this.nextExtractionRetryTick) {
                this.beginExtraction(tentacle, gameTime);
            }
        } else if (this.state == State.EXTRACTING) {
            desiredTip = this.tickExtraction(tentacle, gameTime, tip);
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
                final Vec3 windupFeet = lifted.subtract(
                        this.throwDirection.scale(this.backSwingDistance * progress)
                );
                if (!this.isCapturedMoveClear(tentacle, windupFeet)) {
                    this.abortExtraction(tentacle, gameTime, "WINDUP_CORRIDOR_BLOCKED");
                    return tip;
                }
                TentacleCaptureManager.setDesiredPosition(this.target, tentacle, windupFeet, 1.0);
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
                final Vec3 throwFeet = lifted.add(this.throwDirection.scale(forwardTravel));
                if (!this.isCapturedMoveClear(tentacle, throwFeet)) {
                    this.abortExtraction(tentacle, gameTime, "THROW_CORRIDOR_BLOCKED");
                    return tip;
                }
                TentacleCaptureManager.setDesiredPosition(this.target, tentacle, throwFeet, 1.0);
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

    private void beginExtraction(final TentacleEntity tentacle, final long gameTime) {
        if (!this.isValidCaptureTarget(tentacle) || !this.captureClaimed) {
            this.finishCaptureSequence(tentacle, false);
            return;
        }
        if (this.extractionStartedTick == Long.MIN_VALUE) {
            this.extractionStartedTick = gameTime;
            this.extractionLastProgressTick = gameTime;
            this.extractionLastProgressCenter = this.target.getBoundingBox().getCenter();
        }

        TentaclePathfinder.EntityPathResult bestPathResult;
        if (this.extractionRequest != null) {
            this.extractionRequest.advance();
            if (!this.extractionRequest.isDone()) {
                this.state = State.HOLDING;
                this.nextExtractionRetryTick = gameTime + 1L;
                return;
            }
            bestPathResult = this.extractionRequest.result();
            this.extractionRequest = null;
        } else {
            final AABB currentBounds = this.captureBounds(tentacle);
            if (currentBounds == null) {
                this.nextExtractionRetryTick = gameTime + EXTRACTION_RETRY_TICKS;
                return;
            }

            final Vec3 currentCenter = currentBounds.getCenter();
            Vec3 preferredDirection = Vec3.ZERO;
            if (this.ingressTrail.size() >= 2) {
                preferredDirection = this.ingressTrail.get(this.ingressTrail.size() - 2)
                        .subtract(this.ingressTrail.getLast());
            }
            if (preferredDirection.lengthSqr() < 1.0E-5) {
                preferredDirection = tentacle.position().subtract(currentCenter);
            }
            if (preferredDirection.lengthSqr() < 1.0E-5) {
                this.nextExtractionRetryTick = gameTime + EXTRACTION_RETRY_TICKS;
                return;
            }
            preferredDirection = preferredDirection.normalize();

            Vec3 rootDirection = tentacle.position().subtract(currentCenter);
            if (rootDirection.lengthSqr() > 1.0E-5) {
                rootDirection = rootDirection.normalize();
            } else {
                rootDirection = preferredDirection;
            }

            final Vec3 sideDirection = new Vec3(-preferredDirection.z, 0.0, preferredDirection.x);
            final Vec3 safeSideDirection = sideDirection.lengthSqr() > 1.0E-5
                    ? sideDirection.normalize()
                    : new Vec3(1.0, 0.0, 0.0);
            final Vec3[] directions = {
                    preferredDirection,
                    rootDirection,
                    safeSideDirection,
                    safeSideDirection.scale(-1.0)
            };
            final double[] distances = {5.0, 3.0};
            final List<Vec3> candidateDestinations = new ArrayList<>(directions.length * distances.length);
            for (final Vec3 direction : directions) {
                for (final double distance : distances) {
                    candidateDestinations.add(currentCenter.add(direction.scale(distance)));
                }
            }

            this.extractionRequest = TentaclePathfinder.beginBestEntityPathRequest(
                    tentacle,
                    currentCenter,
                    candidateDestinations,
                    currentBounds,
                    EXTRACTION_OPEN_HORIZONTAL_ROOM,
                    EXTRACTION_OPEN_VERTICAL_ROOM,
                    4
            );
            if (this.extractionRequest == null) {
                this.retryExtraction(tentacle, gameTime, "NO_SAFE_ROUTE", EXTRACTION_RETRY_TICKS);
                return;
            }
            this.state = State.HOLDING;
            this.nextExtractionRetryTick = gameTime + 1L;
            this.extractionRequest.advance();
            if (!this.extractionRequest.isDone()) {
                return;
            }
            bestPathResult = this.extractionRequest.result();
            this.extractionRequest = null;
        }

        if (bestPathResult == null) {
            this.retryExtraction(tentacle, gameTime, "NO_SAFE_ROUTE", EXTRACTION_RETRY_TICKS);
            return;
        }
        final List<Vec3> bestPath = bestPathResult.path();
        final Vec3 bestGoal = bestPathResult.destination();
        if (!KrakenMind.tryReservePassage(
                tentacle,
                this.target.getBoundingBox().getCenter(),
                bestPath
        )) {
            this.retryExtraction(tentacle, gameTime, "PASSAGE_RESERVED_BY_PEER", EXTRACTION_RETRY_TICKS);
            return;
        }

        this.extractionPath = bestPath;
        this.extractionPathIndex = 0;
        this.extractionGoalCenter = bestGoal;
        this.nextExtractionRetryTick = gameTime + EXTRACTION_RETRY_TICKS;
        this.filteredNavigationGoal = null;
        this.state = State.EXTRACTING;
        this.capturePhaseStartTick = gameTime;
        this.extractionLastProgressTick = gameTime;
        this.extractionLastProgressCenter = this.target.getBoundingBox().getCenter();
        CreateKraken.LOGGER.info(
                "[Create Kraken extraction] tentacle={} target={} result=ROUTE_FOUND waypoints={} destination={} routeLength={}",
                tentacle.getUUID(),
                this.target.getUUID(),
                this.extractionPath.size(),
                this.extractionGoalCenter,
                bestPathResult.routeLength()
        );
        CreateKraken.LOGGER.info(
                "[Create Kraken extraction] tentacle={} target={} result=PATH_SEARCH_COUNT pathSearches={}/4",
                tentacle.getUUID(),
                this.target.getUUID(),
                bestPathResult.pathSearches()
        );
    }

    private Vec3 tickExtraction(
            final TentacleEntity tentacle,
            final long gameTime,
            final Vec3 currentTip
    ) {
        if (!this.isValidCaptureTarget(tentacle) || !this.captureClaimed) {
            this.finishCaptureSequence(tentacle, false);
            return currentTip;
        }
        if (this.extractionPath.isEmpty() || this.extractionGoalCenter == null) {
            this.state = State.HOLDING;
            this.nextExtractionRetryTick = gameTime + EXTRACTION_RETRY_TICKS;
            return currentTip;
        }

        final AABB currentBounds = this.captureBounds(tentacle);
        final double halfHeight = this.target.getBbHeight() * 0.5;
        final double arrivalSqr = EXTRACTION_ARRIVAL_DISTANCE * EXTRACTION_ARRIVAL_DISTANCE;
        final Vec3 actualCenter = this.target.getBoundingBox().getCenter();
        if (this.extractionStartedTick == Long.MIN_VALUE) {
            this.extractionStartedTick = gameTime;
        }
        if (gameTime - this.extractionStartedTick >= MAX_EXTRACTION_DURATION_TICKS) {
            this.abortExtraction(tentacle, gameTime, "MAX_DURATION");
            return currentTip;
        }
        if (this.extractionLastProgressCenter == null
                || actualCenter.distanceTo(this.extractionLastProgressCenter) >= EXTRACTION_PROGRESS_DISTANCE) {
            this.extractionLastProgressCenter = actualCenter;
            this.extractionLastProgressTick = gameTime;
            this.extractionFailureCount = 0;
        } else if (this.extractionLastProgressTick != Long.MIN_VALUE
                && gameTime - this.extractionLastProgressTick >= EXTRACTION_STALL_TIMEOUT_TICKS) {
            this.retryExtraction(tentacle, gameTime, "NO_TARGET_PROGRESS", EXTRACTION_RETRY_TICKS);
            return currentTip;
        }

        while (this.extractionPathIndex < this.extractionPath.size()
                && actualCenter.distanceToSqr(this.extractionPath.get(this.extractionPathIndex)) <= arrivalSqr) {
            this.extractionPathIndex++;
        }

        if (this.extractionPathIndex < this.extractionPath.size()) {
            final List<Vec3> remainingPath = this.extractionPath.subList(
                    this.extractionPathIndex, this.extractionPath.size()
            );
            if (!KrakenMind.tryReservePassage(tentacle, actualCenter, remainingPath)) {
                return currentTip;
            }
            final Vec3 waypointCenter = this.extractionPath.get(this.extractionPathIndex);
            final Vec3 waypointFeet = waypointCenter.add(0.0, -halfHeight, 0.0);
            if (!TentaclePathfinder.hasEntityClearSegment(
                    tentacle, actualCenter, waypointCenter, currentBounds
            )) {
                this.retryExtraction(tentacle, gameTime, "LIVE_SEGMENT_BLOCKED", EXTRACTION_RETRY_TICKS);
                return currentTip;
            }
            TentacleCaptureManager.setDesiredPosition(this.target, tentacle, waypointFeet);
            return currentTip;
        }

        final boolean openDestination = TentaclePathfinder.isEntitySpaceClear(
                tentacle,
                this.extractionGoalCenter,
                currentBounds,
                EXTRACTION_OPEN_HORIZONTAL_ROOM,
                EXTRACTION_OPEN_VERTICAL_ROOM
        );
        if (!openDestination) {
            this.retryExtraction(tentacle, gameTime, "DESTINATION_BLOCKED", EXTRACTION_RETRY_TICKS);
            return currentTip;
        }

        final Vec3 extractedFeet = this.extractionGoalCenter.add(0.0, -halfHeight, 0.0);
        TentacleCaptureManager.setDesiredPosition(this.target, tentacle, extractedFeet);
        final double triangleError = tentacle.simulation().getTerminalWrapClosureError(tentacle, currentBounds);
        final double triangleTolerance = Math.max(0.40, averageLinkLength(tentacle) * 0.35);
        final boolean targetSettled = actualCenter.distanceTo(this.extractionGoalCenter) <= 0.60;
        if (!targetSettled || triangleError > triangleTolerance) {
            return currentTip;
        }

        final Vec3 completedDestination = this.extractionGoalCenter;
        this.extractionPath = List.of();
        this.extractionPathIndex = 0;
        this.extractionGoalCenter = null;
        this.liftedTargetPosition = this.target.position();
        this.liftTargetFeetY = calculateLiftTargetFeetY(tentacle, this.target.getBoundingBox());
        this.state = State.LIFTING;
        this.capturePhaseStartTick = gameTime;
        CreateKraken.LOGGER.info(
                "[Create Kraken extraction] tentacle={} target={} result=COMPLETE next=LIFTING destination={} triangleError={}",
                tentacle.getUUID(),
                this.target.getUUID(),
                completedDestination,
                triangleError
        );
        return currentTip;
    }

    private static double pathLength(final Vec3 start, final List<Vec3> path) {
        Vec3 previous = start;
        double length = 0.0;
        for (final Vec3 point : path) {
            length += previous.distanceTo(point);
            previous = point;
        }
        return length;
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
        if (this.captureContactSegment <= 7) {
            return this.captureStartPosition;
        }
        if (this.captureContactSegment == 8) {
            return start.scale(oneMinusT * oneMinusT)
                    .add(secondLinkGrip.scale(2.0 * oneMinusT * t))
                    .add(supportGrip.scale(t * t));
        }

        return start.scale(oneMinusT * oneMinusT * oneMinusT)
                .add(tipGrip.scale(3.0 * oneMinusT * oneMinusT * t))
                .add(secondLinkGrip.scale(3.0 * oneMinusT * t * t))
                .add(supportGrip.scale(t * t * t));
    }

    private Vec3 getTerminalAttachmentFeetPosition(final TentacleEntity tentacle) {
        final AABB anchorBounds = this.captureBounds(tentacle);
        final Vec3 attachmentCenter = tentacle.simulation().getTerminalAttachmentWorldPosition(
                tentacle,
                anchorBounds == null ? this.target.getBoundingBox() : anchorBounds
        );
        return attachmentCenter.add(0.0, -this.target.getBbHeight() * 0.5, 0.0);
    }

    private boolean isCapturedMoveClear(final TentacleEntity tentacle, final Vec3 desiredFeet) {
        if (!this.isValidCaptureTarget(tentacle)) {
            return false;
        }
        final AABB currentBounds = this.captureBounds(tentacle);
        if (currentBounds == null) {
            return false;
        }
        final Vec3 currentCenter = this.target.getBoundingBox().getCenter();
        final Vec3 desiredCenter = desiredFeet.add(0.0, this.target.getBbHeight() * 0.5, 0.0);
        if (currentCenter.distanceToSqr(desiredCenter) <= 1.0E-8) {
            return true;
        }
        return TentaclePathfinder.hasEntityClearSegment(
                tentacle, currentCenter, desiredCenter, currentBounds
        );
    }

    private boolean isValidCaptureTarget(final TentacleEntity tentacle) {
        return this.target != null && this.target.isAlive() && !this.target.isRemoved()
                && this.target.level() == tentacle.level();
    }

    private void retryExtraction(
            final TentacleEntity tentacle,
            final long gameTime,
            final String reason,
            final int retryDelayTicks
    ) {
        this.extractionFailureCount++;
        if (this.extractionFailureCount >= MAX_EXTRACTION_FAILURES
                || this.extractionStartedTick != Long.MIN_VALUE
                && gameTime - this.extractionStartedTick >= MAX_EXTRACTION_DURATION_TICKS) {
            this.abortExtraction(tentacle, gameTime, reason);
            return;
        }

        if (this.extractionRequest != null) this.extractionRequest.cancel();
        this.extractionRequest = null;
        this.extractionPath = List.of();
        this.extractionPathIndex = 0;
        this.extractionGoalCenter = null;
        this.extractionLastProgressCenter = this.isValidCaptureTarget(tentacle)
                ? this.target.getBoundingBox().getCenter()
                : null;
        this.extractionLastProgressTick = gameTime;
        this.state = State.HOLDING;
        this.nextExtractionRetryTick = gameTime + retryDelayTicks;
        CreateKraken.LOGGER.warn(
                "[Create Kraken extraction] tentacle={} target={} result=REPLAN reason={} failures={}/{} retryTicks={}",
                tentacle.getUUID(),
                this.target == null ? "none" : this.target.getUUID(),
                reason,
                this.extractionFailureCount,
                MAX_EXTRACTION_FAILURES,
                retryDelayTicks
        );
    }

    private void abortExtraction(
            final TentacleEntity tentacle,
            final long gameTime,
            final String reason
    ) {
        if (this.target != null) {
            this.extractionRejectedTargetId = this.target.getUUID();
            this.extractionRetryAfterTick = gameTime + EXTRACTION_TARGET_COOLDOWN_TICKS;
        }
        CreateKraken.LOGGER.warn(
                "[Create Kraken extraction] tentacle={} target={} result=ABORTED action=RELEASE_WITHOUT_THROW reason={} elapsedTicks={}",
                tentacle.getUUID(),
                this.target == null ? "none" : this.target.getUUID(),
                reason,
                this.extractionStartedTick == Long.MIN_VALUE ? 0L : gameTime - this.extractionStartedTick
        );
        this.finishCaptureSequence(tentacle, true);
    }

    private void finishCaptureSequence(final TentacleEntity tentacle, final boolean clearTarget) {
        this.finishCaptureSequence(tentacle, clearTarget, false);
    }

    private void finishCaptureSequence(
            final TentacleEntity tentacle,
            final boolean clearTarget,
            final boolean deferRecovery
    ) {
        KrakenMind.releasePassage(tentacle);
        if (this.extractionRequest != null) this.extractionRequest.cancel();
        this.extractionRequest = null;
        if (this.captureClaimed && this.target != null) {
            TentacleCaptureManager.release(this.target, tentacle, Vec3.ZERO);
        }
        this.captureClaimed = false;
        this.releaseWrapBounds = null;
        this.captureStartPosition = null;
        this.captureContactSegment = TentacleSimulation.SEGMENT_COUNT - 1;
        this.liftedTargetPosition = null;
        this.captureWrapStartBounds = null;
        this.extractionPath = List.of();
        this.extractionPathIndex = 0;
        this.extractionGoalCenter = null;
        this.nextExtractionRetryTick = 0L;
        this.extractionStartedTick = Long.MIN_VALUE;
        this.extractionLastProgressTick = Long.MIN_VALUE;
        this.extractionLastProgressCenter = null;
        this.extractionFailureCount = 0;
        this.throwDirection = new Vec3(1.0, 0.0, 0.0);
        this.liftTargetFeetY = 0.0;
        this.backSwingDistance = 0.0;
        this.windupTipStartPosition = null;
        this.recoveryWrapStartProgress = 0.0;
        if (clearTarget || !this.isValidCaptureTarget(tentacle)) {
            if (this.target != null) {
                this.assignTarget(null);
            } else {
                this.targetLossRecoveryPending = true;
            }
        }
        this.capturePhaseStartTick = 0L;
        this.resetNavigation();
        if (this.target == null) {
            this.targetLossRecoveryPending = true;
            if (!deferRecovery) {
                this.tickTargetLossRecovery(tentacle);
            }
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
            KrakenMind.releasePassage(tentacle);
            this.resetNavigation();
            this.navigationTargetId = targetId;
        }

        final boolean targetMoved = this.lastPlannedTargetPosition != null
                && this.lastPlannedTargetPosition.distanceToSqr(targetPosition) > replanDistance * replanDistance;
        if (this.navigationRequest == null && targetMoved && tick >= this.nextTargetReplanTick) {
            KrakenMind.releasePassage(tentacle);
            this.navigationPath = List.of();
            this.navigationPathIndex = 0;
            this.navigationBlocked = false;
            this.nextBlockedRetryTick = tick;
            this.lastProgressTick = Long.MIN_VALUE;
        }

        if (!this.navigationPath.isEmpty()) {
            final List<Vec3> remainingPath = this.navigationPath.subList(
                    Math.min(this.navigationPathIndex, this.navigationPath.size()),
                    this.navigationPath.size()
            );
            if (!KrakenMind.tryReservePassage(tentacle, tipPosition, remainingPath)) {
                if (!this.navigationBlocked) {
                    CreateKraken.LOGGER.info(
                            "[Create Kraken teamwork] tentacle={} target={} result=WAITING_FOR_PASSAGE remainingWaypoints={}",
                            tentacle.getUUID(),
                            targetId,
                            remainingPath.size()
                    );
                }
                this.navigationBlocked = true;
                this.nextBlockedRetryTick = tick + BLOCKED_RETRY_TICKS;
                return new NavigationDecision(tipPosition, false, false, true);
            }
            this.navigationBlocked = false;

            final boolean directRoute = this.navigationPath.size() == 1;
            final Vec3 waypoint = directRoute ? targetPosition : this.navigationPath.get(this.navigationPathIndex);
            if (tick >= this.nextNavigationValidationTick) {
                this.nextNavigationValidationTick = tick + 2;
                if (!TentaclePathfinder.hasClearSegment(tentacle, tipPosition, waypoint)) {
                    KrakenMind.releasePassage(tentacle);
                    this.navigationPath = List.of();
                    this.navigationPathIndex = 0;
                    if (this.beginWallReapproach(tentacle)) {
                        return new NavigationDecision(tipPosition, false, false, true);
                    }
                    this.navigationBlocked = true;
                    this.nextBlockedRetryTick = tick + BLOCKED_RETRY_TICKS;
                    return new NavigationDecision(tipPosition, false, false, true);
                }
            }

            if (directRoute) {
                if (this.isStalled(tipPosition, waypoint, tick, averageLinkLength)) {
                    KrakenMind.releasePassage(tentacle);
                    this.navigationPath = List.of();
                    this.navigationPathIndex = 0;
                    this.navigationBlocked = false;
                    if (this.beginWallReapproach(tentacle)) {
                        return new NavigationDecision(tipPosition, false, false, true);
                    }
                    this.nextBlockedRetryTick = tick;
                } else {
                    KrakenMind.releasePassage(tentacle);
                    return new NavigationDecision(targetPosition, true, false, false);
                }
            } else if (tipPosition.distanceToSqr(waypoint) <= arrivalDistance * arrivalDistance) {
                this.recordIngressPoint(tipPosition);
                this.navigationPathIndex++;
                if (this.navigationPathIndex >= this.navigationPath.size()) {
                    KrakenMind.releasePassage(tentacle);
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
                KrakenMind.releasePassage(tentacle);
                this.navigationPath = List.of();
                this.navigationPathIndex = 0;
                this.navigationBlocked = false;
                if (this.beginWallReapproach(tentacle)) {
                    return new NavigationDecision(tipPosition, false, false, true);
                }
                this.nextBlockedRetryTick = tick;
            } else {
                return new NavigationDecision(waypoint, false, true, false);
            }
        }

        if (this.navigationBlocked && tick < this.nextBlockedRetryTick && this.navigationRequest == null) {
            return new NavigationDecision(tipPosition, false, false, true);
        }

        KrakenMind.releasePassage(tentacle);
        if (this.navigationRequest == null) {
            this.lastPlannedTargetPosition = targetPosition;
            this.nextTargetReplanTick = tick + TARGET_REPLAN_INTERVAL_TICKS;
            this.navigationRequestGoalPosition = targetPosition;
            this.navigationRequest = TentaclePathfinder.beginPathRequest(tentacle, tipPosition, targetPosition);
        }
        this.navigationRequest.advance();
        if (!this.navigationRequest.isDone()) {
            this.navigationBlocked = true;
            return new NavigationDecision(tipPosition, false, false, true);
        }

        List<Vec3> path = this.navigationRequest.result();
        this.navigationRequest = null;
        final Vec3 requestGoal = this.navigationRequestGoalPosition == null
                ? targetPosition
                : this.navigationRequestGoalPosition;
        this.navigationRequestGoalPosition = null;
        final boolean requestGoalStale = requestGoal.distanceToSqr(targetPosition)
                > replanDistance * replanDistance;
        if (requestGoalStale) {
            if (path == null || path.isEmpty()) {
                this.lastPlannedTargetPosition = requestGoal;
                this.nextTargetReplanTick = tick;
                this.navigationPath = List.of();
                this.navigationPathIndex = 0;
                this.navigationBlocked = false;
                this.nextBlockedRetryTick = tick;
                this.lastProgressTipPosition = null;
                this.lastProgressDistance = Double.POSITIVE_INFINITY;
                this.lastProgressTick = Long.MIN_VALUE;
                return new NavigationDecision(tipPosition, false, false, true);
            }

            final Vec3 finalLegStart = path.size() == 1 ? tipPosition : path.getLast();
            final double retargetedLength = path.size() == 1
                    ? tipPosition.distanceTo(targetPosition)
                    : pathLength(tipPosition, path) + finalLegStart.distanceTo(targetPosition);
            if (retargetedLength > tentacle.simulation().maximumReach() * 0.96) {
                return this.rejectUnvalidatedNavigationRoute(
                        tentacle, tipPosition, targetPosition, tick
                );
            }
            if (!TentaclePathfinder.hasClearSegment(tentacle, finalLegStart, targetPosition)) {
                this.lastPlannedTargetPosition = requestGoal;
                this.nextTargetReplanTick = tick;
                this.navigationPath = List.of();
                this.navigationPathIndex = 0;
                this.navigationBlocked = false;
                this.nextBlockedRetryTick = tick;
                this.lastProgressTipPosition = null;
                this.lastProgressDistance = Double.POSITIVE_INFINITY;
                this.lastProgressTick = Long.MIN_VALUE;
                return new NavigationDecision(tipPosition, false, false, true);
            }

            if (path.size() == 1) {
                path = List.of(targetPosition);
            } else {
                final List<Vec3> retargeted = new ArrayList<>(path);
                retargeted.add(targetPosition);
                path = List.copyOf(retargeted);
            }
        }

        this.lastPlannedTargetPosition = requestGoalStale ? targetPosition : requestGoal;
        this.nextTargetReplanTick = tick + TARGET_REPLAN_INTERVAL_TICKS;
        if (path == null || path.isEmpty()) {
            if (this.beginWallReapproach(tentacle)) {
                return new NavigationDecision(tipPosition, false, false, true);
            }
            this.navigationBlocked = true;
            this.nextBlockedRetryTick = tick + BLOCKED_RETRY_TICKS;
            return new NavigationDecision(tipPosition, false, false, true);
        }

        this.wallReapproachCount = 0;
        this.navigationPath = path;
        this.navigationPathIndex = 0;
        this.navigationBlocked = false;
        if (path.size() == 1) {
            KrakenMind.releasePassage(tentacle);
            if (!TentaclePathfinder.hasClearSegment(tentacle, tipPosition, targetPosition)) {
                return this.rejectUnvalidatedNavigationRoute(
                        tentacle, tipPosition, targetPosition, tick
                );
            }
            this.navigationBlocked = false;
            this.nextNavigationValidationTick = tick + 2;
            this.updateProgress(tipPosition, targetPosition, tick);
            return new NavigationDecision(targetPosition, true, false, false);
        }
        if (!KrakenMind.tryReservePassage(tentacle, tipPosition, path)) {
            this.navigationBlocked = true;
            this.nextBlockedRetryTick = tick + BLOCKED_RETRY_TICKS;
            CreateKraken.LOGGER.info(
                    "[Create Kraken teamwork] tentacle={} target={} result=WAITING_FOR_PASSAGE remainingWaypoints={}",
                    tentacle.getUUID(),
                    targetId,
                    path.size()
            );
            return new NavigationDecision(tipPosition, false, false, true);
        }

        if (!TentaclePathfinder.hasClearSegment(tentacle, tipPosition, path.getFirst())) {
            return this.rejectUnvalidatedNavigationRoute(
                    tentacle, tipPosition, targetPosition, tick
            );
        }
        this.nextNavigationValidationTick = tick + 2;
        this.recordIngressPoint(tipPosition);
        this.updateProgress(tipPosition, path.getFirst(), tick);
        return new NavigationDecision(path.getFirst(), false, true, false);
    }

    private NavigationDecision rejectUnvalidatedNavigationRoute(
            final TentacleEntity tentacle,
            final Vec3 tipPosition,
            final Vec3 targetPosition,
            final int tick
    ) {
        KrakenMind.releasePassage(tentacle);
        this.navigationPath = List.of();
        this.navigationPathIndex = 0;
        this.filteredNavigationGoal = null;
        this.navigationBlocked = true;
        this.nextBlockedRetryTick = tick + BLOCKED_RETRY_TICKS;
        this.lastPlannedTargetPosition = targetPosition;
        this.nextTargetReplanTick = tick + TARGET_REPLAN_INTERVAL_TICKS;
        this.lastProgressTipPosition = null;
        this.lastProgressDistance = Double.POSITIVE_INFINITY;
        this.lastProgressTick = Long.MIN_VALUE;
        return new NavigationDecision(tipPosition, false, false, true);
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

    private boolean hasCachedTargetPerception(
            final LivingEntity candidate,
            final long gameTime,
            final Vec3[] sensorPoints
    ) {
        if (candidate != this.target || this.targetPerceptionTick != gameTime
                || this.targetPerceptionTargetPosition == null
                || !this.targetPerceptionTargetPosition.equals(candidate.position())
                || Math.abs(this.targetPerceptionWidth - candidate.getBbWidth()) > 1.0E-6
                || Math.abs(this.targetPerceptionHeight - candidate.getBbHeight()) > 1.0E-6
                || this.targetPerceptionSensorPoints == null
                || this.targetPerceptionSensorPoints.length != sensorPoints.length) {
            return false;
        }
        for (int i = 0; i < sensorPoints.length; i++) {
            if (this.targetPerceptionSensorPoints[i].distanceToSqr(sensorPoints[i]) > 1.0E-8) {
                return false;
            }
        }
        return true;
    }

    private void rememberTargetPerception(
            final LivingEntity candidate,
            final long gameTime,
            final Vec3[] sensorPoints,
            final PerceptionEvaluation evaluation
    ) {
        if (!evaluation.cacheSafe()) {
            this.targetPerceptionTick = Long.MIN_VALUE;
            this.targetVisibleAtPerceptionTick = false;
            this.targetPerceptionAnchor = null;
            this.targetPerceptionDistance = Double.POSITIVE_INFINITY;
            this.targetPerceptionTargetPosition = null;
            this.targetPerceptionSensorPoints = null;
            return;
        }
        this.targetPerceptionTick = gameTime;
        this.targetVisibleAtPerceptionTick = evaluation.perception() != null;
        this.targetPerceptionAnchor = evaluation.perception() == null ? null : evaluation.perception().anchor();
        this.targetPerceptionDistance = evaluation.perception() == null
                ? Double.POSITIVE_INFINITY
                : evaluation.perception().distance();
        this.targetPerceptionTargetPosition = candidate.position();
        this.targetPerceptionWidth = candidate.getBbWidth();
        this.targetPerceptionHeight = candidate.getBbHeight();
        this.targetPerceptionSensorPoints = sensorPoints.clone();
    }

    private static PerceptionEvaluation findPerception(
            final TentacleEntity tentacle,
            final AABB targetBounds,
            final Vec3[] sensorPoints,
            final long deadlineNanos
    ) {
        final Vec3[][] aimPoints = new Vec3[sensorPoints.length][];
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;

        for (int sensorIndex = 0; sensorIndex < sensorPoints.length; sensorIndex++) {
            final Vec3 sensorPoint = sensorPoints[sensorIndex];
            aimPoints[sensorIndex] = targetAimPoints(targetBounds, sensorPoint);
            minX = Math.min(minX, sensorPoint.x);
            minY = Math.min(minY, sensorPoint.y);
            minZ = Math.min(minZ, sensorPoint.z);
            maxX = Math.max(maxX, sensorPoint.x);
            maxY = Math.max(maxY, sensorPoint.y);
            maxZ = Math.max(maxZ, sensorPoint.z);

            for (final Vec3 anchor : aimPoints[sensorIndex]) {
                minX = Math.min(minX, anchor.x);
                minY = Math.min(minY, anchor.y);
                minZ = Math.min(minZ, anchor.z);
                maxX = Math.max(maxX, anchor.x);
                maxY = Math.max(maxY, anchor.y);
                maxZ = Math.max(maxZ, anchor.z);
            }
        }

        final double clearance = 0.035;
        final AABB perceptionBounds = new AABB(
                minX - clearance,
                minY - clearance,
                minZ - clearance,
                maxX + clearance,
                maxY + clearance,
                maxZ + clearance
        );
        final SegmentCollisionRig.SubLevelSegmentQuery subLevelQuery =
                SegmentCollisionRig.instance().createSubLevelSegmentQuery(
                        tentacle,
                        perceptionBounds,
                        deadlineNanos
                );

        Perception nearest = null;
        for (int sensorIndex = 0; sensorIndex < sensorPoints.length; sensorIndex++) {
            final Vec3 sensorPoint = sensorPoints[sensorIndex];
            for (final Vec3 anchor : aimPoints[sensorIndex]) {
                if (System.nanoTime() - deadlineNanos >= 0L) {
                    return new PerceptionEvaluation(nearest, false);
                }
                if (nearest != null
                        && sensorPoint.distanceToSqr(anchor) >= nearest.distance() * nearest.distance()) {
                    continue;
                }
                if (!hasClearPath(tentacle, sensorPoint, anchor, subLevelQuery)) {
                    continue;
                }
                final double distance = sensorPoint.distanceTo(anchor);
                if (nearest == null || distance < nearest.distance()) {
                    nearest = new Perception(anchor, distance);
                }
            }
        }
        return new PerceptionEvaluation(
                nearest,
                !subLevelQuery.hasCandidates()
                        && !subLevelQuery.budgetExceeded()
                        && System.nanoTime() - deadlineNanos < 0L
        );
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
            final Vec3 end,
            final SegmentCollisionRig.SubLevelSegmentQuery subLevelQuery
    ) {
        if (start.distanceToSqr(end) < 1.0E-8) {
            return true;
        }
        return raycast(tentacle, start, end).getType() == HitResult.Type.MISS
                && subLevelQuery.isSegmentClear(start, end, 0.035);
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
        if (this.navigationRequest != null) this.navigationRequest.cancel();
        this.navigationRequest = null;
        this.navigationRequestGoalPosition = null;
        if (this.retreatRequest != null) this.retreatRequest.cancel();
        this.retreatRequest = null;
        this.filteredNavigationGoal = null;
        this.navigationTargetId = this.target == null ? null : this.target.getUUID();
        this.navigationPath = List.of();
        this.navigationPathIndex = 0;
        this.nextNavigationValidationTick = 0;
        this.lastPlannedTargetPosition = null;
        this.lastProgressTipPosition = null;
        this.lastProgressDistance = Double.POSITIVE_INFINITY;
        this.lastProgressTick = Long.MIN_VALUE;
        this.nextBlockedRetryTick = 0;
        this.nextTargetReplanTick = 0;
        this.navigationBlocked = false;
        this.wallReapproachCount = 0;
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
        RETURNING,
        SUPPORTING,
        EXTRACTING
    }

    private record Perception(Vec3 anchor, double distance) {
    }

    private record PerceptionEvaluation(Perception perception, boolean cacheSafe) {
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
