package dev.ryanhcode.createkraken.client;

import dev.ryanhcode.createkraken.entity.hitbox.AccurateHitbox;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentHitboxGroup;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class TentacleHitboxRig {
    private final List<SegmentHitboxGroup> groups;

    private TentacleHitboxRig(final List<SegmentHitboxGroup> groups) {
        this.groups = List.copyOf(groups);
    }

    public static TentacleHitboxRig fromModel(final List<TentacleModelData.Segment> segments) {
        final List<SegmentHitboxGroup> groups = new ArrayList<>(segments.size());

        for (int segmentIndex = 0; segmentIndex < segments.size(); segmentIndex++) {
            final TentacleModelData.Segment segment = segments.get(segmentIndex);
            final List<AccurateHitbox> parts = new ArrayList<>(segment.cubes().size());

            for (int partIndex = 0; partIndex < segment.cubes().size(); partIndex++) {
                final TentacleModelData.Cube cube = segment.cubes().get(partIndex);
                final Vec3 min = cube.from().subtract(segment.pivot());
                final Vec3 max = cube.to().subtract(segment.pivot());

                parts.add(new AccurateHitbox(
                        partIndex,
                        partIndex == 0 ? AccurateHitbox.PartKind.BODY : AccurateHitbox.PartKind.DETAIL,
                        min,
                        max
                ));
            }

            groups.add(new SegmentHitboxGroup(segmentIndex, segment.name(), parts));
        }

        return new TentacleHitboxRig(groups);
    }

    public List<SegmentHitboxGroup> groups() {
        return this.groups;
    }

    public int partCount() {
        return this.groups.stream().mapToInt(group -> group.parts().size()).sum();
    }
}
