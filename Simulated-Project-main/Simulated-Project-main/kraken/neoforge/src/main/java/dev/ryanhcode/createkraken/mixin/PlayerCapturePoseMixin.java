package dev.ryanhcode.createkraken.mixin;

import dev.ryanhcode.createkraken.entity.TentacleCaptureManager;
import dev.ryanhcode.createkraken.entity.TentacleEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(HumanoidModel.class)
public abstract class PlayerCapturePoseMixin {
    @Redirect(
            method = "setupAnim",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;isPassenger()Z",
                    remap = false
            ),
            remap = false
    )
    private boolean create_kraken$keepCapturedPlayerUpright(final Entity entity) {
        if (entity instanceof Player player
                && player.getVehicle() instanceof TentacleEntity
                && TentacleCaptureManager.isCaptured(player)) {
            return false;
        }
        return entity.isPassenger();
    }
}
