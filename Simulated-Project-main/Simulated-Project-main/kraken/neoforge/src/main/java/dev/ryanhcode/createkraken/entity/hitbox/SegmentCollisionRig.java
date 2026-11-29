package dev.ryanhcode.createkraken.entity.hitbox;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.SegmentPose;
import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.TentacleSimulation;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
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
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class SegmentCollisionRig {
    private static final String MODEL_RESOURCE = "/assets/create_kraken/models/entity/tentacle.bbmodel";
    private static final double PIXEL_TO_BLOCK = 1.0 / 16.0;
    private static final double SAT_EPSILON = 1.0E-7;

    private final List<SegmentHitboxGroup> groups;

    private SegmentCollisionRig(final List<SegmentHitboxGroup> groups) {
        this.groups = List.copyOf(groups);
    }

    public static SegmentCollisionRig instance() {
        return Holder.INSTANCE;
    }

    public List<SegmentHitboxGroup> groups() {
        return this.groups;
    }

    public int partCount() {
        return this.groups.stream().mapToInt(group -> group.parts().size()).sum();
    }

    public List<WorldHitbox> transform(final TentacleEntity entity, final float partialTick) {
        final List<WorldHitbox> result = new ArrayList<>(this.partCount());
        final Quaternionf yawRotation = new Quaternionf()
                .rotationY((float) Math.toRadians(-entity.getYRot()));

        for (final SegmentHitboxGroup group : this.groups) {
            final SegmentPose pose = entity.simulation().getSegmentPose(group.segmentIndex(), partialTick);
            final Quaternionf segmentRotation = pose.rotation();
            final Quaternionf worldRotation = new Quaternionf(yawRotation).mul(segmentRotation);
            final Vec3 segmentStart = rotate(pose.start(), yawRotation);

            for (final AccurateHitbox part : group.parts()) {
                final Vec3 localCenter = part.min().add(part.max()).scale(0.5 * PIXEL_TO_BLOCK);
                final Vec3 rotatedCenter = rotate(rotate(localCenter, segmentRotation), yawRotation);
                final Vec3 worldCenter = entity.position().add(segmentStart).add(rotatedCenter);
                final Vec3 halfExtents = part.max().subtract(part.min()).scale(0.5 * PIXEL_TO_BLOCK);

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

        return List.copyOf(result);
    }

    public void resolveBlockContacts(final TentacleEntity entity, final TentacleSimulation simulation) {
        final Map<Integer, ContactCandidate> deepestContacts = new HashMap<>();

        for (final WorldHitbox hitbox : this.transform(entity, 1.0F)) {
            final AABB bounds = hitbox.bounds();
            final int minX = Mth.floor(bounds.minX);
            final int minY = Mth.floor(bounds.minY);
            final int minZ = Mth.floor(bounds.minZ);
            final int maxX = Mth.floor(bounds.maxX);
            final int maxY = Mth.floor(bounds.maxY);
            final int maxZ = Mth.floor(bounds.maxZ);
            Penetration deepestForPart = null;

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
                    entity.getYRot()
            );
        }
    }

    public boolean intersects(final TentacleEntity entity, final AABB targetBounds) {
        for (final WorldHitbox hitbox : this.transform(entity, 1.0F)) {
            if (hitbox.intersects(targetBounds)) {
                return true;
            }
        }
        return false;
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
