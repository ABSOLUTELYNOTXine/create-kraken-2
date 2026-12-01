# Test Report 047 — Quaternion root orientation and render interpolation

Date: 2026-12-02  
Branch: `rebuild/build104-foundation`  
Baseline: Build #171 hunting/navigation state  
Code commit: `ebcfd6c5b976987af140f3630314ce24c726d96b`

## Owner requirement

Remove Euler-angle orientation from the tentacle solver. The owner suspects the previous root-yaw path causes the model and its hitboxes to jump downward for roughly two ticks and then snap back. Rendering must interpolate orientation between the 20 TPS simulation snapshots instead of displaying orientation changes as discrete server ticks.

## Implementation

### Root orientation state

`TentacleEntity` now owns normalized `Quaternionf prevRot` and `Quaternionf currentRot` fields. The root's local forward axis is +Z. The controller:
1. Rotates the current forward vector into world space.
2. Builds a shortest-arc quaternion from current forward to the observed target direction.
3. Applies that delta to the current root rotation.
4. Keeps the requested quaternion in the same sign hemisphere as the current quaternion.
5. Limits the angular step by computing the quaternion angular distance and applying a capped spherical interpolation.

The idle search sweep remains bounded to ±48 degrees, but is represented by an axis-angle quaternion around world Y rather than an accumulated Euler yaw.

The project's pinned JOML version does not expose `Quaternionf.negate()` or `Quaternionf.rotateTowards()`. The implementation therefore flips quaternion signs by setting all four components and implements the angular cap with a `slerp` fraction derived from the angular distance. This preserves the supplied rotation strategy without depending on unavailable methods.

### Synchronization and rendering

The current root quaternion is written into the existing synchronized chain CompoundTag alongside the local chain-node positions. It is also saved in entity NBT.

The client reads previous/current quaternion snapshots and the renderer evaluates:

```java
new Quaternionf(prevRot).slerp(currentRot, partialTick).normalize()
```

That same interpolated root quaternion is used for the visible model, debug hitbox rendering and client culling bounds. The chain's local node positions continue to use their existing previous/current interpolation, so the root orientation and chain pose are rendered from matching tick snapshots.

### Solver and collision transforms

The authoritative solver uses only `currentRot`. World-space target goals, wrap targets, contact normals and external impulses are transformed into local solver coordinates using the inverse quaternion. Local chain points and velocities are transformed back into world coordinates using the same root quaternion.

Gravity remains world-down: its world vector is transformed through the inverse root quaternion before being applied to local nodes. This prevents a pitched or rolled tentacle root from making gravity rotate with the model.

The 42-part OBB rig composes the root quaternion with each segment's local pose quaternion. Server collision and Sable contact paths use the current root quaternion; render/culling paths use the partial-tick interpolated quaternion. The vanilla entity yaw fields are no longer used as the tentacle's root transform.

## Build verification

**GitHub Actions Build #173: SUCCESS.**

- Code commit: `ebcfd6c5b976987af140f3630314ce24c726d96b`
- Workflow run: [46764209137](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46764209137)
- Artifact ID: `15549625228`
- Artifact ZIP SHA-256: `36bf0df1775e62c938c4042886987feaf125687857d58b1dadd88274bd3ef5f4`
- Mod JAR SHA-256: `b54cb4315bc496be74a38f916203c20243c840c41f33be358ed33e9c13431ce1`
- Sources JAR SHA-256: `a2ef6dc361fcef6c32659af19ca466bf865d688a7f74d0e79394964eafdaddd4`

The Actions artifact ZIP was downloaded and inspected. It contains both the mod JAR and Sources JAR. Compiled bytecode inspection confirms the quaternion target-rotation and render-`slerp` paths in `TentacleEntity`, inverse-root conversions in `TentacleSimulation`, and interpolated/current quaternion use in `SegmentCollisionRig`.

## Owner runtime matrix

1. Observe the tentacle while the root tracks targets above, below and to either side. Confirm the full 3D orientation turns smoothly without sudden flips.
2. Watch the model and F3+B / custom OBB outlines together during search and target acquisition. Confirm the 42 OBBs stay aligned with the visible model.
3. Record the root during several consecutive server ticks at 60, 120 and 144 FPS. Confirm the rendered rotation interpolates smoothly between snapshots and that the previous two-tick downward displacement does not recur.
4. Test block contacts while the root is pitched and rolled. Confirm correction direction remains world-correct and gravity still acts world-down.
5. Test Sable physical-ship contact under root rotation; verify the current server quaternion is used, not the render interpolation.
6. Save/reload a tentacle while it is rotated. Confirm its quaternion is restored without an identity-orientation snap.
7. Capture and release a Mob and Player while the root is tracking, then verify capture yaw-lock behavior and the existing segment-7/segment-8/segment-9 grip remain unchanged.
8. Check the idle search sweep for the same bounded ±48-degree behavior and confirm it does not accumulate drift.

**Owner runtime approval: pending.** CI and bytecode inspection do not substitute for the Minecraft tests above.