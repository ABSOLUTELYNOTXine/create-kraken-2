# Test Report 022 — Build #104 foundation, triangular wrap, rotating base and renderer bounds

Date: 2026-12-01  
Branch: rebuild/build104-foundation  
Base commit: `f9d8f1f7c94a3a948d7750e4844e1c476265077a` (GitHub Actions Build #104)

## Owner reset decision

The owner selected Build #104 as the best working foundation and requested a near-reset instead of continuing the later experimental capture/player-control path. This branch is created directly from Build #104. The previous `feature/kraken-tentacle-prototype` history remains untouched and is not merged into this branch.

## Preserved capture path

The Build #104 `TentacleCaptureManager.java` and `EntityPlayerCollisionMixin.java` remain byte-for-byte identical. Capture continues through the original server-side `LivingEntity` claim and existing `Entity.move` Mixin displacement substitution. No passenger mount, Player post-tick controller, repeated teleport correction or scripted throw trajectory has been introduced.

The existing brain phases (WRAPPING, LIFTING, HOLDING, WINDUP, THROWING, RECOVERING) remain. Player lift height is raised to `max(2.4 blocks, 1.35 × Player height)`; Mob lift retains the Build #104 value.

## Three-link triangular wrap

The visual terminal wrap now uses only the final three model links:
- model segment index 7 / owner link 3;
- model segment index 8 / owner link 2;
- model segment index 9 / owner link 1.

Chain nodes 7–10 are driven to a triangle's three vertices plus the closing endpoint. Angular steps are derived from the actual rest lengths of those final three links using triangle geometry; the final step closes node 10 back at node 7. This is a spring goal for the real XPBD chain, not a second mesh or extra hitbox.

Only bend constraints adjacent to the final three links are softened in proportion to wrap progress. Segment distance constraints remain active and the preceding links keep their original solver constraints.

## Base rotation

The pinned root stays at its world position. With no target, the base performs a slow continuous yaw sweep (0.32 degrees per tick). With a selected target, it smoothly turns to face the target with a cap of 2.4 degrees per tick. The base yaw is held for every capture/release phase. Simulation, renderer and OBB transformations consume the same Entity yaw.

## Root AABB, lighting and culling

- The root Entity remains `noPhysics` and non-pushable.
- Its tall engine AABB is retained for indexing and AI broad-phase queries, but it is not a physical tentacle collider.
- The 42 model-derived segment OBBs remain the physical tentacle shapes.
- `getLightProbePosition` samples near the root/base rather than using the high default eye point.
- `getBoundingBoxForCulling` returns the union of all 42 segment OBB bounds across previous/current poses, with margin for interpolation and current yaw interpolation.

## Idle motion

The early Build #99 procedural travelling-wave profile is restored (0.024 idle muscle strength, wave amplitudes 1.35/0.90 and frequencies 0.76/0.63). Build #104 air/water damping and node-step limits remain. The intended result is the early visible sway without the uncontrolled speed of the earlier solver.

## Source preservation checks

- Build #104 capture manager SHA: `bdda76a2a45491d2e6da4f9fcbc610746ab6c05a`.
- Build #104 player movement Mixin SHA: `9d3b7b02bc158b95b84e8163d3f50ce49b1df9c4`.
- Both hashes are unchanged on the restart branch.

## Verification boundary

**GitHub Actions compile/package verification: SUCCESS, Build #116.**

- Source/branch head: `c14caabe83688528879895854b5e4763d746fa51`
- Workflow: [Build #116](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46516192183)
- Artifact ID: `15425271574`
- ZIP SHA-256: `50a3b8e2261866ad76b0b974286e1d5b43a6422ad43e192976504b2b3c61b2d4`
- Mod JAR SHA-256: `42f2c80fbc0bb96ebd25bbcf10d4fa5af9b962ff52e8aada6ed0787a05faa4422`
- Sources JAR SHA-256: `2695b937d1580b76d7f67c8634979bf490230827eb483b9a3854f58ec142c19c`

The downloaded ZIP and both JARs were inspected. Build #104 capture manager and Player Mixin sources are byte-for-byte preserved. **Owner runtime approval is pending.**

Owner runtime checks:
1. Confirm original Build #104 capture still works for both Mobs and Players, with no passenger or Player post-tick movement workaround.
2. Confirm only the last three links form a closed triangle; the preceding seven links support the chain.
3. Confirm the Player clearly rises during LIFTING while the triangle remains attached and follows upward.
4. Confirm the base turns slowly in place while idle and smoothly faces a selected target without snapping.
5. Confirm root Entity AABB does not block blocks/entities; the 42 segment OBBs remain the physical geometry.
6. Put blocks around the high eye-height and confirm the model samples light near the base instead of becoming black.
7. Look away from the root AABB while a bent segment remains visible; confirm the OBB-derived culling bound keeps the entire model rendered.
8. Confirm restored idle sway is visible, smooth and not excessively fast.


## Build #117 addendum — superseded values and follow-up fixes

Build #117 supersedes the provisional 2.4-block Player lift and 2-tick capture/approach tuning described in this report. The common Player/Mob lift is now model-scaled and capped at 10 blocks, with a 24-tick lift phase. It also extends the Build #104 capture movement path with a narrow outward-throw collision filter: while a Player is moving quickly away from its source tentacle, only that tentacle's virtual OBB colliders and SAT correction are skipped. The original server-side capture claim and `Entity.move` displacement substitution remain the restraint mechanism; the manager and Mixin now contain the additional directional collision-filter helper, so they are no longer byte-for-byte identical to Build #104.

The torso-height approach anchor, final-three-OBB contact trigger, assigned-target push exclusion, nearest-target selection/hysteresis, damped root yaw and cached client culling bounds are all part of Build #117. See `TEST_REPORT_023_TARGET_CONTACT_LIFT_AND_MOTION_STABILITY.md`.
