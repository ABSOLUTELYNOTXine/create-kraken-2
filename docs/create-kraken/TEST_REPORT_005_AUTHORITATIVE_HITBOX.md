# Prototype 005 — authoritative segment hitbox queries

Date: 2026-11-30  
Branch: `feature/kraken-tentacle-prototype`  
Verified code commit: `78722ab92e3f9889ac7177e60008b14786b765aa`

## Owner visual review

The owner confirmed that the 42-part green/amber overlay from the preceding build fits the Blockbench model perfectly and follows the procedural idle correctly. The visible geometry and idle calculations were not changed in this milestone.

## Goal

Promote the already-approved model-part geometry from a client-only debug preview into the shared geometry used by server-side collision detection.

## Implementation

Added `entity/hitbox/SegmentCollisionRig.java`.

- Loads `assets/create_kraken/models/entity/tentacle.bbmodel` through the class resource stream, without importing client-only Minecraft classes.
- Validates the expected ten segment groups and 42 cube parts.
- Builds world-space OBBs for every part using the same `SegmentPose` values consumed by the renderer.
- Preserves the 10 BODY / 32 DETAIL distinction.
- Uses the OBBs' enclosing AABBs only for broad-phase candidate enumeration.
- Performs exact OBB-vs-AABB separating-axis tests for candidate entities.
- Queries each nearby block's actual `VoxelShape`, converts its component boxes to world coordinates, and runs the same OBB-vs-AABB narrow-phase test.
- Exposes exact box overlap tests and line-segment clipping against the OBBs.

Updated `TentacleEntity`:
- runs the collision scan on the logical server after the existing simulation tick;
- retains the latest immutable `CollisionSnapshot` with block and entity contacts;
- exposes `intersectsHitboxes(AABB)` and `clipHitboxes(start, end, partialTick)` for later gameplay systems.

Updated `TentacleRenderer` to draw the shared `SegmentCollisionRig` data. The green/amber outline and model still use the same per-segment transforms.

The previous client-only `TentacleHitboxRig` is no longer the source of hitbox geometry and has been removed.

## Vanilla AABB boundary

Minecraft 1.21.1's vanilla `Entity` bounding-box API is final and represents one AABB. It cannot be replaced with a collection of 42 boxes. The entity's existing AABB therefore remains as the engine's coarse spatial envelope and renderer-culling bounds.

This does not make the large AABB the custom collision shape: the new server collision scan uses the model-derived OBBs for its narrow-phase overlap tests. The AABB is only used to find broad-phase candidates and for ordinary engine bookkeeping. F3+B may still display the vanilla envelope.

## What is implemented

- shared, server-safe model-derived collision geometry;
- 42 per-part oriented hitboxes;
- server-side block-shape overlap detection;
- server-side entity-AABB overlap detection;
- exact OBB overlap and ray-segment query helpers;
- immutable per-tick contact snapshot.

## What is not implemented

- collision resolution or pushing entities away;
- damage or segment health;
- player crosshair/projectile targeting through the 42 parts;
- ship/contraption forces;
- Sable/SubLevel collision integration;
- block destruction or tentacle severing.

The entity's `noPhysics`, `isPickable=false`, movement, and procedural idle settings remain unchanged. This milestone detects contacts; it deliberately does not invent a collision response before the owner reviews the runtime results.

## Build verification

**BUILD SUCCESSFUL**

GitHub Actions run: [46323787832](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46323787832)

- Verified commit: `78722ab92e3f9889ac7177e60008b14786b765aa`
- Task: `:kraken:neoforge:build`
- Result: compile, JAR, assemble, build, and artifact upload succeeded.
- Artifact: `create-kraken-neoforge-1.21.1`
- Artifact ID: `15335440027`
- Archive size: 87,399 bytes
- [Download Actions artifact](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46323787832/artifacts/15335440027)

## Runtime status

CI did not launch Minecraft client or a dedicated server. Compilation and packaging are verified; the following still require in-game validation:

- the server loads the packaged Blockbench resource from the JAR;
- contact scans are produced on a dedicated server;
- blocks are detected using their actual collision shapes;
- entities are reported only when their AABB really intersects an OBB;
- no idle jitter, visual displacement, or performance issue appears.

The owner already approved the overlay itself in the preceding build. This milestone does not change that visual result or the idle simulation.


## Debug visibility update

The K key mapping from the first overlay version has since been removed. Custom outlines now use the same vanilla debug state as F3+B through `EntityRenderDispatcher.shouldRenderHitBoxes()`. The exact renderer change and its build result are tracked in `TEST_REPORT_006_F3B_DEBUG.md`.
