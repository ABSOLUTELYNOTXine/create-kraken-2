# Test Report 011 — Player OBB Collision and Sable World-Space Ship Lookup

**Date:** 2026-11-30  
**Branch:** `feature/kraken-tentacle-prototype`  
**Minecraft:** 1.21.1  
**NeoForge:** 21.1.247  
**Code HEAD:** `90270e3f430619c976337f76eb97c5ee83747e11`

## Problem reported by owner

The previous build could trigger crushing damage when a player was pinned, but ordinary player/tentacle collision was not reliably preventing the player from moving through the tentacle. The physical Aeronautics ship was also not detected by the tentacle contact pass.

The 42-part model-derived OBB geometry was not replaced or expanded. The failures were in the timing and broadphase discovery paths.

## 1. Player collision: tick-order correction

The old player separation code ran inside `TentacleSimulation` during `TentacleEntity.tick()`. That occurs before the player's own movement tick is complete. A subsequent player tick could move the player back into the tentacle.

The player response has been moved to `TentaclePlayerCollisionEvents`, listening for logical-server `PlayerTickEvent.Post`:
- query the player's current AABB against all 42 model-derived OBBs;
- select the deepest penetration;
- attempt collision-aware outward displacement using `Player.move(MoverType.SELF, ...)`;
- retain one-way response, so player contacts do not move tentacle chain nodes;
- apply the outward velocity push after separation.

Crush state is tracked per player and per tentacle. It only advances when world collision blocks most of the requested separation and overlap remains after the movement. After ten consecutive blocked-overlap ticks, the player receives 6 cramming damage, then another 6 every ten ticks while pinned. A player who can move out is not damaged by ordinary contact. The old player/crush branch has been removed from `TentacleSimulation.applyPendingEntityImpacts`, which now handles non-player pushable entities only.

## 2. Aeronautics / Sable ship detection: world-space query correction

The previous lookup used `Sable.HELPER.getContaining(level, worldPosition)`. In Sable, this resolves a storage plot from chunk coordinates. It does not test whether a physical SubLevel's world-space bounds intersect the tentacle.

The lookup now uses `Sable.HELPER.getAllIntersecting(level, BoundingBox3d)` for each tentacle OBB world AABB. This reaches the server SubLevel physics intersection query and discovers SubLevels by their actual world-space bounds.

Once a SubLevel is found, the precise contact pipeline remains:
1. transform the hitbox bounds into SubLevel local space;
2. map local block positions through `getPlot().toGlobal()` into plot storage;
3. read the block's collision VoxelShape from the parent level;
4. transform that shape by `logicalPose()` into world space;
5. SAT-test against the exact tentacle OBB;
6. correct the tentacle chain and apply the point impulse to the ship's `RigidBodyHandle`.

This remains a block-geometry adapter for Sable-backed physical SubLevels. It does not yet resolve arbitrary independent `ArbitraryPhysicsObject` instances or independent kinematic child geometry. Relative ship velocity and continuous collision detection are also not implemented.

## 3. Build verification

**BUILD SUCCESSFUL.** GitHub Actions workflow [#68](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46333685783) passed `:kraken:neoforge:build` and uploaded artifact [`create-kraken-neoforge-1.21.1`](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46333685783/artifacts/15338594964).

- Run ID: `46333685783`
- Code HEAD: `90270e3f430619c976337f76eb97c5ee83747e11`
- Artifact ID: `15338594964`
- Artifact ZIP size: `119313` bytes
- Artifact ZIP SHA-256: `ab00cd6708fa3f924b656d4013c964a08a58308b24f12602621527a2b62dde7f`
- Mod JAR: `create_kraken-neoforge-1.21.1-1.3.3.jar`
- Mod JAR SHA-256: `ac6ee9b7fbceff225bb2ca49566b0f7bbd6bcb5dd1863f4e3858f0328d31cc31`

This confirms compilation, packaging and artifact upload only. CI did not launch Minecraft.

## 4. Owner runtime checklist

1. Walk into the side of the tentacle in open space from several angles. The player should be displaced out instead of passing through.
2. Sprint through the tentacle in both directions and check that it consistently blocks the player.
3. Stand beneath or beside the tentacle with room to move away. Confirm contact alone does not cause damage.
4. Test the player between the tentacle and a wall, then between the tentacle and the floor. Damage should begin only after persistent blocked overlap.
5. Confirm the crush timer resets and damage stops after the player escapes.
6. Test the base, middle and tip. Check that the one-way player response does not deform or shove the chain.
7. Put the tentacle against a stationary Aeronautics ship hull at several points. Confirm that it detects the SubLevel and applies a physical reaction.
8. Repeat with a moving and rotating ship. Check that neither the ship nor tentacle tunnels through the other.
9. Enable F3+B and verify the 42 OBB contours still match the visible model.
10. Repeat in multiplayer with a second client.

No Minecraft runtime acceptance is claimed until these tests are completed by the owner.
