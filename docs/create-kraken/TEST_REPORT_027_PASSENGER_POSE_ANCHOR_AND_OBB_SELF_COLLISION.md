# Test Report 027 — captured Player attachment, upright stance, crouch lock and terminal wrap articulation

Date: 2026-12-01  
Branch: `rebuild/build104-foundation`  
Supersedes the Player-pose, passenger-anchor, passenger-collision and terminal-wrap tuning descriptions in Test Reports 025 and 026 where they conflict.

## 1. Owner runtime feedback

The owner tested Build #141 and reported:

- The Player still appeared in the vanilla sitting/riding pose instead of a normal upright stance.
- The tentacle began lifting the Player, but the Player was displaced away from segment 7 toward the tentacle's root/collision area.
- Shift still allowed crouch input, and the Player could not freely stand.
- The terminal three-link triangle did not close correctly. The two tip-side bending joints needed much greater freedom during capture.
- The tentacle's behavior during the capture sequence felt less responsive.

Build #141 is therefore compile/package-verified only and is not runtime-approved for Player capture.

## 2. Upright pose hook

The vanilla 1.21.1 living-entity renderer sets the model's `EntityModel.riding` flag from `Player.hasVehicle()` before calling the model's animation method. The Biped/Humanoid model consumes this flag while calculating the arm and leg pose.

The corrected `PlayerCapturePoseMixin` injects at the head of `PlayerModel.setupAnim`. If the Player's vehicle is a `TentacleEntity`, it clears `EntityModel.riding` before the inherited Biped/Humanoid animation applies the sitting limb pose. The condition intentionally uses the vehicle relationship rather than `isCapturePassengerLocked()`: passenger and synchronized entity-data updates can arrive on adjacent client ticks, but the model must not briefly show a seated pose while those updates settle.

Players riding ordinary vanilla vehicles are unaffected.

## 3. Correct passenger feet-anchor contract

The synchronized `CAPTURE_PASSENGER_ANCHOR` remains the desired world-space position of the Player entity's feet.

Vanilla 1.21.1 updates a passenger by taking the vehicle's `getPassengerRidingPosition(passenger)` result and subtracting the passenger's `getVehicleAttachmentPoint(vehicle)` vector before setting the final entity position.

The carrier therefore returns:

```java
getCapturePassengerAnchor().add(passenger.getVehicleAttachmentPoint(this))
```

Vanilla's later subtraction leaves the Player entity's feet at the synchronized world-space segment-7 anchor. `getDismountLocationForPassenger` continues returning the world-space anchor directly because a dismount location is already an entity position, not an intermediate passenger-riding point.

This avoids mixing the desired world-space feet position with the passenger's own attachment offset.

## 4. Prevent the collision solver from ejecting its own passenger

The capture manager's `CAPTURED` map is server-side state. The client does not have an equivalent entry, so the previous client-side `EntityPlayerCollisionMixin` continued adding the tentacle's 42 virtual OBB colliders to the Player movement query and running the post-move SAT penetration correction.

A captured Player must intentionally occupy the support region of segment 7. Treating that passenger as an ordinary colliding Player let the collision solver push the Player away from the support link while passenger positioning was trying to hold the Player at the anchor.

A dedicated predicate now detects a Player whose current vehicle is a `TentacleEntity`. Those Players are skipped by both:

- `collectColliders` virtual tentacle OBB insertion;
- the `move` tail SAT penetration/ejection pass.

The exclusion is limited to a Player riding a tentacle. Ordinary Players still collide with the 42 model-derived OBBs, world-block collision remains active for the passenger, and the Mob capture path is unchanged.

## 5. Disable crouching throughout capture

The capture manager clears Shift state and forces `Pose.STANDING` immediately after a successful Player mount.

While the Player is riding a capture-locked `TentacleEntity`, `EntityPlayerCollisionMixin` also:

- cancels attempts to set Shift-key-down to true;
- reports Shift-key-down as false;
- reports `isCrouching()` as false;
- rejects `Pose.CROUCHING` and keeps `Pose.STANDING`;
- continues blocking `stopRiding()` until the intentional release clears the lock.

The crouch and dismount checks use the synchronized tentacle lock and vehicle relationship, not the server-only capture registry. On normal release the lock is cleared before dismount, so the Player regains ordinary controls.

There is no Shift dismount prompt, custom chat message, visible Armor Stand or extra seat entity.

## 6. Rebuild of the terminal triangle articulation

The final three real chain links retain the requested topology:

- Segment/link 7 is the lower support bar beneath the target and the actual segment-7 anchor.
- Link 8 runs from one end of the support bar toward the upper apex.
- Link 9 returns from the apex to the opposite support endpoint.

The simulation still derives the triangle geometry from the three terminal rest lengths. It does not add a decorative triangle, a replacement ring or an independent wrap hitbox.

The previous terminal bend softening was too small. The current XPBD solver now applies:

