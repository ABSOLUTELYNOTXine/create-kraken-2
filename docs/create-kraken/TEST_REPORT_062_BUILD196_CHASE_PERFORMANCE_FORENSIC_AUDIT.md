# TEST_REPORT_062 — Build #196 chase-performance forensic audit

Date: 2026-12-03  
Branch: `rebuild/build104-foundation`  
Audit base: `421457d6b31353e4907b382cad59a9c2129fe0c4`  
Build #196 source commit: `9ab5d5b36b012d21d018c9431317a7ea491f1f19`  
Runtime log: `main/latest.log`, blob `0b3c204cae61128dc912a68de20cda778a26aa75`  
Debug log: `main/debug.log`, blob `3ce508aec164c59d880bd385166e9decabb7f5f6`

## 1. Verdict

Build #196 is compile/package verified, but the currently available repository logs do **not** runtime-verify its chase-performance change.

The old entity timer combined `TentacleBrain.desiredTipPosition()` and `TentacleSimulation.tick()` into `simulationMicros`. The current `main/latest.log` has no `brainMicros`, `solverMicros` or `[Create Kraken pathfinding]` records. It therefore cannot determine whether the 75–320 ms pauses came from AI/perception/pathfinding or from the XPBD solver. It also cannot validate Build #196's direct-route change.

The source audit finds several major work paths not individually measured by Build #196. No single path is proven to be the cause of the spikes. Do not make another gameplay optimization from this evidence alone.

## 2. Runtime evidence

The current log contains 126 entity timing records for two active Overworld tentacles.

| Measurement | Observed |
|---|---:|
| Median old `simulationMicros` | 366 µs |
| P90 | 2,006 µs |
| P95 | 75,449 µs |
| P99 | 299,835 µs |
| Maximum | 319,597 µs |
| Samples above 50 ms | 7 |
| Samples above 100 ms | 5 |

Largest records:

- 299,835 µs — tentacle 1, entity tick 80
- 111,019 µs — tentacle 2, entity tick 80
- 103,888 µs — tentacle 1, entity tick 160
- 75,449 µs — tentacle 2, entity tick 320
- 203,494 µs — tentacle 2, entity tick 500
- 319,597 µs — tentacle 2, entity tick 540
- 83,926 µs — tentacle 1, entity tick 1080

The `cachedBlockShapes` value does not distinguish high-cost from low-cost samples: its mean is 186.7 in samples above 50 ms and 184.4 in samples below 5 ms. It counts unique cached block positions, not cache hits, repeated cell traversal, hitbox transforms or SAT work.

The sampled Overworld Sable callback has median 213 µs, P90 373 µs, P95 395 µs and maximum 1,436 µs. Sampled ship-contact probes report one broadphase query, 42 hitboxes tested and zero intersecting SubLevels/ship blocks. In this particular no-ship test, the measured Sable physics callback is not the direct source of the 75–320 ms entity-tick samples. This does not rule out Sable queries made by AI perception or navigation, which use other call paths and bounds.

There are no `Can't keep up` records in this log and no GC-pause/GC-overhead matches in `debug.log`. That is an observation about these two files, not proof that garbage collection never contributes.

The spikes occur around different phases: target assignment/pursuit, active routing, capture progression and a save/resume interval. The old timer cannot correlate an individual spike with a specific internal operation. It does not justify attributing every spike to normal A* path creation.

## 3. Source-confirmed workload not measured by Build #196

These are static findings from source. They describe work the code can perform; they are **not measured CPU timings**.

### 3.1 Target perception performs repeated visibility probes

Files: `entity/ai/TentacleBrain.java`, `entity/ai/KrakenMind.java`, `entity/hitbox/SegmentCollisionRig.java`.

`SENSE_INTERVAL_TICKS = 1`. During pursuit, `desiredTipPosition()` refreshes target visibility every entity tick. `findPerception()` checks four chain points (tip and midpoints of segments 9, 8 and 7) against five aim points on the target: up to 20 candidate rays per target per call.

Each nonzero candidate calls `hasClearPath()`: a vanilla block raycast, followed on a miss by `isSegmentClearThroughSubLevels()`. That SubLevel method performs a new Sable intersection query for the ray and scans the local voxel cuboid of every intersecting SubLevel, reading collision shapes, transforming geometry and testing the segment. Candidate rays do not share a SubLevel snapshot/cache in this method.

