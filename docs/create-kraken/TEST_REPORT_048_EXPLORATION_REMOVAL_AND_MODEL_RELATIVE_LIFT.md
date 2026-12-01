# Test Report 048 — Exploration removal and model-relative capture lift

Date: 2026-12-02  
Branch: `rebuild/build104-foundation`  
Baseline: Build #173 quaternion root orientation  
Implementation commit: `b88c555d0586f7de59dea586560533c57c37b61d`  
Compile-path corrections: `51ef1761880d25c37c05aab55016e539c19a7851` and final stale-state cleanup `f5d86258fff962959b51955facd5576d9f4cc703`

## Owner feedback

In-game review showed unassigned tentacles drifting into the floor, crawling over ship surfaces, hanging away from useful targets, and remaining underwater while ignoring nearby players. The owner requested removal of the exploratory behavior and replacement of the arbitrary capture-lift formula with a percentage of the tentacle's own model-derived length.

## 1. Removed movement

The following autonomous motion was removed:

- The 3D idle tip goal in `TentacleBrain.searchGoal()`.
- The 60-tick frozen-last-position investigation, including its local 3D sweep and the `INVESTIGATING` state.
- The idle root quaternion sector scan of ±48 degrees in `TentacleEntity.updateSearchRotation()`.

When there is no assigned target, `desiredTipPosition()` now returns the current simulated tip position and `steeringStrength()` returns zero. The root holds its current quaternion if there is no valid target focus.

This deliberately does not disable the existing XPBD solver, baseline idle muscle, gravity, block contact or Sable SubLevel contact. It removes directed exploratory movement, not physical simulation.

## 2. Preserved hunting and capture

The following paths remain in place:

- KrakenMind target assignment and per-owner target reservation.
- Candidate discovery over eligible LivingEntity targets.
- Four distal perception points: tip and the midpoints of segments 9, 8 and 7.
- Block-collision line-of-sight checks to the inset torso anchor.
- Bounded observation memory while a target is assigned.
- Target-facing quaternion rotation.
- Direct pursuit and local obstacle waypoint navigation.
- Tip-link OBB contact before WRAPPING.
- The existing terminal support triangle: segment 7 supports the target; segments 8 and 9 close around it.
- Cubic tip-to-support hand-off, Player/Mob capture, HOLDING, wind-up, throw/release and recovery.

The removed last-known-position investigation must not be confused with the retained short observation memory for an actively assigned target. The tentacle can still pursue a currently observed or recently observed target; it no longer wanders around a frozen position after assignment is cleared.

`ShipObservationProbe` remains unchanged. It only logs Sable SubLevel measurements at a low rate; it does not choose a target or steer the appendage.

## 3. Model-relative lift calculation

The fixed `SMALL_TENTACLE_MAX_TARGET_HEIGHT = 10.0` and its model-scale multiplier are removed.

Let:

- `usableReach` = `maximumReachBeforeTerminalWrap()`, the sum of the proximal rest lengths before the terminal three capture links;
- `targetFeetY` = the target AABB's initial `minY`;
- `rootY` = the tentacle entity's root Y;
- `horizontalDistance` = XZ distance from the root to the target AABB center;
- `currentCenterHeight` = target AABB center Y minus root Y.

The vertical position within the usable body is:

```
heightProgress = clamp((targetFeetY - rootY) / usableReach, 0, 1)
```

The desired lift fraction interpolates from 70% at the lower end to 25% at the upper end:

```
liftFraction = 0.70 + (0.25 - 0.70) * heightProgress
requestedLift = usableReach * liftFraction
```

The request is then limited by the remaining geometric reach:

```
safeReach = usableReach * 0.95
maximumCenterHeight = sqrt(max(0, safeReach^2 - horizontalDistance^2))
remainingReach = max(0, maximumCenterHeight - currentCenterHeight)
liftHeight = min(requestedLift, remainingReach)
```

This makes the requested lift scale with the actual model instead of a fixed block count. The 0.95 safety factor and horizontal reach budget remain so the proximal chain is not commanded beyond its available length. The 70% / 25% values are requested deltas, not a guarantee that every capture can reach those values: a target already near the geometric limit can have less remaining room or zero lift available.

