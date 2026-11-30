# Test Report 026 — Non-passenger segment anchor, closed grip and active idle

Date: 2026-11-30  
Branch: feature/kraken-tentacle-prototype  
Minecraft: 1.21.1 / NeoForge  
Based on: Build #110, commit d368544e5dd07e5a14961407542514a0f37834a5

## Owner requirements

- Do not mount the Player on the TentacleEntity.
- Magnetize the target to the third-from-tip link, model `segment_07`.
- Keep `segment_08` and `segment_9_tip` as the two terminal sides that close around the target.
- Pull the whole appendage and target backward, then snap the appendage forward and release the target.
- Restore clearly visible continuous idle movement; do not replace it with a recorded animation.

## Implementation changes

### Player movement without passenger mounting

The Player capture path no longer calls `startRiding`, stores passenger position data, overrides `positionRider`, or calls `stopRiding`.

Players are controlled from a logical-server `PlayerTickEvent.Post` handler. Normal Player movement is suppressed while the capture/throw state is active. The handler applies one controlled, collision-aware `Player.move` toward the desired anchor and sends the resulting server position to the client. The existing Entity Mixin continues to control non-player LivingEntity movement.

### Segment_07 is the target anchor

After each XPBD update, the server computes the world-space midpoint of chain link 7 / model `segment_07`. The target bounding-box support radius is used to place its center just inside the terminal grip with the near side held against the anchor link. This is a live chain-derived position, not a fixed offset from the TentacleEntity AABB.

The two terminal links 8 and 9 retain their model-derived closed-triangle geometry. The target follows the current segment_07 pose during wrap, lift, hold, wind-up and snap.

### Whole-arm backward wind-up and forward snap

The capture-pose spring now affects all free chain nodes 1–10, not just the proximal nodes 1–6. WINDUP moves the complete chain pose back toward the base; THROWING moves it forward. Release velocity includes measured world velocity from segment_07 as well as the intentional forward launch.

### Idle motion

The idle muscle force, traveling-wave amplitude and low frequency were increased from Build #110's nearly imperceptible tuning. Existing damping, solver constraints and procedural node simulation remain in place. Idle drive is reduced during the grip and restores over recovery.

### Diagnostics

The server logs each TentacleBrain state transition with the `[Create Kraken tentacle state]` prefix. This will make the next runtime log sufficient to tell whether the target reaches WRAPPING, LIFTING, HOLDING, WINDUP, THROWING and RECOVERING.

## Verification boundary

**GitHub Actions compile/package verification: SUCCESS, Build #112.**

- Code commit: `bfd7e6d21fc3af18ac2e1ec74923d69f9d331c40`
- Workflow: [Build #112](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46496759508)
- Artifact ID: `15413693448`
- ZIP SHA-256: `c9407962b4d1a8945183da43a9af651d919e24275579fd7b1010a2c5634ce19b`
- Mod JAR SHA-256: `f3a2ebb7b3da7dfe788e317a7168a6cf7e0cbaa5181fea40ee3351c43d256c00`
- Sources JAR SHA-256: `fbc70077528e8af4b986da5871e17f4dabf0cfc482af7356fa31818aa11b545d`

The workflow passed compile and packaging. The downloaded artifact ZIP and JAR contents were inspected. **This is not owner runtime approval.** The current change must not be treated as runtime-approved until Minecraft testing confirms:
1. no passenger/vehicle relationship appears at any point;
2. the player stays attached to segment_07 rather than snapping to the TentacleEntity AABB;
3. segment_08 and segment_9_tip visibly close around the player's body;
4. the full chain pulls back, then snaps forward, and the player is released along that direction;
5. normal block collisions stop the target instead of passing through walls;
6. Mobs still use the same intended capture sequence;
7. idle motion is continuously visible and settles naturally after the grip.


## Follow-up source audit

The Player movement Mixin now forwards the controlled `Player.move` displacement to the capture manager only inside the explicit post-tick movement context. Outside that context, movement is suppressed. The post-tick manager then performs `afterMove` bookkeeping once. This corrects the initial Build #111 source draft, where the context-gated move would otherwise have received the unchanged zero vector.
