package dev.ryanhcode.createkraken.entity.hitbox;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.SegmentPose;
import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.TentacleSimulation;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.force.ForceTotal;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;

public final class SegmentCollisionRig {
    private static final int MAX_INLINE_SUBLEVEL_QUERY_BLOCKS = 4_096;
    private static final int MAX_INLINE_SUBLEVEL_QUERY_SHAPES = 16_384;
    private static final long MAX_INLINE_SUBLEVEL_QUERY_NANOS = 1_500_000L;

    private static final String MODEL_RESOURCE = "/assets/create_kraken/models/entity/tentacle.bbmodel";
    private static final double PIXEL_TO_BLOCK = 1.0 / 16.0;
    private static final double SAT_EPSILON = 1.0E-7;
    private static final Map<TentacleEntity, Integer> LAST_SHIP_PROBE_TICK = new WeakHashMap<>();

    private final List<SegmentHitboxGroup> groups;
    private final int partCount;
    private final double maximumPartRadiusPixels;

    private SegmentCollisionRig(final List<SegmentHitboxGroup> groups) {
        this.groups = List.copyOf(groups);
        int count = 0;
        double maximumRadius = 0.0;
        for (final SegmentHitboxGroup group : this.groups) {
            count += group.parts().size();
            for (final AccurateHitbox part : group.parts()) {
                final Vec3 halfPixels = part.max().subtract(part.min()).scale(0.5);
                maximumRadius = Math.max(maximumRadius, halfPixels.length());
            }
        }
        this.partCount = count;
        this.maximumPartRadiusPixels = maximumRadius;
    }

    public double maximumPartBoundingRadius(final TentacleEntity entity) {
        return this.maximumPartRadiusPixels * PIXEL_TO_BLOCK * entity.getModelScale();
    }

    public static SegmentCollisionRig instance() {
        return Holder.INSTANCE;
    }

    public List<SegmentHitboxGroup> groups() {
        return this.groups;
    }

    public int partCount() {
        return this.partCount;
    }

    public AABB cullingBounds(final TentacleEntity entity) {
        AABB bounds = null;
        for (final float partialTick : new float[]{0.0F, 1.0F}) {
            for (final WorldHitbox hitbox : this.transform(entity, partialTick)) {
                final AABB partBounds = hitbox.bounds();
                if (!isFinite(partBounds)) {
                    continue;
                }
                if (bounds == null) {
                    bounds = partBounds;
                } else {
                    bounds = new AABB(
                            Math.min(bounds.minX, partBounds.minX),
                            Math.min(bounds.minY, partBounds.minY),
                            Math.min(bounds.minZ, partBounds.minZ),
                            Math.max(bounds.maxX, partBounds.maxX),
                            Math.max(bounds.maxY, partBounds.maxY),
                            Math.max(bounds.maxZ, partBounds.maxZ)
                    );
                }
            }
        }

        if (bounds == null) {
            return entity.getBoundingBox().inflate(entity.simulation().maximumReach() + 0.75);
        }

        final double rotationDelta = Math.min(Math.PI * 0.5, entity.getRotationDeltaRadians());
        final double rotationMargin = entity.simulation().maximumReach() * Math.sin(rotationDelta);
        return bounds.inflate(0.75 + rotationMargin);
    }

    private static boolean isFinite(final AABB bounds) {
        return Double.isFinite(bounds.minX) && Double.isFinite(bounds.minY)
                && Double.isFinite(bounds.minZ) && Double.isFinite(bounds.maxX)
                && Double.isFinite(bounds.maxY) && Double.isFinite(bounds.maxZ);
    }

    public List<WorldHitbox> transform(final TentacleEntity entity, final float partialTick) {
        final List<WorldHitbox> result = new ArrayList<>(this.partCount());
        final Quaternionf rootRotation = entity.getRenderRotation(partialTick);

        for (final SegmentHitboxGroup group : this.groups) {
            final SegmentPose pose = entity.simulation().getSegmentPose(group.segmentIndex(), partialTick);
            final Quaternionf segmentRotation = pose.rotation();
            final Quaternionf worldRotation = new Quaternionf(rootRotation).mul(segmentRotation);
            final Vec3 segmentStart = rotate(pose.start(), rootRotation);

            for (final AccurateHitbox part : group.parts()) {
                final Vec3 localCenter = part.min().add(part.max()).scale(0.5 * PIXEL_TO_BLOCK * entity.getModelScale());
                final Vec3 rotatedCenter = rotate(rotate(localCenter, segmentRotation), rootRotation);
                final Vec3 worldCenter = entity.position().add(segmentStart).add(rotatedCenter);
                final Vec3 halfExtents = part.max().subtract(part.min()).scale(0.5 * PIXEL_TO_BLOCK * entity.getModelScale());

                result.add(new WorldHitbox(
                        group.segmentIndex(),
                        part.partIndex(),
                        part.kind(),
                        worldCenter,
                        halfExtents,
                        worldRotation
                ));
            }
        }

        return Collections.unmodifiableList(result);
    }

    public void resolveBlockContacts(final TentacleEntity entity, final TentacleSimulation simulation) {
        this.resolveBlockContacts(entity, simulation, new HashMap<>());
    }

    public void resolveBlockContacts(
            final TentacleEntity entity,
            final TentacleSimulation simulation,
            final Map<BlockPos, List<AABB>> blockShapeCache
    ) {
        this.resolveBlockContacts(entity, simulation, blockShapeCache, this.transform(entity, 1.0F));
    }

    private boolean resolveBlockContacts(
            final TentacleEntity entity,
            final TentacleSimulation simulation,
            final Map<BlockPos, List<AABB>> blockShapeCache,
            final List<WorldHitbox> hitboxes
    ) {
        final Map<Integer, ContactCandidate> deepestContacts = new HashMap<>();

        for (final WorldHitbox hitbox : hitboxes) {
            final AABB bounds = hitbox.bounds();
            final int minX = Mth.floor(bounds.minX);
            final int minY = Mth.floor(bounds.minY);
            final int minZ = Mth.floor(bounds.minZ);
            final int maxX = Mth.floor(bounds.maxX);
            final int maxY = Mth.floor(bounds.maxY);
            final int maxZ = Mth.floor(bounds.maxZ);
            Penetration deepestForPart = null;

            for (final BlockPos mutablePos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                List<AABB> worldShapes = blockShapeCache.get(mutablePos);
                if (worldShapes == null) {
                    final BlockPos blockPos = mutablePos.immutable();
                    worldShapes = blockShapeCache.get(blockPos);
                    if (worldShapes == null) {
                        final BlockState state = entity.level().getBlockState(blockPos);
                        final VoxelShape shape = state.getCollisionShape(
                                entity.level(),
                                blockPos,
                                CollisionContext.of(entity)
                        );
                        if (shape.isEmpty()) {
                            worldShapes = List.of();
                        } else {
                            final List<AABB> positionedShapes = new ArrayList<>(shape.toAabbs().size());
                            for (final AABB localShapeBounds : shape.toAabbs()) {
                                positionedShapes.add(localShapeBounds.move(
                                        blockPos.getX(),
                                        blockPos.getY(),
                                        blockPos.getZ()
                                ));
                            }
                            worldShapes = List.copyOf(positionedShapes);
                        }
                        blockShapeCache.put(blockPos, worldShapes);
                    }
                }

                for (final AABB worldShapeBounds : worldShapes) {
                    if (!bounds.intersects(worldShapeBounds)) {
                        continue;
                    }

                    final Optional<Penetration> penetration = hitbox.penetration(worldShapeBounds);
                    if (penetration.isPresent()
                            && (deepestForPart == null || penetration.get().depth() > deepestForPart.depth())) {
                        deepestForPart = penetration.get();
                    }
                }
            }

            if (deepestForPart != null) {
                final ContactCandidate previous = deepestContacts.get(hitbox.segmentIndex());
                if (previous == null || deepestForPart.depth() > previous.penetration().depth()) {
                    deepestContacts.put(
                            hitbox.segmentIndex(),
                            new ContactCandidate(deepestForPart.normal(), deepestForPart.depth())
                    );
                }
            }
        }

        for (final Map.Entry<Integer, ContactCandidate> entry : deepestContacts.entrySet()) {
            final ContactCandidate contact = entry.getValue();
            simulation.applyBlockContact(
                    entry.getKey(),
                    contact.normal(),
                    contact.penetration().depth(),
                    entity.getSimulationRotation()
            );
        }
        return !deepestContacts.isEmpty();
    }