The calculated value is stored once at capture start. The existing capture AABB offset and live segment-7 support hand-off continue to use that fixed lift amount; the target is not detached from the moving support link.

## 4. Files changed

Implementation:
- `entity/ai/TentacleBrain.java`
- `entity/TentacleEntity.java`

Documentation:
- `AI_START_HERE.md`
- `docs/create-kraken/TENTACLE_COMBAT_CAPTURE_BEHAVIOR.md`
- `docs/create-kraken/TEST_REPORT_048_EXPLORATION_REMOVAL_AND_MODEL_RELATIVE_LIFT.md`

No changes were made to `TentacleSimulation`, `SegmentCollisionRig`, `TentacleCaptureManager`, `KrakenMind` or `TentaclePhysicsHandler`.

## 5. Runtime test matrix

1. Leave an unassigned tentacle on dry ground. Confirm it no longer performs deliberate 3D exploratory sweeps or turns the root through the idle sector. Baseline idle muscle motion and gravity may still produce subtle physical movement.
2. Leave an unassigned tentacle attached above a ship deck. Confirm the tip no longer deliberately probes/crawls over the deck.
3. Place an unassigned tentacle over water. Confirm it no longer steers itself downward into the water as an exploratory goal.
4. Put a visible Player/Mob within reach. Confirm KrakenMind still assigns the target and the tentacle rotates toward it using the quaternion controller.
5. Move the target behind a block. Confirm the existing bounded observation memory expires normally and the tentacle stops pursuing once it is no longer assigned; it must not investigate the frozen position afterward.
6. Put a block between a visible target and the tip. Confirm direct pursuit still uses the existing local obstacle detour.
7. Capture a low target near the root. Confirm the requested lift is near 70% of usable proximal reach, unless horizontal geometry reduces the safe allowance.
8. Capture a target at mid-height. Confirm the requested fraction tapers linearly between 70% and 25%.
9. Capture a target near the upper end. Confirm the request approaches 25% of usable reach, but the remaining geometric reach cap prevents overextension.
10. Repeat with both small and big model scales. Confirm the resulting lift distance scales with the actual rest-length data rather than a fixed 10-block cap.
11. Confirm segment-7 support alignment, triangle closure, 24-tick lift, HOLDING, Player synchronization, release and recovery are unchanged.
12. Confirm Sable SubLevel physical contact and the quaternion-root interpolation from Build #173 remain unchanged.

## 6. Build verification

GitHub Actions compile/package: **SUCCESS** on final source commit `f5d86258fff962959b51955facd5576d9f4cc703`.

- Workflow run: [46768165433](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46768165433)
- Artifact ID: `15551466015`
- Artifact ZIP SHA-256: `cdb15874d02434bf6ec0f857b2f5cbad904c47485f01846429757ebf2f4f656a`
- Mod JAR SHA-256: `e4f408cbd6647ffdd8753a60f6da9e2644991b85edb14722337ade1f0592f07e`
- Sources JAR SHA-256: `2a1006877d0f55cd073ea9ce5caf3eae3782fd4cd05d403b4699d8d393f12406`

The downloaded ZIP and both JARs were inspected. The Sources JAR contains the new 70%→25% `calculateLiftHeight()` implementation and no investigation or idle search methods. Compiled bytecode confirms that an unassigned tentacle returns zero target steering, the root holds its quaternion without a valid focus, and target-facing quaternion tracking remains.

The first two compile attempts exposed stale investigation references left during removal. The intermediate correction restored the game-time sample required by target visibility checks; final source commit `f5d86258fff962959b51955facd5576d9f4cc703` removes the remaining obsolete investigation call. The final run above passes.

## 7. Verification boundary

CI verifies compilation, packaging and the inspected bytecode paths only. Minecraft runtime acceptance is pending the owner's test matrix above. In particular, the underwater target-acquisition scenario is not claimed fixed by this change and must be tested in-game.
