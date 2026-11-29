package dev.ryanhcode.createkraken.entity;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.world.phys.Vec3;

public final class TentacleSimulation {
    public static final int SEGMENT_COUNT = 10;

    private static final double[][] MODEL_PIVOTS = {
            {0.0, -20.0, 2.0},
            {0.0, 34.0, 2.0},
            {-4.0, 88.0, 2.0},
            {-7.0, 142.0, 2.0},
            {-7.0, 196.0, 2.0},
            {-9.0, 250.0, 2.0},
            {-9.0, 304.0, 2.0},
            {-12.0, 358.0, 2.0},
            {-12.0, 406.0, 2.0},
            {-16.5, 450.0, 2.0},
            {-16.5, 485.0, 2.0}
    };

    private static final Vec3[] REST_NODES = createRestNodes();
    private static final double[] REST_LENGTHS = createRestLengths();

    private final Vec3[] positions = REST_NODES.clone();
    private final Vec3[] previousPositions = REST_NODES.clone();
    private final Vec3[] renderPreviousPositions = REST_NODES.clone();

    public void tick(final int tickCount, final long seed) {
        final double time = tickCount / 20.0;
        final double phase = ((seed >>> 12) & 0xFFFFL) / 65535.0 * Math.PI * 2.0;

        this.renderPreviousPositions[0] = REST_NODES[0];

        for (int i = 1; i <= SEGMENT_COUNT; i++) {
            final Vec3 current = this.positions[i];
            this.renderPreviousPositions[i] = current;

            final Vec3 velocity = current.subtract(this.previousPositions[i]);
            this.previousPositions[i] = current;

            final double weight = i / (double) SEGMENT_COUNT;
            final double weightSquared = weight * weight;
            final double xWave = Math.sin(time * 0.76 - i * 0.43 + phase) * 1.35 * weightSquared;
            final double zWave = Math.cos(time * 0.63 - i * 0.35 + phase * 1.17) * 0.9 * weightSquared;
            final Vec3 target = REST_NODES[i].add(xWave, 0.0, zWave);
            final Vec3 spring = target.subtract(current).scale(0.018);

            this.positions[i] = current.add(velocity.scale(0.91)).add(spring);
        }

        for (int iteration = 0; iteration < 8; iteration++) {
            this.positions[0] = REST_NODES[0];

            for (int i = 0; i < SEGMENT_COUNT; i++) {
                final Vec3 start = this.positions[i];
                final Vec3 end = this.positions[i + 1];
                final Vec3 difference = end.subtract(start);
                final double distance = difference.length();

                if (distance < 1.0E-7) {
                    continue;
                }

                final double error = (distance - REST_LENGTHS[i]) / distance;
                final Vec3 correction = difference.scale(error);

                if (i == 0) {
                    this.positions[i + 1] = end.subtract(correction);
                } else {
                    final Vec3 halfCorrection = correction.scale(0.5);
                    this.positions[i] = start.add(halfCorrection);
                    this.positions[i + 1] = end.subtract(halfCorrection);
                }
            }
        }

        this.positions[0] = REST_NODES[0];
    }

    public Vec3 getNode(final int index, final float partialTick) {
        final int safeIndex = Mth.clamp(index, 0, SEGMENT_COUNT);
        return this.renderPreviousPositions[safeIndex].lerp(
                this.positions[safeIndex],
                Mth.clamp(partialTick, 0.0F, 1.0F)
        );
    }

    public Vec3 getRestDirection(final int segmentIndex) {
        final int safeIndex = Mth.clamp(segmentIndex, 0, SEGMENT_COUNT - 1);
        return REST_NODES[safeIndex + 1].subtract(REST_NODES[safeIndex]);
    }

    public SegmentPose getSegmentPose(final int segmentIndex, final float partialTick) {
        final int safeIndex = Mth.clamp(segmentIndex, 0, SEGMENT_COUNT - 1);
        final Vec3 start = this.getNode(safeIndex, partialTick);
        final Vec3 end = this.getNode(safeIndex + 1, partialTick);
        final Vec3 currentDirection = end.subtract(start);
        final Vec3 restDirection = this.getRestDirection(safeIndex);

        final Quaternionf rotation = new Quaternionf();
        if (currentDirection.lengthSqr() > 1.0E-8 && restDirection.lengthSqr() > 1.0E-8) {
            rotation.rotationTo(
                    new Vector3f((float) restDirection.x, (float) restDirection.y, (float) restDirection.z).normalize(),
                    new Vector3f((float) currentDirection.x, (float) currentDirection.y, (float) currentDirection.z).normalize()
            );
        }

        return new SegmentPose(start, end, rotation);
    }

    private static Vec3[] createRestNodes() {
        final Vec3[] result = new Vec3[SEGMENT_COUNT + 1];
        final double baseX = MODEL_PIVOTS[0][0];
        final double baseY = MODEL_PIVOTS[0][1];
        final double baseZ = MODEL_PIVOTS[0][2];

        for (int i = 0; i <= SEGMENT_COUNT; i++) {
            result[i] = new Vec3(
                    (MODEL_PIVOTS[i][0] - baseX) / 16.0,
                    (MODEL_PIVOTS[i][1] - baseY) / 16.0,
                    (MODEL_PIVOTS[i][2] - baseZ) / 16.0
            );
        }

        return result;
    }

    private static double[] createRestLengths() {
        final double[] result = new double[SEGMENT_COUNT];

        for (int i = 0; i < SEGMENT_COUNT; i++) {
            result[i] = REST_NODES[i].distanceTo(REST_NODES[i + 1]);
        }

        return result;
    }
}
