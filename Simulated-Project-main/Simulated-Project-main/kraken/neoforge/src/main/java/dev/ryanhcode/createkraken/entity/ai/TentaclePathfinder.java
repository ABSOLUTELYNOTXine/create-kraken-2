package dev.ryanhcode.createkraken.entity.ai;

import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.TentacleSimulation;
import dev.ryanhcode.createkraken.entity.hitbox.AccurateHitbox;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentHitboxGroup;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

public final class TentaclePathfinder {
    private static final double GRID_STEP = 0.5;
    private static final double SEARCH_MARGIN = 8.0;
    private static final int MAX_EXPANSIONS = 4_096;
    private static final int MAX_SEARCH_BLOCKS = 96_000;
    private static final int MAX_OBSTACLE_SHAPES = 16_384;
    private static final double REACH_SAFETY = 0.96;
    private static final int[][] NEIGHBORS = createNeighbors();

    private TentaclePathfinder() {
    }

    public static List<Vec3> findPath(
            final TentacleEntity tentacle,
            final Vec3 start,
            final Vec3 goal
    ) {
        final double clearance = terminalClearanceRadius(tentacle);
        return findPath(tentacle, start, goal, new Vec3(clearance, clearance, clearance));
    }

    public static List<Vec3> findEntityPath(
            final TentacleEntity tentacle,
            final Vec3 startCenter,
            final Vec3 goalCenter,
            final AABB movingBounds
    ) {
        final Vec3 halfExtents = new Vec3(
                movingBounds.getXsize() * 0.5,
                movingBounds.getYsize() * 0.5,
                movingBounds.getZsize() * 0.5
        );
        final double proximalReach = tentacle.simulation().maximumReachBeforeTerminalWrap() * 0.95;
        return findPath(tentacle, startCenter, goalCenter, halfExtents, proximalReach);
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
                searchBounds(startCenter, endCenter, halfExtents),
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
                searchBounds(center, center, clearance),
                clearance
        );
        return query != null && query.isClear(center, center, clearance);
    }

    private static List<Vec3> findPath(
            final TentacleEntity tentacle,
            final Vec3 start,
            final Vec3 goal,
            final Vec3 clearance
    ) {
        return findPath(
                tentacle,
                start,
                goal,
                clearance,
                tentacle.simulation().maximumReach() * REACH_SAFETY
        );
    }

    private static List<Vec3> findPath(
            final TentacleEntity tentacle,
            final Vec3 start,
            final Vec3 goal,
            final Vec3 clearance,
            final double maximumReach
    ) {
        final Vec3 base = tentacle.position();
        if (base.distanceToSqr(goal) > maximumReach * maximumReach) {
            return null;
        }

        final PathNode startNode = toNode(start);
        final PathNode goalNode = toNode(goal);
        if (startNode.equals(goalNode)) {
            final PathQuery query = PathQuery.create(
                    tentacle,
                    searchBounds(start, goal, clearance),
                    clearance
            );
            return query != null && query.isClear(start, goal, clearance) ? List.of(goal) : null;
        }

        final AABB searchBounds = searchBounds(start, goal, clearance);
        final PathQuery query = PathQuery.create(tentacle, searchBounds, clearance);
        if (query == null) {
            return null;
        }
        if (query.isClear(start, goal, clearance)) {
            return List.of(goal);
        }

        final int minX = floorGrid(Math.min(start.x, goal.x) - SEARCH_MARGIN - clearance.x);
        final int minY = floorGrid(Math.min(start.y, goal.y) - SEARCH_MARGIN - clearance.y);
        final int minZ = floorGrid(Math.min(start.z, goal.z) - SEARCH_MARGIN - clearance.z);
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
        open.add(new OpenNode(startNode, heuristic(startNode, goalNode), 0.0));
        int expansions = 0;
        boolean found = false;

        while (!open.isEmpty() && expansions < MAX_EXPANSIONS) {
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

                if (!query.isClear(nextPosition, nextPosition, clearance)
                        || !edgeClearance.computeIfAbsent(
                                EdgeKey.of(current, next),
                                ignored -> query.isClear(currentPosition, nextPosition, clearance)
                        )) {
                    continue;
                }

                previous.put(next, current);
                costs.put(next, tentativeCost);
                open.add(new OpenNode(
                        next,
                        tentativeCost + heuristic(next, goalNode),
                        tentativeCost
                ));
            }
        }

        if (!found) {
            return null;
        }

        final List<PathNode> nodes = reconstructPath(previous, startNode, goalNode);
        return nodes.size() < 2 ? List.of(goal) : smoothPath(query, start, nodes, goal, clearance);
    }

    public static boolean hasClearSegment(
            final TentacleEntity tentacle,
            final Vec3 start,
            final Vec3 end
    ) {
        final double clearance = terminalClearanceRadius(tentacle);
        final Vec3 padding = new Vec3(clearance, clearance, clearance);
        final PathQuery query = PathQuery.create(
                tentacle,
                searchBounds(start, end, padding),
                padding
        );
        return query != null && query.isClear(start, end, padding);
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
            final Vec3 clearance
    ) {
        final List<Vec3> candidates = new ArrayList<>(nodes.size());
        for (int i = 1; i < nodes.size() - 1; i++) {
            candidates.add(toWorld(nodes.get(i)));
        }
        candidates.add(exactGoal);

        final List<Vec3> result = new ArrayList<>();
        Vec3 current = exactStart;
        int currentIndex = 0;
        while (currentIndex < candidates.size()) {
            int furthestVisible = -1;
            for (int candidateIndex = candidates.size() - 1; candidateIndex >= currentIndex; candidateIndex--) {
                if (query.isClear(current, candidates.get(candidateIndex), clearance)) {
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

    private static double terminalClearanceRadius(final TentacleEntity tentacle) {
        double radius = 0.08;
        final float scale = tentacle.getModelScale();
        for (final SegmentHitboxGroup group : SegmentCollisionRig.instance().groups()) {
            if (group.segmentIndex() != 9) {
                continue;
            }
            for (final AccurateHitbox part : group.parts()) {
                if (part.kind() != AccurateHitbox.PartKind.BODY) {
                    continue;
                }
                final double halfX = Math.abs(part.max().x - part.min().x) * scale / 32.0;
                final double halfZ = Math.abs(part.max().z - part.min().z) * scale / 32.0;
                radius = Math.max(radius, Math.max(halfX, halfZ));
            }
        }
        return radius + 0.035;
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
                floorGrid(position.x),
                floorGrid(position.y),
                floorGrid(position.z)
        );
    }

    private static Vec3 toWorld(final PathNode node) {
        return new Vec3(
                (node.x() + 0.5) * GRID_STEP,
                (node.y() + 0.5) * GRID_STEP,
                (node.z() + 0.5) * GRID_STEP
        );
    }

    private static int floorGrid(final double coordinate) {
        return (int) Math.floor(coordinate / GRID_STEP);
    }

    private static double heuristic(final PathNode first, final PathNode second) {
        final double dx = first.x() - second.x();
        final double dy = first.y() - second.y();
        final double dz = first.z() - second.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz) * GRID_STEP;
    }

    private record PathNode(int x, int y, int z) {
    }

    private record EdgeKey(PathNode first, PathNode second) {
        private static EdgeKey of(final PathNode first, final PathNode second) {
            final boolean ordered = first.x() < second.x()
                    || first.x() == second.x() && first.y() < second.y()
                    || first.x() == second.x() && first.y() == second.y() && first.z() <= second.z();
            return ordered ? new EdgeKey(first, second) : new EdgeKey(second, first);
        }
    }

    private record OpenNode(PathNode node, double estimatedTotal, double cost) {
    }

    private static final class PathQuery {
        private final Map<BlockPos, List<AABB>> worldObstacles;
        private final SegmentCollisionRig.PathCollisionSnapshot subLevelObstacles;
        private final Set<AABB> tested = new HashSet<>();

        private PathQuery(
                final Map<BlockPos, List<AABB>> worldObstacles,
                final SegmentCollisionRig.PathCollisionSnapshot subLevelObstacles
        ) {
            this.worldObstacles = worldObstacles;
            this.subLevelObstacles = subLevelObstacles;
        }

        private static PathQuery create(
                final TentacleEntity tentacle,
                final AABB bounds,
                final Vec3 clearance
        ) {
            final Level level = tentacle.level();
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
                return null;
            }

            final Map<BlockPos, List<AABB>> obstacles = new HashMap<>();
            int shapeCount = 0;
            for (final BlockPos mutablePos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                final BlockPos blockPos = mutablePos.immutable();
                if (!level.hasChunkAt(blockPos)) {
                    final AABB unloadedCell = new AABB(
                            blockPos.getX(),
                            blockPos.getY(),
                            blockPos.getZ(),
                            blockPos.getX() + 1.0,
                            blockPos.getY() + 1.0,
                            blockPos.getZ() + 1.0
                    ).inflate(clearance.x, clearance.y, clearance.z);
                    indexObstacle(obstacles, unloadedCell);
                    shapeCount++;
                    if (shapeCount > MAX_OBSTACLE_SHAPES) {
                        return null;
                    }
                    continue;
                }

                final VoxelShape shape = level.getBlockState(blockPos).getCollisionShape(
                        level,
                        blockPos,
                        CollisionContext.of(tentacle)
                );
                if (shape.isEmpty()) {
                    continue;
                }

                for (final AABB localShape : shape.toAabbs()) {
                    final AABB positionedShape = localShape.move(
                            blockPos.getX(),
                            blockPos.getY(),
                            blockPos.getZ()
                    ).inflate(clearance.x, clearance.y, clearance.z);
                    indexObstacle(obstacles, positionedShape);
                    shapeCount++;
                    if (shapeCount > MAX_OBSTACLE_SHAPES) {
                        return null;
                    }
                }
            }

            final SegmentCollisionRig.PathCollisionSnapshot subLevels =
                    SegmentCollisionRig.instance().createPathCollisionSnapshot(tentacle, bounds, clearance);
            return subLevels == null ? null : new PathQuery(obstacles, subLevels);
        }

        private static void indexObstacle(
                final Map<BlockPos, List<AABB>> index,
                final AABB obstacle
        ) {
            final int minX = (int) Math.floor(obstacle.minX);
            final int minY = (int) Math.floor(obstacle.minY);
            final int minZ = (int) Math.floor(obstacle.minZ);
            final int maxX = (int) Math.floor(obstacle.maxX - 1.0E-6);
            final int maxY = (int) Math.floor(obstacle.maxY - 1.0E-6);
            final int maxZ = (int) Math.floor(obstacle.maxZ - 1.0E-6);
            for (final BlockPos mutableCell : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                index.computeIfAbsent(mutableCell.immutable(), ignored -> new ArrayList<>()).add(obstacle);
            }
        }

        private boolean isClear(final Vec3 start, final Vec3 end, final Vec3 clearance) {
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
                    if (this.tested.add(obstacle) && obstacle.intersects(queryBounds)
                            && segmentIntersectsAabb(start, end, obstacle)) {
                        return false;
                    }
                }
            }

            return this.subLevelObstacles.isSegmentClear(start, end, clearance);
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
            if (start.x < bounds.minX || start.x > bounds.maxX) return false;
        } else {
            double first = (bounds.minX - start.x) / direction.x;
            double second = (bounds.maxX - start.x) / direction.x;
            if (first > second) { final double swap = first; first = second; second = swap; }
            minimum = Math.max(minimum, first);
            maximum = Math.min(maximum, second);
            if (minimum > maximum) return false;
        }

        if (Math.abs(direction.y) < 1.0E-12) {
            if (start.y < bounds.minY || start.y > bounds.maxY) return false;
        } else {
            double first = (bounds.minY - start.y) / direction.y;
            double second = (bounds.maxY - start.y) / direction.y;
            if (first > second) { final double swap = first; first = second; second = swap; }
            minimum = Math.max(minimum, first);
            maximum = Math.min(maximum, second);
            if (minimum > maximum) return false;
        }

        if (Math.abs(direction.z) < 1.0E-12) {
            if (start.z < bounds.minZ || start.z > bounds.maxZ) return false;
        } else {
            double first = (bounds.minZ - start.z) / direction.z;
            double second = (bounds.maxZ - start.z) / direction.z;
            if (first > second) { final double swap = first; first = second; second = swap; }
            minimum = Math.max(minimum, first);
            maximum = Math.min(maximum, second);
            if (minimum > maximum) return false;
        }
        return maximum >= 0.0 && minimum <= 1.0;
    }
}
