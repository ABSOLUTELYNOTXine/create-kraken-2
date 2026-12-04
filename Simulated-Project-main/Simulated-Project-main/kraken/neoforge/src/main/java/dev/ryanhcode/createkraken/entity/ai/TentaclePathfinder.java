package dev.ryanhcode.createkraken.entity.ai;

import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.TentaclePhysicsHandler;
import dev.ryanhcode.createkraken.entity.TentacleSimulation;
import dev.ryanhcode.createkraken.entity.hitbox.AccurateHitbox;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentHitboxGroup;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class TentaclePathfinder {
    private static final double GRID_STEP = 0.5;
    private static final double SEARCH_MARGIN = 8.0;
    private static final int MAX_EXPANSIONS = 4_096;
    private static final int MAX_SMOOTHING_SEGMENT_CHECKS = 4_096;
    private static final int MAX_SEARCH_BLOCKS = 96_000;
    private static final int MAX_OBSTACLE_SHAPES = 16_384;
    private static final int MAX_DYNAMIC_TENTACLE_SHAPES = 512;
    private static final int MAX_INLINE_QUERY_BLOCKS = 4_096;
    private static final long MAX_INLINE_QUERY_NANOS = 1_500_000L;
    private static final int MAX_ASYNC_QUERY_BLOCKS_PER_TICK = 1_024;
    private static final long MAX_ASYNC_QUERY_NANOS_PER_TICK = 750_000L;
    private static final double REACH_SAFETY = 0.96;
    private static final int[][] NEIGHBORS = createNeighbors();
    private static final ThreadPoolExecutor PATHFINDER_EXECUTOR = new ThreadPoolExecutor(
            1,
            1,
            0L,
            TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(16),
            runnable -> {
                final Thread thread = new Thread(runnable, "CreateKraken-Pathfinder");
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.AbortPolicy()
    );

    private TentaclePathfinder() {
    }

    public static PathRequest beginPathRequest(
            final TentacleEntity tentacle,
            final Vec3 start,
            final Vec3 goal
    ) {
        final SweepProfile sweepProfile = createSweepProfile(tentacle);
        final Vec3 clearance = sweepProfile.maximumClearance();
        final Vec3 directClearance = sweepProfile.clearance(start, goal);
        final double maximumReach = tentacle.simulation().maximumReach() * REACH_SAFETY;
        final Vec3 basePosition = tentacle.position();
        if (basePosition.distanceToSqr(goal) > maximumReach * maximumReach) {
            return PathRequest.completed(
                    tentacle, start, goal, basePosition, clearance, maximumReach, null, 0L
            );
        }

        final long directStartedNanos = System.nanoTime();
        final PathQuery directQuery = PathQuery.create(
                tentacle,
                localSegmentBounds(start, goal, clearance),
                clearance
        );
        if (directQuery != null && directQuery.isClear(start, goal, directClearance, true)) {
            return PathRequest.completed(
                    tentacle,
                    start,
                    goal,
                    basePosition,
                    clearance,
                    maximumReach,
                    List.of(goal),
                    (System.nanoTime() - directStartedNanos) / 1_000L
            );
        }

        final PathQueryBuilder builder = new PathQueryBuilder(
                tentacle,
                searchBounds(start, goal, clearance),
                clearance,
                true
        );
        return new PathRequest(
                tentacle,
                builder,
                start,
                goal,
                basePosition,
                clearance,
                sweepProfile,
                maximumReach
        );
    }

    public static EntityPathRequest beginBestEntityPathRequest(
            final TentacleEntity tentacle,
            final Vec3 startCenter,
            final List<Vec3> goalCenters,
            final AABB movingBounds,
            final double horizontalRoom,
            final double verticalRoom,
            final int maximumSearches
    ) {
        if (goalCenters.isEmpty() || maximumSearches <= 0) {
            return null;
        }
        final Vec3 halfExtents = new Vec3(
                movingBounds.getXsize() * 0.5,
                movingBounds.getYsize() * 0.5,
                movingBounds.getZsize() * 0.5
        );
        final Vec3 destinationClearance = new Vec3(
                halfExtents.x + horizontalRoom,
                halfExtents.y + verticalRoom,
                halfExtents.z + horizontalRoom
        );
        AABB snapshotBounds = null;
        for (final Vec3 goal : goalCenters) {
            final AABB candidateBounds = searchBounds(startCenter, goal, destinationClearance);
            snapshotBounds = snapshotBounds == null ? candidateBounds : snapshotBounds.minmax(candidateBounds);
        }
        final PathQueryBuilder builder = new PathQueryBuilder(
                tentacle,
                snapshotBounds,
                destinationClearance,
                true
        );
        return new EntityPathRequest(
                tentacle,
                builder,
                startCenter,
                tentacle.position(),
                List.copyOf(goalCenters),
                halfExtents,
                destinationClearance,
                tentacle.simulation().maximumReachBeforeTerminalWrap() * 0.95,
                maximumSearches
        );
    }

    public static boolean hasEntityClearSegment(
            final TentacleEntity tentacle,
            final Vec3 startCenter,
            final Vec3 endCenter,
            final AABB movingBounds
    ) {
        final Vec3 halfExtents = new Vec3(
                movingBounds.getXsize() * 0.5,
                movingBounds.getYsize() * 0.5,
                movingBounds.getZsize() * 0.5
        );
        final PathQuery query = PathQuery.create(
                tentacle,
                localSegmentBounds(startCenter, endCenter, halfExtents),
                halfExtents
        );
        return query != null && query.isClear(startCenter, endCenter, halfExtents);
    }

    public static boolean isEntitySpaceClear(
            final TentacleEntity tentacle,
            final Vec3 center,
            final AABB movingBounds,
            final double horizontalRoom,
            final double verticalRoom
    ) {
        final Vec3 clearance = new Vec3(
                movingBounds.getXsize() * 0.5 + horizontalRoom,
                movingBounds.getYsize() * 0.5 + verticalRoom,
                movingBounds.getZsize() * 0.5 + horizontalRoom
        );
        final PathQuery query = PathQuery.create(
                tentacle,
                localSegmentBounds(center, center, clearance),
                clearance
        );
        return query != null && query.isClear(center, center, clearance);
    }

    public static boolean isEntityInOpenSpace(
            final TentacleEntity tentacle,
            final Vec3 center,
            final AABB movingBounds
    ) {
        return assessEntityOpenSpace(tentacle, center, movingBounds).open();
    }

    public static OpenSpaceAssessment assessEntityOpenSpace(
            final TentacleEntity tentacle,
            final Vec3 center,
            final AABB movingBounds
    ) {
        return assessEntityOpenSpace(tentacle, center, movingBounds, 4.0);
    }

    public static OpenSpaceAssessment assessEntityOpenSpace(
            final TentacleEntity tentacle,
            final Vec3 center,
            final AABB movingBounds,
            final double requestedVerticalProbeDistance
    ) {
        final long deadlineNanos = System.nanoTime() + MAX_INLINE_QUERY_NANOS;
        final Vec3 halfExtents = new Vec3(
                movingBounds.getXsize() * 0.5,
                movingBounds.getYsize() * 0.5,
                movingBounds.getZsize() * 0.5
        );
        final double horizontalProbeDistance = 4.0;
        final double verticalProbeDistance = Math.max(4.0, requestedVerticalProbeDistance);
        final AABB probeBounds = new AABB(
                center.x - horizontalProbeDistance - halfExtents.x,
                center.y - verticalProbeDistance - halfExtents.y,
                center.z - horizontalProbeDistance - halfExtents.z,
                center.x + horizontalProbeDistance + halfExtents.x,
                center.y + verticalProbeDistance + halfExtents.y,
                center.z + horizontalProbeDistance + halfExtents.z
        );
        // Include peer-arm BODY OBBs. A direct lift must not be declared open
        // when another articulated chain occupies the captured body's lift corridor.
        final PathQuery query = PathQuery.create(tentacle, probeBounds, halfExtents);
        if (query == null || System.nanoTime() - deadlineNanos >= 0L) {
            return new OpenSpaceAssessment(false, 0, false, false);
        }

        final double diagonal = Math.sqrt(0.5);
        final Vec3[] horizontalDirections = {
                new Vec3(1.0, 0.0, 0.0),
                new Vec3(-1.0, 0.0, 0.0),
                new Vec3(0.0, 0.0, 1.0),
                new Vec3(0.0, 0.0, -1.0),
                new Vec3(diagonal, 0.0, diagonal),
                new Vec3(-diagonal, 0.0, diagonal),
                new Vec3(diagonal, 0.0, -diagonal),
                new Vec3(-diagonal, 0.0, -diagonal)
        };
        int clearHorizontal = 0;
        for (final Vec3 direction : horizontalDirections) {
            if (System.nanoTime() - deadlineNanos >= 0L) {
                return new OpenSpaceAssessment(false, clearHorizontal, false, false);
            }
            if (query.isClear(center, center.add(direction.scale(horizontalProbeDistance)), halfExtents)) {
                clearHorizontal++;
            }
        }
        if (System.nanoTime() - deadlineNanos >= 0L) {
            return new OpenSpaceAssessment(false, clearHorizontal, false, false);
        }
        final boolean clearAbove = query.isClear(
                center,
                center.add(0.0, verticalProbeDistance, 0.0),
                halfExtents
        );
        if (System.nanoTime() - deadlineNanos >= 0L) {
            return new OpenSpaceAssessment(false, clearHorizontal, false, false);
        }
        final boolean open = clearHorizontal >= 7 || clearHorizontal >= 5 && clearAbove;
        return new OpenSpaceAssessment(open, clearHorizontal, clearAbove, true);
    }

    public record OpenSpaceAssessment(
            boolean open,
            int clearHorizontal,
            boolean clearAbove,
            boolean queryAvailable
    ) {
    }

    public static ThrowStroke findClearThrowStroke(
            final TentacleEntity tentacle,
            final Vec3 targetCenter,
            final AABB movingBounds,
            final Vec3 preferredDirection,
            final double[] backSwingDistances
    ) {
        final long deadlineNanos = System.nanoTime() + MAX_INLINE_QUERY_NANOS;
        final Vec3 halfExtents = new Vec3(
                movingBounds.getXsize() * 0.5,
                movingBounds.getYsize() * 0.5,
                movingBounds.getZsize() * 0.5
        );
        double maximumSwing = 0.0;
        for (final double distance : backSwingDistances) {
            maximumSwing = Math.max(maximumSwing, distance);
        }
        if (maximumSwing <= 1.0E-4) {
            return null;
        }
        final double padding = maximumSwing + 0.75;
        final AABB queryBounds = new AABB(
                targetCenter.x - padding - halfExtents.x,
                targetCenter.y - padding - halfExtents.y,
                targetCenter.z - padding - halfExtents.z,
                targetCenter.x + padding + halfExtents.x,
                targetCenter.y + padding + halfExtents.y,
                targetCenter.z + padding + halfExtents.z
        );
        final PathQuery query = PathQuery.create(tentacle, queryBounds, halfExtents);
        if (query == null || System.nanoTime() - deadlineNanos >= 0L) {
            return null;
        }

        final double diagonal = Math.sqrt(0.5);
        final Vec3[] candidates = {
                preferredDirection.normalize(),
                new Vec3(1.0, 0.0, 0.0),
                new Vec3(-1.0, 0.0, 0.0),
                new Vec3(0.0, 0.0, 1.0),
                new Vec3(0.0, 0.0, -1.0),
                new Vec3(diagonal, 0.0, diagonal),
                new Vec3(-diagonal, 0.0, diagonal),
                new Vec3(diagonal, 0.0, -diagonal),
                new Vec3(-diagonal, 0.0, -diagonal)
        };
        ThrowStroke best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (final double backSwing : backSwingDistances) {
            for (final Vec3 rawDirection : candidates) {
                if (System.nanoTime() - deadlineNanos >= 0L) {
                    return best;
                }
                final Vec3 direction = new Vec3(rawDirection.x, 0.0, rawDirection.z).normalize();
                final Vec3 backCenter = targetCenter.subtract(direction.scale(backSwing));
                final Vec3 releaseCenter = targetCenter.add(direction.scale(0.65));
                if (!query.isClear(backCenter, backCenter, halfExtents)) {
                    continue;
                }
                if (System.nanoTime() - deadlineNanos >= 0L) {
                    return best;
                }
                if (!query.isClear(targetCenter, backCenter, halfExtents)) {
                    continue;
                }
                if (System.nanoTime() - deadlineNanos >= 0L) {
                    return best;
                }
                if (!query.isClear(targetCenter, releaseCenter, halfExtents)) {
                    continue;
                }
                if (System.nanoTime() - deadlineNanos >= 0L) {
                    return best;
                }
                final double score = direction.dot(preferredDirection.normalize()) * 10.0
                        + backSwing / maximumSwing;
                if (score > bestScore) {
                    bestScore = score;
                    best = new ThrowStroke(direction, backSwing);
                }
            }
            if (best != null && best.backSwingDistance() >= backSwing) {
                break;
            }
        }
        return best;
    }

    private static PathSearchResult computePathInQuery(
            final PathQuery query,
            final Vec3 base,
            final Vec3 start,
            final Vec3 goal,
            final Vec3 clearance,
            final SweepProfile sweepProfile,
            final double maximumReach
    ) {
        final long startedNanos = System.nanoTime();
        if (Thread.currentThread().isInterrupted() || base.distanceToSqr(goal) > maximumReach * maximumReach) {
            return new PathSearchResult(
                    null, 0, 0, false, 0L,
                    query.worldBlockRejections(), query.peerTentacleRejections(), query.subLevelRejections()
            );
        }

        final PathNode startNode = toNode(start);
        final PathNode goalNode = toNode(goal);
        final Vec3 directClearance = sweepProfile == null
                ? clearance
                : sweepProfile.clearance(start, goal);
        final boolean directClear = query.isClear(start, goal, directClearance, true);
        if (startNode.equals(goalNode) || directClear) {
            return new PathSearchResult(
                    directClear ? List.of(goal) : null,
                    0,
                    1,
                    directClear,
                    (System.nanoTime() - startedNanos) / 1_000L,
                    query.worldBlockRejections(),
                    query.peerTentacleRejections(),
                    query.subLevelRejections()
            );
        }

        final int minX = ceilGrid(Math.min(start.x, goal.x) - SEARCH_MARGIN - clearance.x);
        final int minY = ceilGrid(Math.min(start.y, goal.y) - SEARCH_MARGIN - clearance.y);
        final int minZ = ceilGrid(Math.min(start.z, goal.z) - SEARCH_MARGIN - clearance.z);
        final int maxX = floorGrid(Math.max(start.x, goal.x) + SEARCH_MARGIN + clearance.x);
        final int maxY = floorGrid(Math.max(start.y, goal.y) + SEARCH_MARGIN + clearance.y);
        final int maxZ = floorGrid(Math.max(start.z, goal.z) + SEARCH_MARGIN + clearance.z);

        final Map<PathNode, Double> costs = new HashMap<>();
        final Map<PathNode, PathNode> previous = new HashMap<>();
        final Map<EdgeKey, Boolean> edgeClearance = new HashMap<>();
        final Set<PathNode> closed = new HashSet<>();
        final PriorityQueue<OpenNode> open = new PriorityQueue<>(
                Comparator.comparingDouble(OpenNode::estimatedTotal)
                        .thenComparingDouble(OpenNode::cost)
        );

        costs.put(startNode, 0.0);
        open.add(new OpenNode(startNode, heuristic(start, goal), 0.0));
        int expansions = 0;
        int edgeChecks = 0;
        boolean found = false;

        while (!open.isEmpty() && expansions < MAX_EXPANSIONS) {
            if ((expansions & 31) == 0 && Thread.currentThread().isInterrupted()) {
                return new PathSearchResult(
                        null, expansions, edgeChecks, false,
                        (System.nanoTime() - startedNanos) / 1_000L,
                        query.worldBlockRejections(), query.peerTentacleRejections(), query.subLevelRejections()
                );
            }
            final OpenNode currentEntry = open.poll();
            final PathNode current = currentEntry.node();
            final double currentCost = costs.getOrDefault(current, Double.POSITIVE_INFINITY);
            if (currentEntry.cost() > currentCost + 1.0E-6 || !closed.add(current)) {
                continue;
            }
            expansions++;

            if (current.equals(goalNode)) {
                found = true;
                break;
            }

            final Vec3 currentPosition = current.equals(startNode) ? start : toWorld(current);
            for (final int[] direction : NEIGHBORS) {
                final PathNode next = new PathNode(
                        current.x() + direction[0],
                        current.y() + direction[1],
                        current.z() + direction[2]
                );
                if (next.x() < minX || next.x() > maxX
                        || next.y() < minY || next.y() > maxY
                        || next.z() < minZ || next.z() > maxZ
                        || closed.contains(next)) {
                    continue;
                }

                final Vec3 nextPosition = next.equals(goalNode) ? goal : toWorld(next);
                final double stepCost = currentPosition.distanceTo(nextPosition);
                final double tentativeCost = currentCost + stepCost;
                if (tentativeCost > maximumReach
                        || tentativeCost + 1.0E-6 >= costs.getOrDefault(next, Double.POSITIVE_INFINITY)) {
                    continue;
                }

                edgeChecks++;
                if (!edgeClearance.computeIfAbsent(
                        EdgeKey.of(current, next),
                        ignored -> {
                            final Vec3 edgePadding = sweepProfile == null
                                    ? clearance
                                    : sweepProfile.clearance(currentPosition, nextPosition);
                            return query.isClear(
                                    currentPosition,
                                    nextPosition,
                                    edgePadding,
                                    current.equals(startNode)
                            );
                        }
                )) {
                    continue;
                }

                previous.put(next, current);
                costs.put(next, tentativeCost);
                open.add(new OpenNode(
                        next,
                        tentativeCost + heuristic(nextPosition, goal),
                        tentativeCost
                ));
            }
        }

        if (!found) {
            return new PathSearchResult(
                    null, expansions, edgeChecks, false,
                    (System.nanoTime() - startedNanos) / 1_000L,
                    query.worldBlockRejections(), query.peerTentacleRejections(), query.subLevelRejections()
            );
        }

        final List<PathNode> nodes = reconstructPath(previous, startNode, goalNode);
        final List<Vec3> path = nodes.size() < 2
                ? List.of(goal)
                : smoothPath(query, start, nodes, goal, clearance, sweepProfile);
        return new PathSearchResult(
                path,
                expansions,
                edgeChecks,
                false,
                (System.nanoTime() - startedNanos) / 1_000L,
                query.worldBlockRejections(),
                query.peerTentacleRejections(),
                query.subLevelRejections()
        );
    }

    private static EntityPathResult computeBestEntityPath(
            final PathQuery query,
            final Vec3 startCenter,
            final Vec3 basePosition,
            final List<Vec3> goalCenters,
            final Vec3 halfExtents,
            final Vec3 destinationClearance,
            final double maximumReach,
            final int maximumSearches
    ) {
        EntityPathResult best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        int pathSearches = 0;
        for (final Vec3 goal : goalCenters) {
            if (pathSearches >= maximumSearches) {
                break;
            }
            if (!query.isClear(goal, goal, destinationClearance)) {
                continue;
            }
            pathSearches++;
            final PathSearchResult pathResult = computePathInQuery(
                    query,
                    basePosition,
                    startCenter,
                    goal,
                    halfExtents,
                    null,
                    maximumReach
            );
            final List<Vec3> path = pathResult.path();
            if (path == null || path.isEmpty()) {
                continue;
            }
            final double routeLength = pathLength(startCenter, path);
            final double score = startCenter.distanceTo(goal) - routeLength * 0.15;
            if (score > bestScore) {
                bestScore = score;
                best = new EntityPathResult(goal, path, routeLength, pathSearches);
            }
        }
        return best == null ? null
                : new EntityPathResult(best.destination(), best.path(), best.routeLength(), pathSearches);
    }

    public static boolean hasClearSegment(
            final TentacleEntity tentacle,
            final Vec3 start,
            final Vec3 end
    ) {
        final SweepProfile sweepProfile = createSweepProfile(tentacle);
        final Vec3 clearance = sweepProfile.maximumClearance();
        final PathQuery query = PathQuery.create(
                tentacle,
                localSegmentBounds(start, end, clearance),
                clearance
        );
        return query != null && query.isClear(start, end, sweepProfile.clearance(start, end));
    }

    private static AABB localSegmentBounds(
            final Vec3 start,
            final Vec3 end,
            final Vec3 clearance
    ) {
        final double margin = 0.25;
        return new AABB(
                Math.min(start.x, end.x) - clearance.x - margin,
                Math.min(start.y, end.y) - clearance.y - margin,
                Math.min(start.z, end.z) - clearance.z - margin,
                Math.max(start.x, end.x) + clearance.x + margin,
                Math.max(start.y, end.y) + clearance.y + margin,
                Math.max(start.z, end.z) + clearance.z + margin
        );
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

    private static AABB searchBounds(final Vec3 start, final Vec3 goal, final Vec3 clearance) {
        return new AABB(
                Math.min(start.x, goal.x) - SEARCH_MARGIN - clearance.x,
                Math.min(start.y, goal.y) - SEARCH_MARGIN - clearance.y,
                Math.min(start.z, goal.z) - SEARCH_MARGIN - clearance.z,
                Math.max(start.x, goal.x) + SEARCH_MARGIN + clearance.x,
                Math.max(start.y, goal.y) + SEARCH_MARGIN + clearance.y,
                Math.max(start.z, goal.z) + SEARCH_MARGIN + clearance.z
        );
    }

    private static List<Vec3> smoothPath(
            final PathQuery query,
            final Vec3 exactStart,
            final List<PathNode> nodes,
            final Vec3 exactGoal,
            final Vec3 clearance,
            final SweepProfile sweepProfile
    ) {
        final List<Vec3> candidates = new ArrayList<>(nodes.size());
        for (int i = 1; i < nodes.size() - 1; i++) {
            candidates.add(toWorld(nodes.get(i)));
        }
        candidates.add(exactGoal);

        final List<Vec3> result = new ArrayList<>();
        Vec3 current = exactStart;
        int currentIndex = 0;
        int segmentChecks = 0;
        boolean allowStartOverlap = true;
        while (currentIndex < candidates.size()) {
            if (Thread.currentThread().isInterrupted()) {
                return null;
            }
            int furthestVisible = -1;
            for (int candidateIndex = candidates.size() - 1; candidateIndex >= currentIndex; candidateIndex--) {
                if (++segmentChecks > MAX_SMOOTHING_SEGMENT_CHECKS) {
                    result.addAll(candidates.subList(currentIndex, candidates.size()));
                    return List.copyOf(result);
                }
                if (Thread.currentThread().isInterrupted()) {
                    return null;
                }
                final Vec3 candidate = candidates.get(candidateIndex);
                final Vec3 segmentClearance = sweepProfile == null
                        ? clearance
                        : sweepProfile.clearance(current, candidate);
                if (query.isClear(current, candidate, segmentClearance, allowStartOverlap)) {
                    furthestVisible = candidateIndex;
                    break;
                }
            }
            if (furthestVisible < 0) {
                return null;
            }

            final Vec3 next = candidates.get(furthestVisible);
            result.add(next);
            current = next;
            currentIndex = furthestVisible + 1;
            allowStartOverlap = false;
        }
        return List.copyOf(result);
    }

    private static List<PathNode> reconstructPath(
            final Map<PathNode, PathNode> previous,
            final PathNode start,
            final PathNode goal
    ) {
        final List<PathNode> reversed = new ArrayList<>();
        PathNode current = goal;
        reversed.add(current);
        while (!current.equals(start)) {
            current = previous.get(current);
            if (current == null) {
                return List.of();
            }
            reversed.add(current);
        }
        final List<PathNode> result = new ArrayList<>(reversed.size());
        for (int i = reversed.size() - 1; i >= 0; i--) {
            result.add(reversed.get(i));
        }
        return result;
    }

    private static SweepProfile createSweepProfile(final TentacleEntity tentacle) {
        final Vec3 crossSection = sweptChainCrossSectionHalfExtents(tentacle);
        final Quaternionf segmentRotation = new Quaternionf(
                tentacle.simulation().getSegmentPose(TentacleSimulation.SEGMENT_COUNT - 1, 1.0F).rotation()
        );
        final Quaternionf orientation = tentacle.getSimulationRotation().mul(segmentRotation).normalize();
        final Vec3 restDirection = tentacle.simulation().getRestDirection(
                TentacleSimulation.SEGMENT_COUNT - 1
        );
        final Vector3f longitudinal = new Vector3f(
                (float) restDirection.x, (float) restDirection.y, (float) restDirection.z
        );
        orientation.transform(longitudinal);
        longitudinal.normalize();

        final Vector3f crossX = orientation.transform(new Vector3f(1.0F, 0.0F, 0.0F));
        final Vector3f crossZ = orientation.transform(new Vector3f(0.0F, 0.0F, 1.0F));
        return new SweepProfile(
                new Vec3(longitudinal.x, longitudinal.y, longitudinal.z),
                new Vec3(crossX.x, crossX.y, crossX.z),
                new Vec3(crossZ.x, crossZ.y, crossZ.z),
                crossSection.x,
                crossSection.z
        );
    }

    private static Vec3 sweptChainCrossSectionHalfExtents(final TentacleEntity tentacle) {
        final float scale = tentacle.getModelScale();
        double halfX = 0.12;
        double halfZ = 0.12;
        for (final SegmentHitboxGroup group : SegmentCollisionRig.instance().groups()) {
            for (final AccurateHitbox part : group.parts()) {
                halfX = Math.max(
                        halfX,
                        Math.max(Math.abs(part.min().x), Math.abs(part.max().x)) * scale / 16.0
                );
                halfZ = Math.max(
                        halfZ,
                        Math.max(Math.abs(part.min().z), Math.abs(part.max().z)) * scale / 16.0
                );
            }
        }
        return new Vec3(halfX, 0.0, halfZ);
    }

    private static int[][] createNeighbors() {
        final List<int[]> directions = new ArrayList<>(26);
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    if (x == 0 && y == 0 && z == 0) {
                        continue;
                    }
                    directions.add(new int[]{x, y, z});
                }
            }
        }
        return directions.toArray(int[][]::new);
    }

    private static PathNode toNode(final Vec3 position) {
        return new PathNode(
                nearestGrid(position.x),
                nearestGrid(position.y),
                nearestGrid(position.z)
        );
    }

    private static Vec3 toWorld(final PathNode node) {
        return new Vec3(
                node.x() * GRID_STEP,
                node.y() * GRID_STEP,
                node.z() * GRID_STEP
        );
    }

    private static int nearestGrid(final double coordinate) {
        return (int) Math.round(coordinate / GRID_STEP);
    }

    private static int floorGrid(final double coordinate) {
        return (int) Math.floor(coordinate / GRID_STEP);
    }

    private static int ceilGrid(final double coordinate) {
        return (int) Math.ceil(coordinate / GRID_STEP);
    }

    private static double heuristic(final Vec3 position, final Vec3 goal) {
        return position.distanceTo(goal);
    }

    private record PathSearchResult(
            List<Vec3> path,
            int expansions,
            int edgeChecks,
            boolean directRoute,
            long computeMicros,
            int worldBlockRejections,
            int peerTentacleRejections,
            int subLevelRejections
    ) {
    }

    private record PathNode(int x, int y, int z) {
    }

    private record EdgeKey(PathNode first, PathNode second) {
        private static EdgeKey of(final PathNode first, final PathNode second) {
            return new EdgeKey(first, second);
        }
    }

    private record SweepProfile(
            Vec3 longitudinal,
            Vec3 crossX,
            Vec3 crossZ,
            double halfX,
            double halfZ
    ) {
        private Vec3 clearance(final Vec3 start, final Vec3 end) {
            final Vector3f xAxis = new Vector3f(
                    (float) this.crossX.x, (float) this.crossX.y, (float) this.crossX.z
            );
            final Vector3f zAxis = new Vector3f(
                    (float) this.crossZ.x, (float) this.crossZ.y, (float) this.crossZ.z
            );
            final Vec3 travel = end.subtract(start);
            if (travel.lengthSqr() >= 1.0E-8) {
                final Vector3f longitudinalAxis = new Vector3f(
                        (float) this.longitudinal.x,
                        (float) this.longitudinal.y,
                        (float) this.longitudinal.z
                ).normalize();
                final Vector3f travelDirection = new Vector3f(
                        (float) travel.x, (float) travel.y, (float) travel.z
                ).normalize();
                final Quaternionf alignment = new Quaternionf().rotationTo(
                        longitudinalAxis, travelDirection
                );
                alignment.transform(xAxis);
                alignment.transform(zAxis);
            }

            final double margin = 0.05;
            return new Vec3(
                    Math.abs(xAxis.x) * this.halfX + Math.abs(zAxis.x) * this.halfZ + margin,
                    Math.abs(xAxis.y) * this.halfX + Math.abs(zAxis.y) * this.halfZ + margin,
                    Math.abs(xAxis.z) * this.halfX + Math.abs(zAxis.z) * this.halfZ + margin
            );
        }

        private Vec3 maximumClearance() {
            final double radius = Math.hypot(this.halfX, this.halfZ) + 0.05;
            return new Vec3(radius, radius, radius);
        }
    }

    private record OpenNode(PathNode node, double estimatedTotal, double cost) {
    }

    public record ThrowStroke(Vec3 direction, double backSwingDistance) {
    }

    public record EntityPathResult(
            Vec3 destination,
            List<Vec3> path,
            double routeLength,
            int pathSearches
    ) {
    }

    public abstract static class AsyncQueryRequest<T> {
        private PathQueryBuilder builder;
        private PathQuery query;
        private Future<T> future;
        private T result;
        private boolean complete;
        private boolean cancelled;
        private int snapshotTicks;
        private long snapshotCells;
        private final long startedNanos = System.nanoTime();
        private final java.util.UUID tentacleId;

        private AsyncQueryRequest(final TentacleEntity tentacle, final PathQueryBuilder builder) {
            this.tentacleId = tentacle == null ? null : tentacle.getUUID();
            this.builder = builder;
            this.complete = builder == null;
        }

        public final void advance() {
            if (this.complete || this.cancelled) {
                return;
            }

            if (this.builder != null) {
                this.snapshotTicks++;
                this.builder.advance(
                        MAX_ASYNC_QUERY_BLOCKS_PER_TICK,
                        MAX_ASYNC_QUERY_NANOS_PER_TICK
                );
                if (this.builder.isDone()) {
                    this.snapshotCells = this.builder.cellsVisited();
                    this.query = this.builder.build();
                    this.builder = null;
                    if (this.query == null) {
                        this.complete = true;
                        this.onComplete(null);
                        return;
                    }
                }
            }

            if (this.query != null && this.future == null) {
                final PathQuery immutableQuery = this.query;
                try {
                    this.future = PATHFINDER_EXECUTOR.submit(() -> this.compute(immutableQuery));
                } catch (final RejectedExecutionException ignored) {
                    return;
                }
            }

            if (this.future != null && this.future.isDone()) {
                T completedResult = null;
                try {
                    completedResult = this.future.get();
                } catch (final InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } catch (final ExecutionException exception) {
                    CreateKraken.LOGGER.error(
                            "Create Kraken background path search failed for tentacle {}",
                            this.tentacleId,
                            exception.getCause()
                    );
                }
                this.result = completedResult;
                this.query = null;
                this.future = null;
                this.complete = true;
                this.onComplete(completedResult);
            }
        }

        protected abstract T compute(PathQuery query);

        protected void onComplete(final T result) {
        }

        public final boolean isDone() {
            return this.complete;
        }

        protected final T completedValue() {
            return this.complete ? this.result : null;
        }

        protected final void completeWith(final T completedResult) {
            this.result = completedResult;
            this.complete = true;
            this.builder = null;
            this.query = null;
        }

        protected final java.util.UUID tentacleId() {
            return this.tentacleId;
        }

        protected final long snapshotCells() {
            return this.snapshotCells;
        }

        protected final int snapshotTicks() {
            return this.snapshotTicks;
        }

        protected final long totalElapsedMicros() {
            return (System.nanoTime() - this.startedNanos) / 1_000L;
        }

        public final void cancel() {
            this.cancelled = true;
            this.complete = true;
            if (this.future != null) {
                this.future.cancel(true);
                if (this.future instanceof Runnable queuedTask) {
                    PATHFINDER_EXECUTOR.remove(queuedTask);
                }
            }
            this.future = null;
            this.builder = null;
            this.query = null;
            this.result = null;
        }
    }

    public static final class PathRequest extends AsyncQueryRequest<PathSearchResult> {
        private final Vec3 start;
        private final Vec3 goal;
        private final Vec3 base;
        private final Vec3 clearance;
        private final SweepProfile sweepProfile;
        private final double maximumReach;

        private static PathRequest completed(
                final TentacleEntity tentacle,
                final Vec3 start,
                final Vec3 goal,
                final Vec3 base,
                final Vec3 clearance,
                final double maximumReach,
                final List<Vec3> path,
                final long computeMicros
        ) {
            final PathRequest request = new PathRequest(
                    tentacle, null, start, goal, base, clearance, null, maximumReach
            );
            if (path == null) {
                request.completeWith(null);
            } else {
                request.completeWith(new PathSearchResult(path, 0, 1, true, computeMicros, 0, 0, 0));
            }
            return request;
        }

        private PathRequest(
                final TentacleEntity tentacle,
                final PathQueryBuilder builder,
                final Vec3 start,
                final Vec3 goal,
                final Vec3 base,
                final Vec3 clearance,
                final SweepProfile sweepProfile,
                final double maximumReach
        ) {
            super(tentacle, builder);
            this.start = start;
            this.goal = goal;
            this.base = base;
            this.clearance = clearance;
            this.sweepProfile = sweepProfile;
            this.maximumReach = maximumReach;
        }

        public List<Vec3> result() {
            final PathSearchResult result = this.completedValue();
            return result == null ? null : result.path();
        }

        @Override
        protected PathSearchResult compute(final PathQuery query) {
            return computePathInQuery(
                    query,
                    this.base,
                    this.start,
                    this.goal,
                    this.clearance,
                    this.sweepProfile,
                    this.maximumReach
            );
        }

        @Override
        protected void onComplete(final PathSearchResult result) {
            if (this.totalElapsedMicros() < 5_000L && result != null && result.path() != null) {
                return;
            }
            CreateKraken.LOGGER.info(
                    "[Create Kraken pathfinding] tentacle={} requestElapsedMicros={} snapshotCells={} snapshotTicks={} workerMicros={} expansions={} edgeChecks={} blockedWorld={} blockedPeers={} blockedSubLevels={} direct={} distance={} waypoints={} result={}",
                    this.tentacleId(),
                    this.totalElapsedMicros(),
                    this.snapshotCells(),
                    this.snapshotTicks(),
                    result == null ? 0L : result.computeMicros(),
                    result == null ? 0 : result.expansions(),
                    result == null ? 0 : result.edgeChecks(),
                    result == null ? 0 : result.worldBlockRejections(),
                    result == null ? 0 : result.peerTentacleRejections(),
                    result == null ? 0 : result.subLevelRejections(),
                    result != null && result.directRoute(),
                    this.start.distanceTo(this.goal),
                    result == null || result.path() == null ? 0 : result.path().size(),
                    result == null || result.path() == null ? "NO_PATH" : "PATH"
            );
        }
    }

    public static final class EntityPathRequest extends AsyncQueryRequest<EntityPathResult> {
        private final Vec3 startCenter;
        private final Vec3 basePosition;
        private final List<Vec3> goalCenters;
        private final Vec3 halfExtents;
        private final Vec3 destinationClearance;
        private final double maximumReach;
        private final int maximumSearches;

        private EntityPathRequest(
                final TentacleEntity tentacle,
                final PathQueryBuilder builder,
                final Vec3 startCenter,
                final Vec3 basePosition,
                final List<Vec3> goalCenters,
                final Vec3 halfExtents,
                final Vec3 destinationClearance,
                final double maximumReach,
                final int maximumSearches
        ) {
            super(tentacle, builder);
            this.startCenter = startCenter;
            this.basePosition = basePosition;
            this.goalCenters = goalCenters;
            this.halfExtents = halfExtents;
            this.destinationClearance = destinationClearance;
            this.maximumReach = maximumReach;
            this.maximumSearches = maximumSearches;
        }

            public EntityPathResult result() {
            return this.completedValue();
        }

        @Override
        protected EntityPathResult compute(final PathQuery query) {
            return computeBestEntityPath(
                    query,
                    this.startCenter,
                    this.basePosition,
                    this.goalCenters,
                    this.halfExtents,
                    this.destinationClearance,
                    this.maximumReach,
                    this.maximumSearches
            );
        }

        @Override
        protected void onComplete(final EntityPathResult result) {
            if (this.totalElapsedMicros() < 5_000L && result != null) {
                return;
            }
            CreateKraken.LOGGER.info(
                    "[Create Kraken extraction pathfinding] requestElapsedMicros={} snapshotCells={} snapshotTicks={} searches={} waypoints={} result={}",
                    this.totalElapsedMicros(),
                    this.snapshotCells(),
                    this.snapshotTicks(),
                    result == null ? 0 : result.pathSearches(),
                    result == null ? 0 : result.path().size(),
                    result == null ? "NO_PATH" : "PATH"
            );
        }
    }

    private static final class PathQueryBuilder {
        private final TentacleEntity tentacle;
        private final Level level;
        private final AABB bounds;
        private final Vec3 clearance;
        private final boolean includeTentacleObstacles;
        private final Map<BlockPos, List<AABB>> worldObstacles = new HashMap<>();
        private final Map<BlockPos, List<SegmentCollisionRig.WorldHitbox>> tentacleObstacles = new HashMap<>();
        private final java.util.Iterator<BlockPos> positions;
        private final SegmentCollisionRig.PathCollisionSnapshotBuilder subLevelBuilder;

        private boolean worldComplete;
        private boolean peersIndexed;
        private boolean complete;
        private boolean failed;
        private int shapeCount;
        private int dynamicShapeCount;
        private long cellsVisited;

        private PathQueryBuilder(
                final TentacleEntity tentacle,
                final AABB bounds,
                final Vec3 clearance,
                final boolean includeTentacleObstacles
        ) {
            this.tentacle = tentacle;
            this.level = tentacle.level();
            this.bounds = bounds;
            this.clearance = clearance;
            this.includeTentacleObstacles = includeTentacleObstacles;

            final int minX = (int) Math.floor(bounds.minX);
            final int minY = (int) Math.floor(bounds.minY);
            final int minZ = (int) Math.floor(bounds.minZ);
            final int maxX = (int) Math.floor(bounds.maxX - 1.0E-6);
            final int maxY = (int) Math.floor(bounds.maxY - 1.0E-6);
            final int maxZ = (int) Math.floor(bounds.maxZ - 1.0E-6);
            final long blockVolume = (long) (maxX - minX + 1)
                    * (maxY - minY + 1)
                    * (maxZ - minZ + 1);
            if (blockVolume <= 0L || blockVolume > MAX_SEARCH_BLOCKS) {
                this.positions = List.<BlockPos>of().iterator();
                this.subLevelBuilder = null;
                this.failed = true;
                this.complete = true;
                return;
            }

            this.positions = BlockPos.betweenClosed(
                    minX, minY, minZ, maxX, maxY, maxZ
            ).iterator();
            this.subLevelBuilder = SegmentCollisionRig.instance().beginPathCollisionSnapshot(
                    tentacle, bounds, clearance
            );
            this.worldComplete = !this.positions.hasNext();
        }

        private int advance(final int maximumBlockPositions, final long maximumNanos) {
            if (this.complete || this.failed || maximumBlockPositions <= 0 || maximumNanos <= 0L) {
                return 0;
            }

            final long startedNanos = System.nanoTime();
            int processed = 0;
            while (processed < maximumBlockPositions
                    && System.nanoTime() - startedNanos < maximumNanos) {
                if (!this.worldComplete) {
                    if (!this.positions.hasNext()) {
                        this.worldComplete = true;
                        continue;
                    }
                    this.addWorldPosition(this.positions.next().immutable());
                    processed++;
                    this.cellsVisited++;
                    if (this.failed) {
                        break;
                    }
                    continue;
                }

                if (!this.peersIndexed) {
                    this.indexPeerTentacles();
                    this.peersIndexed = true;
                    if (this.failed) {
                        break;
                    }
                }

                if (this.subLevelBuilder == null) {
                    this.failed = true;
                    this.complete = true;
                    break;
                }
                final int remaining = maximumBlockPositions - processed;
                if (remaining <= 0) {
                    break;
                }
                final long remainingNanos = Math.max(
                        1L,
                        maximumNanos - (System.nanoTime() - startedNanos)
                );
                final int subLevelCells = this.subLevelBuilder.advance(remaining, remainingNanos);
                processed += subLevelCells;
                this.cellsVisited += subLevelCells;
                if (this.subLevelBuilder.failed()) {
                    this.failed = true;
                    this.complete = true;
                    break;
                }
                if (this.subLevelBuilder.isDone()) {
                    this.complete = true;
                    break;
                }
                if (subLevelCells == 0) {
                    break;
                }
            }

            if (this.worldComplete && this.peersIndexed
                    && this.subLevelBuilder != null && this.subLevelBuilder.isDone()) {
                this.complete = true;
            }
            return processed;
        }

        private void addWorldPosition(final BlockPos blockPos) {
            if (!this.level.hasChunkAt(blockPos)) {
                final AABB unloadedCell = new AABB(
                        blockPos.getX(),
                        blockPos.getY(),
                        blockPos.getZ(),
                        blockPos.getX() + 1.0,
                        blockPos.getY() + 1.0,
                        blockPos.getZ() + 1.0
                );
                PathQuery.indexObstacle(
                        this.worldObstacles,
                        unloadedCell,
                        unloadedCell.inflate(this.clearance.x, this.clearance.y, this.clearance.z)
                );
                if (++this.shapeCount > MAX_OBSTACLE_SHAPES) {
                    this.failed = true;
                    this.complete = true;
                }
                return;
            }

            final BlockState state = this.level.getBlockState(blockPos);
            if (state.isAir()) {
                return;
            }
            final VoxelShape shape = state.getCollisionShape(
                    this.level,
                    blockPos,
                    CollisionContext.of(this.tentacle)
            );
            if (shape.isEmpty()) {
                return;
            }

            for (final AABB localShape : shape.toAabbs()) {
                final AABB positionedShape = localShape.move(
                        blockPos.getX(),
                        blockPos.getY(),
                        blockPos.getZ()
                );
                PathQuery.indexObstacle(
                        this.worldObstacles,
                        positionedShape,
                        positionedShape.inflate(this.clearance.x, this.clearance.y, this.clearance.z)
                );
                if (++this.shapeCount > MAX_OBSTACLE_SHAPES) {
                    this.failed = true;
                    this.complete = true;
                    return;
                }
            }
        }

        private void indexPeerTentacles() {
            if (!this.includeTentacleObstacles) {
                return;
            }
            for (final TentacleEntity other : TentaclePhysicsHandler.getTracked(this.level)) {
                if (other == this.tentacle || other.isRemoved() || !other.isAlive()) {
                    continue;
                }
                for (final SegmentCollisionRig.WorldHitbox hitbox : other.collisionSnapshot().hitboxes()) {
                    if (hitbox.kind() != AccurateHitbox.PartKind.BODY || hitbox.segmentIndex() < 3) {
                        continue;
                    }
                    final AABB obstacleBounds = hitbox.bounds();
                    final AABB indexedBounds = obstacleBounds.inflate(
                            this.clearance.x, this.clearance.y, this.clearance.z
                    );
                    if (indexedBounds.intersects(this.bounds)) {
                        if (++this.dynamicShapeCount > MAX_DYNAMIC_TENTACLE_SHAPES) {
                            this.failed = true;
                            this.complete = true;
                            return;
                        }
                        PathQuery.indexTentacleObstacle(this.tentacleObstacles, hitbox, indexedBounds);
                    }
                }
            }
        }

        private boolean isDone() {
            return this.complete || this.failed;
        }

        private long cellsVisited() {
            return this.cellsVisited;
        }

        private PathQuery build() {
            if (!this.isDone() || this.failed || this.subLevelBuilder == null) {
                return null;
            }
            final SegmentCollisionRig.PathCollisionSnapshot subLevels = this.subLevelBuilder.build();
            if (subLevels == null) {
                return null;
            }
            return new PathQuery(
                    this.worldObstacles,
                    this.tentacleObstacles,
                    subLevels
            );
        }
    }

    private static final class PathQuery {
        private final Map<BlockPos, List<AABB>> worldObstacles;
        private final Map<BlockPos, List<SegmentCollisionRig.WorldHitbox>> tentacleObstacles;
        private final SegmentCollisionRig.PathCollisionSnapshot subLevelObstacles;
        private final Set<AABB> tested = new HashSet<>();
        private final Set<SegmentCollisionRig.WorldHitbox> testedTentacles =
                Collections.newSetFromMap(new IdentityHashMap<>());
        private int worldBlockRejections;
        private int peerTentacleRejections;
        private int subLevelRejections;

        private PathQuery(
                final Map<BlockPos, List<AABB>> worldObstacles,
                final Map<BlockPos, List<SegmentCollisionRig.WorldHitbox>> tentacleObstacles,
                final SegmentCollisionRig.PathCollisionSnapshot subLevelObstacles
        ) {
            this.worldObstacles = worldObstacles;
            this.tentacleObstacles = tentacleObstacles;
            this.subLevelObstacles = subLevelObstacles;
        }

        private static PathQuery create(
                final TentacleEntity tentacle,
                final AABB bounds,
                final Vec3 clearance
        ) {
            return create(tentacle, bounds, clearance, true);
        }

        private static PathQuery create(
                final TentacleEntity tentacle,
                final AABB bounds,
                final Vec3 clearance,
                final boolean includeTentacleObstacles
        ) {
            final PathQueryBuilder builder = new PathQueryBuilder(
                    tentacle, bounds, clearance, includeTentacleObstacles
            );
            builder.advance(MAX_INLINE_QUERY_BLOCKS, MAX_INLINE_QUERY_NANOS);
            return builder.isDone() ? builder.build() : null;
        }

        private static void indexObstacle(
                final Map<BlockPos, List<AABB>> index,
                final AABB obstacle,
                final AABB indexedBounds
        ) {
            final int minX = (int) Math.floor(indexedBounds.minX);
            final int minY = (int) Math.floor(indexedBounds.minY);
            final int minZ = (int) Math.floor(indexedBounds.minZ);
            final int maxX = (int) Math.floor(indexedBounds.maxX - 1.0E-6);
            final int maxY = (int) Math.floor(indexedBounds.maxY - 1.0E-6);
            final int maxZ = (int) Math.floor(indexedBounds.maxZ - 1.0E-6);
            for (final BlockPos mutableCell : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                index.computeIfAbsent(mutableCell.immutable(), ignored -> new ArrayList<>()).add(obstacle);
            }
        }

        private static void indexTentacleObstacle(
                final Map<BlockPos, List<SegmentCollisionRig.WorldHitbox>> index,
                final SegmentCollisionRig.WorldHitbox obstacle,
                final AABB indexedBounds
        ) {
            final int minX = (int) Math.floor(indexedBounds.minX);
            final int minY = (int) Math.floor(indexedBounds.minY);
            final int minZ = (int) Math.floor(indexedBounds.minZ);
            final int maxX = (int) Math.floor(indexedBounds.maxX - 1.0E-6);
            final int maxY = (int) Math.floor(indexedBounds.maxY - 1.0E-6);
            final int maxZ = (int) Math.floor(indexedBounds.maxZ - 1.0E-6);
            for (final BlockPos mutableCell : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                index.computeIfAbsent(mutableCell.immutable(), ignored -> new ArrayList<>()).add(obstacle);
            }
        }

        private boolean isClear(final Vec3 start, final Vec3 end, final Vec3 clearance) {
            return this.isClear(start, end, clearance, false);
        }

        private boolean isClear(
                final Vec3 start,
                final Vec3 end,
                final Vec3 clearance,
                final boolean allowStartOverlap
        ) {
            final AABB queryBounds = new AABB(
                    Math.min(start.x, end.x) - clearance.x,
                    Math.min(start.y, end.y) - clearance.y,
                    Math.min(start.z, end.z) - clearance.z,
                    Math.max(start.x, end.x) + clearance.x,
                    Math.max(start.y, end.y) + clearance.y,
                    Math.max(start.z, end.z) + clearance.z
            );
            final int minX = (int) Math.floor(queryBounds.minX);
            final int minY = (int) Math.floor(queryBounds.minY);
            final int minZ = (int) Math.floor(queryBounds.minZ);
            final int maxX = (int) Math.floor(queryBounds.maxX - 1.0E-6);
            final int maxY = (int) Math.floor(queryBounds.maxY - 1.0E-6);
            final int maxZ = (int) Math.floor(queryBounds.maxZ - 1.0E-6);
            this.tested.clear();
            for (final BlockPos mutablePos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                final List<AABB> shapes = this.worldObstacles.get(mutablePos);
                if (shapes == null) {
                    continue;
                }
                for (final AABB obstacle : shapes) {
                    final AABB expandedObstacle = obstacle.inflate(
                            clearance.x, clearance.y, clearance.z
                    );
                    if (!this.tested.add(obstacle) || !expandedObstacle.intersects(queryBounds)
                            || !segmentIntersectsAabb(start, end, expandedObstacle)) {
                        continue;
                    }
                    if (allowStartOverlap && isMovingOutOfClearance(
                            start, end, obstacle, expandedObstacle
                    )) {
                        continue;
                    }
                    this.worldBlockRejections++;
                    return false;
                }
            }

            this.testedTentacles.clear();
            for (final BlockPos mutablePos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                final List<SegmentCollisionRig.WorldHitbox> candidates = this.tentacleObstacles.get(mutablePos);
                if (candidates == null) {
                    continue;
                }
                for (final SegmentCollisionRig.WorldHitbox obstacle : candidates) {
                    final AABB obstacleBounds = obstacle.bounds();
                    final AABB expandedObstacle = obstacleBounds.inflate(
                            clearance.x, clearance.y, clearance.z
                    );
                    if (!this.testedTentacles.add(obstacle) || !expandedObstacle.intersects(queryBounds)) {
                        continue;
                    }
                    if (!obstacle.intersectsSegment(start, end, clearance)) {
                        continue;
                    }
                    if (allowStartOverlap && isMovingOutOfClearance(
                            start, end, obstacleBounds, expandedObstacle
                    )) {
                        continue;
                    }
                    this.peerTentacleRejections++;
                    return false;
                }
            }

            if (!this.subLevelObstacles.isSegmentClear(start, end, clearance, allowStartOverlap)) {
                this.subLevelRejections++;
                return false;
            }
            return true;
        }

        private int worldBlockRejections() {
            return this.worldBlockRejections;
        }

        private int peerTentacleRejections() {
            return this.peerTentacleRejections;
        }

        private int subLevelRejections() {
            return this.subLevelRejections;
        }

        private static boolean isMovingOutOfClearance(
                final Vec3 start,
                final Vec3 end,
                final AABB obstacleBounds,
                final AABB expandedBounds
        ) {
            if (!contains(expandedBounds, start) || contains(expandedBounds, end)) {
                return false;
            }
            final Vec3 nearest = new Vec3(
                    net.minecraft.util.Mth.clamp(start.x, obstacleBounds.minX, obstacleBounds.maxX),
                    net.minecraft.util.Mth.clamp(start.y, obstacleBounds.minY, obstacleBounds.maxY),
                    net.minecraft.util.Mth.clamp(start.z, obstacleBounds.minZ, obstacleBounds.maxZ)
            );
            Vec3 outward = start.subtract(nearest);
            if (outward.lengthSqr() <= 1.0E-8) {
                final double[] faceDistances = {
                        Math.abs(start.x - obstacleBounds.minX),
                        Math.abs(obstacleBounds.maxX - start.x),
                        Math.abs(start.y - obstacleBounds.minY),
                        Math.abs(obstacleBounds.maxY - start.y),
                        Math.abs(start.z - obstacleBounds.minZ),
                        Math.abs(obstacleBounds.maxZ - start.z)
                };
                int nearestFace = 0;
                for (int i = 1; i < faceDistances.length; i++) {
                    if (faceDistances[i] < faceDistances[nearestFace]) {
                        nearestFace = i;
                    }
                }
                if (faceDistances[nearestFace] > 0.025) {
                    return false;
                }
                outward = switch (nearestFace) {
                    case 0 -> new Vec3(-1.0, 0.0, 0.0);
                    case 1 -> new Vec3(1.0, 0.0, 0.0);
                    case 2 -> new Vec3(0.0, -1.0, 0.0);
                    case 3 -> new Vec3(0.0, 1.0, 0.0);
                    case 4 -> new Vec3(0.0, 0.0, -1.0);
                    default -> new Vec3(0.0, 0.0, 1.0);
                };
            }
            return end.subtract(start).dot(outward) > 1.0E-8;
        }

        private static boolean contains(final AABB bounds, final Vec3 point) {
            return point.x >= bounds.minX && point.x <= bounds.maxX
                    && point.y >= bounds.minY && point.y <= bounds.maxY
                    && point.z >= bounds.minZ && point.z <= bounds.maxZ;
        }
    }

    private static boolean segmentIntersectsAabb(
            final Vec3 start,
            final Vec3 end,
            final AABB bounds
    ) {
        final Vec3 direction = end.subtract(start);
        double minimum = 0.0;
        double maximum = 1.0;

        if (Math.abs(direction.x) < 1.0E-12) {
            if (start.x <= bounds.minX || start.x >= bounds.maxX) return false;
        } else {
            double first = (bounds.minX - start.x) / direction.x;
            double second = (bounds.maxX - start.x) / direction.x;
            if (first > second) { final double swap = first; first = second; second = swap; }
            minimum = Math.max(minimum, first);
            maximum = Math.min(maximum, second);
            if (minimum > maximum) return false;
        }

        if (Math.abs(direction.y) < 1.0E-12) {
            if (start.y <= bounds.minY || start.y >= bounds.maxY) return false;
        } else {
            double first = (bounds.minY - start.y) / direction.y;
            double second = (bounds.maxY - start.y) / direction.y;
            if (first > second) { final double swap = first; first = second; second = swap; }
            minimum = Math.max(minimum, first);
            maximum = Math.min(maximum, second);
            if (minimum > maximum) return false;
        }

        if (Math.abs(direction.z) < 1.0E-12) {
            if (start.z <= bounds.minZ || start.z >= bounds.maxZ) return false;
        } else {
            double first = (bounds.minZ - start.z) / direction.z;
            double second = (bounds.maxZ - start.z) / direction.z;
            if (first > second) { final double swap = first; first = second; second = swap; }
            minimum = Math.max(minimum, first);
            maximum = Math.min(maximum, second);
            if (minimum > maximum) return false;
        }
        return maximum > 0.0 && minimum < 1.0 && maximum - minimum > 1.0E-9;
    }
}
