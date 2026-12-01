package dev.ryanhcode.createkraken.mixin;

import dev.ryanhcode.createkraken.entity.TentacleCaptureManager;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
public abstract class MobCaptureMixin {
    @Inject(method = "tick", at = @At("TAIL"), remap = false)
    private void create_kraken$applyReleaseImpulse(final CallbackInfo ci) {
        final Mob mob = (Mob) (Object) this;
        TentacleCaptureManager.applyPendingReleaseImpulse(mob);
    }
}