    public void resolveFinalContacts(
            final TentacleEntity entity,
            final TentacleSimulation simulation,
            final Map<BlockPos, List<AABB>> blockShapeCache
    ) {
        List<WorldHitbox> hitboxes = this.transform(entity, 1.0F);
        if (this.resolveBlockContacts(entity, simulation, blockShapeCache, hitboxes)) {
            hitboxes = this.transform(entity, 1.0F);
        }
        this.resolveEntityContacts(entity, simulation, hitboxes);
    }

    public void resolveEntityContacts(final TentacleEntity entity, final TentacleSimulation simulation) {
        this.resolveEntityContacts(entity, simulation, this.transform(entity, 1.0F));
    }

    private void resolveEntityContacts(
            final TentacleEntity entity,
            final TentacleSimulation simulation,
            final List<WorldHitbox> hitboxes
    ) {
        if (hitboxes.isEmpty()) {
            return;
        }

        final List<Entity> candidates = entity.level().getEntities(entity, encompassingBounds(hitboxes));
        final Map<Integer, ContactCandidate> deepestBySegment = new HashMap<>();
        final Map<Entity, ContactCandidate> deepestByEntity = new IdentityHashMap<>();

        for (final WorldHitbox hitbox : hitboxes) {
            final AABB hitboxBounds = hitbox.bounds();
            for (final Entity target : candidates) {
                if (!target.isAlive() || target.isSpectator()
                        || target instanceof Player
                        || !target.isPushable()
                        || target == entity.brain().target()) {
                    continue;
                }

                final AABB targetBounds = target.getBoundingBox();
                if (!hitboxBounds.intersects(targetBounds)) {
                    continue;
                }

                final Optional<Penetration> penetration = hitbox.penetration(targetBounds);
                if (penetration.isEmpty()) {
                    continue;
                }

                final Penetration contact = penetration.get();
                if (!(target instanceof Player)) {
                    final ContactCandidate segmentPrevious = deepestBySegment.get(hitbox.segmentIndex());
                    if (segmentPrevious == null || contact.depth() > segmentPrevious.penetrationDepth()) {
                        deepestBySegment.put(
                                hitbox.segmentIndex(),
                                new ContactCandidate(contact.normal(), contact.depth())
                        );
                    }
                }

                final ContactCandidate entityPrevious = deepestByEntity.get(target);
                if (entityPrevious == null || contact.depth() > entityPrevious.penetrationDepth()) {
                    deepestByEntity.put(
                            target,
                            new ContactCandidate(contact.normal(), contact.depth())
                    );
                }
            }
        }

        for (final Map.Entry<Integer, ContactCandidate> entry : deepestBySegment.entrySet()) {
            final ContactCandidate contact = entry.getValue();
            simulation.applyBlockContact(
                    entry.getKey(),
                    contact.normal(),
                    contact.penetrationDepth(),
                    entity.getSimulationRotation()
            );
        }

        for (final Map.Entry<Entity, ContactCandidate> entry : deepestByEntity.entrySet()) {
            final ContactCandidate contact = entry.getValue();
            simulation.queueEntityImpact(entry.getKey(), contact.normal(), contact.penetrationDepth());
        }
    }

    public void resolveSubLevelContacts(
            final TentacleEntity entity,
            final TentacleSimulation simulation,
            final SubLevelPhysicsSystem physicsSystem,
            final double timeStep
    ) {
        final long startedNanos = System.nanoTime();
        final Map<ServerSubLevel, Map<Integer, ShipContact>> contactsBySubLevel = new IdentityHashMap<>();
        final Set<ServerSubLevel> uniqueCandidates = Collections.newSetFromMap(new IdentityHashMap<>());
        int hitboxQueries = 0;
        int hitboxesTested = 0;
        int intersectingCandidates = 0;
        int blocksTested = 0;
        int nonEmptyShapes = 0;
        int shapeAabbCandidates = 0;
        int satContacts = 0;

        final List<WorldHitbox> worldHitboxes = this.transform(entity, 1.0F);
        if (worldHitboxes.isEmpty()) {
            return;
        }

        // The union contains every part's world AABB, so one broadphase lookup
        // returns a superset of the old per-part candidate lists.
        final List<ServerSubLevel> broadphaseCandidates = findIntersectingSubLevels(
                entity,
                encompassingBounds(worldHitboxes)
        );
        hitboxQueries = 1;

        for (final WorldHitbox hitbox : worldHitboxes) {
            hitboxesTested++;
            final AABB hitboxBounds = hitbox.bounds();

            for (final ServerSubLevel subLevel : broadphaseCandidates) {
                final var subLevelBounds = subLevel.boundingBox();
                if (subLevelBounds.maxX() < hitboxBounds.minX || subLevelBounds.minX() > hitboxBounds.maxX
                        || subLevelBounds.maxY() < hitboxBounds.minY || subLevelBounds.minY() > hitboxBounds.maxY
                        || subLevelBounds.maxZ() < hitboxBounds.minZ || subLevelBounds.minZ() > hitboxBounds.maxZ) {
                    continue;
                }
                intersectingCandidates++;
                uniqueCandidates.add(subLevel);

                final AABB localBounds = toLocalBounds(subLevel, hitboxBounds);
                final int minX = Mth.floor(localBounds.minX);
                final int minY = Mth.floor(localBounds.minY);
                final int minZ = Mth.floor(localBounds.minZ);
                final int maxX = Mth.floor(localBounds.maxX);
                final int maxY = Mth.floor(localBounds.maxY);
                final int maxZ = Mth.floor(localBounds.maxZ);
                ShipContact deepest = null;

                for (final BlockPos mutablePos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                    blocksTested++;
                    final BlockPos blockPos = mutablePos.immutable();
                    // toLocalBounds() already returns Sable plot-storage coordinates via logicalPose().
                    final BlockState state = subLevel.getLevel().getBlockState(blockPos);
                    final VoxelShape shape = state.getCollisionShape(
                            subLevel.getLevel(),
                            blockPos,
                            CollisionContext.empty()
                    );
                    if (shape.isEmpty()) {
                        continue;
                    }
                    nonEmptyShapes++;

                    for (final AABB localShape : shape.toAabbs()) {
                        final AABB positionedShape = localShape.move(
                                blockPos.getX(),
                                blockPos.getY(),
                                blockPos.getZ()
                        );
                        final WorldHitbox worldShape = transformSubLevelShape(subLevel, positionedShape);
                        if (!hitboxBounds.intersects(worldShape.bounds())) {
                            continue;
                        }
                        shapeAabbCandidates++;

                        final Optional<Penetration> penetration = hitbox.penetration(worldShape);
                        if (penetration.isPresent()) {
                            satContacts++;
                        }
                        if (penetration.isPresent()
                                && (deepest == null || penetration.get().depth() > deepest.penetration().depth())) {
                            deepest = new ShipContact(hitbox, penetration.get());
                        }
                    }
                }

                if (deepest != null) {
                    final Map<Integer, ShipContact> segmentContacts = contactsBySubLevel.computeIfAbsent(
                            subLevel,
                            ignored -> new HashMap<>()
                    );
                    final ShipContact previous = segmentContacts.get(hitbox.segmentIndex());
                    if (previous == null || deepest.penetration().depth() > previous.penetration().depth()) {
                        segmentContacts.put(hitbox.segmentIndex(), deepest);
                    }
                }
            }
        }

        int appliedImpulses = 0;
        for (final Map.Entry<ServerSubLevel, Map<Integer, ShipContact>> entry : contactsBySubLevel.entrySet()) {
            final ServerSubLevel subLevel = entry.getKey();
            final ForceTotal forces = new ForceTotal();

            for (final Map.Entry<Integer, ShipContact> segmentEntry : entry.getValue().entrySet()) {
                final int segmentIndex = segmentEntry.getKey();
                final ShipContact contact = segmentEntry.getValue();
                final Vec3 worldNormal = contact.penetration().normal();
                final double depth = contact.penetration().depth();

                simulation.applyBlockContact(segmentIndex, worldNormal, depth, entity.getSimulationRotation());

                final double impulseStrength = Math.min(
                        0.95,
                        (0.18 + Math.min(depth, 0.35) * 1.8) * Math.max(0.0, timeStep * 20.0)
                );
                final Vec3 worldImpulse = worldNormal.scale(-impulseStrength);
                final Vec3 localPoint = subLevel.logicalPose().transformPositionInverse(contact.hitbox().center());
                final Vector3f impulseInput = new Vector3f(
                        (float) worldImpulse.x,
                        (float) worldImpulse.y,
                        (float) worldImpulse.z
                );
                final org.joml.Vector3d localImpulse = subLevel.logicalPose().transformNormalInverse(
                        new org.joml.Vector3d(impulseInput.x, impulseInput.y, impulseInput.z),
                        new org.joml.Vector3d()
                );

                forces.applyImpulseAtPoint(
                        subLevel,
                        JOMLConversion.toJOML(localPoint),
                        localImpulse
                );
                appliedImpulses++;
            }

            final RigidBodyHandle handle = physicsSystem.getPhysicsHandle(subLevel);
            handle.applyForcesAndReset(forces);
        }

        if (entity.tickCount % 20 == 0
                && LAST_SHIP_PROBE_TICK.getOrDefault(entity, Integer.MIN_VALUE) != entity.tickCount) {
            LAST_SHIP_PROBE_TICK.put(entity, entity.tickCount);
            int arbitraryObjects = 0;
            for (final var ignored : physicsSystem.getArbitraryObjects()) {
                arbitraryObjects++;
            }
            final long elapsedMicros = (System.nanoTime() - startedNanos) / 1_000L;
            CreateKraken.LOGGER.info(
                    "[Create Kraken ship collision probe] tentacle={} dimension={} tick={} OBBQueries={} hitboxesTested={} uniqueSubLevels={} queryResults={} blocksTested={} nonEmptyBlockShapes={} shapeAABBCandidates={} SATContacts={} impulsesApplied={} arbitraryPhysicsObjects={} elapsedMicros={}",
                    entity.getUUID(),
                    physicsSystem.getLevel().dimension().location(),
                    entity.tickCount,
                    hitboxQueries,
                    hitboxesTested,
                    uniqueCandidates.size(),
                    intersectingCandidates,
                    blocksTested,
                    nonEmptyShapes,
                    shapeAabbCandidates,
                    satContacts,
                    appliedImpulses,
                    arbitraryObjects,
                    elapsedMicros
            );
        }
    }

