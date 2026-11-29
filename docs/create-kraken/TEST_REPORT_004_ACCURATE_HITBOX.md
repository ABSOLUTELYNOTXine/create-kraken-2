# Prototype 004 — Accurate Hitbox rig and debug overlay

Date: 2026-11-30  
Branch: `feature/kraken-tentacle-prototype`  
Verified commit: `b45834c74240b56b0901b5b31a66a34403e3ac60`

## Goal

Create hitbox groups that match the actual Blockbench model parts, rather than approximating each segment with one broad capsule. Each segment group owns the hitboxes for the individual model cubes inside that segment.

## Model inspection

The packaged `tentacleprop2.bbmodel` was inspected directly.

- 10 sibling segment groups under `tentacle_root`;
- 42 cube elements total;
- 512x512 embedded texture;
- one base/body cube in every segment;
- additional cube details in eight of the ten segment groups.

The first two segment groups contain one cube each. The remaining eight contain five cubes each. That gives:
- 10 `SegmentHitboxGroup` objects;
- 10 primary BODY hitboxes;
- 32 DETAIL hitboxes;
- 42 total part hitboxes.

## Implementation

Added:
- `entity/hitbox/AccurateHitbox.java` — one local-space box for one Blockbench cube;
- `entity/hitbox/SegmentHitboxGroup.java` — immutable list of part hitboxes associated with one segment;
- `client/TentacleHitboxRig.java` — builds one group per model segment and one hitbox per cube;
- `client/TentacleHitboxDebug.java` — debug overlay state;
- `client/TentacleHitboxKeybind.java` — key mapping on K;
- `client/TentacleHitboxDebugEvents.java` — toggles the overlay and displays an on/off message.

The part's local bounds are derived from the same Blockbench cube `from` and `to` coordinates used by the renderer, relative to that segment's Pivot.

The renderer applies the exact same `SegmentPose` start and rotation to every hitbox part that it applies to the segment's model geometry. The debug line boxes therefore form oriented boxes after segment rotation. This is a model-derived per-cube hitbox preview, not a coarse AABB around the whole tentacle.

Debug colors:
- green: the primary body cube of each segment;
- amber: additional cube parts in that segment.

Toggle with **K**. The key is registered in Controls as "Toggle tentacle accurate hitboxes".

## Build verification

**BUILD SUCCESSFUL**

GitHub Actions run: [46322150689](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46322150689)

- Verified commit: `b45834c74240b56b0901b5b31a66a34403e3ac60`
- Task: `:kraken:neoforge:build`
- Minecraft: 1.21.1
- NeoForge: 21.1.247
- Java: 21
- Result: successful compile, jar, assemble and build tasks.
- Artifact: `create-kraken-neoforge-1.21.1`
- Artifact ID: `15334381454`
- ZIP size: 69,552 bytes
- [Download the Actions artifact](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46322150689/artifacts/15334381454)

## What this confirms

- The hitbox rig classes compile.
- The current model is parsed into 10 groups and 42 part boxes.
- A K key mapping is registered.
- The entity renderer can draw the per-cube contours using the same segment transform as the model.
- The mod packages successfully.

## Owner runtime review

The owner subsequently tested the overlay in Minecraft and confirmed that it is flawless: all 42 contours fit the model and follow the procedural idle correctly. This approves the visual hitbox geometry and its renderer alignment.

## What this build alone does not confirm

The CI run did not launch a Minecraft client or dedicated server. The owner review confirms the visible overlay, but it does not by itself prove server-side entity/block collision queries, player hit registration, damage, physical contact, ship collision, Sable/SubLevel integration or collision response.

Server-side model-derived overlap queries were added in the next milestone. See `TEST_REPORT_005_AUTHORITATIVE_HITBOX.md`.

## Next step

After the owner confirms the visible fit, move the shared shape definitions into a server-available model data path and implement authoritative overlap/raycast queries against target AABBs and collision shapes. Keep hit detection separate from damage and physical response. Do not apply ship forces yet.
