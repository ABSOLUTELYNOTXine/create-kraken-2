# TEST_REPORT_060 — Build #186 tick budget and smooth tentacle synchronization

Date: 2026-12-03  
Branch: `rebuild/build104-foundation`  
Baseline source: Build #185, commit `562af42d3aa580f2241b1ab0624945f991e1e408`  
Owner-test logs: `latest(8).log` and `debug(4).log`

## Findings grounded in the supplied logs

- The test contains two active Overworld tentacles. The Sable probe reports a physics substep of `0.025 s`, i.e. 40 callbacks per second.
- The ship-collision probe reports `OBBQueries=42`, `uniqueSubLevels=0`, and zero block/shape/SAT candidates for both tentacles. The existing implementation performed one Sable spatial query for every one of the 42 hitboxes on every physics callback.
- At 40 callbacks/s this is 42 × 2 × 40 = **3,360 Sable broadphase queries/s** for the two arms in this test. At six arms the same pattern would perform **10,080 queries/s**, even when no SubLevel is nearby.
- `TentaclePhysicsHandler.physicsTick()` called `KrakenMind.updateLevel()` on every 40 Hz Sable callback, although `KrakenMind.THINK_INTERVAL` is 2 Minecraft game ticks. Group creation, candidate preparation and lease cleanup therefore ran more frequently than the mind can act.
- The XPBD solver invokes block-contact resolution 12 times per tentacle per Minecraft tick (3 collision passes × 4 substeps). Each pass was re-reading block states and rebuilding identical collision VoxelShapes for blocks repeatedly touched by several hitboxes and later passes.
- Client tick code reapplied the same `CHAIN_STATE` every client tick. That reset `renderPreviousPositions` and `prevRot` even when no new server snapshot had arrived, repeatedly restarting the interpolation window.

The two `Can't keep up` warnings in latest(8).log report 47 ticks / 2364 ms and 41 ticks / 2070 ms behind. The log's long-interval average is approximately 19.3 entity ticks/s, but it contains severe local stalls. The log does not include a complete external profiler capture, so exact historic CPU attribution cannot be proved from that run; the repeated 42-query-per-part structure above is directly visible in the code and diagnostic counters.

## Build #186 changes

### Sable broadphase

- Transform the articulated chain once and query `Sable.HELPER.getAllIntersecting` once against the union AABB of all 42 hitboxes.
- Preserve each part's individual candidate test against the candidate SubLevel's world bounding box before transforming local bounds, reading ship block shapes, running OBB/SAT penetration, or applying impulses.
- Keep the exact per-hitbox narrow phase and the 40 Hz Sable contact callback. No ship collision checks are disabled.
- Diagnostic output now distinguishes `OBBQueries` (broadphase calls) from `hitboxesTested` (narrow-phase parts) and logs the callback duration.

### AI cadence

- Run `KrakenMind.updateLevel` on the existing two-game-tick think cadence rather than on every 0.025-second Sable physics callback. Passage reservation and expiry logic remains unchanged.

### World-block contact cache

- Cache each block's positioned collision AABBs lazily for the duration of one server-side `TentacleSimulation.tick()`.
- Reuse those shapes across all 12 XPBD block-contact passes in that tick.
- Clear the cache at the start of the next entity tick. Moving Sable SubLevel block collision is not cached by this map and continues to be evaluated in the physics callback.

### Client chain/root interpolation

- Every server chain packet includes a monotonically advancing per-level `SyncSequence` (`gameTime`).
- The client only advances its interpolation endpoints when the sequence changes. Re-reading an unchanged SynchedEntityData tag no longer resets the previous pose.
- On a new packet, the current displayed chain/root pose is sampled first, then blended toward the new authoritative snapshot over the observed client-tick interval (bounded to 1–4 ticks). This avoids a visual discontinuity when packets arrive irregularly.
- Root quaternion interpolation and all segment node interpolation use the same receive timeline.

### Diagnostics

- `[Create Kraken entity tick timing]` reports per-tentacle rotation, simulation, sync and hitbox-snapshot costs plus the number of distinct world block shapes cached in the latest entity tick.
- `[Create Kraken Sable probe]` reports the coordinator, SubLevel contacts, observation and total callback costs.
- `[Create Kraken ship collision probe]` reports one broadphase query and the number of hitboxes independently tested.

## Verification boundary

GitHub Actions compile/package and exact artifact/source parity must be tied to this Build #186 source commit. Runtime acceptance is not implied by CI. Re-test with two arms first, then the intended arm count. The acceptance target is no sustained `Can't keep up`, stable server tick timing, smooth 60+ FPS rendering when the server is keeping up, unchanged contact behavior with stationary and moving Sable SubLevels, unchanged world-block collision, and consistent capture/navigation.