    public PathCollisionSnapshotBuilder beginPathCollisionSnapshot(
            final TentacleEntity entity,
            final AABB searchBounds,
            final Vec3 clearance
    ) {
        final double broadClearance = Math.max(clearance.x, Math.max(clearance.y, clearance.z));
        final AABB collectionBounds = searchBounds.inflate(broadClearance);
        return new PathCollisionSnapshotBuilder(
                searchBounds,
                clearance,
                findIntersectingSubLevels(entity, collectionBounds).stream()
                        .map(subLevel -> PathSubLevelSnapshot.capture(subLevel))
                        .toList()
        );
    }

    public PathCollisionSnapshot createPathCollisionSnapshot(
            final TentacleEntity entity,
            final AABB searchBounds,
            final Vec3 clearance
    ) {
        final PathCollisionSnapshotBuilder builder = this.beginPathCollisionSnapshot(
                entity, searchBounds, clearance
        );
        builder.advance(MAX_INLINE_SUBLEVEL_QUERY_BLOCKS, MAX_INLINE_SUBLEVEL_QUERY_NANOS);
        return builder.isDone() ? builder.build() : null;
    }

    public static final class PathCollisionSnapshotBuilder {
        private static final int MAX_SHAPES = 16_384;

        private final AABB bounds;
        private final Vec3 clearance;
        private final List<PathSubLevelSnapshot> candidates;
        private final Map<BlockPos, List<WorldHitbox>> obstacles = new HashMap<>();

        private int candidateIndex;
        private int shapeCount;
        private ServerSubLevel currentSubLevel;
        private Pose3dc currentPose;
        private java.util.Iterator<BlockPos> positions;
        private boolean complete;
        private boolean failed;

        private PathCollisionSnapshotBuilder(
                final AABB bounds,
                final Vec3 clearance,
                final List<PathSubLevelSnapshot> candidates
        ) {
            this.bounds = bounds;
            this.clearance = clearance;
            this.candidates = List.copyOf(candidates);
            this.complete = this.candidates.isEmpty();
        }

        public int advance(final int maximumBlockPositions, final long maximumNanos) {
            if (this.complete || this.failed || maximumBlockPositions <= 0 || maximumNanos <= 0L) {
                return 0;
            }

            final long startedNanos = System.nanoTime();
            int processed = 0;
            while (processed < maximumBlockPositions
                    && System.nanoTime() - startedNanos < maximumNanos) {
                if (this.positions == null || !this.positions.hasNext()) {
                    if (!this.prepareNextSubLevel()) {
                        break;
                    }
                }

                final BlockPos blockPos = this.positions.next().immutable();
                processed++;
                final VoxelShape shape = this.currentSubLevel.getLevel().getBlockState(blockPos).getCollisionShape(
                        this.currentSubLevel.getLevel(),
                        blockPos,
                        CollisionContext.empty()
                );
                if (shape.isEmpty()) {
                    continue;
                }

                for (final AABB localShape : shape.toAabbs()) {
                    final AABB positionedShape = localShape.move(
                            blockPos.getX(),
                            blockPos.getY(),
                            blockPos.getZ()
                    );
                    final WorldHitbox worldShape = transformSubLevelShape(this.currentPose, positionedShape);
                    final AABB indexedBounds = worldShape.bounds().inflate(
                            this.clearance.x, this.clearance.y, this.clearance.z
                    );
                    if (!indexedBounds.intersects(this.bounds)) {
                        continue;
                    }
                    if (++this.shapeCount > MAX_SHAPES) {
                        this.failed = true;
                        this.complete = true;
                        return processed;
                    }

                    final int worldMinX = Mth.floor(indexedBounds.minX);
                    final int worldMinY = Mth.floor(indexedBounds.minY);
                    final int worldMinZ = Mth.floor(indexedBounds.minZ);
                    final int worldMaxX = Mth.floor(indexedBounds.maxX - 1.0E-6);
                    final int worldMaxY = Mth.floor(indexedBounds.maxY - 1.0E-6);
                    final int worldMaxZ = Mth.floor(indexedBounds.maxZ - 1.0E-6);
                    for (final BlockPos worldCell : BlockPos.betweenClosed(
                            worldMinX, worldMinY, worldMinZ, worldMaxX, worldMaxY, worldMaxZ
                    )) {
                        this.obstacles.computeIfAbsent(worldCell.immutable(), ignored -> new ArrayList<>())
                                .add(worldShape);
                    }
                }
            }

            if (this.positions == null || !this.positions.hasNext()) {
                this.prepareNextSubLevel();
            }
            return processed;
        }

        public boolean isDone() {
            return this.complete || this.failed;
        }

        public boolean failed() {
            return this.failed;
        }

        public PathCollisionSnapshot build() {
            if (!this.complete) {
                throw new IllegalStateException("SubLevel collision snapshot is not complete");
            }
            if (this.failed) {
                return null;
            }

            return new PathCollisionSnapshot(this.bounds, this.obstacles);
        }

        private boolean prepareNextSubLevel() {
            while (this.candidateIndex < this.candidates.size()) {
                final PathSubLevelSnapshot snapshot = this.candidates.get(this.candidateIndex++);
                final ServerSubLevel candidate = snapshot.subLevel();
                if (candidate.isRemoved()) {
                    continue;
                }
                this.currentSubLevel = candidate;
                this.currentPose = snapshot.pose();
                final AABB localBounds = toLocalBounds(this.currentPose, this.bounds.inflate(
                        Math.max(this.clearance.x, Math.max(this.clearance.y, this.clearance.z))
                ));
                final int minX = Mth.floor(localBounds.minX);
                final int minY = Mth.floor(localBounds.minY);
                final int minZ = Mth.floor(localBounds.minZ);
                final int maxX = Mth.floor(localBounds.maxX);
                final int maxY = Mth.floor(localBounds.maxY);
                final int maxZ = Mth.floor(localBounds.maxZ);
                this.positions = BlockPos.betweenClosed(
                        minX, minY, minZ, maxX, maxY, maxZ
                ).iterator();
                if (this.positions.hasNext()) {
                    return true;
                }
            }
            this.currentSubLevel = null;
            this.currentPose = null;
            this.positions = null;
            this.complete = true;
            return false;
        }
    }

