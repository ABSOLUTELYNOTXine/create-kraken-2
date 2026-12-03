# TEST_REPORT_061 — Build #196 chase pathfinding budget

Date: 2026-12-03  
Branch: `rebuild/build104-foundation`  
Baseline commit: `3a80a5fc2a7cd79a7a5c09c2674917b4d4af7bda`  
Owner log sources: repository `main/latest.log` and `main/debug.log` (latest.log blob `0b3c204cae61128dc912a68de20cda778a26aa75`)

## Fresh runtime evidence

The fresh latest.log is a Create: Kraken 1.3.3 run with NeoForge 21.1.252, Create 6.0.10 and Sable 2.0.6. It contains two active Overworld tentacles pursuing player Morplin.

The Build #186 Sable optimization is working in this run:
- Overworld Sable callback commonly costs approximately 180–385 microseconds.
- Sable collision reports one broadphase lookup and 42 hitboxes tested; no SubLevels or ship block contacts were returned in the sampled chase.
- Therefore Sable contact broadphase is not the current 100–320 ms spike.

The per-entity timing probe was measuring both `TentacleBrain.desiredTipPosition()` and `TentacleSimulation.tick()` inside the same `simulationMicros` interval. The log's largest combined spans were:
- 319,626 µs at entity tick 540
- 299,907 µs and 111,089 µs on the two tentacles at entity tick 80
- 203,530 µs at entity tick 500
- 103,926 µs at entity tick 160

Rotation, entity-data synchronization and hitbox snapshots in these same records were only tens of microseconds. Consequently the prior measurements could not tell whether the time was spent in pursuit/pathfinding or in the XPBD solver.

Source inspection found a concrete repeated-work path:
- `TentacleBrain.navigate()` invalidated an existing path whenever the moving target anchor crossed a small displacement threshold.
- The same tick then synchronously called `TentaclePathfinder.findPath()`.
- The generic pathfinder created a full 3-D obstacle index over the start/goal bounds padded by eight blocks in each direction **before** checking whether the direct segment was already clear.
- That snapshot iterates block positions, reads collision VoxelShapes, indexes collision AABBs, snapshots peer-arm bodies and collects Sable SubLevel obstacles. Only after building this map did the existing A* method test the direct segment.

This is a much more relevant candidate for chase-triggered stalls than the already-optimized Sable physics callback. The log does not yet isolate the exact contribution of AI versus XPBD because the old probe combined them; Build #196 splits those timers and adds slow-path diagnostics.

## Build #196 changes

### Direct-route fast path

Before constructing the large A* obstacle map, `TentaclePathfinder` now:
1. checks that the requested goal remains inside maximum chain reach;
2. builds a narrow corridor snapshot around only the direct start-to-goal segment;
3. tests that segment using the exact same clearance as the original route (including the rotation-independent sweep clearance when requested), ordinary world block shapes, peer-arm BODY hitboxes and Sable SubLevel collision snapshot;
4. returns the same one-waypoint direct route when clear;
5. only builds the original padded 3-D search map and runs the original A* when the direct corridor is blocked.

This does not ignore walls, ship geometry, peer arms or reduce the collision radius. It moves the common clear-route decision ahead of the expensive full-volume snapshot.

### Target movement replan cadence

- Existing target routes are no longer thrown away immediately whenever a small movement threshold is crossed.
- Target-motion-triggered replans are debounced to at most one every six entity ticks (0.3 seconds at 20 TPS).
- Existing routes remain live in the meantime. The current target position continues to be used on direct routes; intermediate waypoints continue to be checked against current collision geometry every two entity ticks.
- Failed path requests still use the existing six-tick blocked retry. Target changes/resetNavigation clear the new replan throttle.

### Separate measurements

- `TentacleEntity.tick()` now records `brainMicros` (target perception, navigation/pathfinding and task selection) separately from `solverMicros` (XPBD integration and constraints).
- The entity timing line is emitted on the existing 20-tick cadence and immediately for any single AI or solver phase taking at least 5,000 µs.
- `TentaclePathfinder.findPath()` logs searches taking at least 5,000 µs, with duration, target distance, waypoint count and result.

## Runtime acceptance gate

After Build #196 CI/artifact verification, repeat the same two-arm player pursuit test. Compare `brainMicros`, `solverMicros`, `Create Kraken pathfinding`, and Sable callback timings. Require:
- no repeated >50 ms chase-pathfinding spikes;
- no sustained server tick loss / `Can't keep up`;
- no movement through walls or ship geometry;
- current route collision validation remains active;
- capture contact, flank behavior and passage yielding remain unchanged.

CI compile/package is not runtime acceptance. Do not mark the showcase ready until the owner test confirms the chase remains smooth.
