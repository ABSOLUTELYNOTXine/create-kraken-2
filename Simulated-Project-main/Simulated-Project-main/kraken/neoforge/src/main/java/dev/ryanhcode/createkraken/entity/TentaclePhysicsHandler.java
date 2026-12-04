package dev.ryanhcode.createkraken.entity;

import com.google.common.collect.Sets;
import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.hitbox.SegmentCollisionRig;
import dev.ryanhcode.createkraken.entity.ai.KrakenMind;
import dev.ryanhcode.createkraken.entity.ai.ShipObservationProbe;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.createmod.catnip.data.WorldAttached;
import net.minecraft.world.level.Level;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

public final class TentaclePhysicsHandler {
    private static final long MIND_UPDATE_INTERVAL = 2L;
    private static final WorldAttached<Set<TentacleEntity>> TENTACLES =
            new WorldAttached<>(level -> Sets.newIdentityHashSet());
    private static final Map<Level, Long> LAST_MIND_UPDATE_TIME = new WeakHashMap<>();
    private static final Map<Level, Long> LAST_PHYSICS_PROBE_TIME = new WeakHashMap<>();

    private TentaclePhysicsHandler() {
    }

    public static void track(final TentacleEntity tentacle) {
        if (TENTACLES.get(tentacle.level()).add(tentacle)) {
            CreateKraken.LOGGER.info(
                    "[Create Kraken tentacle probe] tracked uuid={} dimension={} entityPosition={} entityAABB={}",
                    tentacle.getUUID(),
                    tentacle.level().dimension().location(),
                    tentacle.position(),
                    tentacle.getBoundingBox()
            );
        }
    }

    public static void untrack(final TentacleEntity tentacle) {
        TENTACLES.get(tentacle.level()).remove(tentacle);
        KrakenMind.releasePassage(tentacle);
    }

    public static Collection<TentacleEntity> getTracked(final Level level) {
        return List.copyOf(TENTACLES.get(level));
    }

    public static void physicsTick(final SubLevelPhysicsSystem physicsSystem, final double timeStep) {
        final long callbackStartedNanos = System.nanoTime();
        final Level level = physicsSystem.getLevel();
        final Collection<TentacleEntity> tentacles = List.copyOf(TENTACLES.get(level));
        final long gameTime = level.getGameTime();

        long mindUpdateMicros = 0L;
        if (gameTime % MIND_UPDATE_INTERVAL == 0L
                && LAST_MIND_UPDATE_TIME.getOrDefault(level, Long.MIN_VALUE) != gameTime) {
            LAST_MIND_UPDATE_TIME.put(level, gameTime);
            final long mindStartedNanos = System.nanoTime();
            KrakenMind.updateLevel(level, tentacles, gameTime);
            mindUpdateMicros = (System.nanoTime() - mindStartedNanos) / 1_000L;
        }

        final long contactsStartedNanos = System.nanoTime();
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
        final long contactMicros = (System.nanoTime() - contactsStartedNanos) / 1_000L;

        if (gameTime % 20L == 0L
                && LAST_PHYSICS_PROBE_TIME.getOrDefault(level, Long.MIN_VALUE) != gameTime) {
            LAST_PHYSICS_PROBE_TIME.put(level, gameTime);
            final long observationStartedNanos = System.nanoTime();
            ShipObservationProbe.logNearbyCandidates(physicsSystem, tentacles);
            final long observationMicros = (System.nanoTime() - observationStartedNanos) / 1_000L;
            final long callbackMicros = (System.nanoTime() - callbackStartedNanos) / 1_000L;

            CreateKraken.LOGGER.info(
                    "[Create Kraken Sable probe] dimension={} trackedTentacles={} substepSeconds={} mindUpdateMicros={} subLevelContactsMicros={} observationMicros={} callbackMicros={}",
                    level.dimension().location(),
                    tentacles.size(),
                    timeStep,
                    mindUpdateMicros,
                    contactMicros,
                    observationMicros,
                    callbackMicros
            );
        }
    }
}
