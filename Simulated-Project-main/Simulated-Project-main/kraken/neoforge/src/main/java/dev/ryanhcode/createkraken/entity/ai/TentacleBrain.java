package dev.ryanhcode.createkraken.entity.ai;

import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.TentacleSimulation;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class TentacleBrain {
    private static final int MAX_CANDIDATES = 16;
    private static final int MIN_TARGET_COMMITMENT_TICKS = 30;
    private static final int INVESTIGATION_DURATION_TICKS = 60;
    private static final double INVESTIGATION_RADIUS_LINKS = 0.45;
    private static final int WRAP_DURATION_TICKS = 42;
    private static final int WRAP_HANDOFF_SETTLE_TICKS = 16;
    private static final int LIFT_DURATION_TICKS = 24;
    private static final int WINDUP_DURATION_TICKS = 8;
    private static final int THROW_DURATION_TICKS = 10;
    private static final int THROW_RELEASE_TICK = 8;
    private static final int RECOVERY_DURATION_TICKS = 16;
    private static final int TIP_FOLLOW_THROUGH_TICKS = 4;
    private static final double TIP_FOLLOW_THROUGH_DISTANCE = 1.5;
    private static final double SMALL_TENTACLE_MAX_TARGET_HEIGHT = 10.0;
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
    private UUID navigationTargetId;
    private Vec3 navigationWaypoint;
    private Vec3 lastPlannedTargetPosition;
    private Vec3 rejectedWaypoint;
    private long rejectedWaypointUntil;
    private Vec3 lastObservedTargetPosition;
    private Vec3 estimatedTargetVelocity = Vec3.ZERO;
    private double observedTargetWidth = 0.6;
    private double observedTargetHeight = 1.8;
    private long lastObservedTick = Long.MIN_VALUE;
    private long targetAssignedTick = Long.MIN_VALUE;
    private Vec3 investigationPosition;
    private long investigationStartTick = Long.MIN_VALUE;
    private long investigationUntilTick = Long.MIN_VALUE;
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
        final Level level = tentacle.level();
        final double averageLinkLength = averageLinkLength(tentacle);
        final double maxReach = tentacle.simulation().maximumReach() * 0.90;
        final AABB searchBounds = tentacle.getBoundingBox().inflate(maxReach);
        final Vec3 basePosition = tentacle.position();
        final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
        final Vec3[] sensorPoints = perceptionPoints(tentacle, tipPosition);
        final double maxReachSqr = maxReach * maxReach;
        final long gameTime = level.getGameTime();
        final List<TargetCandidate> candidates = new ArrayList<>();

        for (final LivingEntity living : level.getEntitiesOfClass(
                LivingEntity.class,
                searchBounds,
                LivingEntity::isAlive
        )) {
            if (living.isRemoved() || living.level() != level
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
        if (this.target == newTarget) {
            return false;
        }

        final LivingEntity previousTarget = this.target;
        final long gameTime = previousTarget != null
                ? previousTarget.level().getGameTime()
                : newTarget != null ? newTarget.level().getGameTime() : Long.MIN_VALUE;
        if (newTarget == null && previousTarget != null
                && previousTarget.isAlive() && !previousTarget.isRemoved()
                && this.lastObservedTargetPosition != null
                && this.lastObservedTick != Long.MIN_VALUE
                && gameTime - this.lastObservedTick <= MAX_TARGET_MEMORY_TICKS + 4L) {
            this.investigationPosition = this.lastObservedTargetPosition.add(
                    0.0,
                    this.observedTargetHeight * 0.40,
                    0.0
            );
            this.investigationStartTick = gameTime;
            this.investigationUntilTick = gameTime + INVESTIGATION_DURATION_TICKS;
        } else if (newTarget != null || previousTarget != null) {
            this.clearInvestigation();
        }

        this.target = newTarget;
        this.targetAssignedTick = newTarget == null ? Long.MIN_VALUE : newTarget.level().getGameTime();
        this.resetNavigation();
        this.lastObservedTargetPosition = newTarget == null ? null : newTarget.position();
        this.estimatedTargetVelocity = Vec3.ZERO;
        this.lastObservedTick = newTarget == null ? Long.MIN_VALUE : newTarget.level().getGameTime();
        this.nextSenseTick = Long.MIN_VALUE;
        this.observedTargetWidth = newTarget == null ? 0.6 : newTarget.getBbWidth();
        this.observedTargetHeight = newTarget == null ? 1.8 : newTarget.getBbHeight();
        this.state = newTarget != null
                ? State.APPROACHING
                : this.isInvestigating(gameTime) ? State.INVESTIGATING : State.SEARCHING;
        return true;
    }

    public void clearTarget() {
        this.assignTarget(null);
    }

    public boolean clearTargetBecauseAnotherTentacleCapturedIt() {
        if (this.target == null) {
            return false;
        }

        this.target = null;
        this.targetAssignedTick = Long.MIN_VALUE;
        this.resetNavigation();
        this.lastObservedTargetPosition = null;
        this.estimatedTargetVelocity = Vec3.ZERO;
        this.lastObservedTick = Long.MIN_VALUE;
        this.nextSenseTick = Long.MIN_VALUE;
        this.observedTargetWidth = 0.6;
        this.observedTargetHeight = 1.8;
        this.clearInvestigation();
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

    public Vec3 investigationPosition(final long gameTime) {
        return this.isInvestigating(gameTime) ? this.investigationPosition : null;
    }

    public Vec3 facingFocusPosition(final TentacleEntity tentacle) {
        final long gameTime = tentacle.level().getGameTime();
        if (this.target != null && this.target.isAlive() && !this.target.isRemoved()
                && this.target.level() == tentacle.level()
                && this.hasRecentTargetMemory(gameTime)) {
            final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
            return this.rememberedTargetAnchor(tipPosition, gameTime, 0.0);
        }
        return this.investigationPosition(gameTime);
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
        if (this.target == null) {
            return this.isInvestigating(tentacle.level().getGameTime()) ? 0.045 : 0.022;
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
        if (this.isCaptureSequence()) return this.tickCaptureSequence(tentacle);
        final long gameTime = tentacle.level().getGameTime();
        if (this.target == null || this.target.isRemoved() || !this.target.isAlive()
                || this.target.level() != tentacle.level()
                || this.target instanceof Player player && player.isSpectator()) {
            this.clearTarget();
            this.state = this.isInvestigating(gameTime) ? State.INVESTIGATING : State.SEARCHING;
            return this.smoothGoal(tentacle, this.searchGoal(tentacle));
        }
        final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
        boolean targetVisible = false;
        if (gameTime >= this.nextSenseTick) {
            this.nextSenseTick = gameTime + SENSE_INTERVAL_TICKS;
            final Perception perception = findPerception(
                    tentacle,
                    this.target.getBoundingBox(),
                    perceptionPoints(tentacle, tipPosition)
            );
            targetVisible = perception != null;
            if (targetVisible) this.observeTarget(this.target, gameTime);
        }
        if (!this.hasRecentTargetMemory(gameTime)) {
            this.clearTarget();
            this.state = this.isInvestigating(gameTime) ? State.INVESTIGATING : State.SEARCHING;
            return this.smoothGoal(tentacle, this.searchGoal(tentacle));
        }
        final Vec3 targetAnchor = this.rememberedTargetAnchor(
                tipPosition,
                gameTime,
                targetVisible ? TARGET_LEAD_TICKS : 0.0
        );
        if (SegmentCollisionRig.instance().touchesTipSegment(
                tentacle,
                this.target.getBoundingBox()
        )) {
            this.beginWrapping(tentacle, gameTime);
            return tipPosition;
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
        final double modelScaleFactor = tentacle.getModelScale() / 0.5;
        final double maximumFootHeight = SMALL_TENTACLE_MAX_TARGET_HEIGHT * modelScaleFactor;
        final double safeReach = tentacle.simulation().maximumReachBeforeTerminalWrap()
                * PRE_WRAP_REACH_SAFETY_FACTOR;
        final AABB targetBounds = this.target.getBoundingBox();
        final Vec3 targetCenter = targetBounds.getCenter();
        final double horizontalDistance = Math.hypot(
                targetCenter.x - tentacle.getX(),
                targetCenter.z - tentacle.getZ()
        );
        final double maximumCenterHeight = Math.sqrt(Math.max(
                0.0,
                safeReach * safeReach - horizontalDistance * horizontalDistance
        ));
        final double maximumFootY = tentacle.getY() + Math.min(
                maximumFootHeight,
                maximumCenterHeight - this.target.getBbHeight() * 0.5
        );
        this.liftHeight = Math.max(0.0, maximumFootY - this.target.getY());
        this.liftedTargetPosition = null;
        this.backSwingDistance = averageLinkLength(tentacle) * 3.0;

        this.state = State.WRAPPING;
        this.capturePhaseStartTick = gameTime;
        this.filteredNavigationGoal = null;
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
        if (clearTarget) this.target = null;
        this.state = State.SEARCHING;
        this.capturePhaseStartTick = 0L;
        this.holdDurationTicks = 0L;
        this.resetNavigation();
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
            this.estimatedTargetVelocity = this.estimatedTargetVelocity.lerp(measuredVelocity, 0.65);
        } else {
            this.estimatedTargetVelocity = Vec3.ZERO;
        }

        this.lastObservedTargetPosition = observedPosition;
        this.observedTargetWidth = living.getBbWidth();
        this.observedTargetHeight = living.getBbHeight();
        this.lastObservedTick = gameTime;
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
        final long age = this.lastObservedTick == Long.MIN_VALUE
                ? MAX_TARGET_MEMORY_TICKS
                : Math.max(0L, gameTime - this.lastObservedTick);
        final double predictionTicks = Math.min(3.0, age + visibleLeadTicks);
        final Vec3 prediction = this.lastObservedTargetPosition.add(
                this.estimatedTargetVelocity.scale(predictionTicks)
        );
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

        if (!targetId.equals(this.navigationTargetId)) {
            this.resetNavigation();
            this.navigationTargetId = targetId;
        }

        final boolean targetMoved = this.lastPlannedTargetPosition != null
                && this.lastPlannedTargetPosition.distanceToSqr(targetPosition) > replanDistance * replanDistance;
        if (targetMoved) {
            this.navigationWaypoint = null;
            this.navigationBlocked = false;
            this.nextBlockedRetryTick = tick;
            this.lastProgressTick = Long.MIN_VALUE;
        }

        if (this.navigationWaypoint != null && hasClearPath(tentacle, tipPosition, targetPosition)) {
            this.navigationWaypoint = null;
            this.navigationBlocked = false;
            this.nextBlockedRetryTick = tick;
            this.lastProgressTick = Long.MIN_VALUE;
        }

        if (this.navigationWaypoint != null) {
            final double arrivalDistance = Math.max(0.12, averageLinkLength * 0.12);
            if (tipPosition.distanceToSqr(this.navigationWaypoint) <= arrivalDistance * arrivalDistance) {
                this.navigationWaypoint = null;
                this.nextBlockedRetryTick = tick;
            } else if (hasClearPath(tentacle, tipPosition, this.navigationWaypoint)) {
                if (this.isStalled(tipPosition, this.navigationWaypoint, tick, averageLinkLength)) {
                    this.rejectWaypoint(tick);
                    this.navigationWaypoint = null;
                    this.nextBlockedRetryTick = tick;
                } else {
                    return new NavigationDecision(this.navigationWaypoint, false, true, false);
                }
            } else {
                this.rejectWaypoint(tick);
                this.navigationWaypoint = null;
                this.nextBlockedRetryTick = tick;
            }
        }

        if (this.navigationBlocked && tick < this.nextBlockedRetryTick) {
            return new NavigationDecision(tipPosition, false, false, true);
        }

        final BlockPos contactObstacle = this.findNearestContactBlock(tentacle, tipPosition);
        if (contactObstacle != null
                && this.isStalled(tipPosition, targetPosition, tick, averageLinkLength)) {
            final Vec3 contactDetour = this.chooseDetourWaypoint(
                    tentacle,
                    tipPosition,
                    targetPosition,
                    contactObstacle
            );
            if (contactDetour != null) {
                this.navigationWaypoint = contactDetour;
                this.navigationBlocked = false;
                this.lastPlannedTargetPosition = targetPosition;
                return new NavigationDecision(contactDetour, false, true, false);
            }
            this.navigationBlocked = true;
            this.nextBlockedRetryTick = tick + BLOCKED_RETRY_TICKS;
            this.lastPlannedTargetPosition = targetPosition;
            return new NavigationDecision(tipPosition, false, false, true);
        }

        final BlockHitResult directHit = raycast(tentacle, tipPosition, targetPosition);
        if (directHit.getType() == HitResult.Type.MISS) {
            this.navigationBlocked = false;
            this.lastPlannedTargetPosition = targetPosition;
            this.updateProgress(tipPosition, targetPosition, tick);
            return new NavigationDecision(targetPosition, true, false, false);
        }

        final Vec3 waypoint = this.chooseDetourWaypoint(
                tentacle,
                tipPosition,
                targetPosition,
                directHit.getBlockPos()
        );
        this.lastPlannedTargetPosition = targetPosition;
        this.nextBlockedRetryTick = tick + BLOCKED_RETRY_TICKS;

        if (waypoint == null) {
            this.navigationWaypoint = null;
            this.navigationBlocked = true;
            return new NavigationDecision(tipPosition, false, false, true);
        }

        this.navigationWaypoint = waypoint;
        this.navigationBlocked = false;
        this.updateProgress(tipPosition, waypoint, tick);
        return new NavigationDecision(waypoint, false, true, false);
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

    private void rejectWaypoint(final int tick) {
        if (this.navigationWaypoint != null) {
            this.rejectedWaypoint = this.navigationWaypoint;
            this.rejectedWaypointUntil = tick + 40L;
        }
        this.lastProgressTick = Long.MIN_VALUE;
    }

    private BlockPos findNearestContactBlock(final TentacleEntity tentacle, final Vec3 tipPosition) {
        return tentacle.collisionSnapshot().blockContacts().stream()
                .map(contact -> contact.blockPos())
                .distinct()
                .min(Comparator.comparingDouble(position -> position.getCenter().distanceToSqr(tipPosition)))
                .orElse(null);
    }

    private Vec3 chooseDetourWaypoint(
            final TentacleEntity tentacle,
            final Vec3 tipPosition,
            final Vec3 targetPosition,
            final BlockPos obstaclePosition
    ) {
        final Level level = tentacle.level();
        final VoxelShape collisionShape = level.getBlockState(obstaclePosition)
                .getCollisionShape(level, obstaclePosition);
        if (collisionShape.isEmpty()) {
            return null;
        }

        final AABB obstacleBounds = collisionShape.bounds().move(obstaclePosition);
        final Vec3 obstacleCenter = obstacleBounds.getCenter();
        final double averageLinkLength = averageLinkLength(tentacle);
        final double clearance = Math.max(0.06, Math.min(0.25, averageLinkLength * 0.07));
        final double halfX = obstacleBounds.getXsize() * 0.5 + clearance;
        final double halfY = obstacleBounds.getYsize() * 0.5 + clearance;
        final double halfZ = obstacleBounds.getZsize() * 0.5 + clearance;
        final double maximumReachSqr = tentacle.simulation().maximumReach()
                * tentacle.simulation().maximumReach();
        final double currentTargetDistance = tipPosition.distanceTo(targetPosition);
        final Vec3 basePosition = tentacle.position();
        final Vec3 incomingDirection = currentTipDirection(tentacle);
        Vec3 bestWaypoint = null;
        double bestScore = Double.POSITIVE_INFINITY;

        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    if (x == 0 && y == 0 && z == 0) {
                        continue;
                    }

                    final Vec3 candidate = obstacleCenter.add(
                            x * halfX,
                            y * halfY,
                            z * halfZ
                    );
                    if (basePosition.distanceToSqr(candidate) > maximumReachSqr
                            || candidate.distanceTo(targetPosition) > currentTargetDistance + averageLinkLength * 0.85
                            || !hasClearPath(tentacle, tipPosition, candidate)) {
                        continue;
                    }

                    final Vec3 firstLeg = candidate.subtract(tipPosition);
                    final Vec3 secondLeg = targetPosition.subtract(candidate);
                    final double firstLength = firstLeg.length();
                    final double secondLength = secondLeg.length();
                    if (firstLength < 1.0E-5 || secondLength < 1.0E-5) {
                        continue;
                    }

                    final Vec3 firstDirection = firstLeg.scale(1.0 / firstLength);
                    final Vec3 secondDirection = secondLeg.scale(1.0 / secondLength);
                    final double incomingTurn = incomingDirection.lengthSqr() < 1.0E-6
                            ? 0.0
                            : 1.0 - clampDot(incomingDirection.dot(firstDirection));
                    final double waypointTurn = 1.0 - clampDot(firstDirection.dot(secondDirection));
                    final boolean targetVisible = hasClearPath(tentacle, candidate, targetPosition);
                    final double visibilityPenalty = targetVisible ? 0.0 : averageLinkLength * 1.5;
                    final double turnPenalty = averageLinkLength
                            * (incomingTurn * 0.30 + waypointTurn * 0.60);
                    final double rejectedPenalty = this.rejectedWaypoint != null
                            && tentacle.tickCount <= this.rejectedWaypointUntil
                            && candidate.distanceToSqr(this.rejectedWaypoint) < averageLinkLength * averageLinkLength
                            ? averageLinkLength * 2.2
                            : 0.0;
                    final double score = firstLength + secondLength + visibilityPenalty
                            + turnPenalty + rejectedPenalty;

                    if (score < bestScore) {
                        bestScore = score;
                        bestWaypoint = candidate;
                    }
                }
            }
        }

        return bestWaypoint;
    }

    private Vec3 searchGoal(final TentacleEntity tentacle) {
        final double averageLinkLength = averageLinkLength(tentacle);
        final long seed = tentacle.getUUID().getLeastSignificantBits();
        final double phase = ((seed >>> 16) & 0xFFFFL) / 65535.0 * Math.PI * 2.0;
        final long gameTime = tentacle.level().getGameTime();
        if (this.isInvestigating(gameTime)) {
            final double investigationAge = gameTime - this.investigationStartTick;
            final double sweep = investigationAge * 0.105 + phase;
            final Vec3 localOffset = new Vec3(
                    Math.cos(sweep) * averageLinkLength * INVESTIGATION_RADIUS_LINKS,
                    Math.sin(sweep * 0.71 + phase) * averageLinkLength * 0.16,
                    Math.sin(sweep * 0.93 + phase) * averageLinkLength * 0.36
            );
            final Vec3 goal = this.investigationPosition.add(localOffset);
            final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
            final BlockHitResult obstruction = raycast(tentacle, tipPosition, goal);
            if (obstruction.getType() == HitResult.Type.MISS) {
                return goal;
            }

            final Vec3 detour = this.chooseDetourWaypoint(
                    tentacle,
                    tipPosition,
                    goal,
                    obstruction.getBlockPos()
            );
            return detour == null ? tipPosition : detour;
        }

        final double sweep = gameTime * 0.015 + phase;
        final Vec3 localOffset = new Vec3(
                Math.sin(sweep) * averageLinkLength * 0.55,
                Math.sin(sweep * 0.57 + phase * 1.31) * averageLinkLength * 0.18,
                Math.cos(sweep * 0.79 + phase) * averageLinkLength * 0.42
        );
        return tentacle.simulation().getRestTipWorldPosition(tentacle, localOffset);
    }

    private boolean isInvestigating(final long gameTime) {
        if (this.investigationPosition == null) {
            return false;
        }
        if (gameTime <= this.investigationUntilTick) {
            return true;
        }

        this.clearInvestigation();
        if (this.target == null && this.state == State.INVESTIGATING) {
            this.state = State.SEARCHING;
        }
        return false;
    }

    private void clearInvestigation() {
        this.investigationPosition = null;
        this.investigationStartTick = Long.MIN_VALUE;
        this.investigationUntilTick = Long.MIN_VALUE;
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
            final Vec3 anchor = bodyAimPoint(targetBounds, sensorPoint);
            if (!hasClearPath(tentacle, sensorPoint, anchor)) {
                continue;
            }

            final double distance = sensorPoint.distanceTo(anchor);
            if (nearest == null || distance < nearest.distance()) {
                nearest = new Perception(anchor, distance);
            }
        }
        return nearest;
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
        return raycast(tentacle, start, end).getType() == HitResult.Type.MISS;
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

    private static Vec3 currentTipDirection(final TentacleEntity tentacle) {
        final Vec3 previousNode = tentacle.simulation().getNode(
                TentacleSimulation.SEGMENT_COUNT - 1,
                1.0F
        );
        final Vec3 tipNode = tentacle.simulation().getNode(TentacleSimulation.SEGMENT_COUNT, 1.0F);
        final Vec3 localDirection = tipNode.subtract(previousNode);
        if (localDirection.lengthSqr() < 1.0E-8) {
            return Vec3.ZERO;
        }

        final double yaw = Math.toRadians(-tentacle.getYRot());
        final double cosine = Math.cos(yaw);
        final double sine = Math.sin(yaw);
        return new Vec3(
                localDirection.x * cosine + localDirection.z * sine,
                localDirection.y,
                -localDirection.x * sine + localDirection.z * cosine
        ).normalize();
    }

    private void resetNavigation() {
        this.filteredNavigationGoal = null;
        this.navigationTargetId = this.target == null ? null : this.target.getUUID();
        this.navigationWaypoint = null;
        this.lastPlannedTargetPosition = null;
        this.rejectedWaypoint = null;
        this.rejectedWaypointUntil = 0L;
        this.lastProgressTipPosition = null;
        this.lastProgressDistance = Double.POSITIVE_INFINITY;
        this.lastProgressTick = Long.MIN_VALUE;
        this.nextBlockedRetryTick = 0;
        this.navigationBlocked = false;
    }

    private static double averageLinkLength(final TentacleEntity tentacle) {
        return tentacle.simulation().maximumReach() / TentacleSimulation.SEGMENT_COUNT;
    }

    private static double clampDot(final double value) {
        return Math.max(-1.0, Math.min(1.0, value));
    }

    public enum State {
        SEARCHING,
        INVESTIGATING,
        APPROACHING,
        NAVIGATING,
        BLOCKED,
        CONTACT,
        WRAPPING,
        LIFTING,
        HOLDING,
        WINDUP,
        THROWING,
        RECOVERING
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
