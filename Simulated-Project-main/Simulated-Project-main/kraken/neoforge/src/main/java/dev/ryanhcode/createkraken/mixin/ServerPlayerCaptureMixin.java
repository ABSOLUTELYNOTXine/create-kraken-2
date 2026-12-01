package dev.ryanhcode.createkraken.mixin;

import dev.ryanhcode.createkraken.entity.TentacleCaptureManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerCaptureMixin {
    @Inject(method = "tick", at = @At("TAIL"), remap = false)
    private void create_kraken$moveCapturedPlayer(final CallbackInfo ci) {
        final ServerPlayer player = (ServerPlayer) (Object) this;
        if (player.isAlive() && !player.isPassenger() && TentacleCaptureManager.isCaptured(player)) {
            player.move(MoverType.PLAYER, Vec3.ZERO);
        }
        TentacleCaptureManager.applyPendingReleaseImpulse(player);
    }
}
