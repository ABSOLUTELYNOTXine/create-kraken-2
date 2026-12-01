# Test Report 029 — allow authoritative client passenger removal on Player release

Date: 2026-12-01  
Branch: `rebuild/build104-foundation`  
Build #152 addresses the owner-reported runtime issue where a Player is lifted correctly but remains suspended and unable to move after the tentacle throws/releases them.

## 1. Owner runtime result

The owner reports that with Build #151 the Player capture and lift now work well. After the throw, however, the Player remains suspended at the release point and cannot move. The symptom is consistent with the client retaining the Player's passenger relationship after the server has detached the Player.

## 2. Existing server release path

`TentacleBrain.tickCaptureSequence` reaches the end of THROWING, computes the throw velocity, and calls `TentacleCaptureManager.release(target, tentacle, throwVelocity)`.

For a Player still riding the holder, the manager:
1. removes the Player from the server-side `CAPTURED` map;
2. clears `CAPTURE_PASSENGER_LOCK`;
3. calls `player.stopRiding()`;
4. applies the throw velocity and marks the Player for motion synchronization.

The server-side order already clears the lock before dismount. This pass preserves that release sequence.

## 3. Client-side dismount cancellation

Before this correction, `EntityPlayerCollisionMixin` cancelled `Entity.stopRiding()` on both logical sides whenever the synchronized capture lock was true.

That also affected the client while it was processing the server's passenger-list update. The server can have already cleared its lock and detached the Player while the client still has the previous synchronized lock value. If the client-side passenger removal calls `stopRiding()` during that interval, the Mixin cancels the authoritative removal and can leave the client Player attached to the tentacle's passenger anchor.

This ordering is the source-level explanation that matches the observed frozen-at-release symptom. The owner should confirm it with the corrected build.

## 4. Correction

The `stopRiding` Mixin now blocks the call only on the logical server:

```java
if (!entity.level().isClientSide && create_kraken$isCaptureLockedPlayer(entity)) {
    ci.cancel();
}
```

The server remains authoritative and rejects manual dismount attempts while capture is locked. The existing Shift-key and crouch suppression continues to apply on both sides. The client is no longer allowed to veto a server-authoritative passenger-list update using a potentially stale copy of the synchronized lock.

No client capture state, passenger anchor formula, pose handling, triangle geometry or throw velocity formula is changed.

## 5. Scope retained

- Server-side `CAPTURED` movement claim is still removed before the throw impulse.
- `CAPTURE_PASSENGER_LOCK` is still cleared before `player.stopRiding()`.
- The Player receives the same throw velocity and impulse flags as before.
- Client crouch/Shift state remains suppressed throughout the lock.
- Mob capture and release paths are unchanged.

## 6. Verification

Build #152 verification: **pending**. CI must compile/package the change and the downloaded artifact must be inspected. This does not establish client/server passenger synchronization at runtime.

## 7. Owner runtime test matrix

1. Launch Minecraft and confirm the Build #151 descriptor fix still allows the title screen/resource reload to complete.
2. Let the tentacle capture and lift a stationary Player.
3. Try holding Shift during capture; manual dismount and crouch must remain blocked.
4. Let the tentacle complete WINDUP and THROWING.
5. Confirm the Player is no longer a passenger after release, can immediately move, jump and look normally, and is not held at the release anchor.
6. Confirm the throw impulse is still applied and normal gravity continues after release.
7. Repeat once with a Mob to ensure its original movement-based capture/release path is unchanged.

Owner runtime approval: **pending**.
