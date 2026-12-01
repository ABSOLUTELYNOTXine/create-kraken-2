package dev.ryanhcode.createkraken.entity.ai;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.TentacleCaptureManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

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

        final Map<TentacleEntity, List<TentacleBrain.TargetCandidate>> candidateMap = new IdentityHashMap<>();
        final Set<UUID> reservedTargets = new HashSet<>();
        final Set<TentacleEntity> assignedTentacles = java.util.Collections.newSetFromMap(new IdentityHashMap<>());

        for (final TentacleEntity tentacle : tentacles) {
            final TentacleBrain brain = tentacle.brain();
            final List<TentacleBrain.TargetCandidate> candidates = brain.findCandidates(tentacle);
            candidateMap.put(tentacle, candidates);

            final UUID currentTargetId = brain.targetId();
            if (currentTargetId == null) {
                continue;
            }

            if (TentacleCaptureManager.isCapturedBy(brain.target(), tentacle)) {
                reservedTargets.add(currentTargetId);
                assignedTentacles.add(tentacle);
                continue;
            }
            if (TentacleCaptureManager.isCaptured(brain.target())) {
                if (brain.clearTargetBecauseAnotherTentacleCapturedIt()) {
                    this.logAssignment(tentacle, null, gameTime);
                }
                continue;
            }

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

            if (currentCandidate != null && !nearerAlternative && reservedTargets.add(currentTargetId)) {
                assignedTentacles.add(tentacle);
            } else {
                if (brain.assignTarget(null)) {
                    this.logAssignment(tentacle, null, gameTime);
                }
            }
        }

        final List<AssignmentCandidate> assignmentCandidates = new ArrayList<>();
        for (final TentacleEntity tentacle : tentacles) {
            if (assignedTentacles.contains(tentacle)) {
                continue;
            }

            for (final TentacleBrain.TargetCandidate candidate : candidateMap.getOrDefault(tentacle, List.of())) {
                if (!reservedTargets.contains(candidate.target().getUUID())) {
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
            final UUID targetId = candidate.target().getUUID();
            if (assignedTentacles.contains(tentacle) || !reservedTargets.add(targetId)) {
                continue;
            }

            if (tentacle.brain().assignTarget(candidate.target())) {
                this.logAssignment(tentacle, candidate.target(), gameTime);
            }
            assignedTentacles.add(tentacle);
        }

        for (final TentacleEntity tentacle : tentacles) {
            if (!assignedTentacles.contains(tentacle) && tentacle.brain().targetId() != null) {
                if (tentacle.brain().assignTarget(null)) {
                    this.logAssignment(tentacle, null, gameTime);
                }
            }
        }
    }

    private void logAssignment(final TentacleEntity tentacle, final LivingEntity target, final long gameTime) {
        CreateKraken.LOGGER.info(
                "[Create Kraken mind] owner={} mount={} tentacle={} task={} target={} gameTime={}",
                this.ownerId,
                tentacle.getMountIndex(),
                tentacle.getUUID(),
                target == null ? "IDLE" : "APPROACH_LIVING_TARGET",
                target == null ? "none" : target.getUUID(),
                gameTime
        );
    }

    private record AssignmentCandidate(TentacleEntity tentacle, LivingEntity target, double score) {
    }
}
