# Test Report 024 — Terminal anchor, reach-limited lift, Player movement bridge and proportional yaw

Date: 2026-12-01  
Branch: `rebuild/build104-foundation`  
Code commit: `a0741b173f3d88dcc2f6fa2c517aa3f97cb74e95`  
Baseline: owner-tested Build #117

## Owner runtime feedback

The owner reports that Build #117 is close to the desired result. Remaining issues:

- the target must be held by the third terminal segment, while the two tip-most segments close around it as a triangular wrap;
- the target must not be lifted by a fixed additional 10 blocks from an already elevated starting position;
- the chain must not fully stretch and leave the target floating above it;
- the Player still does not visibly lift even though Mobs do;
- the root yaw still changes too abruptly.

## 1. Terminal grip topology

The ten model links are indexed from the root as segments 0–9. Therefore, counting backward from the tip:

| Owner-facing role | Model segment index | Responsibility |
|---|---:|---|
| Tip-most / wrap link 1 | 9 | distal triangle side |
| Second from tip / wrap link 2 | 8 | distal triangle side |
| Third from tip / grip link 3 | 7 | supporting side and target anchor |

The triangle remains three real XPBD links. No decorative loop mesh, passenger mount or extra collision proxy is introduced.

`TentacleSimulation.getTerminalAttachmentWorldPosition` now measures the actual current world positions of nodes 7 and 8 and uses their midpoint as the anchor on segment 7. The target's horizontal support point is calculated from its AABB in the inward direction, so the target is aligned against the side of that supporting link rather than being attached to the tip. The returned Y is the actual midpoint Y of the supporting segment.

During LIFTING and HOLDING, `TentacleBrain` asks for this segment-7 attachment point and converts its center to the target's feet position. The target therefore follows the current simulated segment instead of following an unrelated absolute waypoint. The two tip-most links remain responsible for closing around the target.

## 2. Absolute height cap and usable chain reach

The old Build #117 formula was wrong for an elevated target: `min(10, 0.65 × totalReach)` produced a *delta from the starting position*. A target initially 5 blocks above the root could therefore be moved to 15 blocks above it.

Build #124 now calculates a maximum **final target foot height relative to the root** and derives the remaining lift delta from the current target position.

For `tentacle_small`:

- `usableReach = 0.95 × sum(restLength[0..6])`;
- the final three links (segments 7–9) are reserved for the terminal grip and are excluded from the carrying reach;
- `horizontalDistance` is the XZ distance from the tentacle root to the target's bounding-box center;
- `maxCenterHeight = sqrt(max(0, usableReach² − horizontalDistance²))`;
- `maxFootY = rootY + min(10 × (modelScale / 0.5), maxCenterHeight − targetHeight / 2)`;
- `liftHeight = max(0, maxFootY − targetFeetY)`.

The 0.95 factor leaves a reach margin. The horizontal distance consumes part of the same proximal-chain length budget, so a target far to the side receives a lower lift than a target directly above the base. If the target already starts at or above the permitted height, the requested lift is zero; this controller does not force it higher.

The cap is 10 blocks for `tentacle_small` (scale 0.5). The same model-relative rule scales proportionally for `tentacle_big` (scale 0.634), giving a nominal height cap of 12.68 blocks before the reach limit is applied.

### Stable wrap reference

`captureWrapStartBounds` stores the original target AABB when capture begins. During lifting, the wrap target is derived from this fixed AABB plus the calculated smooth lift offset. It must not be recalculated from the target's already moved live AABB; doing that would feed the previous movement back into the next wrap goal and could cause the target/triangle to drift upward together.

The actual target feet position is still taken from the current segment-7 attachment point. The fixed AABB is only the solver's reference for the triangle's moving wrap goal.

The existing 24-tick smooth-step lift phase and the capture manager's 0.65-block-per-tick movement clamp remain in place. There is no fixed +10-block vertical offset.

## 3. Player movement path

Mobs already reach the capture movement substitution through ordinary `Entity.move` calls during their entity tick. A stationary Player does not necessarily issue a position-changing packet every tick, and its server position is also driven by the server-player connection/movement path.

Build #124 adds `ServerPlayerCaptureMixin`. At the end of a captured `ServerPlayer.tick`, it makes one ordinary `player.move(MoverType.PLAYER, Vec3.ZERO)` call. The existing `EntityPlayerCollisionMixin` then passes that movement through `TentacleCaptureManager.movementForMove`, which substitutes the desired movement toward the segment-7 grip point and retains the 0.65-block-per-tick clamp.

This deliberately reuses the same capture manager and `Entity.move` movement substitution used by Mobs. It does not use `setPos`, a passenger mount, a scripted teleport or a second Player-specific target trajectory. The captured-player collision bypass remains active while the player is restrained.

**Important verification boundary:** server-side compile/package verification does not prove that the Player's client position remains synchronized. Minecraft 1.21.1 also processes player position updates through `ServerGamePacketListenerImpl`. The owner must verify that the Player visibly follows the server-side segment-7 anchor and is not snapped back by a later client movement packet. If that happens, inspect the packet/connection authority path before changing lift strength or chain geometry.

