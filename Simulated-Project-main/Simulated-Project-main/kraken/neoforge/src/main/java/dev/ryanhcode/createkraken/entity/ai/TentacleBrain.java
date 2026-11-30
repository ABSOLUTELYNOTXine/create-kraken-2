package dev.ryanhcode.createkraken.entity.ai;

import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.TentacleSimulation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class TentacleBrain {
    private static final int MAX_CANDIDATES = 12;
    private static final double TARGET_RANGE_PADDING = 2.0;
    private static final double CONTACT_DISTANCE = 1.8;

    private State state = State.IDLE;
    private Mob target;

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

        final Vec3 desiredPosition = targetPosition(this.target);
        final double distanceToTarget = tentacle.simulation()
                .getTipWorldPosition(tentacle)
                .distanceTo(desiredPosition);
        this.state = distanceToTarget <= CONTACT_DISTANCE ? State.CONTACT : State.APPROACHING;
        return desiredPosition;
    }

    private static Vec3 targetPosition(final Mob target) {
        return target.position().add(0.0, target.getBbHeight() * 0.55, 0.0);
    }

    public enum State {
        IDLE,
        APPROACHING,
        CONTACT
    }

    public record TargetCandidate(Mob target, double score) {
    }
}
