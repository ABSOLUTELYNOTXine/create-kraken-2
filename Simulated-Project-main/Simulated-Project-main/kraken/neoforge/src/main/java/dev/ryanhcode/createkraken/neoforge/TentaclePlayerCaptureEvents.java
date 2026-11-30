package dev.ryanhcode.createkraken.neoforge;

import dev.ryanhcode.createkraken.entity.TentacleCaptureManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

public final class TentaclePlayerCaptureEvents {
    private TentaclePlayerCaptureEvents() {
    }

    public static void onPlayerTickPost(final PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !TentacleCaptureManager.isControlled(player)) {
            return;
        }

        final Vec3 previousPosition = player.position();
        TentacleCaptureManager.movePlayer(player);
        if (player.position().distanceToSqr(previousPosition) > 1.0E-8
                && TentacleCaptureManager.shouldSyncPlayerPosition(player)) {
            player.connection.teleport(
                    player.getX(),
                    player.getY(),
                    player.getZ(),
                    player.getYRot(),
                    player.getXRot()
            );
        }
    }
}
