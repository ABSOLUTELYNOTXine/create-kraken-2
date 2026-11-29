# Prototype 006 — vanilla F3+B hitbox debug integration

Date: 2026-11-30  
Branch: `feature/kraken-tentacle-prototype`  
Verified source commit: `8de29f28a1a7201c92b85d12e4ae328db6b2f965`

## Goal

Remove the mod-specific K toggle and make the custom 42-part hitbox visualization follow Minecraft's built-in entity hitbox debug switch.

## Implementation

Updated `TentacleRenderer` to check:

```java
Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes()
```

The method reads the vanilla entity-hitbox debug state toggled by **F3+B** in Minecraft 1.21.1. The custom overlay is rendered only while this flag is enabled.

Removed:
- `TentacleHitboxKeybind`;
- `TentacleHitboxDebug`;
- `TentacleHitboxDebugEvents`;
- the key mapping registration from `KrakenClientEvents`;
- obsolete K-toggle and on/off message translations.

The renderer still uses the shared `SegmentCollisionRig` geometry and the same `SegmentPose` transforms as the server-side hitbox queries. BODY outlines remain green; DETAIL outlines remain amber. No simulation, hitbox dimensions, server scanning, or collision logic was changed.

## Expected F3+B display

F3+B will show both:
- the 42 colored segment-part OBB outlines from Create: Kraken;
- Minecraft's ordinary white outer entity AABB.

The white outline is still the single engine-required broad-phase/culling envelope. It is not the custom narrow-phase hitbox geometry. This change does not suppress vanilla debug rendering.

## Build verification

**BUILD SUCCESSFUL**

GitHub Actions run: [46324432259](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46324432259)

- Verified source commit: `8de29f28a1a7201c92b85d12e4ae328db6b2f965`
- Task: `:kraken:neoforge:build`
- Result: compile, JAR, assemble, build, and artifact upload succeeded.
- Artifact: `create-kraken-neoforge-1.21.1`
- Artifact ID: `15334399619`
- Archive size: 83,867 bytes
- [Download Actions artifact](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46324432259/artifacts/15334399619)

## Runtime status

CI verified compilation and packaging, but did not launch Minecraft. In-game validation remains:

1. Install the artifact and summon `/summon create_kraken:tentacle`.
2. Press F3+B; confirm that all 42 colored outlines appear and follow the moving model.
3. Press F3+B again; confirm that the colored outlines disappear with vanilla debug hitboxes.
4. Confirm that K no longer has a mod-specific action or message.
5. Check that the previous idle animation remains unchanged.

The server-side contact scanner still needs runtime verification against blocks and entities. Collision response, damage, player/projectile targeting, and Sable/SubLevel ship forces remain unimplemented.
