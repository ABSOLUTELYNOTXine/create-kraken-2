package dev.ryanhcode.createkraken.mixin;

import dev.ryanhcode.createkraken.entity.TentacleEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public abstract class PlayerCapturePoseMixin {
    @Shadow
    public boolean riding;

    @Inject(method = "setupAnim", at = @At("HEAD"))
    private void create_kraken$keepCapturedPlayerUpright(
            final LivingEntity entity,
            final float limbSwing,
            final float limbSwingAmount,
            final float ageInTicks,
            final float netHeadYaw,
            final float headPitch,
            final CallbackInfo ci
    ) {
        if (entity instanceof Player player
                && player.getVehicle() instanceof TentacleEntity tentacle
                && tentacle.isCapturePassengerLocked()) {
            this.riding = false;
        }
    }
}
