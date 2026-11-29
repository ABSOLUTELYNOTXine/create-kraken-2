# Prototype 002 — shared SegmentPose refactor

Date: 2026-11-30  
Branch: `feature/kraken-tentacle-prototype`  
Verified commit: `9c234237c58757a8b1acfb3b147864d4bdf4ccc8`

## Goal

Create one shared per-segment pose value so the renderer and future segment collision rig can consume the exact same segment transform.

## Changes

Added `entity/SegmentPose.java`:
- local segment start point;
- local segment end point;
- orientation from the segment's rest direction to its current direction.

Added `TentacleSimulation.getSegmentPose(segmentIndex, partialTick)`. It derives the pose from the same interpolated chain nodes already used by the renderer.

Updated `TentacleRenderer` to consume `SegmentPose` rather than calculating its own direction and quaternion.

The idle update loop and its parameters were not changed:
- target sway frequencies unchanged;
- sway amplitudes unchanged;
- damping unchanged;
- length projection unchanged;
- segment count and model pivots unchanged;
- Blockbench geometry, texture and hierarchy unchanged.

This is a data-flow refactor, not a new animation or collision implementation.

## Build verification

**BUILD SUCCESSFUL**

GitHub Actions run: [46321373332](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46321373332)

- Task: `:kraken:neoforge:build`
- Minecraft: 1.21.1
- NeoForge: 21.1.247
- Java: 21
- Result: successful compile, jar, assemble and build tasks.
- Artifact: `create-kraken-neoforge-1.21.1`
- Artifact ID: `15334435755`
- ZIP size: 59,339 bytes
- [Download the Actions artifact](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46321373332/artifacts/15334435755)

## Failed first attempt and correction

The first renderer refactor removed the `Vec3` import even though `renderCube` still accepts a `Vec3 pivot`. CI caught the missing symbol. The import was restored in commit `9c234237`, and the complete build then passed.

This failure was a compile-time import issue. The successful run confirms the corrected shared-pose code compiles and packages.

## Runtime status

The owner previously approved the original procedural idle in build commit `0af5951` (see `TEST_REPORT_002_OWNER_VISUAL_REVIEW.md`). The current change preserves the old calculations by extraction, but the owner has not yet visually rechecked this new renderer build.

Before implementing real colliders, install this artifact and confirm:
- the idle still looks identical to the approved baseline;
- all ten parts render in the same locations;
- there is no new snapping, rotation, pivot offset or visual seam.

## Next code step

After this renderer refactor passes the owner's visual check:
1. add ten `SegmentColliderGroup` data groups;
2. give each group one primary capsule/contact shape;
3. allow optional local child colliders/sensors;
4. update all collider transforms from the corresponding shared `SegmentPose`;
5. add a toggleable debug visualization;
6. do not yet apply physical forces to ships or block/player collision response until the displayed rig is verified.

The design is in `docs/create-kraken/COLLISION_RIG_DESIGN.md`.