- bend constraint index 6 (the transition into the terminal assembly): additional compliance up to `0.35 × wrapProgress`;
- bend constraint indices 7 and 8 (the two joints between the final three links): additional compliance up to `8.0 × wrapProgress²`;
- terminal wrap muscle strength: `2.8`;
- WRAPPING duration: `42` ticks before lift begins.

The ordinary link-distance constraints are unchanged. They continue enforcing each of the three link lengths, so the larger bend freedom is intended to create the triangle by articulation rather than by stretching the chain. Terminal node goals remain the three calculated triangle vertices plus the closing endpoint.

This is a physics tuning pass, not a claim that the requested shape has already been confirmed in a live world.

## 7. AI behavior boundary

The candidate selection, visibility memory, obstacle-aware navigation and target scoring logic have not been broadly rewritten in this pass. The capture sequence now gives the terminal articulation 42 ticks to settle, uses stronger wrap muscle guidance and avoids the mounted Player being ejected by the tentacle's own OBB solver.

The owner also reported that the tentacle felt less responsive during capture. That symptom remains a runtime test item: this build does not claim to have proven or fully redesigned target selection/pathfinding outside the capture sequence. If approach or target switching still feels wrong, inspect a fresh owner recording and server log before changing those independent AI systems.

## 8. Build verification

GitHub Actions Build #150: **SUCCESS**.

- Run ID: `46654676046`
- Run URL: https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46654676046
- Code commit: `2b936845925a296f23a4334e25c45ba3084f37bc`
- Artifact ID: `15491008304`
- Artifact ZIP SHA-256: `e1468aacfae683e55eee9e4fbc7823de66bb085f7ac69de4b67af8d314a6f241`
- Mod JAR SHA-256: `96c2481e95dbdb44224d3d4c8456e040f0488fc58d80027e86eedd8f92269e16`
- Sources JAR SHA-256: `0213713fa41e07b85dd97912c65ab141710dd309ad7337ae8ad8b252791b04f0`

The downloaded ZIP was extracted and both JARs were inspected. The Mod JAR contains `PlayerCapturePoseMixin.class`, `EntityPlayerCollisionMixin.class`, `TentacleEntity.class`, `TentacleSimulation.class`, `TentacleBrain.class` and the client Mixin registration. Source and bytecode inspection confirmed:

- the Player pose hook clears `EntityModel.riding` at the head of `PlayerModel.setupAnim`;
- `TentacleEntity.getPassengerRidingPosition` returns the saved world-space feet anchor plus `passenger.getVehicleAttachmentPoint(this)`;
- both `collectColliders` and post-move SAT correction skip a Player riding a `TentacleEntity`;
- Shift/crouch hooks and the forced standing pose are present;
- the two terminal bend constraints receive the new high compliance, while link-distance constraints remain unchanged;
- WRAPPING is 42 ticks and terminal wrap muscle strength is 2.8.

This verifies compilation, packaging and exact artifact contents only. Live Minecraft behavior remains pending owner testing.

## 9. Owner runtime test matrix

1. Launch Minecraft and confirm there is no startup Mixin failure.
2. Capture a stationary Player. Confirm the Player remains in the ordinary upright stance, not the vanilla seated pose.
3. During LIFTING, confirm the Player's feet remain aligned to the actual midpoint of segment 7, with no snap toward the tentacle root AABB.
4. Observe the entire terminal triangle during WRAPPING. Confirm segment 7 forms the lower support bar and links 8–9 close the vertical triangle around the target.
5. Watch the last two bending joints. Confirm they can fold sharply enough to form the apex while the three link lengths remain stable and the proximal chain remains continuous.
6. During HOLDING and WINDUP, confirm the anchor remains steady and the Player is not displaced by the tentacle's OBB collision resolver.
7. Hold Shift throughout capture. Confirm the Player cannot crouch, cannot dismount, and receives no prompt or chat message.
8. Allow intentional release. Confirm the lock clears, the Player exits at the intended anchor and receives the normal release velocity.
9. Verify a Player riding a vanilla boat/horse retains its normal riding pose and controls.
10. Verify ordinary Players still collide with tentacle segment OBBs when not riding a tentacle.
11. Repeat Player capture on both `tentacle_small` and `tentacle_big`.
12. Capture a Mob and confirm its original wrap, lift, hold and throw behavior remains unchanged.
13. Recheck approach/target switching, world-block collisions, Sable/SubLevel interaction, segment OBB alignment, culling, idle movement and root yaw.

Owner runtime approval: **pending**.


## 10. Runtime result from the Build #150 owner launch

The owner's 2026-12-01 log found a critical descriptor mismatch before any in-world test could run. `PlayerCapturePoseMixin` declared a `Player` first parameter, while the runtime `PlayerModel.setupAnim` target expects `LivingEntity`. Mixin failed while model layers were being created and the resource reload reported a critical transformer error. Build #150 is therefore **not startup/runtime approved**. The narrow signature correction and follow-up verification are recorded in `TEST_REPORT_028_PLAYER_POSE_MIXIN_DESCRIPTOR_FIX.md`.
