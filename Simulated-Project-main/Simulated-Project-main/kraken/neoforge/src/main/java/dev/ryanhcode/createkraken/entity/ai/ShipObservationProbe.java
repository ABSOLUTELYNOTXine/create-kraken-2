package dev.ryanhcode.createkraken.entity.ai;

import dev.ryanhcode.createkraken.entity.TentacleEntity;
import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.propeller.BlockEntitySubLevelPropellerActor;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

public final class ShipObservationProbe {
    private static final int MAX_CANDIDATES_PER_PROBE = 8;
    private static final int MAX_PROPULSION_ACTORS_PER_SUBLEVEL = 4_096;
    private static final long MAX_PROBE_NANOS = 1_000_000L;

    private ShipObservationProbe() {
    }

    public static void logNearbyCandidates(
            final SubLevelPhysicsSystem physicsSystem,
            final Iterable<TentacleEntity> tentacles
    ) {
        final long deadlineNanos = System.nanoTime() + MAX_PROBE_NANOS;
        final Level level = physicsSystem.getLevel();
        final Set<ServerSubLevel> candidates = Collections.newSetFromMap(new IdentityHashMap<>());
        boolean truncated = false;

        for (final TentacleEntity tentacle : tentacles) {
            if (tentacle.isRemoved() || !tentacle.isAlive()) {
                continue;
            }
            if (System.nanoTime() - deadlineNanos >= 0L
                    || candidates.size() >= MAX_CANDIDATES_PER_PROBE) {
                truncated = true;
                break;
            }

            final double reach = tentacle.simulation().maximumReach();
            final AABB searchBounds = tentacle.getBoundingBox().inflate(reach);
            final BoundingBox3d queryBounds = new BoundingBox3d(
                    searchBounds.minX,
                    searchBounds.minY,
                    searchBounds.minZ,
                    searchBounds.maxX,
                    searchBounds.maxY,
                    searchBounds.maxZ
            );

            for (final SubLevel candidate : Sable.HELPER.getAllIntersecting(level, queryBounds)) {
                if (System.nanoTime() - deadlineNanos >= 0L
                        || candidates.size() >= MAX_CANDIDATES_PER_PROBE) {
                    truncated = true;
                    break;
                }
                if (candidate instanceof ServerSubLevel serverSubLevel && !serverSubLevel.isRemoved()) {
                    candidates.add(serverSubLevel);
                }
            }
            if (truncated) {
                break;
            }
        }

        for (final ServerSubLevel candidate : candidates) {
            if (System.nanoTime() - deadlineNanos >= 0L) {
                truncated = true;
                break;
            }
            if (!logCandidate(physicsSystem, level, candidate, deadlineNanos)) {
                truncated = true;
                break;
            }
        }

        if (System.nanoTime() - deadlineNanos >= 0L) {
            truncated = true;
        }
        if (truncated) {
            CreateKraken.LOGGER.info(
                    "[Create Kraken ship observation] dimension={} result=TRUNCATED candidatesLogged={} candidateLimit={} probeBudgetMicros={}",
                    level.dimension().location(),
                    candidates.size(),
                    MAX_CANDIDATES_PER_PROBE,
                    MAX_PROBE_NANOS / 1_000L
            );
        }
    }

    private static boolean logCandidate(
            final SubLevelPhysicsSystem physicsSystem,
            final Level level,
            final ServerSubLevel subLevel,
            final long deadlineNanos
    ) {
        final var worldBounds = subLevel.boundingBox();
        final double worldWidth = worldBounds.maxX() - worldBounds.minX();
        final double worldHeight = worldBounds.maxY() - worldBounds.minY();
        final double worldDepth = worldBounds.maxZ() - worldBounds.minZ();

        final var plotBounds = subLevel.getPlot().getBoundingBox();
        final int localWidth = plotBounds.maxX() - plotBounds.minX() + 1;
        final int localHeight = plotBounds.maxY() - plotBounds.minY() + 1;
        final int localDepth = plotBounds.maxZ() - plotBounds.minZ() + 1;
        final long plotCellVolume = (long) localWidth * localHeight * localDepth;

        final var massData = subLevel.getMassTracker();
        final double mass = massData.getMass();
        final Vector3dc localCenterOfMass = massData.getCenterOfMass();
        final Vec3 worldCenterOfMass = localCenterOfMass == null
                ? null
                : subLevel.logicalPose().transformPosition(new Vec3(
                        localCenterOfMass.x(),
                        localCenterOfMass.y(),
                        localCenterOfMass.z()
                ));

        final var handle = physicsSystem.getPhysicsHandle(subLevel);
        final Vector3d linearVelocity = handle.getLinearVelocity(new Vector3d());
        final Vector3d angularVelocity = handle.getAngularVelocity(new Vector3d());

        int propellerActors = 0;
        int activePropellers = 0;
        int actorEntriesScanned = 0;
        double totalRawThrust = 0.0;
        double totalAirflow = 0.0;
        boolean actorScanTruncated = false;
        for (final var actor : subLevel.getPlot().getBlockEntityActors()) {
            if (++actorEntriesScanned > MAX_PROPULSION_ACTORS_PER_SUBLEVEL
                    || System.nanoTime() - deadlineNanos >= 0L) {
                actorScanTruncated = true;
                break;
            }
            if (!(actor instanceof BlockEntitySubLevelPropellerActor propellerActor)) {
                continue;
            }

            final var propeller = propellerActor.getPropeller();
            if (propeller == null) {
                continue;
            }

            propellerActors++;
            if (propeller.isActive()) {
                activePropellers++;
                totalRawThrust += Math.abs(propeller.getThrust());
                totalAirflow += Math.abs(propeller.getAirflow());
            }
        }

        CreateKraken.LOGGER.info(
                "[Create Kraken ship observation] dimension={} subLevel={} worldSize={}x{}x{} localSize={}x{}x{} plotCellVolume={} mass={} localCOM={} worldCOM={} linearVelocity={} angularVelocity={} propellerActors={} activePropellers={} rawThrust={} airflow={} actorEntriesScanned={} actorScanTruncated={}",
                level.dimension().location(),
                subLevel.getUniqueId(),
                worldWidth,
                worldHeight,
                worldDepth,
                localWidth,
                localHeight,
                localDepth,
                plotCellVolume,
                mass,
                localCenterOfMass,
                worldCenterOfMass,
                linearVelocity,
                angularVelocity,
                propellerActors,
                activePropellers,
                totalRawThrust,
                totalAirflow,
                actorEntriesScanned,
                actorScanTruncated
        );
        return !actorScanTruncated;
    }
}
