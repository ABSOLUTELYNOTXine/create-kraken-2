package dev.ryanhcode.createkraken.entity.hitbox;

import java.util.List;

public record SegmentHitboxGroup(int segmentIndex, String segmentName, List<AccurateHitbox> parts) {
    public SegmentHitboxGroup {
        parts = List.copyOf(parts);
    }
}
