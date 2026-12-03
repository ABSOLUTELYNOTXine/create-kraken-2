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


## Build #186 CI and artifact verification

Final source commit: `6984068884b3d815385d327f4a7262c2db4327cb`. GitHub Actions Build #195: **SUCCESS**, run [47098936342](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47098936342), artifact ID `15715615786`.

Downloaded artifact:
- ZIP SHA-256: `ca24f82b58de06920834fdff2002cf8aa00418b08eb40b4afc26a5c5b3450650` (matches the GitHub artifact digest)
- Mod JAR SHA-256: `68e01b7cf2ddd3c9b8f9b5073cd6f90d260ccb9a16aeb35cfbb854439ce0fa7b`
- Sources JAR SHA-256: `a7a6afbaa574d65ef5b6a50fe6b0aa3a39d47e3d7d591bcd4907c52bed868bec`

The artifact ZIP contains the Mod JAR and Sources JAR; ZIP integrity test passed. All five modified Java sources in Sources JAR were independently hashed as Git blobs and exactly matched the final source commit:
- `TentacleEntity.java`: `d06e075360fd68c8dcd2a73b835eed13aa0c371f`
- `TentacleSimulation.java`: `31005dc0815484051bae09e4f93840754afb9d04`
- `TentaclePhysicsHandler.java`: `e1ac2cd735fab4514357855213fac003cd3aea8e`
- `KrakenMind.java`: `2cebd08b0a00b9d180a975b06311e4a0486ffe81`
- `SegmentCollisionRig.java`: `138b646613c50b4a8a362ffc8860884ff69155fc`

Bytecode inspection confirms the sequence-aware `readSyncState(CompoundTag, int, int, float)`, `updateRenderClientTick`, render interpolation timeline, per-tick block-shape cache, timing probes, one-broadphase Sable contact resolver and the existing exact collision resolver methods are present in the compiled JAR. This establishes CI compile/package and artifact/source parity, not Minecraft runtime performance or collision acceptance.

## Runtime acceptance gate

Test with two arms first, then the intended final count. Require no sustained `Can't keep up`, stable server tick cadence, smooth client interpolation with repeated/irregular server snapshots, unchanged world-block and moving/rotating Sable collision, and unchanged target capture/navigation. Compare the new `entity tick timing`, `Sable probe`, and `ship collision probe` micros counters against the Build #185 baseline. Do not mark the showcase ready based on CI alone.
