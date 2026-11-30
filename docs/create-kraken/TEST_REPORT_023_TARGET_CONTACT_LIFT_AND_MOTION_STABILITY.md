# Test Report 023 — Target contact, triangle capture, 10-block lift and motion stability

Date: 2026-12-01  
Branch: rebuild/build104-foundation  
Code commit: `97a0bf919f0d3b2c2f78c8851d37e5911950c675`  
Baseline: Build #104 foundation, extended by Build #116

## Owner runtime report

- The tentacle stopped above the Player/Mob instead of entering the body.
- The final three-segment triangle did not visibly close around the target.
- Player lift was too small and the Player could be held against the segment collision shapes during release.
- Base yaw updates caused visible stepping / micro-stutter.
- Target selection could retain a farther target while nearer Mobs were present.

## Source findings

1. The old `closestPoint(AABB, tip)` clamped Y to the AABB's upper face whenever the tip was above the entity. The desired point was therefore the head/top surface, which explains the tentacle hovering above the target.
2. Capture started only when the tip point was within 0.12 average link lengths of the target surface. It did not use the actual model OBB contact state of the final three segments.
3. The entity contact solver queued an outward impulse against its currently assigned Mob, allowing the selected target to be pushed away from the attacking tentacle.
4. Player lift requested only about 2.4 blocks over 12 ticks while `TentacleCaptureManager` limited displacement to 0.65 blocks per target tick. The requested elevation was not the owner's desired near-full-height lift.
5. The target score weighted tip distance more strongly than root distance, and KrakenMind retained a valid current target even when another candidate became materially closer.
6. Root yaw was changed each server tick but the EntityType tracking update interval was three ticks. In addition, culling bounds rebuilt both previous/current transformed OBB sets on every frustum-bound query.
7. After release, the Player's own tentacle colliders and SAT separation could immediately oppose the outward throw.

## Changes in Build #117

### Enter the body and acquire contact

- The approach anchor now clamps X/Z to the nearest point on the target AABB but fixes Y at the target's vertical center.
- Target candidate score is `baseDistance + 0.12 × tipDistance + penalties`; distance from the base is the primary factor.
- Acquisition is restricted to 90% of physical chain reach.
- KrakenMind switches from an existing target if a new candidate is at least 0.8 score blocks better.
- WRAPPING begins when any of the final three model OBBs (segment indices 7–9) SAT-intersects the target bounds expanded by 0.035 blocks.
- The segment contact solver no longer pushes the current assigned target away from the tentacle.

### Triangle closure and lift

- Terminal wrap muscle strength increases from 0.16 to 0.95; physical XPBD distance constraints remain active.
- The WRAPPING interval is 30 ticks, allowing the triangular three-link pose to settle before lift begins.
- Players and Mobs use the same lift formula: `min(10.0, 0.65 × maximumReach)`.
- LIFTING runs for 24 ticks with smooth-step progression. The manager's existing 0.65-block-per-tick cap is retained.

### Throw collision clearance

- A Player moving away from the source tentacle with horizontal speed at least 1.2 blocks/tick and an outward velocity dot product above 0.70 is ignored by that tentacle's virtual voxel colliders and SAT correction.
- This is evaluated from the actual velocity and direction on both client and server collision paths. It does not disable world-block collisions or collision with other tentacles.
- The existing capture claim, displacement substitution, release velocity and state sequence remain. No passenger mounting, teleport control or scripted throw trajectory is added.

### Rotation and renderer workload

- The base yaw controller now eases angular velocity with response 0.14, 1.2 degrees/tick maximum target-facing speed and 0.12 degrees/tick idle sweep.
- Entity tracking update interval changes from 3 to 1 so yaw is not delivered in three-tick steps.
- Render culling OBB union is computed once after each client sync tick and cached, rather than recalculated for every frustum-bound request.

## Build verification

**GitHub Actions Build #117: SUCCESS.**

- Workflow: [Build #117](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46520140357)
- Source commit: `97a0bf919f0d3b2c2f78c8851d37e5911950c675`
- Artifact ID: `15427845436`
- ZIP SHA-256: `ad9b3835a1fba03ad39bc60689282314dac3cd5a5a6afcd8fe59a181d935162e`
- Mod JAR SHA-256: `e5e80a293f08cab02f7e7cc601e0bcd60e890b56646cffb8d3f9d1223666b973`
- Sources JAR SHA-256: `cb31b2e84a316792b1f8d24730ce5882827682be9a773a95f506c6faa1ec724f`

The downloaded archive and both JARs were inspected. The Sources JAR contains all expected updated methods and tuning constants. This verifies compile and packaging only.

## Owner runtime checks

1. Summon the tentacle with a stationary Player in front: the tip must move to torso height and contact the body, not stop above the head.
2. Repeat with a stationary Mob. Confirm that the assigned Mob is not pushed away from the final three segments.
3. Observe the final three segments form a visually closed triangle before the Player/Mob begins the lift.
4. Confirm both Player and Mob rise close to 10 blocks, with no early transition that leaves the target behind.
5. During the forward release, confirm the Player passes clear of the source tentacle rather than snagging on its OBB colliders. Confirm blocks still stop the Player normally.
6. Place a nearer visible Mob while the tentacle is travelling toward a farther one. Confirm KrakenMind changes assignment to the nearer Mob.
7. Watch the tentacle rotate toward a target and while idling. Confirm continuous motion without visible three-tick stepping or render micro-stutter.
8. With the chain bent far outside the root AABB, rotate the camera around it and confirm the model remains rendered.
9. Confirm idle wave, block collision and ship/Sable contact behavior have not regressed.

Owner runtime approval: **pending**.


## Superseded by Build #124

The Build #117 lift rule `min(10.0, 0.65 × maximumReach)` and its angular-velocity yaw controller are historical and must not be reused as current requirements. Build #124 replaces them with an absolute root-relative target-feet height calculated from usable proximal reach and horizontal distance, plus the segment-7 anchor and proportional yaw rule. Build #124 also adds the ServerPlayer movement bridge; its client/server runtime behavior remains pending. See `TEST_REPORT_024_TERMINAL_ANCHOR_SAFE_LIFT_PLAYER_MOVEMENT_AND_ROTATION.md` for the current source of truth.
