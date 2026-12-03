# Build #184 — physical idle recovery and collision snapshot budget

Date: 2026-12-03  
Branch: `rebuild/build104-foundation`  
Baseline: Build #183, source commit `183bd593c474dfe67e4458c8dd6964e66c7e8d20`

## Changes

### Idle recovery

- The brain exposes an explicit predicate for the no-target `SEARCHING` state.
- The simulation ramps rest-pose recovery over 36 game ticks instead of snapping the chain.
- Recovery blends in stronger rest-muscle pull, additional velocity damping, and compensation for most of the gravity that otherwise leaves the unsupported chain sagging.
- The existing root quaternion return-to-identity behavior is preserved. No animation clip or teleport-to-rest pose was introduced.
- Recovery strength fades quickly when a target/task resumes, so it does not fight pursuit, navigation, capture, retreat, or support.

### Collision snapshot cost

- The pathfinder reads peer-arm occupancy from `collisionSnapshot().hitboxes()`.
- The previous per-tick `scan()` also repeated block and entity contact enumeration, although those contact lists are not consumed by the Kraken code path.
- Per-tick snapshots now retain the current 42 OBB hitboxes and leave the unused contact lists empty.
- XPBD world-block contacts, entity contacts, Sable SubLevel contacts, and player collision injection remain enabled. The full `scan()` method is retained for explicit callers/diagnostics.

## Build #184 compile/package and artifact verification

Source commit: `bd67d0cf446cd622f95bbd0dd80eaefb3cda97af`.  
GitHub Actions Build #192: **SUCCESS**, run [47090487114](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47090487114), artifact ID `15710975682`.

Artifact:
- ZIP SHA-256: `902069b671ec9480c1ce37834c412791c49d96239b1dc6363d49c5ffcaa2a7a4`
- Mod JAR SHA-256: `e2277ae9a7fcf73514ebe89de90de847a7177e87a8044d39c89cd78b1002d37c`
- Sources JAR SHA-256: `906e6d72b76c458cbddd1cdccb48d4f831ff6b9a0de8d37df46a0e1c178c06f3`

The artifact ZIP contains the Mod JAR and Sources JAR; ZIP integrity and extraction passed. The four changed Java sources in the Sources JAR were independently compared with the Git blob SHA values from this source commit and all matched:
- `TentacleSimulation.java`: `cadd6d25474bfb55c0b08c0a408a8b39ea4c1b7e`
- `TentacleEntity.java`: `54af1c5631a9fd5816927158109ffa605d96bbfa`
- `TentacleBrain.java`: `20389e44ccb234d4c3e75b31ed17ee0df2e81a17`
- `SegmentCollisionRig.java`: `4827fafafa793be6fc882a55d7c5b713272657ce`

Compiled bytecode contains `shouldRestoreIdlePose()`, the recovery-enabled `TentacleSimulation.tick(..., boolean)`, and `snapshotHitboxes()`. `TentacleEntity.tick()` calls `snapshotHitboxes()`; the full `scan()` method remains in the compiled class. This confirms compile/package and artifact/source parity, not runtime performance or owner acceptance.

Minecraft runtime acceptance is still pending. Test gradual upright recovery after target loss, recovery interruption on reacquisition, route yielding between peer arms, ordinary block collision, moving/rotated Sable SubLevel collision, and tick cost with 2, 4, and the intended final arm count. Build #184 is not yet showcase-approved.