    public static final class PathCollisionSnapshot {
        private final AABB bounds;
        private final Map<BlockPos, List<WorldHitbox>> obstacles;
        private final Set<WorldHitbox> tested = Collections.newSetFromMap(new IdentityHashMap<>());

        private PathCollisionSnapshot(
                final AABB bounds,
                final Map<BlockPos, List<WorldHitbox>> obstacles
        ) {
            this.bounds = bounds;
            this.obstacles = obstacles;
        }

        public boolean isSegmentClear(final Vec3 start, final Vec3 end, final Vec3 clearance) {
            return this.isSegmentClear(start, end, clearance, false);
        }

        public boolean isSegmentClear(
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
            if (!this.bounds.intersects(queryBounds)) {
                return true;
            }

            final int minX = Mth.floor(queryBounds.minX);
            final int minY = Mth.floor(queryBounds.minY);
            final int minZ = Mth.floor(queryBounds.minZ);
            final int maxX = Mth.floor(queryBounds.maxX - 1.0E-6);
            final int maxY = Mth.floor(queryBounds.maxY - 1.0E-6);
            final int maxZ = Mth.floor(queryBounds.maxZ - 1.0E-6);
            this.tested.clear();
            for (final BlockPos worldCell : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                final List<WorldHitbox> candidates = this.obstacles.get(worldCell);
                if (candidates == null) {
                    continue;
                }
                for (final WorldHitbox obstacle : candidates) {
                    final AABB obstacleBounds = obstacle.bounds();
                    final AABB expandedBounds = obstacleBounds.inflate(
                            clearance.x, clearance.y, clearance.z
                    );
                    if (!this.tested.add(obstacle) || !expandedBounds.intersects(queryBounds)
                            || !obstacle.intersectsSegment(start, end, clearance)) {
                        continue;
                    }
                    if (allowStartOverlap && isMovingOutOfClearance(
                            start, end, obstacleBounds, expandedBounds
                    )) {
                        continue;
                    }
                    return false;
                }
            }
            return true;
        }

        public int obstacleCount() {
            return this.obstacles.values().stream().mapToInt(List::size).sum();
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
                    Mth.clamp(start.x, obstacleBounds.minX, obstacleBounds.maxX),
                    Mth.clamp(start.y, obstacleBounds.minY, obstacleBounds.maxY),
                    Mth.clamp(start.z, obstacleBounds.minZ, obstacleBounds.maxZ)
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

    public SubLevelSegmentQuery createSubLevelSegmentQuery(
            final TentacleEntity entity,
            final AABB worldBounds
    ) {
        return this.createSubLevelSegmentQuery(entity, worldBounds, Long.MAX_VALUE);
    }

    public SubLevelSegmentQuery createSubLevelSegmentQuery(
            final TentacleEntity entity,
            final AABB worldBounds,
            final long deadlineNanos
    ) {
        final List<PathSubLevelSnapshot> candidates = findIntersectingSubLevels(entity, worldBounds).stream()
                .map(subLevel -> PathSubLevelSnapshot.capture(subLevel))
                .toList();
        return new SubLevelSegmentQuery(worldBounds, candidates, deadlineNanos);
    }

    public boolean isSegmentClearThroughSubLevels(
            final TentacleEntity entity,
            final Vec3 start,
            final Vec3 end,
            final double clearance
    ) {
        final AABB queryBounds = new AABB(
                Math.min(start.x, end.x) - clearance,
                Math.min(start.y, end.y) - clearance,
                Math.min(start.z, end.z) - clearance,
                Math.max(start.x, end.x) + clearance,
                Math.max(start.y, end.y) + clearance,
                Math.max(start.z, end.z) + clearance
        );
        return this.createSubLevelSegmentQuery(entity, queryBounds)
                .isSegmentClear(start, end, clearance);
    }

    private record SubLevelBlockKey(ServerSubLevel subLevel, BlockPos blockPosition) {
    }

    public static final class SubLevelSegmentQuery {
        private final AABB searchBounds;
        private final List<PathSubLevelSnapshot> candidates;
        private final Map<SubLevelBlockKey, List<WorldHitbox>> shapeCache = new HashMap<>();
        private final long deadlineNanos;
        private int blockPositionsVisited;
        private int collisionShapesVisited;
        private boolean budgetExceeded;

        private SubLevelSegmentQuery(
                final AABB searchBounds,
                final List<PathSubLevelSnapshot> candidates,
                final long deadlineNanos
        ) {
            this.searchBounds = searchBounds;
            this.candidates = List.copyOf(candidates);
            this.deadlineNanos = Math.min(
                    deadlineNanos,
                    System.nanoTime() + MAX_INLINE_SUBLEVEL_QUERY_NANOS
            );
        }

        public boolean isSegmentClear(
                final Vec3 start,
                final Vec3 end,
                final double clearance
        ) {
            if (this.budgetExceeded || System.nanoTime() - this.deadlineNanos >= 0L) {
                this.budgetExceeded = true;
                return false;
            }

            final AABB queryBounds = new AABB(
                    Math.min(start.x, end.x) - clearance,
                    Math.min(start.y, end.y) - clearance,
                    Math.min(start.z, end.z) - clearance,
                    Math.max(start.x, end.x) + clearance,
                    Math.max(start.y, end.y) + clearance,
                    Math.max(start.z, end.z) + clearance
            );
            if (!this.searchBounds.intersects(queryBounds)) {
                this.budgetExceeded = true;
                return false;
            }

            for (final PathSubLevelSnapshot snapshot : this.candidates) {
                final ServerSubLevel subLevel = snapshot.subLevel();
                if (subLevel.isRemoved()) {
                    continue;
                }
                final AABB worldBounds = snapshot.worldBounds();
                if (worldBounds.maxX < queryBounds.minX || worldBounds.minX > queryBounds.maxX
                        || worldBounds.maxY < queryBounds.minY || worldBounds.minY > queryBounds.maxY
                        || worldBounds.maxZ < queryBounds.minZ || worldBounds.minZ > queryBounds.maxZ) {
                    continue;
                }

                final AABB localBounds = toLocalBounds(snapshot.pose(), queryBounds);
                final int minX = Mth.floor(localBounds.minX);
                final int minY = Mth.floor(localBounds.minY);
                final int minZ = Mth.floor(localBounds.minZ);
                final int maxX = Mth.floor(localBounds.maxX);
                final int maxY = Mth.floor(localBounds.maxY);
                final int maxZ = Mth.floor(localBounds.maxZ);

                for (final BlockPos mutablePos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                    if (++this.blockPositionsVisited > MAX_INLINE_SUBLEVEL_QUERY_BLOCKS
                            || System.nanoTime() - this.deadlineNanos >= 0L) {
                        this.budgetExceeded = true;
                        return false;
                    }

                    final BlockPos blockPosition = mutablePos.immutable();
                    final SubLevelBlockKey key = new SubLevelBlockKey(subLevel, blockPosition);
                    List<WorldHitbox> obstacles = this.shapeCache.get(key);
                    if (obstacles == null) {
                        final BlockState state = subLevel.getLevel().getBlockState(blockPosition);
                        final VoxelShape shape = state.getCollisionShape(
                                subLevel.getLevel(),
                                blockPosition,
                                CollisionContext.empty()
                        );
                        if (shape.isEmpty()) {
                            obstacles = List.of();
                        } else {
                            final List<AABB> localShapes = shape.toAabbs();
                            final List<WorldHitbox> transformed = new ArrayList<>(localShapes.size());
                            for (final AABB localShape : localShapes) {
                                if (++this.collisionShapesVisited > MAX_INLINE_SUBLEVEL_QUERY_SHAPES
                                        || System.nanoTime() - this.deadlineNanos >= 0L) {
                                    this.budgetExceeded = true;
                                    return false;
                                }
                                final AABB positionedShape = localShape.move(
                                        blockPosition.getX(),
                                        blockPosition.getY(),
                                        blockPosition.getZ()
                                );
                                transformed.add(transformSubLevelShape(snapshot.pose(), positionedShape));
                            }
                            obstacles = List.copyOf(transformed);
                        }
                        this.shapeCache.put(key, obstacles);
                    }

                    for (final WorldHitbox obstacle : obstacles) {
                        if (obstacle.bounds().inflate(clearance).intersects(queryBounds)
                                && obstacle.intersectsSegment(start, end, clearance)) {
                            return false;
                        }
                    }
                }
            }
            return true;
        }

        public boolean budgetExceeded() {
            return this.budgetExceeded;
        }

        public boolean hasCandidates() {
            return !this.candidates.isEmpty();
        }

        public int blockPositionsVisited() {
            return this.blockPositionsVisited;
        }
    }

    public boolean touchesTipSegment(final TentacleEntity entity, final AABB targetBounds) {
        final AABB contactBounds = targetBounds.inflate(0.035);
        for (final WorldHitbox hitbox : this.transform(entity, 1.0F)) {
            if (hitbox.segmentIndex() != TentacleSimulation.SEGMENT_COUNT - 1
                    || !hitbox.bounds().intersects(contactBounds)) {
                continue;
            }
            if (hitbox.intersects(contactBounds)) {
                return true;
            }
        }
        return false;
    }

    public int terminalContactSegment(final TentacleEntity entity, final AABB targetBounds) {
        final AABB contactBounds = targetBounds.inflate(0.035);
        final Vec3 targetCenter = contactBounds.getCenter();
        int contactSegment = -1;
        double shallowestPenetration = Double.POSITIVE_INFINITY;
        double closestCenterDistance = Double.POSITIVE_INFINITY;
        for (final WorldHitbox hitbox : this.transform(entity, 1.0F)) {
            if (hitbox.segmentIndex() < 7 || hitbox.segmentIndex() >= TentacleSimulation.SEGMENT_COUNT
                    || !hitbox.bounds().intersects(contactBounds)) {
                continue;
            }
            final Optional<Penetration> penetration = hitbox.penetration(contactBounds);
            if (penetration.isEmpty()) {
                continue;
            }
            final double depth = penetration.get().depth();
            final double centerDistance = hitbox.center().distanceToSqr(targetCenter);
            if (depth < shallowestPenetration - SAT_EPSILON
                    || Math.abs(depth - shallowestPenetration) <= SAT_EPSILON
                    && centerDistance < closestCenterDistance) {
                shallowestPenetration = depth;
                closestCenterDistance = centerDistance;
                contactSegment = hitbox.segmentIndex();
            }
        }
        return contactSegment;
    }

    public boolean touchesTerminalSegments(final TentacleEntity entity, final AABB targetBounds) {
        return this.terminalContactSegment(entity, targetBounds) >= 7;
    }

    public boolean intersects(final TentacleEntity entity, final AABB targetBounds) {
        return this.deepestPenetration(entity, targetBounds).isPresent();
    }

    public Optional<Penetration> deepestPenetration(
            final TentacleEntity entity,
            final AABB targetBounds
    ) {
        Penetration deepest = null;

        for (final WorldHitbox hitbox : this.transform(entity, 1.0F)) {
            if (!hitbox.bounds().intersects(targetBounds)) {
                continue;
            }

            final Optional<Penetration> penetration = hitbox.penetration(targetBounds);
            if (penetration.isPresent()
                    && (deepest == null || penetration.get().depth() > deepest.depth())) {
                deepest = penetration.get();
            }
        }

        return Optional.ofNullable(deepest);
    }

    public Optional<WorldHitboxHit> clip(
            final TentacleEntity entity,
            final Vec3 start,
            final Vec3 end,
            final float partialTick
    ) {
        WorldHitboxHit nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;

        for (final WorldHitbox hitbox : this.transform(entity, partialTick)) {
            final Optional<Vec3> point = hitbox.clip(start, end);
            if (point.isEmpty()) {
                continue;
            }

            final double distance = start.distanceToSqr(point.get());
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = new WorldHitboxHit(hitbox, point.get(), Math.sqrt(distance));
            }
        }

        return Optional.ofNullable(nearest);
    }

