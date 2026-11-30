package dev.ryanhcode.createkraken.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.ryanhcode.createkraken.entity.SegmentPose;
import dev.ryanhcode.createkraken.entity.TentacleModelScale;
import dev.ryanhcode.createkraken.entity.hitbox.AccurateHitbox;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentHitboxGroup;
import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class TentacleRenderer extends EntityRenderer<TentacleEntity> {
    private final TentacleModelData model;
    private final SegmentCollisionRig hitboxRig;

    public TentacleRenderer(final EntityRendererProvider.Context context) {
        super(context);
        this.model = TentacleModelData.load();
        this.hitboxRig = SegmentCollisionRig.instance();
        this.shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(final TentacleEntity entity) {
        return TentacleModelData.TEXTURE_LOCATION;
    }

    @Override
    public void render(
            final TentacleEntity entity,
            final float entityYaw,
            final float partialTick,
            final PoseStack poseStack,
            final MultiBufferSource bufferSource,
            final int packedLight
    ) {
        final VertexConsumer consumer = bufferSource.getBuffer(
                RenderType.entityCutoutNoCull(TentacleModelData.TEXTURE_LOCATION)
        );

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-entityYaw));
        poseStack.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);

        for (int i = 0; i < this.model.segments().size(); i++) {
            final TentacleModelData.Segment segment = this.model.segments().get(i);
            final SegmentPose segmentPose = entity.simulation().getSegmentPose(i, partialTick);

            poseStack.pushPose();
            poseStack.translate(segmentPose.start().x * 16.0, segmentPose.start().y * 16.0, segmentPose.start().z * 16.0);
            poseStack.mulPose(segmentPose.rotation());
            poseStack.scale(TentacleModelScale.MODEL_SCALE, TentacleModelScale.MODEL_SCALE, TentacleModelScale.MODEL_SCALE);

            final PoseStack.Pose pose = poseStack.last();
            for (final TentacleModelData.Cube cube : segment.cubes()) {
                renderCube(consumer, pose, packedLight, cube, segment.pivot(),
                        this.model.textureWidth(), this.model.textureHeight());
            }

            poseStack.popPose();
        }

        if (Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes()) {
            renderAccurateHitboxes(entity, partialTick, poseStack, bufferSource);
        }

        poseStack.popPose();
    }

    private void renderAccurateHitboxes(
            final TentacleEntity entity,
            final float partialTick,
            final PoseStack poseStack,
            final MultiBufferSource bufferSource
    ) {
        final VertexConsumer hitboxConsumer = bufferSource.getBuffer(RenderType.lines());

        for (final SegmentHitboxGroup group : this.hitboxRig.groups()) {
            final SegmentPose segmentPose = entity.simulation().getSegmentPose(group.segmentIndex(), partialTick);

            poseStack.pushPose();
            poseStack.translate(
                    segmentPose.start().x * 16.0,
                    segmentPose.start().y * 16.0,
                    segmentPose.start().z * 16.0
            );
            poseStack.mulPose(segmentPose.rotation());
            poseStack.scale(TentacleModelScale.MODEL_SCALE, TentacleModelScale.MODEL_SCALE, TentacleModelScale.MODEL_SCALE);

            for (final AccurateHitbox hitbox : group.parts()) {
                final AABB bounds = new AABB(
                        hitbox.min().x, hitbox.min().y, hitbox.min().z,
                        hitbox.max().x, hitbox.max().y, hitbox.max().z
                );

                if (hitbox.kind() == AccurateHitbox.PartKind.BODY) {
                    LevelRenderer.renderLineBox(poseStack, hitboxConsumer, bounds, 0.15F, 1.0F, 0.25F, 1.0F);
                } else {
                    LevelRenderer.renderLineBox(poseStack, hitboxConsumer, bounds, 1.0F, 0.72F, 0.12F, 1.0F);
                }
            }

            poseStack.popPose();
        }
    }

    private static void renderCube(
            final VertexConsumer consumer,
            final PoseStack.Pose pose,
            final int packedLight,
            final TentacleModelData.Cube cube,
            final Vec3 pivot,
            final int textureWidth,
            final int textureHeight
    ) {
        final float x1 = (float) (cube.from().x - pivot.x);
        final float y1 = (float) (cube.from().y - pivot.y);
        final float z1 = (float) (cube.from().z - pivot.z);
        final float x2 = (float) (cube.to().x - pivot.x);
        final float y2 = (float) (cube.to().y - pivot.y);
        final float z2 = (float) (cube.to().z - pivot.z);

        emit(consumer, pose, packedLight, cube.faces().get("north"),
                new float[][]{{x1, y1, z1}, {x1, y2, z1}, {x2, y2, z1}, {x2, y1, z1}},
                new float[][]{{0, 1}, {0, 0}, {1, 0}, {1, 1}}, 0, 0, -1, textureWidth, textureHeight);

        emit(consumer, pose, packedLight, cube.faces().get("east"),
                new float[][]{{x2, y1, z1}, {x2, y2, z1}, {x2, y2, z2}, {x2, y1, z2}},
                new float[][]{{0, 1}, {0, 0}, {1, 0}, {1, 1}}, 1, 0, 0, textureWidth, textureHeight);

        emit(consumer, pose, packedLight, cube.faces().get("south"),
                new float[][]{{x2, y1, z2}, {x2, y2, z2}, {x1, y2, z2}, {x1, y1, z2}},
                new float[][]{{1, 1}, {1, 0}, {0, 0}, {0, 1}}, 0, 0, 1, textureWidth, textureHeight);

        emit(consumer, pose, packedLight, cube.faces().get("west"),
                new float[][]{{x1, y1, z2}, {x1, y2, z2}, {x1, y2, z1}, {x1, y1, z1}},
                new float[][]{{1, 1}, {1, 0}, {0, 0}, {0, 1}}, -1, 0, 0, textureWidth, textureHeight);

        emit(consumer, pose, packedLight, cube.faces().get("up"),
                new float[][]{{x1, y2, z1}, {x1, y2, z2}, {x2, y2, z2}, {x2, y2, z1}},
                new float[][]{{0, 0}, {0, 1}, {1, 1}, {1, 0}}, 0, 1, 0, textureWidth, textureHeight);

        emit(consumer, pose, packedLight, cube.faces().get("down"),
                new float[][]{{x1, y1, z2}, {x1, y1, z1}, {x2, y1, z1}, {x2, y1, z2}},
                new float[][]{{0, 1}, {0, 0}, {1, 0}, {1, 1}}, 0, -1, 0, textureWidth, textureHeight);
    }

    private static void emit(
            final VertexConsumer consumer,
            final PoseStack.Pose pose,
            final int packedLight,
            final TentacleModelData.Face face,
            final float[][] positions,
            final float[][] uvCorners,
            final float normalX,
            final float normalY,
            final float normalZ,
            final int textureWidth,
            final int textureHeight
    ) {
        if (face == null) {
            return;
        }

        final float u1 = face.u1() / textureWidth;
        final float v1 = face.v1() / textureHeight;
        final float u2 = face.u2() / textureWidth;
        final float v2 = face.v2() / textureHeight;

        for (int i = 0; i < 4; i++) {
            final float textureU = uvCorners[i][0] == 0 ? u1 : u2;
            final float textureV = uvCorners[i][1] == 0 ? v1 : v2;

            consumer.addVertex(pose, positions[i][0], positions[i][1], positions[i][2])
                    .setColor(255, 255, 255, 255)
                    .setUv(textureU, textureV)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(packedLight)
                    .setNormal(pose, normalX, normalY, normalZ);
        }
    }
}
