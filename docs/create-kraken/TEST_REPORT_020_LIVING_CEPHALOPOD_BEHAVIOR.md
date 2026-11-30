# Test Report 020 — Living cephalopod behavior and coherent half-scale

Date: 2026-11-30  
Branch: `feature/kraken-tentacle-prototype`  
Base commit: `5dda8386a6af742c6d339b2518f8f49cf0697e82`  
Minecraft: 1.21.1 / NeoForge

## Owner request

The owner asked to make the tentacle behave more like a cephalopod animal, add Players to its potential target set for direct in-game testing, remove perfect auto-aim, and apply a code-driven model resize if it can stay coherent with collision and physics.

## Brain changes

- Candidate and assignment type changed from `Mob` to `LivingEntity`. Players and Mobs are eligible; spectator Players are excluded.
- New targets must have a clear collision-ray path from the tip to the nearest point on their bounding box. This prevents omniscient initial target acquisition through solid blocks.
- The approach point is the nearest point on the target's body bounds, not its center.
- Target observations update every five game ticks. Velocity estimation is smoothed, capped at 0.35 blocks/tick and predicted for at most three ticks.
- When line of sight is lost, the target's last observed position is retained for at most 35 ticks. The brain then forgets it and returns to search behavior; it does not continuously home on a hidden entity's live position.
- When no target is assigned, the tip makes a slow, scale-relative search sweep with steering gain 0.009, distinct from the 0.055 approach gain.
- A stall check uses recent block-contact snapshots to try a detour around the nearest contacting block. A rejected waypoint is remembered briefly and penalized to avoid repeatedly selecting the same failed side.

## Code-driven scale

`TentacleModelScale.MODEL_SCALE = 0.5` is currently applied to:
- rendered local model geometry;
- F3+B debug hitbox outlines;
- server OBB centers and half extents;
- simulation rest nodes and resulting total reach;
- idle-wave amplitudes and block-contact correction limits.

The scale is applied after the per-segment world translation in the renderer, so already-scaled node translations are not scaled a second time. The committed Blockbench resource itself has not been replaced in this commit. The simulation pivot table still mirrors the currently committed model; when the owner's revised model is added, verify segment names/order and pivot locations.

## Biological basis

This implementation borrows behavior primitives rather than claiming to simulate animal cognition: local/short-lived sensory observation, exploration when idle, near-surface approach rather than center homing, memory decay when prey is occluded, and physical-contact-driven route adaptation. The movement reference is cephalopod muscular-hydrostat research on traveling bend/stiffening waves and squid-specific arm/tentacle specializations. Whole-body jet and fin propulsion are deferred to the central-body controller.

## Runtime test matrix

1. Spawn a tentacle and approach it as a Player in survival/adventure; verify it acquires the player. Repeat as a non-spectator creative player.
2. Verify a spectator is not selected.
3. Move laterally during approach. Verify the target point follows in visible observation steps rather than snapping to the center every tick.
4. Step behind a solid wall. Verify the tentacle uses only its last observed position for a short time, then returns to searching.
5. Move a Mob into view and verify Mobs still remain eligible alongside Players.
6. Leave the tentacle without any target. Verify the low-force exploratory sweep is visible but does not overpower the existing idle motion.
7. Place a block in the chain's route and verify contact/stall feedback can choose a different side.
8. Use F3+B and compare debug outlines against the visibly half-sized local geometry. Verify player movement and server collision still match.
9. Verify the 0.5 scale did not produce a gap between simulated segment joins or misalign the model root.

CI compile/package success and owner Minecraft runtime acceptance must be recorded separately.


## Build verification

**BUILD SUCCESSFUL.** Build #99 passed `:kraken:neoforge:build` on code commit `f233fe4111257ac6ba82441c8c7a519e9c23a275`.

- GitHub Actions run: [#99](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46464590569)
- Artifact ID: `15400745970`
- Artifact ZIP SHA-256: `d2770e94045fe884f6bce9aeac10a5f08a91ff8f77f0a49a06a3fa69e70d9002`
- Mod JAR SHA-256: `393fb2596a09bd102a8836c026f3db981e033ecdb99aa1824b0669fbd0da2d58`

The downloaded Sources JAR contains the new `LivingEntity` brain, sensory interval/memory logic, `0.055` target steering, and `TentacleModelScale.MODEL_SCALE = 0.5`. The binary JAR contains the compiled `TentacleBrain`, `KrakenMind`, `TentacleModelScale`, `TentacleSimulation`, `TentacleRenderer` and `SegmentCollisionRig` classes.

CI confirms compilation and packaging, not runtime motion quality. The test matrix above remains mandatory for owner approval.
