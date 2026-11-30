# Test Report 010 — Firm Tentacle Contact, Crushing and Aeronautics Ship Response

**Date:** 2026-11-30  
**Branch:** `feature/kraken-tentacle-prototype`  
**Minecraft:** 1.21.1  
**NeoForge:** 21.1.247  
**Code commits:** `9a5c3e955d635c67bc7590504c9267a21732653c`, `429d161d0efd6c5d4aa2b8728e82d6d66553a818`

## Changes

### 1. Firmer tentacle

| Parameter | Previous | Current |
|---|---:|---:|
| Constraint iterations | 8 | 10 |
| Distance compliance | 0.0005 | 0.0004 |
| Bend compliance | 0.035 | 0.025 |
| Idle muscle drive | 0.018 | 0.024 |
| Physics substeps | 4 | 4 |

The chain should resist sagging and sharp folds more strongly, while remaining compliant. Gravity, buoyancy, damping, mass gradient, model pivots, rest lengths and idle wave amplitudes remain unchanged.

### 2. Player collision and crush response

The chain is still one-way against players: player contact does not correct chain nodes. Instead, the server attempts to move the player out of the exact OBB overlap using collision-aware `MoverType.SELF` movement.

Crush damage requires both a blocked separation and persistent overlap:
- the world collision clips most of the requested outward movement;
- the player's AABB still intersects the tentacle OBB rig after that movement.

Only after ten consecutive ticks in that state does the player take 6 points of `cramming` damage, then another 6 every ten ticks while pinned. If the player can move clear, or overlap ends, the crush timer resets. Merely touching or brushing the tentacle is not intended to cause damage.

### 3. Stronger debug-stick impulse

The current external impulse input is multiplied by 3.5 before it is distributed to the two nodes adjacent to the struck segment. The tool still uses the exact raycast OBB hit and the chain solver; it does not move the model directly.

### 4. Create Aeronautics / Sable ship interaction

The project already has a physical ship adapter through Sable SubLevels. This pass makes the ship response stronger:
- detect exact tentacle OBB contact against SubLevel block collision VoxelShapes;
- map plot-storage coordinates and transform the ship's local shape through `logicalPose()`;
- correct the tentacle at the contact;
- apply the accumulated point impulse through `ForceTotal.applyImpulseAtPoint` to the SubLevel's `RigidBodyHandle`.

The impulse cap increased from 0.65 to 0.95, the base coefficient from 0.12 to 0.18, and the penetration coefficient from 1.4 to 1.8.

This supports Sable-backed Aeronautics ship SubLevels. It does not yet cover arbitrary non-block physics bodies or independent kinematic children. Explicit relative ship velocity response and continuous collision detection remain unimplemented. No Aeronautics or Simulated source files were modified.

## Build status

**BUILD SUCCESSFUL.** GitHub Actions workflow run [#64](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46332234548) completed successfully for code commit `429d161d0efd6c5d4aa2b8728e82d6d66553a818`.

- Workflow: `create-kraken-build`
- Task: `:kraken:neoforge:build`
- Job: `build`, completed successfully
- Artifact: [`create-kraken-neoforge-1.21.1`](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46332234548/artifacts/15338665957)
- Artifact ID: `15338665957`
- ZIP size: `116600` bytes
- Artifact ZIP SHA-256: `041f253ce536af0e3934a06c211cce54c401811e62077975958c3357a4ed8dc5`
- Mod JAR: `create_kraken-neoforge-1.21.1-1.3.3.jar`
- Mod JAR size: `85757` bytes
- Mod JAR SHA-256: `e240d82579c3bd147bbbb03abce0e458f951360f4c95c85e7fddf41c46bc0ae0`

This confirms compilation, packaging and artifact upload. It does not launch Minecraft or verify collision behavior in-game.

## Owner runtime checklist

1. Walk into the side of the tentacle in open space. The player should be moved out, the chain should not shift, and no damage should occur.
2. Stand beneath a tentacle resting on the player with open space to the side. Confirm contact alone does not cause crushing damage if the player can move away.
3. Test a player between the tentacle and a solid wall.
4. Test a player under the tentacle against the floor. Damage should begin only after persistent blocked overlap.
5. Confirm the player can escape the crush state and the damage stops immediately after separation.
6. Test base, middle and tip. The tentacle should feel firmer without turning into a rigid rod.
7. Use the debug stick at base, middle and tip. The struck segment should receive a much stronger impulse while the solver remains stable.
8. Test an Aeronautics ship while stationary, translating and rotating. Confirm the ship receives a visible physical impulse and the tentacle responds to the ship's collision shape.
9. Check block contacts, water response, multiplayer synchronization and F3+B outlines.

Minecraft was not launched by CI. No runtime acceptance is claimed until the owner tests the artifact in-game.