    public CollisionSnapshot snapshotHitboxes(final TentacleEntity entity) {
        final List<WorldHitbox> worldHitboxes = this.transform(entity, 1.0F);
        return worldHitboxes.isEmpty()
                ? CollisionSnapshot.EMPTY
                : new CollisionSnapshot(worldHitboxes, List.of(), List.of());
    }

    public CollisionSnapshot scan(final TentacleEntity entity) {
        final List<WorldHitbox> worldHitboxes = this.transform(entity, 1.0F);
        if (worldHitboxes.isEmpty()) {
            return CollisionSnapshot.EMPTY;
        }

        final AABB broadPhaseBounds = encompassingBounds(worldHitboxes);
        final List<EntityContact> entityContacts = new ArrayList<>();

        for (final Entity target : entity.level().getEntities(entity, broadPhaseBounds)) {
            if (!target.isAlive() || target.isSpectator()) {
                continue;
            }

            final AABB targetBounds = target.getBoundingBox();
            for (final WorldHitbox hitbox : worldHitboxes) {
                if (hitbox.bounds().intersects(targetBounds) && hitbox.intersects(targetBounds)) {
                    entityContacts.add(new EntityContact(
                            target,
                            hitbox.segmentIndex(),
                            hitbox.partIndex(),
                            hitbox.kind()
                    ));
                }
            }
        }

        final LinkedHashSet<BlockContact> blockContacts = new LinkedHashSet<>();
        for (final WorldHitbox hitbox : worldHitboxes) {
            final AABB bounds = hitbox.bounds();
            final int minX = Mth.floor(bounds.minX);
            final int minY = Mth.floor(bounds.minY);
            final int minZ = Mth.floor(bounds.minZ);
            final int maxX = Mth.floor(bounds.maxX);
            final int maxY = Mth.floor(bounds.maxY);
            final int maxZ = Mth.floor(bounds.maxZ);

            for (final BlockPos mutablePos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                final BlockPos blockPos = mutablePos.immutable();
                final BlockState state = entity.level().getBlockState(blockPos);
                final VoxelShape shape = state.getCollisionShape(
                        entity.level(),
                        blockPos,
                        CollisionContext.of(entity)
                );

                if (shape.isEmpty()) {
                    continue;
                }

                for (final AABB localShapeBounds : shape.toAabbs()) {
                    final AABB worldShapeBounds = localShapeBounds.move(
                            blockPos.getX(),
                            blockPos.getY(),
                            blockPos.getZ()
                    );

                    if (bounds.intersects(worldShapeBounds) && hitbox.intersects(worldShapeBounds)) {
                        blockContacts.add(new BlockContact(
                                blockPos,
                                hitbox.segmentIndex(),
                                hitbox.partIndex(),
                                hitbox.kind()
                        ));
                        break;
                    }
                }
            }
        }

        return new CollisionSnapshot(worldHitboxes, List.copyOf(blockContacts), entityContacts);
    }

    private static List<ServerSubLevel> findIntersectingSubLevels(
            final TentacleEntity entity,
            final AABB worldBounds
    ) {
        final BoundingBox3d queryBounds = new BoundingBox3d(
                worldBounds.minX,
                worldBounds.minY,
                worldBounds.minZ,
                worldBounds.maxX,
                worldBounds.maxY,
                worldBounds.maxZ
        );
        final List<ServerSubLevel> result = new ArrayList<>();

        for (final SubLevel candidate : Sable.HELPER.getAllIntersecting(entity.level(), queryBounds)) {
            if (candidate instanceof ServerSubLevel serverSubLevel && !serverSubLevel.isRemoved()) {
                result.add(serverSubLevel);
            }
        }

        return result;
    }

    private static AABB toLocalBounds(final ServerSubLevel subLevel, final AABB worldBounds) {
        return toLocalBounds(subLevel.logicalPose(), worldBounds);
    }

