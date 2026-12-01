package dev.ryanhcode.createkraken.mixin;

import dev.ryanhcode.createkraken.entity.TentacleEntity;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public abstract class PlayerCapturePoseMixin {
    @Inject(method = "prepareMobModel", at = @At("TAIL"), remap = false)
    private void create_kraken$keepCapturedPlayerUpright(
            final LivingEntity entity,
            final float limbSwing,
            final float limbSwingAmount,
            final float partialTick,
            final CallbackInfo ci
    ) {
        if (entity instanceof Player player
                && player.getVehicle() instanceof TentacleEntity tentacle
                && tentacle.isCapturePassengerLocked()) {
            ((EntityModel<?>) (Object) this).riding = false;
        }
    }
}
