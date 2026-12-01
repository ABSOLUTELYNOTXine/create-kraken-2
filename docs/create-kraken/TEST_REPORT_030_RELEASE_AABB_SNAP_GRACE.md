# Test Report 030 — preserve the throw release position through tentacle collision

Date: 2026-12-01  
Branch: `rebuild/build104-foundation`  
Build #153 addresses the owner's report that, after Build #152, the Player is released but is snapped to the top of a tentacle AABB/segment collider before the throw impulse carries them away.

## 1. Owner runtime feedback

The owner confirms that the capture and lift now work and that the Player is no longer permanently stuck after the throw. A new release defect remains: the Player is displaced to the top of the tentacle's AABB hitbox at the release point, then the throw motion carries them from that incorrect position.

The owner explicitly prioritizes correcting this release-position snap before adding a new backward wind-up/forward strike phase. No wind-up behavior is included in this build.

## 2. Collision path analysis

While mounted, a Player is excluded from its holder's 42 virtual tentacle OBB collision shapes and post-move SAT ejection. On release, the Player is detached and becomes an ordinary Player for collision collection. The holder's virtual segment colliders are therefore eligible again immediately.

The server's throw velocity is assigned after `player.stopRiding()`. At the instant the passenger relation is removed, the client can also still hold the prior velocity while processing the passenger-list update. The Player can consequently enter the same tentacle collision query without a reliable outward-velocity filter. The block-like AABBs supplied to vanilla movement can clip the departing Player to the upper surface of a segment; the later throw impulse then moves the Player from that snapped position.

This fits the reported symptom and the actual collision pipeline. The dismount anchor contract and the existing server throw velocity are not changed by this pass.

## 3. Correction: release-only collision grace

The holder now publishes a synchronized release-collision grace record containing:
- the UUID of the Player just released;
- the end game tick for a 12-tick grace interval.

The record is set on the server before the lock is cleared and before `stopRiding()`. The `stopRiding` Mixin also arms the same local grace record on the client when the Player is detached from a `TentacleEntity`. This makes the exclusion available immediately on the client passenger-removal path even if the synchronized entity-data packet is a tick behind.

During this brief interval, the released Player skips only the exact tentacle that released them in:
- `Entity.collectColliders` virtual segment-collider insertion;
- post-move SAT corner penetration correction.

After 12 game ticks, normal collision with that tentacle automatically resumes. Other tentacles and all ordinary Minecraft world-block collision remain active throughout.

## 4. What is unchanged

- The world-space segment-7 passenger feet anchor and dismount-location override.
- Server-side capture claim removal and lock clearing order.
- The throw direction and velocity formula.
- Player crouch and manual-dismount lock while captured.
- Player upright pose and vanilla passenger behavior.
- Mob capture/release logic.
- Segment OBB geometry, terminal triangle and XPBD simulation.
- No wind-up/back-swing redesign is included yet.

## 5. Verification

Build #153 verification: **SUCCESS**. GitHub Actions Build #153: **SUCCESS** on code commit `8155354195092232d8a209363b08f36be5d9c80d`; run [46692124473](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46692124473), artifact ID `15512411680`. Artifact ZIP SHA-256: `a5991b768a963d846871d4510c583c1e8a795b2932a254069ff470ee7a580543`; Mod JAR SHA-256: `49bd845c1411372c4b1636f1ca8892cd57a429a8c0bcd0d7dbeae0ef55b5ba25`; Sources JAR SHA-256: `1fa688117f039426f6a4861981e0d79f24b54aab5efeeda0b93ee9f858d12486`. The downloaded ZIP was extracted and inspected. The Sources JAR and compiled bytecode confirm: (1) synchronized release grace stores the released Player UUID and expiration at gameTime + 12; (2) the server arms it before clearing capture lock and calling `stopRiding`; (3) the client `stopRiding` hook arms a local copy before passenger removal; and (4) the `collectColliders` insertion, post-move SAT correction and overlap diagnostics all use the new `shouldSkipTentaclePlayerCollision` predicate. The exact holder/player pair is ignored during the grace; world block collision and all other tentacles remain in the ordinary collision path. This verifies compilation, packaging and artifact contents only. The owner must still confirm the release point in a live client.

## 6. Owner runtime test matrix

1. Capture and lift a stationary Player.
2. Let the current throw complete, without changing the wind-up behavior.
3. Verify the Player leaves the segment-7 release point without snapping to the top of a tentacle AABB.
4. Verify the same outward/upward throw velocity is applied from the intended release point.
5. Verify ordinary world blocks still stop the Player and another tentacle can still collide with them.
6. Wait until the 12-tick grace ends and verify normal collision with the original tentacle resumes.
7. Verify a Mob's current capture/release remains unchanged.

Owner runtime approval: **REJECTED after live Build #153 testing**. The Player still snapped to the root Entity AABB maximum and did not receive the throw impulse; see `TEST_REPORT_031_DISMOUNT_ANCHOR_AND_PLAYER_VELOCITY_SYNC.md`.


## 7. Post-build runtime rejection and corrected diagnosis

The owner tested Build #153 and confirmed that the Player still moves to the top of the root Entity AABB and receives no visible throw. The release grace did not address the actual dismount-location fallback. Vanilla removes the Player from the passenger list before calling the vehicle's dismount-location method; the old `hasPassenger` guard therefore fell through to the superclass implementation, which returns the root AABB maximum Y. The corrected anchor contract and direct ServerPlayer motion packet are documented in `TEST_REPORT_031_DISMOUNT_ANCHOR_AND_PLAYER_VELOCITY_SYNC.md`. Build #153 remains runtime-rejected.
