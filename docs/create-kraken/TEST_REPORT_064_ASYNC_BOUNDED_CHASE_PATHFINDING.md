# TEST_REPORT_064 — Build #202 asynchronous bounded chase pathfinding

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

**GitHub Actions Build #202: SUCCESS**  
Source commit: `9a3d2f2f0520d76effa77d8637820f4c0678a79a`  
Workflow run: [47122553791](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47122553791)  
Artifact ID: `15730738528`  
Artifact: `create-kraken-neoforge-1.21.1`

- ZIP SHA-256: `f3ec303d48fb10d08d7c7212364c6e35eebea65469e7645c686121cbe3839a78` (matches GitHub's artifact digest; ZIP integrity passed)
- Mod JAR: `create_kraken-neoforge-1.21.1-1.3.3.jar`, 207,564 bytes
- Mod JAR SHA-256: `6c361be8503125b1d9c36331d7e6ba2930cc2223ebd4f84a19f3c5f71d91131c`
- Sources JAR SHA-256: `e1c0b2ce08d3813d61e953d0ff5c7f67ddc3cd096cb809a2f5ee49575463685a`

The three modified Java files embedded in the Sources JAR were hashed using Git's blob algorithm and exactly match the source commit:
- `TentacleBrain.java`: `25c8ce42e4170152add377870d5069113da0a033`
- `TentaclePathfinder.java`: `7783084d353533ff775f5a0dd8be9807941d9e8d`
- `SegmentCollisionRig.java`: `91e621d3b9bc4860ad52ffd144f96f8ffe358dc3`

The Mod JAR was inspected with `javap`. It contains `beginPathRequest()`, `beginBestEntityPathRequest()`, `PathRequest`, `EntityPathRequest`, and the request fields in `TentacleBrain`. The synchronous A* wrappers are absent from the compiled `TentaclePathfinder` API.

This establishes CI compile/package and exact source-to-artifact parity. It does **not** establish in-game TPS improvement or runtime collision correctness.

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

**Acceptance status:** Build #202 is CI/artifact verified. Runtime performance and behavior remain unaccepted until the owner runs the matrix above and the resulting logs are reviewed.
