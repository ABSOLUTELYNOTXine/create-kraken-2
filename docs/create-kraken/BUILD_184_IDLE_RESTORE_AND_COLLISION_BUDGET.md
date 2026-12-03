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

## Verification boundary

This is a source candidate. GitHub Actions compilation, artifact inspection, and Minecraft runtime behavior are tracked separately. Runtime checks still need to confirm gradual upright recovery after target loss, re-acquisition during recovery, peer-arm route yielding, block collision, Sable SubLevel contact, and tick cost at 2, 4, and the intended final tentacle count.
