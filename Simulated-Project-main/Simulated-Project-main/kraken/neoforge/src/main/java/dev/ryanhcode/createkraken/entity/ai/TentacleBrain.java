package dev.ryanhcode.createkraken.entity.ai;

import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.TentacleSimulation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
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
    private static final int MAX_CANDIDATES = 12;
    private static final int BLOCKED_RETRY_TICKS = 6;
    private static final double TARGET_RANGE_PADDING = 2.0;
    private static final double CONTACT_DISTANCE = 1.8;
    private static final double TARGET_REPLAN_DISTANCE_SCALE = 0.35;

    private State state = State.IDLE;
    private Mob target;
    private UUID navigationTargetId;
    private Vec3 navigationWaypoint;
    private Vec3 lastPlannedTargetPosition;
    private int nextBlockedRetryTick;
    private boolean navigationBlocked;

    public List<TargetCandidate> findCandidates(final TentacleEntity tentacle) {
        final Level level = tentacle.level();
        final double maxReach = TentacleSimulation.maximumReach() + TARGET_RANGE_PADDING;
        final AABB searchBounds = tentacle.getBoundingBox().inflate(maxReach);
        final Vec3 basePosition = tentacle.position();
        final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
        final double maxReachSqr = maxReach * maxReach;
        final List<TargetCandidate> candidates = new ArrayList<>();

        for (final Mob mob : level.getEntitiesOfClass(Mob.class, searchBounds, Mob::isAlive)) {
            if (mob.isRemoved() || mob.level() != level) {
                continue;
            }

            final Vec3 targetPosition = targetPosition(mob);
            if (basePosition.distanceToSqr(targetPosition) > maxReachSqr) {
                continue;
            }

            final double tipDistance = tipPosition.distanceTo(targetPosition);
            final double baseDistance = basePosition.distanceTo(targetPosition);
            candidates.add(new TargetCandidate(mob, tipDistance + baseDistance * 0.05));
        }

        candidates.sort(Comparator.comparingDouble(TargetCandidate::score)
                .thenComparing(candidate -> candidate.target().getUUID().toString()));
        if (candidates.size() > MAX_CANDIDATES) {
            return List.copyOf(candidates.subList(0, MAX_CANDIDATES));
        }
        return List.copyOf(candidates);
    }

    public boolean assignTarget(final Mob newTarget) {
        if (this.target == newTarget) {
            return false;
        }

        this.target = newTarget;
        this.resetNavigation();
        this.state = newTarget == null ? State.IDLE : State.APPROACHING;
        return true;
    }

    public void clearTarget() {
        this.assignTarget(null);
    }

    public UUID targetId() {
        return this.target == null ? null : this.target.getUUID();
    }

    public Mob target() {
        return this.target;
    }

    public State state() {
        return this.state;
    }

    public Vec3 desiredTipPosition(final TentacleEntity tentacle) {
        if (this.target == null || this.target.isRemoved() || !this.target.isAlive()
                || this.target.level() != tentacle.level()) {
            this.clearTarget();
            return null;
        }

        final Vec3 targetPosition = targetPosition(this.target);
        final NavigationDecision navigation = this.navigate(tentacle, targetPosition);
        final double distanceToTarget = tentacle.simulation()
                .getTipWorldPosition(tentacle)
                .distanceTo(targetPosition);

        if (navigation.directPathClear() && distanceToTarget <= CONTACT_DISTANCE) {
            this.state = State.CONTACT;
        } else if (navigation.blocked()) {
            this.state = State.BLOCKED;
        } else if (navigation.usingWaypoint()) {
            this.state = State.NAVIGATING;
        } else {
            this.state = State.APPROACHING;
        }

        return navigation.goal();
    }

    private NavigationDecision navigate(final TentacleEntity tentacle, final Vec3 targetPosition) {
        final Vec3 tipPosition = tentacle.simulation().getTipWorldPosition(tentacle);
        final int tick = tentacle.tickCount;
        final UUID targetId = this.target.getUUID();
        final double averageLinkLength = TentacleSimulation.maximumReach()
                / TentacleSimulation.SEGMENT_COUNT;
        final double replanDistance = Math.max(0.2, averageLinkLength * TARGET_REPLAN_DISTANCE_SCALE);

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
        }

        if (this.navigationWaypoint != null) {
            final double arrivalDistance = Math.max(0.2, averageLinkLength * 0.12);
            if (tipPosition.distanceToSqr(this.navigationWaypoint) <= arrivalDistance * arrivalDistance) {
                this.navigationWaypoint = null;
                this.nextBlockedRetryTick = tick;
            } else if (hasClearPath(tentacle, tipPosition, this.navigationWaypoint)) {
                return new NavigationDecision(this.navigationWaypoint, false, true, false);
            } else {
                this.navigationWaypoint = null;
                this.nextBlockedRetryTick = tick;
            }
        }

        if (this.navigationBlocked && tick < this.nextBlockedRetryTick) {
            return new NavigationDecision(tipPosition, false, false, true);
        }

        final BlockHitResult directHit = raycast(tentacle, tipPosition, targetPosition);
        if (directHit.getType() == HitResult.Type.MISS) {
            this.navigationBlocked = false;
            this.lastPlannedTargetPosition = targetPosition;
            return new NavigationDecision(targetPosition, true, false, false);
        }

        final Vec3 waypoint = this.chooseDetourWaypoint(tentacle, tipPosition, targetPosition, directHit);
        this.lastPlannedTargetPosition = targetPosition;
        this.nextBlockedRetryTick = tick + BLOCKED_RETRY_TICKS;

        if (waypoint == null) {
            this.navigationWaypoint = null;
            this.navigationBlocked = true;
            return new NavigationDecision(tipPosition, false, false, true);
        }

        this.navigationWaypoint = waypoint;
        this.navigationBlocked = false;
        return new NavigationDecision(waypoint, false, true, false);
    }

    private Vec3 chooseDetourWaypoint(
            final TentacleEntity tentacle,
            final Vec3 tipPosition,
            final Vec3 targetPosition,
            final BlockHitResult obstruction
    ) {
        final Level level = tentacle.level();
        final BlockPos obstaclePosition = obstruction.getBlockPos();
        final VoxelShape collisionShape = level.getBlockState(obstaclePosition)
                .getCollisionShape(level, obstaclePosition);
        if (collisionShape.isEmpty()) {
            return null;
        }

        final AABB obstacleBounds = collisionShape.bounds().move(obstaclePosition);
        final Vec3 obstacleCenter = obstacleBounds.getCenter();
        final double averageLinkLength = TentacleSimulation.maximumReach()
                / TentacleSimulation.SEGMENT_COUNT;
        final double clearance = Math.max(0.08, Math.min(0.35, averageLinkLength * 0.07));
        final double halfX = obstacleBounds.getXsize() * 0.5 + clearance;
        final double halfY = obstacleBounds.getYsize() * 0.5 + clearance;
        final double halfZ = obstacleBounds.getZsize() * 0.5 + clearance;
        final double maximumReachSqr = TentacleSimulation.maximumReach()
                * TentacleSimulation.maximumReach();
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
                    final double score = firstLength + secondLength + visibilityPenalty + turnPenalty;

                    if (score < bestScore) {
                        bestScore = score;
                        bestWaypoint = candidate;
                    }
                }
            }
        }

        return bestWaypoint;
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
        this.navigationTargetId = this.target == null ? null : this.target.getUUID();
        this.navigationWaypoint = null;
        this.lastPlannedTargetPosition = null;
        this.nextBlockedRetryTick = 0;
        this.navigationBlocked = false;
    }

    private static double clampDot(final double value) {
        return Math.max(-1.0, Math.min(1.0, value));
    }

    private static Vec3 targetPosition(final Mob target) {
        return target.position().add(0.0, target.getBbHeight() * 0.55, 0.0);
    }

    public enum State {
        IDLE,
        APPROACHING,
        NAVIGATING,
        BLOCKED,
        CONTACT
    }

    public record TargetCandidate(Mob target, double score) {
    }

    private record NavigationDecision(
            Vec3 goal,
            boolean directPathClear,
            boolean usingWaypoint,
            boolean blocked
    ) {
    }
}
