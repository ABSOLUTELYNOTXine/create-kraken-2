package dev.ryanhcode.createkraken.entity;

import com.google.common.collect.Sets;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.createmod.catnip.data.WorldAttached;
import net.minecraft.world.level.Level;

import java.util.Collection;
import java.util.List;
import java.util.Set;

public final class TentaclePhysicsHandler {
    private static final WorldAttached<Set<TentacleEntity>> TENTACLES =
            new WorldAttached<>(level -> Sets.newIdentityHashSet());

    private TentaclePhysicsHandler() {
    }

    public static void track(final TentacleEntity tentacle) {
        TENTACLES.get(tentacle.level()).add(tentacle);
    }

    public static void untrack(final TentacleEntity tentacle) {
        TENTACLES.get(tentacle.level()).remove(tentacle);
    }

    public static Collection<TentacleEntity> getTracked(final Level level) {
        return List.copyOf(TENTACLES.get(level));
    }

    public static void physicsTick(final SubLevelPhysicsSystem physicsSystem, final double timeStep) {
        final Level level = physicsSystem.getLevel();
        final Collection<TentacleEntity> tentacles = List.copyOf(TENTACLES.get(level));

        for (final TentacleEntity tentacle : tentacles) {
            if (tentacle.isRemoved() || !tentacle.isAlive()) {
                untrack(tentacle);
                continue;
            }

            SegmentCollisionRig.instance().resolveSubLevelContacts(
                    tentacle,
                    tentacle.simulation(),
                    physicsSystem,
                    timeStep
            );
        }
    }
}