Separately, `KrakenMind.think()` runs every two game ticks and calls `findCandidates()` for each tentacle. `MAX_CANDIDATES = 16`; each candidate can run the same up-to-20-point perception search. With two arms, the theoretical upper bound for this candidate-selection pass is 640 candidate rays on a think tick (up to 320 per game tick averaged across its two-tick interval), plus up to 40 current-target pursuit rays per game tick. These are worst-case ceilings, not observed counts; real candidate counts and early exits can be much lower.

Build #196's `brainMicros` includes this work but does not separate perception from navigation or count rays/Sable work. The old log measures neither independently.

### 3.2 Active-route validation builds a new collision snapshot every two ticks

File: `entity/ai/TentacleBrain.java`, `navigate()`.

An active route is validated every two entity ticks. The validation calls `TentaclePathfinder.hasClearSegment()`, which creates a fresh `PathQuery`.

`PathQuery.create()` walks every block cell in its axis-aligned query bounds, calls `hasChunkAt`, reads collision VoxelShapes, indexes their AABBs, adds intersecting peer-arm BODY hitboxes and builds a Sable SubLevel collision snapshot. This is not included in Build #196's public `findPath()` timer. It can run ten times per second for each active arm.

This is a fresh query, not a shared cached world/route snapshot between validation ticks.

### 3.3 The Build #196 “direct corridor” test is an axis-aligned volume scan

File: `entity/ai/TentaclePathfinder.java`.

The new fast path uses `localSegmentBounds(start, goal, directClearance)`. That helper creates the axis-aligned box around the two endpoints expanded independently on X/Y/Z. It is smaller than the full A* search box in many cases, but it is not a thin voxel-traversed swept corridor. A long diagonal segment can still cover a large 3-D block volume.

If that direct query finds a collision, Build #196 creates a second, larger `PathQuery` using `searchBounds(...)` before A*. The first query is discarded. Thus a blocked route can scan the direct AABB and then scan the expanded A* volume as well. This is a source-level tradeoff introduced by Build #196; there is no runtime measurement showing whether the reduced replan frequency outweighs that extra scan for blocked routes.

The new public `findPath()` timer only wraps that normal path-request entry point. It does not time route validation or the other collision/planning methods below.

### 3.4 Capture and extraction have separate unmeasured PathQuery entry points

File: `entity/ai/TentaclePathfinder.java`.

The following build their own collision snapshots and are not covered by Build #196's public `findPath()` timer:

- `findBestEntityPath()`: one snapshot spanning candidate destinations and up to four A* searches for extraction.
- `hasEntityClearSegment()`: a fresh snapshot for a captured entity movement segment.
- `isEntitySpaceClear()` and `assessEntityOpenSpace()`: fresh snapshots for clearance probes.
- `findClearThrowStroke()`: one snapshot, then tests multiple candidate directions/back-swing distances.
- `hasClearSegment()`: active tentacle route validation described above.

During LIFTING, WINDUP and THROWING, `isCapturedMoveClear()` can call `hasEntityClearSegment()` as the captured target moves. This can rebuild a query on relevant ticks.

The supplied log records an open-space assessment selecting `LIFT_DIRECT`, not `EXTRACT`. Therefore the four-search extraction planner is not established as the cause of the recorded spikes in this run. It remains an unmeasured code path, not a confirmed culprit.

### 3.5 The solver repeats hitbox transforms and contact scans

Files: `entity/TentacleSimulation.java`, `entity/hitbox/SegmentCollisionRig.java`.

Current constants are `SUBSTEPS = 4` and `SOLVER_ITERATIONS = 10`. Each entity tick performs:

- four integration passes;
- 40 distance-constraint passes and 40 bend-constraint passes;
- 12 calls to `resolveBlockContacts()` (three per substep);
- four calls to `resolveEntityContacts()` (one per substep).

Every `resolveBlockContacts()` call transforms all 42 model-derived OBB hitboxes, walks the cell ranges covered by those hitboxes and checks intersecting shapes using penetration/SAT tests. The per-tick block-shape cache avoids re-reading/re-building the same VoxelShape AABBs. It does not remove 12 repeated hitbox transformations, cell-range walks, bounds checks or SAT tests.

Each `resolveEntityContacts()` call also transforms 42 hitboxes and checks them against entity candidates in the encompassing bounds.

This is 12 × 42 = 504 hitbox transformations in the block-contact phase and 4 × 42 = 168 in the entity-contact phase per tentacle tick, before other transforms used by snapshots/rendering. These are loop counts derived from source, not CPU measurements.