    private static AABB toLocalBounds(final Pose3dc pose, final AABB worldBounds) {
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;

        for (int x = 0; x <= 1; x++) {
            for (int y = 0; y <= 1; y++) {
                for (int z = 0; z <= 1; z++) {
                    final Vec3 worldPoint = new Vec3(
                            x == 0 ? worldBounds.minX : worldBounds.maxX,
                            y == 0 ? worldBounds.minY : worldBounds.maxY,
                            z == 0 ? worldBounds.minZ : worldBounds.maxZ
                    );
                    final Vec3 localPoint = pose.transformPositionInverse(worldPoint);
                    minX = Math.min(minX, localPoint.x);
                    minY = Math.min(minY, localPoint.y);
                    minZ = Math.min(minZ, localPoint.z);
                    maxX = Math.max(maxX, localPoint.x);
                    maxY = Math.max(maxY, localPoint.y);
                    maxZ = Math.max(maxZ, localPoint.z);
                }
            }
        }

        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private record PathSubLevelSnapshot(ServerSubLevel subLevel, Pose3d pose, AABB worldBounds) {
        private static PathSubLevelSnapshot capture(final ServerSubLevel subLevel) {
            final Pose3d pose = new Pose3d(subLevel.logicalPose());
            final var bounds = subLevel.boundingBox();
            return new PathSubLevelSnapshot(
                    subLevel,
                    pose,
                    new AABB(
                            bounds.minX(), bounds.minY(), bounds.minZ(),
                            bounds.maxX(), bounds.maxY(), bounds.maxZ()
                    )
            );
        }
    }

    private static WorldHitbox transformSubLevelShape(
            final ServerSubLevel subLevel,
            final AABB localBounds
    ) {
        return transformSubLevelShape(subLevel.logicalPose(), localBounds);
    }

    private static WorldHitbox transformSubLevelShape(
            final Pose3dc pose,
            final AABB localBounds
    ) {
        final Vec3 localCenter = new Vec3(
                (localBounds.minX + localBounds.maxX) * 0.5,
                (localBounds.minY + localBounds.maxY) * 0.5,
                (localBounds.minZ + localBounds.maxZ) * 0.5
        );
        final Vec3 worldCenter = pose.transformPosition(localCenter);
        final Vec3 axisX = pose.transformPosition(localCenter.add(1.0, 0.0, 0.0))
                .subtract(worldCenter).normalize();
        final Vec3 axisY = pose.transformPosition(localCenter.add(0.0, 1.0, 0.0))
                .subtract(worldCenter).normalize();
        final Vec3 axisZ = pose.transformPosition(localCenter.add(0.0, 0.0, 1.0))
                .subtract(worldCenter).normalize();
        final Vec3 halfExtents = new Vec3(
                (localBounds.maxX - localBounds.minX) * 0.5,
                (localBounds.maxY - localBounds.minY) * 0.5,
                (localBounds.maxZ - localBounds.minZ) * 0.5
        );

        return new WorldHitbox(
                -1,
                -1,
                AccurateHitbox.PartKind.BODY,
                worldCenter,
                halfExtents,
                axisX,
                axisY,
                axisZ
        );
    }

    private static AABB encompassingBounds(final List<WorldHitbox> hitboxes) {
        AABB result = hitboxes.get(0).bounds();
        for (int i = 1; i < hitboxes.size(); i++) {
            result = result.minmax(hitboxes.get(i).bounds());
        }
        return result;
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

    private static SegmentCollisionRig load() {
        try (InputStream input = SegmentCollisionRig.class.getResourceAsStream(MODEL_RESOURCE)) {
            if (input == null) {
                throw new IllegalStateException("Missing packaged model resource " + MODEL_RESOURCE);
            }

            try (Reader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
                final JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                final Map<String, JsonObject> groupsByUuid = indexByUuid(root.getAsJsonArray("groups"));
                final Map<String, JsonObject> elementsByUuid = indexByUuid(root.getAsJsonArray("elements"));
                final JsonObject rootNode = root.getAsJsonArray("outliner").get(0).getAsJsonObject();
                final JsonArray segmentNodes = rootNode.getAsJsonArray("children");
                final List<SegmentHitboxGroup> groups = new ArrayList<>();

                for (final JsonElement segmentElement : segmentNodes) {
                    final JsonObject segmentNode = segmentElement.getAsJsonObject();
                    final JsonObject group = groupsByUuid.get(segmentNode.get("uuid").getAsString());
                    if (group == null) {
                        throw new IllegalStateException("Missing Blockbench group data");
                    }

                    final String name = group.get("name").getAsString();
                    if (!name.startsWith("segment_")) {
                        continue;
                    }

                    final Vec3 pivot = readVector(group.getAsJsonArray("origin"));
                    final List<AccurateHitbox> parts = new ArrayList<>();

                    for (final JsonElement child : segmentNode.getAsJsonArray("children")) {
                        final JsonObject element = elementsByUuid.get(child.getAsString());
                        if (element == null || !"cube".equals(element.get("type").getAsString())) {
                            continue;
                        }

                        final Vec3 from = readVector(element.getAsJsonArray("from"));
                        final Vec3 to = readVector(element.getAsJsonArray("to"));
                        final int partIndex = parts.size();
                        parts.add(new AccurateHitbox(
                                partIndex,
                                partIndex == 0 ? AccurateHitbox.PartKind.BODY : AccurateHitbox.PartKind.DETAIL,
                                from.subtract(pivot),
                                to.subtract(pivot)
                        ));
                    }

                    if (parts.isEmpty()) {
                        throw new IllegalStateException("Blockbench segment has no hitbox parts: " + name);
                    }

                    groups.add(new SegmentHitboxGroup(groups.size(), name, parts));
                }

                if (groups.size() != TentacleSimulation.SEGMENT_COUNT) {
                    throw new IllegalStateException(
                            "Expected " + TentacleSimulation.SEGMENT_COUNT + " hitbox groups, found " + groups.size()
                    );
                }

                final SegmentCollisionRig rig = new SegmentCollisionRig(groups);
                if (rig.partCount() != 42) {
                    throw new IllegalStateException("Expected 42 model hitbox parts, found " + rig.partCount());
                }
                return rig;
            }
        } catch (final Exception exception) {
            throw new IllegalStateException("Could not load the authoritative tentacle hitbox geometry", exception);
        }
    }

    private static Map<String, JsonObject> indexByUuid(final JsonArray array) {
        final Map<String, JsonObject> indexed = new HashMap<>();
        for (final JsonElement element : array) {
            final JsonObject object = element.getAsJsonObject();
            indexed.put(object.get("uuid").getAsString(), object);
        }
        return indexed;
    }

    private static Vec3 readVector(final JsonArray array) {
        return new Vec3(
                array.get(0).getAsDouble(),
                array.get(1).getAsDouble(),
                array.get(2).getAsDouble()
        );
    }

    private static final class Holder {
        private static final SegmentCollisionRig INSTANCE = load();
    }

    public record CollisionSnapshot(
            List<WorldHitbox> hitboxes,
            List<BlockContact> blockContacts,
            List<EntityContact> entityContacts
    ) {
        private static final CollisionSnapshot EMPTY = new CollisionSnapshot(List.of(), List.of(), List.of());

        public CollisionSnapshot {
            hitboxes = List.copyOf(hitboxes);
            blockContacts = List.copyOf(blockContacts);
            entityContacts = List.copyOf(entityContacts);
        }
    }

    public record BlockContact(
            BlockPos blockPos,
            int segmentIndex,
            int partIndex,
            AccurateHitbox.PartKind kind
    ) {
    }

    public record EntityContact(
            Entity entity,
            int segmentIndex,
            int partIndex,
            AccurateHitbox.PartKind kind
    ) {
    }

    public record Penetration(Vec3 normal, double depth) {
    }

    private record ShipContact(WorldHitbox hitbox, Penetration penetration) {
    }

    private record ContactCandidate(Vec3 normal, double penetrationDepth) {
        private Penetration penetration() {
            return new Penetration(this.normal, this.penetrationDepth);
        }
    }

    public record WorldHitboxHit(WorldHitbox hitbox, Vec3 location, double distance) {
    }

    public static final class WorldHitbox {
        private static final Vec3[] WORLD_AXES = {
                new Vec3(1.0, 0.0, 0.0),
                new Vec3(0.0, 1.0, 0.0),
                new Vec3(0.0, 0.0, 1.0)
        };

        private final int segmentIndex;
        private final int partIndex;
        private final AccurateHitbox.PartKind kind;
        private final Vec3 center;
        private final Vec3 halfExtents;
        private final Quaternionf rotation;
        private final Vec3[] axes;

        private WorldHitbox(
                final int segmentIndex,
                final int partIndex,
                final AccurateHitbox.PartKind kind,
                final Vec3 center,
                final Vec3 halfExtents,
                final Quaternionf rotation
        ) {
            this.segmentIndex = segmentIndex;
            this.partIndex = partIndex;
            this.kind = kind;
            this.center = center;
            this.halfExtents = halfExtents;
            this.rotation = new Quaternionf(rotation);
            this.axes = new Vec3[]{
                    rotate(WORLD_AXES[0], this.rotation),
                    rotate(WORLD_AXES[1], this.rotation),
                    rotate(WORLD_AXES[2], this.rotation)
            };
        }

        private WorldHitbox(
                final int segmentIndex,
                final int partIndex,
                final AccurateHitbox.PartKind kind,
                final Vec3 center,
                final Vec3 halfExtents,
                final Vec3 axisX,
                final Vec3 axisY,
                final Vec3 axisZ
        ) {
            this.segmentIndex = segmentIndex;
            this.partIndex = partIndex;
            this.kind = kind;
            this.center = center;
            this.halfExtents = halfExtents;
            this.rotation = new Quaternionf();
            this.axes = new Vec3[]{axisX.normalize(), axisY.normalize(), axisZ.normalize()};
        }

        public int segmentIndex() {
            return this.segmentIndex;
        }

        public int partIndex() {
            return this.partIndex;
        }

        public AccurateHitbox.PartKind kind() {
            return this.kind;
        }

        public Vec3 center() {
            return this.center;
        }

        public Vec3 axis(final int index) {
            return this.axes[Mth.clamp(index, 0, 2)];
        }

        public Vec3 corner(final int x, final int y, final int z) {
            return this.center
                    .add(this.axes[0].scale(this.halfExtents.x * x))
                    .add(this.axes[1].scale(this.halfExtents.y * y))
                    .add(this.axes[2].scale(this.halfExtents.z * z));
        }

        public Vec3 halfExtents() {
            return this.halfExtents;
        }

        public Quaternionf rotation() {
            return new Quaternionf(this.rotation);
        }

        public AABB bounds() {
            final double x = Math.abs(this.axes[0].x) * this.halfExtents.x
                    + Math.abs(this.axes[1].x) * this.halfExtents.y
                    + Math.abs(this.axes[2].x) * this.halfExtents.z;
            final double y = Math.abs(this.axes[0].y) * this.halfExtents.x
                    + Math.abs(this.axes[1].y) * this.halfExtents.y
                    + Math.abs(this.axes[2].y) * this.halfExtents.z;
            final double z = Math.abs(this.axes[0].z) * this.halfExtents.x
                    + Math.abs(this.axes[1].z) * this.halfExtents.y
                    + Math.abs(this.axes[2].z) * this.halfExtents.z;

            return new AABB(
                    this.center.x - x,
                    this.center.y - y,
                    this.center.z - z,
                    this.center.x + x,
                    this.center.y + y,
                    this.center.z + z
            );
        }

        public boolean contains(final Vec3 point) {
            final Vec3 local = rotate(point.subtract(this.center), new Quaternionf(this.rotation).invert());
            return Math.abs(local.x) <= this.halfExtents.x + SAT_EPSILON
                    && Math.abs(local.y) <= this.halfExtents.y + SAT_EPSILON
                    && Math.abs(local.z) <= this.halfExtents.z + SAT_EPSILON;
        }

        public Optional<Penetration> penetration(final AABB other) {
            final Vec3 otherCenter = new Vec3(
                    (other.minX + other.maxX) * 0.5,
                    (other.minY + other.maxY) * 0.5,
                    (other.minZ + other.maxZ) * 0.5
            );
            final Vec3 otherHalf = new Vec3(
                    (other.maxX - other.minX) * 0.5,
                    (other.maxY - other.minY) * 0.5,
                    (other.maxZ - other.minZ) * 0.5
            );
            final Vec3 centerDelta = this.center.subtract(otherCenter);
            double minimumDepth = Double.POSITIVE_INFINITY;
            Vec3 minimumNormal = null;

            for (final Vec3 axis : this.axes) {
                final PenetrationAxisResult result = this.testPenetrationAxis(axis, centerDelta, otherHalf);
                if (result.depth() <= SAT_EPSILON) {
                    return Optional.empty();
                }
                if (result.depth() < minimumDepth) {
                    minimumDepth = result.depth();
                    minimumNormal = result.normal();
                }
            }

            for (final Vec3 axis : WORLD_AXES) {
                final PenetrationAxisResult result = this.testPenetrationAxis(axis, centerDelta, otherHalf);
                if (result.depth() <= SAT_EPSILON) {
                    return Optional.empty();
                }
                if (result.depth() < minimumDepth) {
                    minimumDepth = result.depth();
                    minimumNormal = result.normal();
                }
            }

            for (final Vec3 first : this.axes) {
                for (final Vec3 second : WORLD_AXES) {
                    final PenetrationAxisResult result = this.testPenetrationAxis(
                            first.cross(second),
                            centerDelta,
                            otherHalf
                    );
                    if (result.depth() <= SAT_EPSILON) {
                        return Optional.empty();
                    }
                    if (result.depth() < minimumDepth) {
                        minimumDepth = result.depth();
                        minimumNormal = result.normal();
                    }
                }
            }

            return minimumNormal == null
                    ? Optional.empty()
                    : Optional.of(new Penetration(minimumNormal, minimumDepth));
        }

        public Optional<Penetration> penetration(final WorldHitbox other) {
            final Vec3 centerDelta = this.center.subtract(other.center);
            double minimumDepth = Double.POSITIVE_INFINITY;
            Vec3 minimumNormal = null;

            for (final Vec3 axis : this.axes) {
                final PenetrationAxisResult result = this.testPenetrationAxis(axis, centerDelta, other);
                if (result.depth() <= SAT_EPSILON) {
                    return Optional.empty();
                }
                if (result.depth() < minimumDepth) {
                    minimumDepth = result.depth();
                    minimumNormal = result.normal();
                }
            }

            for (final Vec3 axis : other.axes) {
                final PenetrationAxisResult result = this.testPenetrationAxis(axis, centerDelta, other);
                if (result.depth() <= SAT_EPSILON) {
                    return Optional.empty();
                }
                if (result.depth() < minimumDepth) {
                    minimumDepth = result.depth();
                    minimumNormal = result.normal();
                }
            }

            for (final Vec3 first : this.axes) {
                for (final Vec3 second : other.axes) {
                    final PenetrationAxisResult result = this.testPenetrationAxis(
                            first.cross(second),
                            centerDelta,
                            other
                    );
                    if (result.depth() <= SAT_EPSILON) {
                        return Optional.empty();
                    }
                    if (result.depth() < minimumDepth) {
                        minimumDepth = result.depth();
                        minimumNormal = result.normal();
                    }
                }
            }

            return minimumNormal == null
                    ? Optional.empty()
                    : Optional.of(new Penetration(minimumNormal, minimumDepth));
        }

        private PenetrationAxisResult testPenetrationAxis(
                final Vec3 axis,
                final Vec3 centerDelta,
                final WorldHitbox other
        ) {
            final double lengthSqr = axis.lengthSqr();
            if (lengthSqr < 1.0E-12) {
                return new PenetrationAxisResult(Double.POSITIVE_INFINITY, Vec3.ZERO);
            }

            final Vec3 normalizedAxis = axis.scale(1.0 / Math.sqrt(lengthSqr));
            final double thisRadius = this.projectedRadius(normalizedAxis);
            final double otherRadius = other.projectedRadius(normalizedAxis);
            final double signedDistance = centerDelta.dot(normalizedAxis);
            final double depth = thisRadius + otherRadius - Math.abs(signedDistance);
            final Vec3 normal = signedDistance < 0.0 ? normalizedAxis.scale(-1.0) : normalizedAxis;
            return new PenetrationAxisResult(depth, normal);
        }

        private double projectedRadius(final Vec3 normalizedAxis) {
            return this.halfExtents.x * Math.abs(normalizedAxis.dot(this.axes[0]))
                    + this.halfExtents.y * Math.abs(normalizedAxis.dot(this.axes[1]))
                    + this.halfExtents.z * Math.abs(normalizedAxis.dot(this.axes[2]));
        }

        private PenetrationAxisResult testPenetrationAxis(
                final Vec3 axis,
                final Vec3 centerDelta,
                final Vec3 otherHalf
        ) {
            final double lengthSqr = axis.lengthSqr();
            if (lengthSqr < 1.0E-12) {
                return new PenetrationAxisResult(Double.POSITIVE_INFINITY, Vec3.ZERO);
            }

            final Vec3 normalizedAxis = axis.scale(1.0 / Math.sqrt(lengthSqr));
            final double thisRadius = this.halfExtents.x * Math.abs(normalizedAxis.dot(this.axes[0]))
                    + this.halfExtents.y * Math.abs(normalizedAxis.dot(this.axes[1]))
                    + this.halfExtents.z * Math.abs(normalizedAxis.dot(this.axes[2]));
            final double otherRadius = otherHalf.x * Math.abs(normalizedAxis.x)
                    + otherHalf.y * Math.abs(normalizedAxis.y)
                    + otherHalf.z * Math.abs(normalizedAxis.z);
            final double signedDistance = centerDelta.dot(normalizedAxis);
            final double depth = thisRadius + otherRadius - Math.abs(signedDistance);
            final Vec3 normal = signedDistance < 0.0 ? normalizedAxis.scale(-1.0) : normalizedAxis;
            return new PenetrationAxisResult(depth, normal);
        }

        private record PenetrationAxisResult(double depth, Vec3 normal) {
        }

        public boolean intersects(final AABB other) {
            final Vec3 otherCenter = new Vec3(
                    (other.minX + other.maxX) * 0.5,
                    (other.minY + other.maxY) * 0.5,
                    (other.minZ + other.maxZ) * 0.5
            );
            final Vec3 otherHalf = new Vec3(
                    (other.maxX - other.minX) * 0.5,
                    (other.maxY - other.minY) * 0.5,
                    (other.maxZ - other.minZ) * 0.5
            );
            final Vec3 centerDelta = otherCenter.subtract(this.center);

            for (final Vec3 axis : this.axes) {
                if (separated(axis, centerDelta, otherHalf)) {
                    return false;
                }
            }
            for (final Vec3 axis : WORLD_AXES) {
                if (separated(axis, centerDelta, otherHalf)) {
                    return false;
                }
            }
            for (final Vec3 first : this.axes) {
                for (final Vec3 second : WORLD_AXES) {
                    if (separated(first.cross(second), centerDelta, otherHalf)) {
                        return false;
                    }
                }
            }
            return true;
        }

        public boolean intersectsSegment(final Vec3 start, final Vec3 end, final double padding) {
            return this.intersectsSegment(start, end, new Vec3(padding, padding, padding));
        }

        public boolean intersectsSegment(final Vec3 start, final Vec3 end, final Vec3 padding) {
            final Vec3 relativeStart = start.subtract(this.center);
            final Vec3 direction = end.subtract(start);
            final double extentX = this.halfExtents.x
                    + Math.abs(this.axes[0].x) * padding.x
                    + Math.abs(this.axes[0].y) * padding.y
                    + Math.abs(this.axes[0].z) * padding.z;
            final double extentY = this.halfExtents.y
                    + Math.abs(this.axes[1].x) * padding.x
                    + Math.abs(this.axes[1].y) * padding.y
                    + Math.abs(this.axes[1].z) * padding.z;
            final double extentZ = this.halfExtents.z
                    + Math.abs(this.axes[2].x) * padding.x
                    + Math.abs(this.axes[2].y) * padding.y
                    + Math.abs(this.axes[2].z) * padding.z;
            final double originX = relativeStart.dot(this.axes[0]);
            final double originY = relativeStart.dot(this.axes[1]);
            final double originZ = relativeStart.dot(this.axes[2]);
            final double directionX = direction.dot(this.axes[0]);
            final double directionY = direction.dot(this.axes[1]);
            final double directionZ = direction.dot(this.axes[2]);

            double minimum = 0.0;
            double maximum = 1.0;

            if (Math.abs(directionX) < 1.0E-12) {
                if (originX < -extentX || originX > extentX) return false;
            } else {
                double first = (-extentX - originX) / directionX;
                double second = (extentX - originX) / directionX;
                if (first > second) { final double swap = first; first = second; second = swap; }
                minimum = Math.max(minimum, first);
                maximum = Math.min(maximum, second);
                if (minimum > maximum) return false;
            }

            if (Math.abs(directionY) < 1.0E-12) {
                if (originY < -extentY || originY > extentY) return false;
            } else {
                double first = (-extentY - originY) / directionY;
                double second = (extentY - originY) / directionY;
                if (first > second) { final double swap = first; first = second; second = swap; }
                minimum = Math.max(minimum, first);
                maximum = Math.min(maximum, second);
                if (minimum > maximum) return false;
            }

            if (Math.abs(directionZ) < 1.0E-12) {
                if (originZ < -extentZ || originZ > extentZ) return false;
            } else {
                double first = (-extentZ - originZ) / directionZ;
                double second = (extentZ - originZ) / directionZ;
                if (first > second) { final double swap = first; first = second; second = swap; }
                minimum = Math.max(minimum, first);
                maximum = Math.min(maximum, second);
                if (minimum > maximum) return false;
            }
            return maximum >= 0.0 && minimum <= 1.0;
        }

        public Optional<Vec3> clip(final Vec3 start, final Vec3 end) {
            final Quaternionf inverse = new Quaternionf(this.rotation).invert();
            final Vec3 localStart = rotate(start.subtract(this.center), inverse);
            final Vec3 localEnd = rotate(end.subtract(this.center), inverse);
            final Vec3 direction = localEnd.subtract(localStart);

            double minimum = 0.0;
            double maximum = 1.0;

            final double[] origins = {localStart.x, localStart.y, localStart.z};
            final double[] directions = {direction.x, direction.y, direction.z};
            final double[] extents = {this.halfExtents.x, this.halfExtents.y, this.halfExtents.z};

            for (int axis = 0; axis < 3; axis++) {
                if (Math.abs(directions[axis]) < 1.0E-12) {
                    if (origins[axis] < -extents[axis] || origins[axis] > extents[axis]) {
                        return Optional.empty();
                    }
                    continue;
                }

                double first = (-extents[axis] - origins[axis]) / directions[axis];
                double second = (extents[axis] - origins[axis]) / directions[axis];
                if (first > second) {
                    final double swap = first;
                    first = second;
                    second = swap;
                }

                minimum = Math.max(minimum, first);
                maximum = Math.min(maximum, second);
                if (minimum > maximum) {
                    return Optional.empty();
                }
            }

            return minimum <= 1.0 ? Optional.of(start.lerp(end, minimum)) : Optional.empty();
        }

        private boolean separated(
                final Vec3 axis,
                final Vec3 centerDelta,
                final Vec3 otherHalf
        ) {
            final double lengthSqr = axis.lengthSqr();
            if (lengthSqr < 1.0E-12) {
                return false;
            }

            final Vec3 normalizedAxis = axis.scale(1.0 / Math.sqrt(lengthSqr));
            final double thisRadius = this.halfExtents.x * Math.abs(normalizedAxis.dot(this.axes[0]))
                    + this.halfExtents.y * Math.abs(normalizedAxis.dot(this.axes[1]))
                    + this.halfExtents.z * Math.abs(normalizedAxis.dot(this.axes[2]));
            final double otherRadius = otherHalf.x * Math.abs(normalizedAxis.x)
                    + otherHalf.y * Math.abs(normalizedAxis.y)
                    + otherHalf.z * Math.abs(normalizedAxis.z);
            return Math.abs(centerDelta.dot(normalizedAxis)) > thisRadius + otherRadius + SAT_EPSILON;
        }
    }
}
