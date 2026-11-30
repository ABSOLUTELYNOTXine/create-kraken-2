# Test Report 008 — Dynamic Contacts, Debug Stick and Block-Break Cue

**Date:** 2026-11-30  
**Code commit:** `0d68261aa3dcca133c928b36e0ed3ee8670c787e`  
**Branch:** `feature/kraken-tentacle-prototype`  
**Minecraft:** 1.21.1  
**NeoForge:** 21.1.247

## Result

<badge>BUILD SUCCESSFUL</badge>

GitHub Actions workflow [46327716781](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46327716781) completed the `:kraken:neoforge:build` task and uploaded the standalone JAR.

- Artifact: [create-kraken-neoforge-1.21.1](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46327716781/artifacts/15336389356)
- Artifact ID: `15336389356`
- SHA-256: `d918af924e43295512101df8948dd07809b4fce9eded3b74b7ac355b2c7b6b6e`

This verifies compilation and packaging only. Minecraft was not launched by CI, and no runtime acceptance is claimed for the new interactions in this report.

## Implemented

### 1. Player and entity contacts

- `SegmentCollisionRig.resolveEntityContacts` tests the 42 model-derived OBBs against nearby entity AABBs using SAT.
- The deepest target contact is retained per segment and per entity for the current simulation tick.
- Contact resolution moves adjacent tentacle chain nodes away from the overlapping target and adjusts contact velocity with the existing soft-contact response.
- Players and pushable entities receive a bounded `Entity.push` response.
- The contact response does not apply damage.

### 2. Sable/SubLevel ship contacts

- `TentaclePhysicsHandler` keeps a server-side per-level set of active tentacles.
- The handler is registered through `SableEventPlatform.INSTANCE.onPhysicsTick`.
- Candidate SubLevels are found from the OBB center and corners.
- Local SubLevel block positions are mapped to Sable plot storage coordinates with `getPlot().toGlobal()`.
- Block states and collision VoxelShapes are read from the parent ServerLevel at the plot storage position.
- The local shape is transformed through `logicalPose()` into a world-space OBB, then tested against the tentacle OBB.
- The tentacle chain is corrected and the corresponding ship receives an impulse through `ForceTotal.applyImpulseAtPoint` and `RigidBodyHandle.applyForcesAndReset`.

This is a Kraken-owned collision pass. No Aeronautics or Simulated source files were modified for it.

### 3. Physics debug stick

- Added the `debug_stick` item.
- It is added to the Tools & Utilities creative tab and has a permanent enchantment glint.
- The item does not deal damage.
- Right-click raycasts the 42 segment OBBs within six blocks and selects the nearest exact hit across nearby tentacles; only that segment receives a lateral impulse through `TentacleSimulation.applyExternalImpulse`.
- The tool does not use or override vanilla attack input.
- The impulse is applied to adjacent chain nodes, preserving the soft solver rather than moving the rendered model directly.

### 4. Block-break sound selection

- Selected `SoundEvents.WITHER_BREAK_BLOCK`, corresponding to `minecraft:entity.wither.break_block`.
- Added `TentacleEntity.playBlockBreakSound(BlockPos)` as the shared sound entry point.
- **Block destruction is not implemented in this stage.** The sound helper is currently not called by gameplay. It is ready to be called when an actual block-breaking behavior is implemented.

## Runtime test still required

The following checks remain unverified in Minecraft:

1. Walk into different tentacle segments and confirm the player is gently pushed away without damage or persistent jitter.
2. Test contact with pushable entities and confirm the chain itself yields instead of behaving as a rigid rod.
3. Right-click the debug stick against the base, middle and tip; confirm it pushes the struck region sideways. Verify that normal left-click attacks are not intercepted and the item never deals damage.
4. Test an Aeronautics ship while stationary, translating and rotating. Confirm the ship responds to the contact and the chain stays stable.
5. Test simultaneous player and ship contact, then repeat with a second client connected.
6. Confirm F3+B still displays the 42 segment OBB contours and the vanilla outer AABB.
7. Confirm the build artifact loads in the intended modpack with Create/Aeronautics/Sable.

## Known limitations

- The Sable pass tests current logical pose and overlap. Relative ship linear/angular velocity is not yet included as an explicit contact term.
- Continuous collision detection is not implemented; a fast-moving ship may tunnel through a segment between physics callbacks.
- Ship collision currently uses SubLevel plot block VoxelShapes. Independently moving kinematic children or other non-block physical bodies are not handled by a separate contact path.
- No tentacle self-collision, damage, grabbing, severing or block breaking.
- The tentacle root remains anchored at its summon position.
- CI build success is not a substitute for owner runtime acceptance.
