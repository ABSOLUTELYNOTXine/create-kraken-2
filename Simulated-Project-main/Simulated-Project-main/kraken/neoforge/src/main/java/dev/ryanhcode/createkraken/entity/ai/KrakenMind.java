package dev.ryanhcode.createkraken.entity.ai;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.TentacleCaptureManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

public final class KrakenMind {
    private static final long THINK_INTERVAL = 2L;
    private static final double TARGET_SWITCH_MARGIN = 0.80;
    private static final Map<Level, Map<UUID, KrakenMind>> MINDS = new WeakHashMap<>();

    private final UUID ownerId;
    private long lastThinkTick = Long.MIN_VALUE;

    private KrakenMind(final UUID ownerId) {
        this.ownerId = ownerId;
    }

    public static void updateLevel(
            final Level level,
            final Collection<TentacleEntity> loadedTentacles,
            final long gameTime
    ) {
        if (level.isClientSide) {
            return;
        }

        final Map<UUID, List<TentacleEntity>> groups = new HashMap<>();
        for (final TentacleEntity tentacle : loadedTentacles) {
            if (!tentacle.isRemoved() && tentacle.isAlive()) {
                groups.computeIfAbsent(tentacle.getKrakenOwnerId(), ignored -> new ArrayList<>()).add(tentacle);
            }
        }

        final Map<UUID, KrakenMind> levelMinds = MINDS.computeIfAbsent(level, ignored -> new HashMap<>());
        levelMinds.keySet().retainAll(groups.keySet());

        for (final Map.Entry<UUID, List<TentacleEntity>> group : groups.entrySet()) {
            final KrakenMind mind = levelMinds.computeIfAbsent(group.getKey(), KrakenMind::new);
            mind.think(group.getValue(), gameTime);
        }
    }

