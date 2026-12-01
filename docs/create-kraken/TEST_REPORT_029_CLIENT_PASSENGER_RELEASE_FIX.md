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

Build #152 verification: **SUCCESS**. GitHub Actions Build #152: **SUCCESS** on code commit `87d96401322ac2dae3a41b4e69f446dbf6858f16`; run [46680096815](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46680096815), artifact ID `15504338365`. Artifact ZIP SHA-256: `fe60f49651b0053f487cc476700433af12abf3086d09ac6aa3e2e756b92667fc`; Mod JAR SHA-256: `2e6c8e4a5e52ac1a9e1cc8da347b557427bb9701261010c9fa8e8f0698d979ea`; Sources JAR SHA-256: `89678ce840d026b5fcf5887b76d2a684e02c1cc9700293264645ffea04370dea`. The artifact ZIP was downloaded, extracted and inspected. The Sources JAR confirms the stopRiding guard is conditioned on `!entity.level().isClientSide`; `javap` confirms compiled bytecode exits immediately on the logical client before evaluating the synchronized capture lock. The existing server release path (remove capture claim, clear lock, stop riding, apply throw velocity) is unchanged. The JAR retains the registered `EntityPlayerCollisionMixin` and corrected Player pose Mixin. This verifies compilation, packaging and artifact contents only; passenger packet ordering and post-release movement still require owner runtime testing.

## 7. Owner runtime test matrix

1. Launch Minecraft and confirm the Build #151 descriptor fix still allows the title screen/resource reload to complete.
2. Let the tentacle capture and lift a stationary Player.
3. Try holding Shift during capture; manual dismount and crouch must remain blocked.
4. Let the tentacle complete WINDUP and THROWING.
5. Confirm the Player is no longer a passenger after release, can immediately move, jump and look normally, and is not held at the release anchor.
6. Confirm the throw impulse is still applied and normal gravity continues after release.
7. Repeat once with a Mob to ensure its original movement-based capture/release path is unchanged.

Owner runtime approval: **pending**. The next test must verify that the Player is detached on both client and server after the throw, immediately regains movement, and still receives the intended impulse and gravity.


## 8. Follow-up release-position snap

The owner confirmed that Build #152 resolves the permanently attached Player, but reports that the Player is snapped to the top of a releasing tentacle segment's AABB before the throw motion carries them away. Source inspection found that the virtual segment colliders become active again immediately after passenger removal. Build #153 adds a short synchronized exclusion for that exact Player/holder pair, also armed locally on the client's `stopRiding` path. Details: `TEST_REPORT_030_RELEASE_AABB_SNAP_GRACE.md`. The dismount anchor and throw velocity are unchanged; owner runtime approval remains pending.