## 4. Proportional smooth base rotation

The old angular-velocity controller limited target-facing rotation to 1.2 degrees per tick and eased that velocity with response 0.14. The owner still saw abrupt/unsatisfactory turning.

The reference JAR `ancient_nature-0.1.1.jar` was downloaded from the repository's own `main` branch and decompiled. Its `net.reaper.ancientnature.common.entity.ai.control.SmoothBodyRotationControl` uses:

- moving follow factor: `0.36`;
- still follow factor: `0.08`;
- maximum angular difference passed into interpolation: `30 degrees`.

Build #124 adapts the moving-angle rule for target-facing yaw:

`yawDifference = clamp(wrapDegrees(targetYaw − currentYaw), −30°, +30°)`

`nextYaw = currentYaw + yawDifference × 0.36`

Idle search keeps the existing continuous sweep of 0.12 degrees per tick. Yaw remains locked during capture/release phases so the grip does not rotate away from the target.

Reference JAR SHA-256: `a54c16165893023795a3d18c7133dd5ac7e1a1193aecd3edda36558d8cf91fda`.

This is an adaptation of the reference's proportional angle-following behavior, not a wholesale dependency or copied class.

## 5. Files changed in Build #124

- `entity/TentacleSimulation.java`: usable proximal reach and world-space segment-7 attachment point;
- `entity/ai/TentacleBrain.java`: absolute height cap, fixed initial wrap bounds, and target following segment 7;
- `entity/TentacleEntity.java`: proportional yaw follow based on the reference controller;
- `mixin/ServerPlayerCaptureMixin.java`: one normal Entity.move opportunity per captured ServerPlayer tick;
- `resources/create_kraken.mixins.json`: registration of the new Player mixin.

## 6. Build verification

**GitHub Actions Build #124: SUCCESS.**

- Workflow: [Build #124](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46526499956)
- Run ID: `46526499956`
- Code commit: `a0741b173f3d88dcc2f6fa2c517aa3f97cb74e95`
- Artifact ID: `15428859870`
- ZIP SHA-256: `dcaffebe87b607575d2f940bb4dbfefdccb1642893314feab21194baea7d5cee`
- Mod JAR SHA-256: `c8b3cf0d0324a43f9185fed41e66ddfa9c00a03edfce3178c06c0c7e05509201`
- Sources JAR SHA-256: `9aa649e20365d46df66bd8fd4a2dcc1893512976e884c75fc1c9ad36b9987819`

The ZIP and both JARs were downloaded and inspected. The Mod JAR contains `ServerPlayerCaptureMixin.class`; the Sources JAR contains the updated `TentacleBrain`, `TentacleSimulation`, `TentacleEntity` and registered Mixin configuration.

CI verifies compilation and packaging only. No Minecraft runtime approval is claimed by this report.

## 7. Owner runtime test matrix

1. Capture a Mob with `tentacle_small` when its feet start near the root height. Confirm segment 7 (third from the tip) supports it and segments 8–9 complete the triangular wrap.
2. Repeat with the target starting about 5 blocks above the root. Confirm its final feet height does not exceed the small tentacle's 10-block absolute cap, instead of becoming 15 blocks above the base.
3. Repeat at a substantial horizontal distance. Confirm the allowed lift decreases as horizontal reach is consumed and the proximal chain does not become a fully stretched vertical line.
4. Watch the side of segment 7 while the target rises. The target must stay attached to the segment, not float above it. Check the wrap remains closed throughout LIFTING and HOLDING.
5. Repeat the exact same tests with a Player in survival. Confirm the Player is visibly lifted, remains held, and is not snapped back by client movement packets.
6. Repeat with a Player who stands still and sends no changing movement input. Confirm the movement bridge still advances the capture.
7. Check that the Player's normal walking/jump input cannot escape the active hold and that world-block collision still behaves normally after release.
8. Rotate toward a target from small and large yaw differences. Confirm the base follows continuously without a sudden snap. Check the 0.12-degree/tick idle sweep.
9. Repeat with `tentacle_big`; confirm the size-relative cap and usable reach scale consistently.
10. Confirm the original idle wave, model OBB alignment, block contact, ship/Sable response, and renderer culling remain unchanged.

Owner runtime approval: **pending**.

## Superseded by Test Report 025

The Build #124 segment-7 anchor and absolute height budget remain the height/reach basis. Its horizontal grip interpretation, no-passenger Player movement bridge and 0.36 moving-body yaw factor are superseded by the vertical support triangle, synchronized upright Player passenger anchor and 0.08 stationary-body factor documented in `TEST_REPORT_025_VERTICAL_SUPPORT_TRIANGLE_PLAYER_ANCHOR_AND_STATIONARY_YAW.md`. The later Player passenger implementation is compile/package verified by Actions run #138; Minecraft runtime approval remains pending.
