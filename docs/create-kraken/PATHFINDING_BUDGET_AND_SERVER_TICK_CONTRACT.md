# Pathfinding Budget and Server-Tick Contract

**Status: mandatory architecture contract.** Read this document before changing `TentaclePathfinder`, `PathQuery`, `PathCollisionSnapshot`, route validation, retreat planning, capture/extraction planning, or any caller that reads world/Sable collision geometry.

This contract exists because Builds #175–#198 accumulated a real regression: direct-route checks and full A* planning could repeatedly build large collision snapshots synchronously on the Minecraft server thread. The 2026-12-03 Build #198 runtime log contained 78 slow path requests, 76 of them `NO_PATH`, with a maximum measured path-search duration of approximately 460.7 ms. The new design prevents one request from monopolizing a server tick; it does not claim that every path will be found or that runtime TPS is already accepted.

## Non-negotiable rules

1. **Never run A* on the logical server thread.** The only route-planning entry points are the request APIs:
   - `TentaclePathfinder.beginPathRequest(...)`
   - `TentaclePathfinder.beginBestEntityPathRequest(...)`

   They return cancellable requests. Brain code advances them over successive entity ticks and reads the result only after completion. Do not reintroduce synchronous `findPath()` / `findBestEntityPath()` wrappers.

2. **Only the server thread may read live Minecraft or Sable world state.** `PathQueryBuilder` and `PathCollisionSnapshotBuilder` read Level block states, VoxelShapes, peer-arm collision snapshots and Sable SubLevel plots in bounded tick slices. The background worker receives only the completed collision snapshot and performs CPU-only geometry/A* work. It must never dereference `Level`, `Entity`, `ServerSubLevel`, `TentacleEntity`, or call Sable/world APIs.

3. **Build one full collision snapshot for one blocked A* request.** The bounded narrow direct-corridor preflight may return immediately when clear. When blocked, create one full search snapshot and reuse that exact `PathQuery` for the direct test, A* edges, and path smoothing. Do not build a second full snapshot after A* begins, and do not discard a full-volume snapshot merely to test a direct segment.

4. **Do not make the worker executor unbounded or caller-runs.** The current executor is one daemon worker with a queue capacity of 16 and `AbortPolicy`. If the queue is full, keep the request pending and retry submission on a later tick. Never use `CallerRunsPolicy`, an unbounded queue, or a new thread per tentacle/request.

5. **Cancel stale work.** Target changes, navigation reset, entry into wrapping/capture, retreat replacement, extraction retry, and capture completion must cancel the previous request. Cancelled workers must observe interruption and stop; a completed result from an obsolete request must never be applied.

6. **Fail closed when a bounded local query cannot finish.** A local route/capture/throw clearance query must return blocked/unknown when its bounded snapshot is incomplete or exceeds a cap. It must not silently assume clear, force-load chunks, or continue with a partial collision index.

7. **Keep Sable geometry temporally coherent.** Copy each candidate SubLevel's `Pose3dc` into a `Pose3d` when the snapshot request begins. All plot blocks scanned over later ticks must be transformed with that frozen pose. Do not sample a moving ship's `logicalPose()` independently for each slice.

8. **Transfer completed indexes by ownership, then never mutate them.** Once the builder hands its maps to `PathQuery` / `PathCollisionSnapshot`, no code may add, remove or replace entries. The worker may read them only. Do not add a final full-map copy on the server thread; that would create a new unbudgeted spike.

## Current numeric limits

These values are deliberate safeguards and are not permission to reduce physical clearances or route quality:

| Limit | Current value | Purpose |
|---|---:|---|
| A* grid step | 0.5 block | Route resolution |
| A* neighbors | 26 | Full 3D movement |
| A* search margin | 8 blocks | Preserve the Build #177 detour envelope |
| A* maximum expansions | 4,096 | Bound search work |
| Full world query volume | 96,000 block cells | Bound snapshot size |
| World collision shapes | 16,384 | Bound indexed geometry |
| Peer BODY OBBs | 512 | Bound dynamic peer geometry |
| Inline local query | 4,096 cells / 1.5 ms | Route/capture/throw checks; fail closed when unfinished |
| Async snapshot slice | 1,024 block positions / 0.75 ms per request per entity tick | Bound main-thread world reads |
| Sable snapshot inline fallback | 4,096 cells / 1.5 ms | Prevent legacy snapshot calls from becoming unbounded |

