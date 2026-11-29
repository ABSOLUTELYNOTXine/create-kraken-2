package dev.ryanhcode.createkraken.entity;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

public record SegmentPose(Vec3 start, Vec3 end, Quaternionf rotation) {
    public SegmentPose {
        rotation = new Quaternionf(rotation);
    }

    @Override
    public Quaternionf rotation() {
        return new Quaternionf(this.rotation);
    }
}
