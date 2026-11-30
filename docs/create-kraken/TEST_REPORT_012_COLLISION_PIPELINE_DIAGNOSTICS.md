# Test Report 012 — Collision Pipeline Diagnostics

**Date:** 2026-11-30  
**Branch:** `feature/kraken-tentacle-prototype`  
**Minecraft:** 1.21.1  
**NeoForge:** 21.1.247  
**Code HEAD:** `dce66ea3b82fddfdbfd19c2192e907a27d36dc25`

## Why this build exists

The owner reports that the tentacle still does not reliably collide with players or physical Aeronautics structures after the previous implementation passes. Further hitbox resizing or impulse tuning would be guesswork.

This build instruments the collision pipeline and makes player event registration explicit. It does not claim that gameplay collision is fixed.

## Player collision diagnostics

`TentaclePlayerCollisionEvents.onPlayerTickPost` is now registered directly from `CreateKrakenNeoForge` using `NeoForge.EVENT_BUS.addListener`.

The player event combines:
- tentacles tracked in `TentaclePhysicsHandler`;
- nearby loaded `TentacleEntity` instances found around the player's AABB (40-block inflated search).

The collision pass measures nearby OBB parts, broadphase AABB candidates, SAT contacts and maximum penetration. It attempts up to four separation passes against the current deepest penetration. Crush damage still requires blocked separation and persistent overlap.

Expected log markers:

```text
[Create Kraken tentacle probe]
[Create Kraken collision probe]
```

When the player event runs but no tentacle is found, it logs:
```text
[Create Kraken collision probe] PlayerTickEvent.Post received ... but no tracked or nearby tentacle entity was found.
```

## Sable / Aeronautics diagnostics

The physics handler logs when Sable's pre-physics callback reaches the mod:
```text
[Create Kraken Sable probe]
```

For each tracked tentacle, the ship pass reports:
- `OBBQueries`
- `uniqueSubLevels`
- `queryResults`
- `blocksTested`
- `nonEmptyBlockShapes`
- `shapeAABBCandidates`
- `SATContacts`
- `impulsesApplied`
- `arbitraryPhysicsObjects`

Expected log marker:
```text
[Create Kraken ship collision probe]
```

The arbitrary physics object count is diagnostic only. Current actual force application still handles block collision geometry in Sable-backed `ServerSubLevel` instances; it does not yet resolve arbitrary `ArbitraryPhysicsObject` geometry.

## Diagnostic decision table

| Output | Meaning |
|---|---|
| No tentacle probe after summoning | The entity's server tick / track call is not running |
| Tentacle probe exists, but no player probe | Player post-tick callback is not registered or not called |
| Player probe has tracked=0 and nearby=0 | Player event runs but cannot discover the entity |
| Nearby OBB parts > 0, AABB candidates = 0 | Current player AABB is not reaching the OBB bounds |
| AABB candidates > 0, SAT contacts = 0 | SAT overlap check rejects the candidate |
| SAT contacts > 0, player still passes through | Player separation/movement authority is failing |
| No Sable probe | Sable callback is not reaching the registered handler |
| Sable probe runs, but uniqueSubLevels = 0 | Ship SubLevel world broadphase discovery fails |
| SubLevel found, blocksTested = 0 | Local bounds / coordinate conversion misses the plot range |
| Blocks tested, nonEmptyBlockShapes = 0 | Block storage lookup or collision shape extraction fails |
| Shape AABB candidates > 0, SATContacts = 0 | Transformed ship shape or OBB SAT check fails |
| SATContacts > 0 and impulsesApplied > 0, but ship ignores tentacle | RigidBodyHandle force application is the remaining stage |

## Build verification

**BUILD SUCCESSFUL.** GitHub Actions workflow [#75](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46335036185) passed `:kraken:neoforge:build`.

- Run ID: `46335036185`
- Code HEAD: `dce66ea3b82fddfdbfd19c2192e907a27d36dc25`
- Artifact ID: `15339602384`
- Artifact ZIP size: `124507` bytes
- Artifact ZIP SHA-256: `99c91a1fce7d509c44ee0671fb0cde93367f1ae711e85ec73147e57e6c4357a4`
- JAR: `create_kraken-neoforge-1.21.1-1.3.3.jar`
- JAR size: `91429` bytes
- JAR SHA-256: `7d3c8ad15dbdd7ababb47d21c0ce9651fe84f0bf1ac2db02fe750a0aa6cb46c4`

CI confirms compile and packaging. It does not run Minecraft.

## Owner test procedure

1. Install this JAR and start the game/server fresh.
2. Summon one tentacle in the normal world.
3. Walk into the base, middle and tip. Spend at least 10 seconds testing ordinary walking and sprinting through the tentacle.
4. Put the tentacle against an Aeronautics physical ship hull and keep it in contact for several seconds.
5. Close the game and inspect `logs/latest.log`.
6. Send only lines containing `Create Kraken`, or the full `latest.log` if filtering is inconvenient.

The next code change must be selected from the measured first failing stage. No in-game acceptance is claimed at this point.
