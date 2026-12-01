# Test Report 027 — upright Player passenger, segment-7 feet anchor and OBB self-collision exclusion

Date: 2026-12-01  
Branch: `rebuild/build104-foundation`  
Supersedes the Player-pose, passenger-anchor and passenger-collision implementation descriptions in Test Reports 025 and 026 where they conflict.

## 1. Owner runtime feedback

The owner tested Build #141 and reported:

- The Player still appeared in the vanilla sitting/riding pose instead of a normal upright stance.
- The tentacle began lifting the Player, but the Player was then displaced away from the segment-7 support point toward the tentacle's main/root collision area.

Build #141 is therefore compile/package-verified only and is not runtime-approved for Player capture.

## 2. Upright pose hook

In Minecraft 1.21.1 the vanilla living-entity renderer sets the model's `EntityModel.riding` flag from the Player's vehicle relationship before running model animation. The Biped/Humanoid model consumes this flag when calculating its sitting arm and leg pose.

The corrected `PlayerCapturePoseMixin` injects at the head of `PlayerModel.setupAnim`. If the Player's vehicle is a `TentacleEntity`, it clears `EntityModel.riding` before the superclass applies the passenger pose. This check intentionally uses the vehicle type, not `isCapturePassengerLocked()`: the client may receive passenger and synchronized entity-data updates on adjacent ticks, but the model should not briefly render a seated pose while those updates settle.

Players riding ordinary vanilla vehicles are unaffected.

## 3. Correct passenger anchor contract

The synchronized `CAPTURE_PASSENGER_ANCHOR` remains the desired world-space position of the Player entity's feet.

Minecraft 1.21.1's passenger update computes the final passenger entity position by subtracting the passenger's vehicle-attachment vector from the vehicle's passenger-riding position:

```java
Vec3 ridingPosition = vehicle.getPassengerRidingPosition(passenger);
Vec3 vehicleAttachment = passenger.getVehicleAttachmentPoint(vehicle);
passenger.setPos(ridingPosition.subtract(vehicleAttachment));
```

The previous implementation returned the feet anchor as `getPassengerRidingPosition` (directly or via the default passenger attachment). Vanilla then subtracted the Player's attachment vector a second time, shifting the Player away from the intended feet anchor.

The corrected `TentacleEntity.getPassengerRidingPosition` returns:

```java
capturePassengerAnchor.add(passenger.getVehicleAttachmentPoint(this))
```

Vanilla's subtraction then leaves the Player entity's feet at the segment-7 anchor. `getDismountLocationForPassenger` continues returning the world-space anchor directly because a dismount location is already an entity position, not a vehicle seat point.

## 4. Prevent the client collision solver from ejecting its own passenger

The capture manager's `CAPTURED` map is server-side state. The client does not have an equivalent entry, so the existing client-side `EntityPlayerCollisionMixin` continued adding the tentacle's 42 virtual OBB colliders to the Player's movement query and running the post-move SAT penetration correction.

A captured Player must intentionally occupy the support region of segment 7. Treating that passenger as an ordinary colliding Player caused the collision solver to push the Player away from the arm, fighting the passenger anchor and creating an apparent snap/displacement toward the root.

A dedicated predicate now detects any Player whose current vehicle is a `TentacleEntity`. Those Players are skipped by both:

- `collectColliders` virtual tentacle OBB insertion;
- the `move` tail SAT penetration/ejection pass.

The exclusion is limited to a Player riding that same tentacle. All other Players continue colliding with the 42 physical model OBBs, and the normal Mob capture path is unchanged.

## 5. Unchanged mechanics

This patch does not alter:

- the terminal vertical three-link support triangle;
- segment 7 as the lower support bar and target-feet anchor;
- XPBD link lengths and terminal bend compliance;
- the target height/reach budget;
- synchronized double-precision passenger anchor storage;
- Shift/manual dismount lock and intentional release order;
- the original Mob capture-manager movement substitution;
- root yaw tuning or normal tentacle idle motion.

There is still no visible Armor Stand, extra seat entity, sitting animation, Shift prompt or chat hint.

## 6. Build verification

GitHub Actions Build #150: **SUCCESS**.

- Run ID: `46654676046`
- Run URL: https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46654676046
- Code commit: `2b936845925a296f23a4334e25c45ba3084f37bc`
- Artifact ID: `15491008304`
- Artifact ZIP SHA-256: `e1468aacfae683e55eee9e4fbc7823de66bb085f7ac69de4b67af8d314a6f241`
- Mod JAR SHA-256: `96c2481e95dbdb44224d3d4c8456e040f0488fc58d80027e86eedd8f92269e16`
- Sources JAR SHA-256: `0213713fa41e07b85dd97912c65ab141710dd309ad7337ae8ad8b252791b04f0`

The downloaded ZIP was extracted and both JARs were inspected. The Mod JAR contains `PlayerCapturePoseMixin.class`, `EntityPlayerCollisionMixin.class`, `TentacleEntity.class` and the client Mixin registration. Source and bytecode inspection confirmed:
- the Player pose hook checks `player.getVehicle() instanceof TentacleEntity` and writes `EntityModel.riding = false`;
- `TentacleEntity.getPassengerRidingPosition` returns the saved feet anchor plus `passenger.getVehicleAttachmentPoint(this)`;
- both the `collectColliders` and post-move SAT correction paths return early for a Player riding a TentacleEntity.

This verifies compilation, packaging and exact artifact contents only. Live Minecraft behavior remains pending owner testing.

## 7. Owner runtime test matrix

1. Launch Minecraft and confirm there is no startup Mixin failure.
2. Capture a stationary Player. Confirm the Player remains in the ordinary upright stance, not the vanilla seated pose.
3. During LIFTING, confirm the Player's feet remain aligned to the actual midpoint of segment 7, with no shift toward the tentacle root AABB.
4. Observe the entire terminal triangle during wrapping and lifting; confirm segment 7 remains the support bar and segments 8–9 close the vertical triangle.
5. During HOLDING and WINDUP, confirm the anchor remains steady and the Player is not displaced by the tentacle's OBB collision resolver.
6. Hold Shift during capture. Confirm there is no dismount, sitting/shift prompt or chat message.
7. Allow intentional release. Confirm the Player exits at the intended anchor and receives the normal release velocity.
8. Verify a Player riding a vanilla boat/horse retains its normal riding pose and movement.
9. Verify ordinary Players still collide with tentacle segment OBBs when not riding a tentacle.
10. Repeat Player capture on both `tentacle_small` and `tentacle_big`.
11. Capture a Mob and confirm its original wrap, lift, hold and throw behavior remains unchanged.
12. Recheck world-block collisions, Sable/SubLevel interaction, segment OBB alignment, culling, idle movement and root yaw.

Owner runtime approval: **pending**.
