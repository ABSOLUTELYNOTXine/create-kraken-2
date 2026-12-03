# TEST_REPORT_064 — Build #199 asynchronous bounded chase pathfinding

Date: 2026-12-03  
Branch: `rebuild/build104-foundation`  
Base source: Build #198, `d5c917b9bd39cd047a5f05cd74d205256a80872d`

## 1. Why this change was necessary

The Build #198 owner runtime log contains 78 slow `[Create Kraken pathfinding]` entries. 76 requests end in `NO_PATH`. The slowest recorded request takes approximately 460.7 ms, and 37 of 78 take at least 100 ms. On the corresponding tentacle ticks, pathfinding accounts for approximately 99.64% of measured `brainMicros`; the matched `solverMicros` samples average approximately 0.509 ms and peak at approximately 4.063 ms. One separate isolated solver sample is not representative of those repeated chase spikes.

This identifies the repeated synchronous route-search path as the dominant measured source in that test. It does not prove that every historical server stall had the same cause, and it does not establish the new code's runtime performance.

Related source history:
- Build #177 expanded the 3D search envelope after the owner rejected the earlier through-hole navigation behavior.
- Build #196 introduced a narrow direct-route query before A*, but a blocked direct query discarded that snapshot and created a second full A* snapshot.
- Build #198 optimized perception/contact hot paths but did not change `TentaclePathfinder`.

## 2. Implemented architecture

### 2.1 Route searches are now requests, not synchronous tick calls

The synchronous A* entry points were removed from the internal pathfinder API. Brain code uses:
- `beginPathRequest()` for normal pursuit and blocked retreat-leg replanning;
- `beginBestEntityPathRequest()` for captured-entity extraction route selection.

`PathRequest` and `EntityPathRequest` are advanced over successive tentacle entity ticks. Target changes, navigation reset, transition into wrapping/capture, retreat replacement, extraction retry and capture completion cancel obsolete requests.

### 2.2 Clear direct routes retain a fast preflight

A narrow direct-corridor query is capped at 4,096 block positions / 1.5 ms. If it is clear, the request completes with the original direct one-waypoint route. If it is blocked or cannot finish inside the inline budget, the planner starts one full asynchronous search snapshot. The full snapshot is reused for its direct test, A* node/edge checks and path smoothing.

The blocked case still performs a bounded narrow preflight before the full snapshot, but this preflight cannot block a tick for more than the inline budget. It no longer triggers two synchronous full-volume scans.

### 2.3 Snapshot creation is incremental and remains on the server thread

`PathQueryBuilder` processes up to 1,024 block positions / 0.75 ms per request per entity tick. It gathers:
- world block collision VoxelShapes;
- unloaded-chunk cells as solid obstacles;
- peer-tentacle BODY OBBs;
- the Sable SubLevel collision snapshot.

Sable plot scanning has its own incremental builder and uses the same per-slice budget. Each candidate SubLevel's `Pose3dc` is copied to a `Pose3d` when the request begins. Subsequent slices transform local plot geometry using that frozen pose, so a moving ship cannot produce a collision snapshot assembled from unrelated poses.

### 2.4 A* runs on a bounded worker

Completed collision indexes are transferred to one daemon worker. The executor has a fixed queue of 16 and rejects a submission when full; the request remains pending and retries on a later tick. It does not use caller-runs or create an unbounded number of threads. The worker performs only geometry/A* calculations over completed indexes. It does not read live Level, Entity, ServerSubLevel or TentacleEntity state.

Completed maps are transferred by ownership and are not mutated after hand-off, avoiding a final full-map copy on the server thread.

### 2.5 Existing route/capture checks are bounded

Local `PathQuery.create()` checks are limited to 4,096 cells / 1.5 ms and fail closed if unfinished. The legacy `SegmentCollisionRig.createPathCollisionSnapshot()` helper is also bounded. `hasClearSegment()` now constructs its local snapshot with the same model-derived swept clearance used by the exact segment test; the previous smaller-padding/larger-test mismatch is removed.

### 2.6 Physical and search envelope retained

No solver substeps/iterations, XPBD compliance, model OBB dimensions, collision impulse rules, movement speeds, model-derived clearance or maximum chain reach were reduced to improve the timing result.

The established navigation envelope remains:
- 0.5-block 3D grid, 26 neighbors;
- 8-block search margin;
- 4,096 A* expansion cap;
- 96,000 world-cell cap;
- 16,384 world/SubLevel collision-shape cap;
- 512 peer BODY OBB cap.

## 3. Diagnostic fields

Slow requests now distinguish:
- `requestElapsedMicros`: wall-clock time from request creation through snapshot slices, queue wait and completion;
- `snapshotCells` and `snapshotTicks`: snapshot work spread over ticks;
- `workerMicros`: CPU time inside the background path search;
- A* expansion count and edge-check count;
- direct-route outcome, waypoint count and final result.

`requestElapsedMicros` is not a server-tick CPU measurement. Use entity `brainMicros`, per-tick snapshot-slice timings, worker CPU timing and server catch-up/MSPT observations to evaluate actual server impact.

## 4. Source-level checks before CI

- Confirm all `TentacleBrain` pursuit, retreat and extraction call sites use request objects rather than synchronous A*.
- Confirm request cancellation on every target/task/capture context reset.
- Confirm no A* worker code dereferences live world/entity/Sable objects.
- Confirm completed index maps are no longer mutated.
- Confirm the Sable snapshot uses one copied pose per candidate across all slices.
- Confirm every remaining local query has the inline time/cell budget and fails closed.
- Confirm no second full snapshot is created for one blocked route request.

## 5. CI/artifact verification

**Pending.** This section must be updated after GitHub Actions runs against the exact commit. A successful compile/package verifies the source compiles and produces an artifact; it does not prove runtime TPS improvement or collision correctness.

## 6. Owner runtime acceptance matrix

Run the same scenario that produced the Build #198 log, using two tentacles first, then repeat with four and the intended final arm count.

Required cases:
1. unobstructed two-arm player pursuit; confirm the direct preflight returns the direct route without a full snapshot;
2. blocked pursuit with lateral and vertical detours;
3. narrow, offset and rotated openings; confirm no wall clipping and no over-conservative loss of previously usable apertures;
4. moving/rotating Sable SubLevel hulls with real openings;
5. target loss and reverse retreat, including a blocked retreat leg;
6. capture, lift, direct lift, extraction, wind-up, throw and live corridor revalidation;
7. target switching or capture during an in-flight request; confirm stale results are cancelled;
8. executor queue pressure and more than one simultaneous path request; confirm no caller-thread fallback;
9. fresh `latest.log` / `debug.log` with no recurring multi-hundred-millisecond server-thread path stalls and no sustained `Can't keep up` warnings.

Record `brainMicros`, `solverMicros`, snapshot-slice cost, `requestElapsedMicros`, `workerMicros`, snapshot cells/ticks, A* expansions, edge checks, server MSPT/TPS and the number of active/tracked tentacles. Do not reduce solver iterations, hitbox dimensions or clearance to make a test pass.

**Acceptance status:** source change is a candidate until CI succeeds; runtime performance and behavior remain unaccepted until the owner runs the matrix above.