Build #196's `solverMicros` can show whether the solver as a whole is expensive, but cannot distinguish integration, constraints, block contacts, entity contacts, cache hits/misses or SAT counts. The old combined log cannot isolate even the solver aggregate.

Do not lower solver iterations/substeps, remove collision geometry or disable contacts to improve a timing number before the expensive phase is identified. That would change physical behavior without a diagnosis.

### 3.6 Player collision Mixin work is outside the tentacle entity timer

File: `mixin/EntityPlayerCollisionMixin.java`.

The Player `collectColliders` hook and the tail of `Entity.move` both call `create_kraken$findTentacles()`. That helper adds all tracked tentacles in the Level regardless of distance, then merges nearby entity-query results.

The collider hook transforms 42 OBBs for each candidate tentacle and tests them against player movement bounds. The move-tail resolver can run up to four correction passes; each pass transforms all 42 hitboxes for every candidate and checks intersections/SAT, potentially calling `level.noCollision` for candidate corrections.

These operations are outside `TentacleEntity.tick()`, `brainMicros`, `solverMicros` and the Sable physics callback timer. The current two-arm log's sampled player SAT records report zero correction passes in sampled cases, so this is not proven to be the cause of the large spikes. It is a separate scaling path as tracked tentacle count grows.

## 4. What Build #196 proves

Build #196 changes:
- target-motion route invalidation is throttled to at most once every six entity ticks;
- a clear direct route can return before the expanded A* snapshot;
- blocked routes still use the existing full collision snapshot and A*;
- entity timing is split into `brainMicros` and `solverMicros`;
- normal `findPath()` calls taking at least 5 ms emit a pathfinding marker.

GitHub Actions run [47102701523](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47102701523) completed successfully and published artifact `15715894480`. The artifact ZIP digest matched GitHub's digest; ZIP integrity passed; modified sources in the Sources JAR matched the source commit; bytecode inspection confirmed the compiled changes.

This proves compile/package and source-to-artifact parity. It does not prove runtime TPS improvement, direct-route behavior in a live world, unchanged capture/flank behavior or collision correctness.

The available `main/latest.log` still has the legacy `simulationMicros` field, no split brain/solver timings and no Build #196 pathfinding marker. It is not a runtime acceptance log for Build #196.

## 5. Next diagnostic pass — no gameplay changes

The next build should be diagnostics-only. Do not alter AI cadence, movement, solver constants, hitbox dimensions, collision radius or collision response during that pass.

Required measurements:

1. **Perception:** time `findCandidates()` and current-target `findPerception()` separately. Count targets, rays attempted, vanilla ray hits/misses, Sable intersection queries, SubLevels visited, local block cells and VoxelShapes tested.
2. **Navigation:** time route planning separately from every `hasClearSegment()` validation. Label each `PathQuery.create()` caller. Record block volume/cells visited, collision shapes indexed, peer-arm hitboxes indexed, SubLevels found and SubLevel blocks/shapes visited. Record A* expansions and direct-route clear/blocked result.
3. **Capture planning/movement:** separately time `findBestEntityPath()`, `assessEntityOpenSpace()`, `findClearThrowStroke()`, `hasEntityClearSegment()` and `isCapturedMoveClear()`, including query volume and search counts.
4. **Solver:** separately time integration, distance constraints, bend constraints, all 12 block-contact passes and all four entity-contact passes. Aggregate hitbox transforms, cells visited, cache hits/misses, shape AABB candidates and SAT tests. Emit aggregate records, not one log per OBB/iteration.
5. **Player collision hooks:** time `collectColliders` and the `Entity.move` tail. Record candidate tentacle count, hitboxes transformed/tested, SAT contacts and correction passes.

Use bounded logging (for example, aggregate in a per-tick accumulator, emit every 20 ticks and immediately when a phase exceeds a threshold). Do not flood logs from every ray or OBB.

Repeat the same two-arm chase case and compare phase timings. Include a separate ship/SubLevel case because the supplied run reports no intersecting SubLevels in sampled physics callbacks. Only after a phase is measured as expensive should its algorithm be changed.

## 6. Acceptance boundary

Until the diagnostic build runs in Minecraft and its logs are reviewed:

- Build #196 remains CI/build verified only.
- Chase performance remains unresolved.
- Runtime collision/capture/flank acceptance remains pending.
- No claim is made that pathfinding alone caused the large spikes.
- No physics or AI behavior change is approved based on this audit alone.
