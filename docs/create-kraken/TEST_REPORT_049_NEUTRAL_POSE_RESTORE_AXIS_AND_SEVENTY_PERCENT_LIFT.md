# Test Report 049 — Neutral pose restore, model rest axis and 70% hitbox lift

Date: 2026-12-02  
Branch: rebuild/build104-foundation  
Baseline: Build #173 quaternion root + Build #174 search-removal changes  
Source commit: f0a8e02d87cd0ae8f441e6071a8d0acceb89dd21

## 1. Owner evidence

The owner supplied:
- a screenshot showing two tentacles lying nearly horizontally after a Player encounter, while the entity AABB outlines remain vertical;
- latest(3).log from Minecraft 1.21.1 / NeoForge 21.1.252, with four tracked Overworld tentacles at root Y=-60 and entity hitbox height 15.8 blocks.

The screenshot/log diagnosis identifies a root-axis mismatch. The log does not contain [Create Kraken mind] target-assignment entries or an explicit capture-state trace, so it cannot independently prove exactly when the Player was acquired or released.

## 2. Root-axis mismatch

The model-derived rest chain is constructed from MODEL_PIVOTS. Its first link moves from (0, -20, 2) to (0, 34, 2), so its local rest direction is +Y.

The Build #173 root quaternion controller aligned local +Z to the target direction. Because the renderer and solver apply that root quaternion to the actual +Y rest chain, the target-facing quaternion rotated the chain around the wrong local axis. When the target focus subsequently disappeared, the controller returned early and preserved the last target quaternion. The chain could therefore remain sideways after the attack.

Build #174 changes TentacleEntity.tickRotation() to derive its current forward axis from simulation.getRestDirection(0). The actual first-link axis is aligned to the target direction with the existing shortest-arc quaternion and capped SLERP.

When facingFocusPosition() returns null outside capture-locked phases, updateBaseRotation() now applies the existing bounded quaternion rotateTowards() step toward identity. The idle search sector remains removed. WRAPPING, LIFTING, HOLDING, WINDUP, THROWING and RECOVERING remain rotation-locked; neutral return begins after the sequence unlocks.

## 3. Correct 70%-from-bottom lift

The owner clarified that lift is not an interpolation between 70% and 25%. The desired absolute target-feet height is 70% of the tentacle entity hitbox measured upward from its bottom.

- desiredTargetFeetY = tentacleHitbox.minY + tentacleHitbox.height × 0.70
- requestedLift = max(0, desiredTargetFeetY - targetBounds.minY)

The request is limited by proximal support reach, with the existing 0.95 safety factor and horizontal displacement:

- safeReach = maximumReachBeforeTerminalWrap() × 0.95
- maximumSupportHeight = sqrt(max(0, safeReach² - horizontalDistance²))
- currentSupportHeight = targetBounds.minY - tentacleHitbox.minY
- remainingReach = max(0, maximumSupportHeight - currentSupportHeight)
- liftHeight = min(requestedLift, remainingReach)

The geometric limit uses the target's feet/support height because segment 7 is the lower support bar. The old 70%→25% height interpolation and arbitrary fixed 10-block cap are absent.

## 4. Log findings

- Four Overworld tentacles were tracked. Their roots were at Y=-60 and their entity AABBs extended to Y=-44.2, giving a 15.8-block hitbox.
- Repeated Sable ship telemetry reported uniqueSubLevels=0, SATContacts=0 and impulsesApplied=0. No Sable SubLevel ship contacts were observed in these samples. This probe does not report ordinary world-block collisions.
- Sampled Player SAT-resolver lines reported four nearby tentacles but zero correction passes and zero remaining contacts.
- No [Create Kraken mind] target-assignment lines or explicit capture transitions appear in this log; it is not a record of a confirmed AI capture.
- No Create Kraken exception or stack trace appears. The pride access-transformer error, unrelated optional-mod Mixin reference-map warnings, and Realms connection failure do not point to a Kraken physics fault.

## 5. Changed source files

- entity/TentacleEntity.java: align quaternion target-facing with the actual first-link rest direction; return to neutral identity when target focus is lost.
- entity/ai/TentacleBrain.java: target feet at 70% of tentacle entity hitbox height from the bottom, with the proximal-reach safety cap.

The idle tip-search sweep and frozen last-known-position investigation remain removed. No changes were made to TentacleSimulation, SegmentCollisionRig, TentacleCaptureManager, KrakenMind or TentaclePhysicsHandler.

## 6. Build #174 verification

GitHub Actions compile/package: SUCCESS on source commit f0a8e02d87cd0ae8f441e6071a8d0acceb89dd21.

- Workflow run: https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46770369192
- Artifact ID: 15552321385
- Artifact ZIP SHA-256: 23824f53535c8c1d21206333ccaf4cbf38e5c2114727ed0d51690c59791248f9
- Mod JAR SHA-256: 3a8bce885936a58cc7a263ac9cdeed1cb1473c43773fb2f8cd4802e16eea7312
- Sources JAR SHA-256: b99cc92bc0cea632b4b064987f3f524846a06963b6e48db458cddc63be62413e

The downloaded ZIP and both JARs were inspected. The Sources JAR contains the target-feet 70% formula and no old exploration/investigation methods. Compiled bytecode confirms getRestDirection(0), return-to-identity quaternion rotation, AABB.getYsize() and the proximal-reach cap.

## 7. Owner runtime matrix

1. Capture and release a Player. Once RECOVERING ends, verify the root and the actual chain axis return upright rather than keeping the target-facing orientation.
2. Leave the appendage idle after the return. Confirm there is no resumed free tip sweep or root sector scan.
3. Compare the rendered model with the green OBB outlines while it turns toward a target and returns to identity.
4. Capture a target near the root. Confirm target feet aim for 70% of the tentacle entity hitbox height measured from its bottom.
5. Repeat with a horizontal offset and with both model scales. Confirm the safety cap reduces the requested height only when physical reach requires it.
6. Recheck triangle closure, segment-7 support, Player synchronization, throw/release, world-block contact and Sable ship contact.

**Owner runtime approval: pending.** CI compile/package and bytecode inspection do not establish the in-game result.
