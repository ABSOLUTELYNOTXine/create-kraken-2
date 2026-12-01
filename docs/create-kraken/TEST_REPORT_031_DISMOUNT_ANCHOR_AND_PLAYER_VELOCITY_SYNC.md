# Test Report 031 — correct Player dismount anchor and synchronize the throw impulse

Date: 2026-12-01  
Branch: `rebuild/build104-foundation`

## 1. Owner runtime result for Build #153

The owner tested Build #153 in Minecraft. Capture and lift still worked, but release remained broken in two ways:
- The Player was moved to the top of the tentacle Entity's large root AABB instead of remaining at the segment-7 support/release point.
- The Player did not visibly receive the throw impulse.

Build #153 is therefore **rejected by owner runtime testing**. Its successful CI compile/package and artifact inspection did not establish gameplay correctness.

## 2. Root cause: vanilla dismount order invalidated the passenger check

Minecraft 1.21.1 `LivingEntity.stopRiding()` performs this sequence:

1. Save the current vehicle reference.
2. Call `super.stopRiding()`, which removes the Player from the vehicle's passenger list.
3. Call `onDismounted(oldVehicle)`.
4. `onDismounted` asks the old vehicle for `getDismountLocationForPassenger(this)`.

The Kraken override previously returned its saved segment-7 feet anchor only when both conditions were true:
`passenger instanceof Player && this.hasPassenger(passenger)`.

At step 4, the Player has already been removed from the passenger list, so `hasPassenger` is false. The override therefore fell through to vanilla's default dismount location:
`new Vec3(getX(), getBoundingBox().maxY, getZ())`.

The root Entity AABB is intentionally tall (20 blocks for the large variant), so its maximum Y is the observed snap destination. This is not a segment OBB SAT correction and not the 12-tick release grace failing to run. The previous Build #153 explanation attributed the snap to immediate segment-collider re-entry; the vanilla dismount callback is the actual root cause.

## 3. Correction: keep the saved anchor valid during dismount

`TentacleEntity.getDismountLocationForPassenger` now returns the stored capture feet anchor for any Player passed to the method, without checking `hasPassenger`.

This matches vanilla's callback order: the old vehicle is still available to provide the dismount position even though its passenger list has already been updated.

The anchor remains the world-space segment-7 support point maintained by `TentacleCaptureManager`. The root Entity dimensions are unchanged. Its broad-phase/indexing and existing culling roles remain intact; it no longer determines this Player's dismount height.

## 4. Correction: send the throw velocity to the owning ServerPlayer

The release manager already sets the throw velocity on the server and marks the entity for motion synchronization. That is sufficient for ordinary tracked entities and other observing clients, but it does not explicitly send the motion packet to the ServerPlayer's own client.

After the Player has been detached and the server-side velocity has been assigned, the manager now sends a `ClientboundSetEntityMotionPacket` directly through that `ServerPlayer`'s connection. The normal motion flags remain set so other tracking clients continue to receive the update through the usual entity tracker.

The existing throw direction, velocity formula, lift, hold, wind-up and release timing are unchanged.

## 5. Collision scope retained

- Build #153's exact-player/exact-holder 12-tick release collision grace remains in place.
- Ordinary world-block collision remains active.
- Other tentacles remain collidable.
- The 42 model-derived segment OBBs are unchanged.
- The root Entity AABB dimensions are unchanged; no visual, search, tracking or chunk-indexing behavior is intentionally altered.
- No new attack animation or wind-up redesign is included.

## 6. Verification

GitHub Actions Build #154: **SUCCESS** on code commit `41244fea03245628a580dbca5e1045d00c64bceb`; run [46703691642](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46703691642), artifact ID `15515514307`. Artifact ZIP SHA-256: `cb88a04c5b7ce1b17e664ceea10174cd33cee5ba89cbac4607f250052ece82ce`; Mod JAR SHA-256: `12afd8343872bcd2e0b396903ce1b179a7536ab76cabaf93fa968e29c2967770`; Sources JAR SHA-256: `388c79cb2045135250aa079b81e27e0031a09284f61e869217d42696ce58ba09`. The downloaded ZIP, Sources JAR and compiled bytecode were inspected. The dismount override returns the saved anchor for Players without a passenger-list check, and the release bytecode sends `ClientboundSetEntityMotionPacket` through `ServerPlayer.connection` after applying velocity. Compilation, packaging and artifact contents are verified. Owner runtime acceptance: **ACCEPTED**; after testing Build #154 the owner confirmed that the Player release anchor and throw now work in-game.

A successful GitHub Actions build will verify compilation and packaging only. Owner runtime approval remains pending until the Player exits at the stored segment-7 anchor and receives the outward/upward throw motion in a live Minecraft client.

## 7. Owner runtime test matrix

1. Capture and lift a stationary Player; verify the upright pose and segment-7 support are unchanged.
2. At release, verify the Player's feet remain at the stored segment-7 anchor and are not moved to the root AABB's maximum Y.
3. Verify the outward/upward throw impulse is visible immediately on the owning client.
4. Verify the Player can move and jump normally after release.
5. Verify world blocks still stop the Player and a different tentacle can still collide with them.
6. Verify the current 12-tick release grace expires and normal collision with the releasing tentacle resumes.
7. Verify Mob capture/release behavior is unchanged.
