# Test Report 025 — vertical support triangle, Player passenger anchor and stationary yaw

Date: 2026-12-01  
Branch: `rebuild/build104-foundation`  
Code commit: `a908281e7d05376297970d980e51ebcbd6d7c050`  
GitHub Actions run: [#138](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46534167089)

## 1. Owner-requested behavior

This report supersedes the Build #124 grip and Player-movement implementation details where they conflict with the current capture path.

The terminal wrap is a vertical support triangle, not a horizontal loop around the target:
- Segment index 7 is the third link counted from the tip and forms the lower support bar under the target.
- Segment index 8 runs from one end of that bar toward the upper apex.
- Segment index 9 returns from the apex to the opposite end of the support bar.
- The target is supported at the actual midpoint of segment 7. The final two links close the triangle around the target.
- The three existing XPBD links remain the actual chain. No extra decorative triangle or independent collision shell is introduced.

## 2. Capture-only terminal geometry

`TentacleSimulation` derives the vertical triangle from the rest lengths of links 7, 8 and 9. The lower support bar uses half of the segment-7 rest length on each side of the target center. The upper apex offset and height are calculated from the three link lengths using triangle geometry.

The wrap target plane is vertical. Its horizontal support axis is perpendicular to the direction from the target toward the tentacle root. The target feet are positioned a small clearance above the actual world-space midpoint of segment 7.

During capture, bend compliance for constraints adjacent to the final three links is softened progressively with wrap progress. The ordinary segment-distance constraints remain active, so the wrap is achieved by the terminal bend configuration rather than by replacing the three real links with a fake ring.

## 3. Player movement: hidden passenger anchor

The previous `ServerPlayerCaptureMixin` movement-only attempt is superseded for captured Players by the vehicle passenger path.

- A captured Player is mounted to the existing `TentacleEntity` as an internal position carrier.
- `TentacleEntity.getPassengerRidingPosition` returns a synchronized world-space anchor derived from the midpoint of segment 7. The anchor is stored in a synchronized CompoundTag with exact double-precision X/Y/Z values.
- `TentacleCaptureManager.setDesiredPosition` updates that anchor as the target is lifted, held, moved during wind-up and released.
- `ServerPlayerCaptureMixin` skips Players who are already passengers, avoiding a second movement path. The original capture-manager movement path remains for non-passenger LivingEntity targets.
- The passenger is not presented in the vanilla sitting/riding pose. `PlayerCapturePoseMixin` was initially implemented as a redirect in `HumanoidModel.setupAnim`. The owner's Build #138 runtime log later showed that this redirect found zero targets and crashed during client startup. This implementation is superseded by Test Report 026: the corrected Mixin changes the model's inherited `EntityModel.riding` flag at the tail of `HumanoidModel.prepareMobModel`, only for a Player attached to a capture-locked tentacle.
- `EntityPlayerCollisionMixin` blocks `stopRiding` on both client and server while the synchronized capture lock is active. The lock is cleared before intentional release, so normal dismount still occurs at release.
- No visible Armor Stand, custom seat entity, shift prompt or chat hint is added.

This is a movement/animation implementation, not runtime proof. Minecraft must still be tested to confirm that client and server passenger positions remain aligned through the entire lift and that the Player visually stays upright.

## 4. Root yaw

The root is stationary, so the Ancient Nature stationary-body follow factor is used:
- target-angle error is wrapped and clamped to ±30 degrees;
- each tick applies 0.08 of the clamped error;
- idle search retains the 0.12-degree-per-tick sweep;
- yaw remains locked during WRAPPING, LIFTING, HOLDING, WINDUP, THROWING and RECOVERING.

The reference is the owner's `ancient_nature-0.1.1.jar` `SmoothBodyRotationControl`. No Ancient Nature runtime dependency is added.

## 5. Player pose implementation history and runtime correction

The original Build #138 implementation used a `@Redirect` on `Entity.isPassenger()` inside `HumanoidModel.setupAnim`. The owner's runtime log showed a critical injection failure: the redirect found 0 of 1 target calls, so the required client Mixin crashed Minecraft during startup before a world could load.

That redirect is superseded. The corrected implementation is documented in `TEST_REPORT_026_PLAYER_POSE_MIXIN_STARTUP_CRASH_FIX.md`: inject at the tail of `HumanoidModel.prepareMobModel`, then clear the inherited `EntityModel.riding` flag only for a Player attached to a capture-locked tentacle. The synchronized lock remains the client-side condition. This does not alter the passenger transport, Shift dismount lock, triangle geometry or Mob capture path.

## 6. Build verification

**GitHub Actions run #138: SUCCESS.**

- Run ID: `46534167089`
- Code commit: `a908281e7d05376297970d980e51ebcbd6d7c050`
- Artifact ID: `15433103746`
- Artifact ZIP SHA-256: `86b8b35cdfd5803652650092bf5226966ab8fbf8452e0bea6decea95f73c0e0e`
- Mod JAR SHA-256: `af7d8cbbf91f62cf0692f819833d1d7611c8bfd13a9bd12c5370b587fb0aa4ba`
- Sources JAR SHA-256: `87bd295f57dc458121b9f3cf8194e699916e3e42607945a63c511dac46bb36ad`

The ZIP was downloaded and inspected. The Mod JAR contains `PlayerCapturePoseMixin.class`, `TentacleEntity.class`, `TentacleCaptureManager.class`, `TentacleSimulation.class`, `TentacleBrain.class` and `create_kraken.mixins.json`. The Sources JAR contains the final synchronized-lock Player pose redirect.

CI proves compilation and packaging only. It does not prove that the Player is lifted correctly in a live Minecraft client/server session.

## 7. Owner runtime test matrix

1. Capture a Mob with `tentacle_small`. Confirm segment 7 forms the lower support bar and segments 8–9 close the vertical triangle above/around the target.
2. Repeat with `tentacle_big` and confirm the same topology at the larger scale.
3. Confirm the target's feet remain aligned just above the actual midpoint of segment 7 during LIFTING and HOLDING. The target must not float away from the support bar.
4. Watch the entire chain during WRAPPING and LIFTING. Confirm the last three links bend into the triangle while the proximal chain remains continuous and does not snap.
5. Capture a stationary Player in survival. Confirm the Player rises with segment 7 instead of remaining at the original coordinates.
6. Confirm the Player remains visually upright rather than entering the vanilla sitting pose.
7. Hold Shift during the active capture. Confirm the Player remains mounted and there is no dismount prompt or message. Confirm intentional release still detaches the Player.
8. Observe the Player from another client if available. Confirm the passenger anchor and pose remain synchronized on both clients.
9. Confirm the Player follows segment 7 through lift, hold and throw wind-up, then receives the release velocity after dismount.
10. Compare target-facing root turns with the Ancient Nature reference feel. Confirm no sharp snap, and verify the 0.12-degree-per-tick idle sweep.
11. Repeat absolute-height tests with the target starting near the root and about 5 blocks above it. Confirm the target does not exceed the root-relative cap and the allowed lift decreases when horizontal reach is consumed.
12. Recheck ordinary Mob capture, world-block collision, Sable/SubLevel contact, idle sway, OBB alignment and renderer culling.

Owner runtime approval: **pending**.