Maximum chain reach remains the existing model-derived limit. Do not tune the search by shrinking the collision clearance, ignoring peer arms, ignoring Sable plots, skipping unloaded-chunk obstacles, or reducing the aperture geometry. If a legitimate passage becomes unavailable, investigate the actual swept cross-section and snapshot bounds; do not conceal a geometry problem with a smaller radius.

## Required diagnostics

For every async route request, keep these quantities distinguishable:

- request wall-clock latency (`requestElapsedMicros`), which includes intentional multi-tick snapshot slicing and executor queue delay;
- per-request snapshot work (`snapshotCells`, `snapshotTicks`);
- background A* CPU time (`workerMicros`);
- A* expansions and edge checks;
- direct-route result, waypoint count and final result.

**Do not treat request latency as one server-tick stall.** Use `brainMicros`, per-tick snapshot-slice timing and server `Can't keep up` records to assess server impact. Keep logs aggregated; do not log every block, ray, OBB or A* neighbor.

Every new call to `PathQuery.create()`, `beginPathCollisionSnapshot()`, or a path request API must be named in the audit/report and must have an explicit time/cell budget. A new caller is not exempt just because it is used only during capture or only every few ticks.

## Acceptance gate for future changes

A code/CI build is not runtime acceptance. Before marking a pathfinding change accepted in Minecraft, repeat and record:

1. unobstructed pursuit (direct-route fast path);
2. blocked pursuit with lateral and vertical detours;
3. narrow, offset and rotated openings;
4. moving/rotating Sable SubLevel hulls, including real openings;
5. two, four and intended final tentacle count;
6. retreat after target loss;
7. target capture, lift, extraction, wind-up and throw corridor checks;
8. no route through world blocks, peer-arm BODY OBBs, unloaded chunks or SubLevel hulls;
9. no recurring multi-tick stalls and no long server-thread snapshot/A* work.

Compare `brainMicros`, `solverMicros`, `requestElapsedMicros`, `workerMicros`, snapshot cells/ticks, A* expansions, server MSPT/TPS and `Can't keep up` warnings. Keep physics iteration counts, hitbox dimensions, collision response and movement tuning unchanged unless their own measurements show a separate problem.

## Historical regression chain

- Build #175: initial A* caps (512 expansions, 4-block margin, 24,000 cells) were rejected in the owner's runtime test because route coordination and through-hole navigation were insufficient.
- Build #177: expanded to 4,096 expansions, 8-block margin and 96,000 cells to restore viable 3D detours. These larger limits must remain bounded, not reverted blindly.
- Build #196: added a direct-corridor fast path but could build a narrow snapshot and then a second full snapshot on blocked routes.
- Build #198: perception/contact hot paths were optimized, but `TentaclePathfinder` itself was unchanged. Runtime chase stalls remained.
- Build #202: moved route planning to cancellable requests, sliced live-world snapshot creation across ticks, moved pure A* to a bounded worker, preserved the 3D search envelope, froze Sable poses per snapshot and corrected the local route-check snapshot bounds. CI/artifact verification passed; runtime acceptance remains pending. See `TEST_REPORT_064_ASYNC_BOUNDED_CHASE_PATHFINDING.md`.

This contract is authoritative over older informal notes that recommend synchronous route searches or older numeric search limits. Update this document whenever the implementation's budgets or threading model change.


## Route-grid anchoring and directional terminal sweep

The 0.5-block A* spacing is retained, but its lattice is anchored to world coordinates at exact multiples of 0.5 block. This places block centers (n + 0.5) directly on the search lattice instead of offsetting every node by 0.25 block. Start positions snap to the nearest lattice node; search bounds use ceil/floor so only lattice points inside the configured world-space bounds are considered. The search cost and heuristic are both measured in world-space distances.

The terminal cross-section is no longer evaluated with one clearance vector derived from the straight line between the initial tip position and final target. A server-thread snapshot of the model-derived terminal orientation and cross-section is transferred as immutable values to the path worker. Each candidate A* edge and each smoothed segment projects that cross-section along its own travel direction. The broadphase snapshot still uses the circumscribed maximum radius, so tighter narrow-phase checks cannot omit a possible obstacle. Directed edge keys prevent a forward clearance result from being reused for the reverse direction.

These changes do not alter the XPBD chain, physical hitboxes, root/segment movement, retreat or wall re-approach states, capture sequence, solver iterations, reach, 3D neighbor count, expansion limit, or any snapshot/executor budget. The grid step remains 0.5 block, search margin remains 8 blocks, and A* remains capped at 4,096 expansions.
