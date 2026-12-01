package dev.ryanhcode.createkraken.entity.ai;

import dev.eriksonn.aeronautics.content.blocks.hot_air.balloon.Balloon;
import dev.eriksonn.aeronautics.content.blocks.hot_air.balloon.map.BalloonMap;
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
    private ShipObservationProbe() {
    }

    public static void logNearbyCandidates(
            final SubLevelPhysicsSystem physicsSystem,
            final Iterable<TentacleEntity> tentacles
    ) {
        final Level level = physicsSystem.getLevel();
        final Set<ServerSubLevel> candidates = Collections.newSetFromMap(new IdentityHashMap<>());

        for (final TentacleEntity tentacle : tentacles) {
            if (tentacle.isRemoved() || !tentacle.isAlive()) {
                continue;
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
                if (candidate instanceof ServerSubLevel serverSubLevel && !serverSubLevel.isRemoved()) {
                    candidates.add(serverSubLevel);
                }
            }
        }

        for (final ServerSubLevel candidate : candidates) {
            logCandidate(physicsSystem, level, candidate);
        }
    }

    private static void logCandidate(
            final SubLevelPhysicsSystem physicsSystem,
            final Level level,
            final ServerSubLevel subLevel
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
        double totalRawThrust = 0.0;
        double totalAirflow = 0.0;
        for (final var actor : subLevel.getPlot().getBlockEntityActors()) {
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

        int balloons = 0;
        long totalBalloonCapacity = 0L;
        double totalBalloonHeight = 0.0;
        for (final Balloon balloon : BalloonMap.MAP.get(level).getBalloons()) {
            if (!balloon.isValid() || balloon.isAssembling()) {
                continue;
            }
            if (Sable.HELPER.getContaining(level, balloon.getControllerPos()) != subLevel) {
                continue;
            }

            balloons++;
            totalBalloonCapacity += balloon.getCapacity();
            totalBalloonHeight += balloon.getHeight();
        }

        CreateKraken.LOGGER.info(
                "[Create Kraken ship observation] dimension={} subLevel={} worldSize={}x{}x{} localSize={}x{}x{} plotCellVolume={} mass={} localCOM={} worldCOM={} linearVelocity={} angularVelocity={} propellerActors={} activePropellers={} rawThrust={} airflow={} balloons={} balloonCapacity={} balloonHeight={}",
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
                balloons,
                totalBalloonCapacity,
                totalBalloonHeight
        );
    }
}
