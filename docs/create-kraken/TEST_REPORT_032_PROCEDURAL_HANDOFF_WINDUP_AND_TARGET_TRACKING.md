# Test Report 032 — procedural hand-off, synchronized wind-up and target tracking

Date: 2026-12-01
Branch: rebuild/build104-foundation
Baseline: Build #154, owner runtime accepted for Player release anchor and throw

## 1. Scope

This pass changes the existing capture sequence shared by Mobs and Players. It does not add an independent animation rig, a second entity, a target teleport, a new damage system, or new model geometry.

## 2. Tip-to-support hand-off

The existing final three links remain segment 7 (support bar), segment 8 (second link from the tip) and segment 9 (tip).

During the 42-tick WRAPPING phase:
- the Player's synchronized passenger feet anchor and the Mob's capture-manager destination follow the same cubic hand-off path;
- the path begins at the actual capture position, then uses the current world-space midpoint of segment 9, the midpoint of segment 8, and the live segment-7 support position as its control points/endpoint;
- the physical triangle continues to close using the same wrap progress and model-derived XPBD chain;
- LIFTING begins only when the target is within a scale-derived tolerance of the live segment-7 support.

The controller allows 16 additional ticks for the target to settle at the support. If it cannot complete the hand-off, the capture is released at its current position. The timeout prevents a forced snap from being used as a fallback.

## 3. Backward wind-up and forward release

The 8-tick WINDUP phase moves the target backward relative to its saved segment-7 grip point. The wrap target bounds are translated by the same offset, so the physical triangle moves with the target instead of remaining behind it.

The 10-tick THROWING phase moves the target forward while the triangle progressively opens. Release is synchronized at tick 8:
- smoothStep(0.8) means the triangle is approximately 89.6% open;
- the target has already crossed forward from the backward wind-up point and is still moving along the forward stroke;
- the existing outward/upward throw impulse and measured tip-velocity contribution are unchanged.

RECOVERING begins with the exact remaining wrap progress at release and continues opening over 16 ticks. It does not reset to a fully closed triangle.

## 4. Target tracking

Visible target observation now runs every game tick. The estimator:
- prevents duplicate calls during the same game tick from treating a zero positional delta as a new stationary sample;
- blends finite-difference velocity with the LivingEntity's current movement vector;
- raises the bounded estimated speed from 0.55 to 0.85 blocks per tick;
- leads visible targets by 0.8 ticks while keeping occluded prediction capped at three ticks and memory at 35 ticks.

KrakenMind's cooperative task assignment interval remains unchanged; the performance-sensitive group candidate scan is not increased to every tick.

## 5. Preserved behavior

- Build #154 segment-7 Player dismount anchor and direct ServerPlayer motion packet.
- Upright Player passenger pose and crouch/dismount lock.
- Mob capture-manager movement path.
- Existing 42 model-derived OBBs, root AABB dimensions, block collisions and other-tentacle collisions.
- Existing throw velocity constants, lift limits, terminal triangle link lengths and model scales.
- Existing 4–8 tick hold duration.

## 6. Build verification

GitHub Actions Build #155: **SUCCESS** on code commit `795a5d9ca4783bf6bb7a5444974872281d6be610`; run [46715745302](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46715745302), artifact ID `15524860255`. Artifact ZIP SHA-256: `6fc8165611e22fa992a6e4bc2339808e5c07780057e294828acb89d7a9004575`; Mod JAR SHA-256: `0d0fc1a8d4114c6e31e8c72bec966e36013109c79cca626e3c6f624b0675a1b6`; Sources JAR SHA-256: `548909f1560b47d7b05271772554f275fd79146193a24a0001a14aaa34e44642`. The downloaded ZIP, Sources JAR and compiled bytecode were inspected. The artifact contains the model-pose-derived segment 9/8 midpoint hand-off, one-tick sensing, the tick-8 release and the continued-opening recovery progress. This verifies compilation, packaging and artifact contents only; owner runtime approval is pending.

## 7. Owner runtime matrix

1. Capture a Player and a moving Mob from the tip. Confirm neither snaps when the terminal wrap begins.
2. Watch the 42-tick wrap: target follows tip segment 9, then segment 8, then settles at segment 7 while the triangle closes.
3. Confirm LIFTING begins only after segment-7 proximity is reached; verify no abrupt position change at the phase boundary.
4. During lift/hold, verify the target remains supported and the Player stays upright.
5. Watch the 8-tick backward wind-up. Confirm both target and triangle move backward together relative to the segment-7 grip point.
6. Watch the forward stroke. Confirm the triangle opens while the target accelerates forward, then releases at tick 8 while the motion is still forward.
7. Confirm the remaining triangle opens during RECOVERING without re-closing around the released target.
8. Test several moving Mobs and a Player moving laterally. Confirm the tentacle predicts visible movement without overshooting or tracking through walls.
9. Test both small and big variants; verify the hand-off curve follows actual model scale.
10. Confirm post-release movement, world-block collision, and collision with other tentacles still work.

Owner runtime approval: pending.