    private void think(final List<TentacleEntity> tentacles, final long gameTime) {
        if (this.lastThinkTick != Long.MIN_VALUE && gameTime - this.lastThinkTick < THINK_INTERVAL) {
            return;
        }
        this.lastThinkTick = gameTime;

        tentacles.sort(Comparator
                .comparingInt(TentacleEntity::getMountIndex)
                .thenComparing(tentacle -> tentacle.getUUID().toString()));

        final Level level = tentacles.getFirst().level();
        AABB sharedSearchBounds = null;
        for (final TentacleEntity tentacle : tentacles) {
            final AABB bounds = tentacle.getBoundingBox().inflate(tentacle.simulation().maximumReach() * 0.90);
            sharedSearchBounds = sharedSearchBounds == null ? bounds : sharedSearchBounds.minmax(bounds);
        }
        final List<LivingEntity> nearbyEntities = level.getEntitiesOfClass(
                LivingEntity.class,
                sharedSearchBounds,
                LivingEntity::isAlive
        );

        final Map<TentacleEntity, List<TentacleBrain.TargetCandidate>> candidateMap = new IdentityHashMap<>();
        for (final TentacleEntity tentacle : tentacles) {
            candidateMap.put(tentacle, tentacle.brain().findCandidates(tentacle, nearbyEntities));
        }

        final Set<UUID> reservedTargets = new HashSet<>();
        final Set<UUID> supportTargets = new HashSet<>();
        final Set<TentacleEntity> assignedTentacles = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        final Map<UUID, TentacleEntity> primaryForTarget = new HashMap<>();
        final Map<UUID, LivingEntity> primaryEntities = new HashMap<>();

        for (final TentacleEntity tentacle : tentacles) {
            final TentacleBrain brain = tentacle.brain();
            final UUID currentTargetId = brain.targetId();
            if (currentTargetId == null) {
                continue;
            }

            final LivingEntity currentTarget = brain.target();
            if (currentTarget == null || !currentTarget.isAlive() || currentTarget.isRemoved()) {
                if (brain.assignTarget(null)) {
                    this.logAssignment(tentacle, null, gameTime);
                }
                continue;
            }

            if (brain.isCaptureSequenceActive()) {
                assignedTentacles.add(tentacle);
                reservedTargets.add(currentTargetId);
                continue;
            }

            if (this.isTargetCoolingDown(tentacles, currentTargetId, gameTime)) {
                if (brain.assignTarget(null)) {
                    this.logAssignment(tentacle, null, gameTime);
                }
                continue;
            }

            if (brain.taskRole() == TentacleBrain.TaskRole.FLANK) {
                if (TentacleCaptureManager.isCaptured(currentTarget)
                        || brain.hasTargetMemory(gameTime)
                        || candidateMap.getOrDefault(tentacle, List.of()).stream()
                        .anyMatch(candidate -> candidate.target().getUUID().equals(currentTargetId))) {
                    assignedTentacles.add(tentacle);
                    supportTargets.add(currentTargetId);
                } else if (brain.assignTarget(null)) {
                    this.logAssignment(tentacle, null, gameTime);
                }
                continue;
            }

            if (TentacleCaptureManager.isCapturedBy(currentTarget, tentacle)) {
                reservedTargets.add(currentTargetId);
                assignedTentacles.add(tentacle);
                primaryForTarget.put(currentTargetId, tentacle);
                primaryEntities.put(currentTargetId, currentTarget);
                continue;
            }

            if (TentacleCaptureManager.isCaptured(currentTarget)) {
                if (brain.clearTargetBecauseAnotherTentacleCapturedIt()) {
                    this.logAssignment(tentacle, null, gameTime);
                }
                continue;
            }

            final List<TentacleBrain.TargetCandidate> candidates = candidateMap.getOrDefault(tentacle, List.of());
            final TentacleBrain.TargetCandidate currentCandidate = candidates.stream()
                    .filter(candidate -> candidate.target().getUUID().equals(currentTargetId))
                    .findFirst()
                    .orElse(null);
            final TentacleBrain.TargetCandidate bestCandidate = candidates.isEmpty() ? null : candidates.get(0);
            final boolean nearerAlternative = currentCandidate != null
                    && brain.canSwitchTarget(gameTime)
                    && bestCandidate != null
                    && !bestCandidate.target().getUUID().equals(currentTargetId)
                    && bestCandidate.score() + TARGET_SWITCH_MARGIN < currentCandidate.score();

            final boolean retainFromRecentMemory = currentCandidate == null && brain.hasTargetMemory(gameTime);
            if ((currentCandidate != null && !nearerAlternative || retainFromRecentMemory)
                    && reservedTargets.add(currentTargetId)) {
                assignedTentacles.add(tentacle);
                primaryForTarget.put(currentTargetId, tentacle);
                primaryEntities.put(currentTargetId, currentTarget);
            } else if (brain.assignTarget(null)) {
                this.logAssignment(tentacle, null, gameTime);
            }
        }

        final List<AssignmentCandidate> assignmentCandidates = new ArrayList<>();
        for (final TentacleEntity tentacle : tentacles) {
            if (assignedTentacles.contains(tentacle)) {
                continue;
            }

            for (final TentacleBrain.TargetCandidate candidate : candidateMap.getOrDefault(tentacle, List.of())) {
                if (!reservedTargets.contains(candidate.target().getUUID())
                        && !this.isTargetCoolingDown(tentacles, candidate.target().getUUID(), gameTime)) {
                    assignmentCandidates.add(new AssignmentCandidate(
                            tentacle,
                            candidate.target(),
                            candidate.score()
                    ));
                }
            }
        }

        assignmentCandidates.sort(Comparator
                .comparingDouble(AssignmentCandidate::score)
                .thenComparingInt(candidate -> candidate.tentacle().getMountIndex())
                .thenComparing(candidate -> candidate.target().getUUID().toString())
                .thenComparing(candidate -> candidate.tentacle().getUUID().toString()));

        for (final AssignmentCandidate candidate : assignmentCandidates) {
            final TentacleEntity tentacle = candidate.tentacle();
            final LivingEntity target = candidate.target();
            final UUID targetId = target.getUUID();
            if (assignedTentacles.contains(tentacle) || !reservedTargets.add(targetId)) {
                continue;
            }

            if (tentacle.brain().assignTarget(target)) {
                this.logAssignment(tentacle, target, gameTime);
            }
            assignedTentacles.add(tentacle);
            primaryForTarget.put(targetId, tentacle);
            primaryEntities.put(targetId, target);
        }

        for (final Map.Entry<UUID, TentacleEntity> primaryEntry : primaryForTarget.entrySet()) {
            final UUID targetId = primaryEntry.getKey();
            final LivingEntity target = primaryEntities.get(targetId);
            final TentacleEntity primary = primaryEntry.getValue();
            if (!(target instanceof net.minecraft.world.entity.player.Player)
                    || supportTargets.contains(targetId)
                    || TentacleCaptureManager.isCaptured(target)) {
                continue;
            }

            TentacleEntity bestSupport = null;
            double bestSupportScore = Double.POSITIVE_INFINITY;
            final Vec3 targetPosition = target.position();
            final Vec3 primaryDirection = new Vec3(
                    targetPosition.x - primary.getX(),
                    0.0,
                    targetPosition.z - primary.getZ()
            );

            for (final TentacleEntity candidateTentacle : tentacles) {
                if (candidateTentacle == primary || assignedTentacles.contains(candidateTentacle)) {
                    continue;
                }
                final TentacleBrain.TargetCandidate candidate = candidateMap
                        .getOrDefault(candidateTentacle, List.of()).stream()
                        .filter(value -> value.target().getUUID().equals(targetId))
                        .findFirst()
                        .orElse(null);
                if (candidate == null) {
                    continue;
                }

                final Vec3 supportDirection = new Vec3(
                        targetPosition.x - candidateTentacle.getX(),
                        0.0,
                        targetPosition.z - candidateTentacle.getZ()
                );
                double flankPenalty = 0.0;
                if (primaryDirection.lengthSqr() > 1.0E-5 && supportDirection.lengthSqr() > 1.0E-5) {
                    final double sideDot = primaryDirection.normalize().dot(supportDirection.normalize());
                    flankPenalty = (1.0 + sideDot) * 2.0;
                }
                final double score = candidate.score() + flankPenalty;
                if (score < bestSupportScore) {
                    bestSupportScore = score;
                    bestSupport = candidateTentacle;
                }
            }

            if (bestSupport != null
                    && bestSupport.brain().assignTarget(
                            target,
                            TentacleBrain.TaskRole.FLANK,
                            primary.position()
                    )) {
                this.logAssignment(bestSupport, target, gameTime);
                assignedTentacles.add(bestSupport);
                supportTargets.add(targetId);
            }
        }

        for (final TentacleEntity tentacle : tentacles) {
            if (!assignedTentacles.contains(tentacle) && tentacle.brain().targetId() != null) {
                if (tentacle.brain().assignTarget(null)) {
                    this.logAssignment(tentacle, null, gameTime);
                }
            }
        }
    }

    private boolean isTargetCoolingDown(
            final List<TentacleEntity> tentacles,
            final UUID targetId,
            final long gameTime
    ) {
        for (final TentacleEntity tentacle : tentacles) {
            if (tentacle.brain().isExtractionCoolingDown(targetId, gameTime)) {
                return true;
            }
        }
        return false;
    }

    private void logAssignment(final TentacleEntity tentacle, final LivingEntity target, final long gameTime) {
        final String task = target == null
                ? "IDLE"
                : tentacle.brain().taskRole() == TentacleBrain.TaskRole.FLANK
                ? "FLANK_PLAYER"
                : "CAPTURE_TARGET";
        CreateKraken.LOGGER.info(
                "[Create Kraken mind] owner={} mount={} tentacle={} task={} target={} gameTime={}",
                this.ownerId,
                tentacle.getMountIndex(),
                tentacle.getUUID(),
                task,
                target == null ? "none" : target.getUUID(),
                gameTime
        );
    }

    private record AssignmentCandidate(TentacleEntity tentacle, LivingEntity target, double score) {
    }
}
