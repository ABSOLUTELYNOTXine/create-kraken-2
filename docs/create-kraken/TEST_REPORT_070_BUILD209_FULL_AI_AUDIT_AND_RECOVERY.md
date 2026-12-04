# TEST_REPORT_070 — Build #209 full AI audit, target-loss recovery and bounded perception

Date: 2026-12-04  
Branch: `rebuild/build104-foundation`  
Audit baseline: `b56b92231702b6c14e27c0cfc93af95b0f18c69a`  
Previous runtime-rejected build: Build #208

## 1. Scope and verdict

This pass audits the current AI path from target perception and team assignment through pursuit navigation, route recovery, capture coordination and return to idle. It corrects confirmed source defects and two repeated/unbounded workloads without replacing the articulated tentacle physics.

**Source changes are a test candidate. Runtime acceptance is pending.** CI can verify compilation; only the owner can verify visible behavior in Minecraft.

## 2. Confirmed target-loss state defect and correction

Before this pass, several independent callers could clear the target:
- invalid/dead/removed/spectator target handling in `TentacleBrain`;
- observation-memory expiry;
- `KrakenMind` clearing a stale, cooling-down or no-longer-eligible assignment;
- a different tentacle claiming the same target;
- capture completion after throw or abort.

The paths were inconsistent. Some cleared the target and entered `SEARCHING` directly. In the brain's own invalid-target path, target clearing reset remembered target fields before `beginRetreat()`; its short-trail fallback then saw a null target and failed. The old no-target behavior relied only on passive spring restoration and did not define a neutral tip destination.

The common transition now:
1. Marks recovery pending whenever a non-null assigned target is cleared.
2. If at least two ingress samples exist, follows the existing trail in reverse using the physical chain.
3. If the trail has fewer than two samples, enters explicit `RETURNING` instead of leaving the tip at its current location.
4. `RETURNING` routes the tip to the model-derived penultimate rest node using the existing asynchronous path request, route snapshot budgets, peer-arm obstacles, Sable obstacles, route validation and passage leases.
5. Holds the root orientation stable while the neutral goal is approached so the goal/sweep frame does not rotate underneath the route. Once the tip reaches the rest anchor tolerance, the brain enters `SEARCHING` and the existing idle spring resumes.
6. Capture completion and the peer-capture coordinator path use this same transition. All coordinator clears now pass the owning TentacleEntity into the brain: if a target dies or is removed during WRAPPING/LIFTING/HOLDING/EXTRACTING/WINDUP/THROWING/RECOVERING, the active capture is finalized, target restraint is released, and the pending extraction request is cancelled before neutral recovery begins.

The waypoint is the penultimate rest node rather than the exact tip: the pathfinder intentionally rejects goals beyond 96% of maximum chain reach, while the exact rest-tip anchor is almost at full chain extension. Stopping one segment short keeps the return route inside the existing reach safety margin; the final link is then restored by the unchanged idle springs.

The preferred reverse-ingress route is now checked against current world, peer-arm and Sable collision geometry every two ticks and immediately when advancing to the next waypoint. If a leg has become blocked, the chain stops applying the old waypoint and requests an asynchronous replacement to that waypoint, then rejoins the remaining ingress trail. The retry delay is applied after a failed result to avoid repeated submissions while a multi-tick snapshot is still building.

The articulated nodes remain moved only by the existing simulation/solver. There is no teleport, chain reset, hitbox bypass or reduced physical collision clearance.

## 3. Perception hot-path audit and correction

`findPerception()` evaluates four sensor positions against up to five target aim points, for a maximum of 20 rays per candidate. Build #198 reduced repeated Sable broadphase lookups to one query per perception evaluation, but `SubLevelSegmentQuery.isSegmentClear()` still reread block states, collision VoxelShapes and transformed the same block shapes for every candidate ray. It also sampled the live SubLevel pose independently for each ray.

The new per-evaluation query:
- freezes each candidate SubLevel pose and its world-space broadphase bounds once;
- caches each local SubLevel block's transformed collision shapes and reuses them across candidate rays;
- applies a shared 4,096 block-position / 1.5 ms budget for the entire perception evaluation;
- fails closed (the ray is not considered visible) if the query leaves its aggregate bounds or exceeds the budget.

The existing exact segment-versus-transformed-shape check remains the narrow phase. A query that exceeds its budget never assumes a clear line of sight. The query also caps total transformed collision AABBs at 16,384, so a pathological highly-compounded VoxelShape cannot evade the block-position/time budget.

## 4. Candidate-selection workload

Previously, `findCandidates()` collected every eligible nearby LivingEntity, sorted the full list by distance, then truncated it to 16. It now maintains only the nearest 16 while scanning and preserves the current target if it remains eligible. The more expensive perception stage therefore runs on a bounded candidate list. A single 1.5 ms deadline is shared across all candidate visibility evaluations for one tentacle's coordinator pass, and the current target is evaluated first. The per-evaluation Sable query also honors that outer deadline and fails closed if broadphase preparation consumes it. Completed RETURNING route failures now start their retry delay after the negative result arrives, rather than immediately resubmitting because a multi-tick snapshot took longer than the retry interval.

The broad `getEntitiesOfClass` query and initial eligibility filtering still visit every LivingEntity inside the shared team search AABB when at least one arm needs target selection. Arms in WRAPPING/LIFTING/HOLDING/EXTRACTING/WINDUP/THROWING/RECOVERING no longer perform candidate perception, and their roots no longer enlarge the shared query; if all arms are capture-active, the world entity query is skipped entirely. That cost remains proportional to entity density; no arbitrary world-entity cap was added that could discard a valid current target.

## 5. AI subsystem audit summary

| Subsystem | Static finding | Action/status |
|---|---|---|
| Target loss | Clear paths did not consistently initiate return; short-trail retreat could fail after memory reset; reverse trail could become stale as ships/peer arms move | Common pending recovery + explicit RETURNING; live leg validation and asynchronous blocked-leg replacement for RETREATING |
| Peer capture | Coordinator clear bypassed the normal loss transition | Routed through common clear path |
| Capture lifecycle | Coordinator could clear a dead/removed target before the local capture tick, leaving an extraction request uncancelled | Coordinator now calls the brain's tentacle-aware clear; active capture is finished/released and its EntityPathRequest is cancelled before return recovery |
| Neutral idle | SEARCHING only enabled passive springs; no explicit home goal | RETURNING to penultimate rest node, then SEARCHING/idle spring settles terminal link |
| Candidate selection | Full nearby list sorted before cap; each candidate had an independent visibility budget; current target could be sensed again by its local brain in the same tick | Bounded nearest-16 selection, current target first, one 1.5 ms group-of-candidates deadline, same-tick current-target perception cache |
| Passage coordination | A failed renewal deleted the tentacle's previous lease before checking the new route, potentially yielding its currently occupied corridor | Keep the last valid lease until a replacement passes conflict checks or the lease naturally expires |
| Visibility / Sable | Repeated shape reads/transforms per ray, no aggregate per-evaluation cap, live pose reread, unbounded AABB count per complex shape | Frozen pose/bounds, per-block cache, 4,096-cell / 16,384-shape / 1.5 ms shared fail-closed budget |
| Lift/throw clearance | 9 open-space probes and up to 81 throw-stroke candidates had no shared total loop deadline | One 1.5 ms deadline across snapshot creation and probes/candidates; unknown/expired assessments fail closed |
| A* / request executor | Async worker, queue limit, snapshot slicing and cancellation contract present; a request could complete after target/ship geometry or terminal orientation changed | Async contract unchanged; retarget a still-valid endpoint using a checked final leg, otherwise discard the old route; live-check the first edge using current orientation and collision geometry before applying it |
| Route clearance | World blocks, unloaded chunks, peer BODY OBBs and Sable geometry remain obstacles | Unchanged |
| Capture/extraction/throw | Separate complex state machine; no trace supplied for the other reported defects | Not retuned in this pass |
| XPBD chain / hitboxes | Four substeps, ten solver iterations and 42 model-derived parts | Unchanged |
| Client interpolation | Sequence-gated chain/root synchronization exists | Unchanged; requires owner motion test |
| Entity removal | Background navigation/extraction requests and passage leases could outlive a removed tentacle | Brain disposal cancels path requests, clears pending state and releases the passage lease on removal/untrack |
| Motion diagnostics | Aggregate entity/brain/solver timing did not expose root angular step or residual constraint error | Add low-rate root/node/link/bend metrics to the existing timing line; no force or solver changes |
| Player collision hooks | Tracked arms from the entire Level were merged into each player query; the 4-pass SAT resolver retransformed unchanged arm hitboxes every pass | Filter by conservative model/reach envelope; reuse each arm's transformed hitboxes across the four player-only correction passes |
| Team cadence / perception | Coordinator runs every two game ticks; target visibility updates each brain tick; capture-active arms still performed candidate sensing | Capture-active brains skip perception; shared search AABB excludes them and no entity query runs when all arms are in capture phases |
| Sable observation diagnostics | Periodic diagnostic probe collected every intersecting SubLevel and iterated every block-entity actor | Cap at 8 candidates, 4,096 actor entries per candidate and 1 ms aggregate probe; emit explicit truncated status |

## 6. Invariants preserved

- No synchronous A* on the server thread.
- One daemon worker and bounded queue of 16 with abort/retry; no caller-runs fallback.
- Async collision snapshot slices: 1,024 positions / 0.75 ms per entity tick.
- Inline path/capture query: 4,096 cells / 1.5 ms, fail closed.
- A* 0.5-block grid, 26 neighbors, 8-block margin, 4,096 expansions.
- Existing 96,000 world-cell, 16,384 shape and 512 peer BODY OBB limits.
- Live world/Sable reads remain on the server thread; worker remains CPU-only.
- Solver iterations, substeps, chain lengths, 42 hitboxes, collision sizes, reach and movement caps unchanged.
- Capture contact/hand-off, triangle closure, lift, extraction, windup, throw and release rules unchanged.

## 7. Required owner runtime matrix

1. Target loss with 0 ingress points.
2. Target loss with 1 ingress point.
3. Target loss with 2+ ingress points and reverse-trail return.
4. Target killed/removed, memory expiry and spectator invalidation.
5. Target captured by a different tentacle while this tentacle is pursuing.
6. Capture completion after a successful throw.
7. Capture abort during wrap, lift, extraction or windup.
8. A new target assigned while RETURNING; verify the return request is cancelled and pursuit starts cleanly.
9. Narrow/offset/blocked route to the neutral rest anchor; verify no chain or hitbox clipping.
10. A Sable ship in the perception envelope with multiple aim rays; verify line-of-sight correctness and that budget failure does not create recurring false target loss.
11. Two and four tentacles in a populated area; collect `brainMicros`, `solverMicros`, request latency, snapshot ticks and server MSPT.
12. Motion continuity during retreat, RETURNING, root reorientation and idle after arrival.

## 8. Remaining uncertainty

The owner reported jerking and additional severe defects, but no recording or phase-correlated logs were supplied to identify exactly when the discontinuity occurs. This pass removes the confirmed target-clear/recovery hole and the repeated unbounded Sable perception scan. It does not claim that every visual symptom has been reproduced or eliminated.

The entity timing record now includes brain state/target, root quaternion angular step, maximum node displacement per tick, maximum distance-constraint error and maximum bend-constraint error. If jerking remains, correlate those values with return waypoint/filter-goal changes and the receive interval on the client; this distinguishes a root-frame snap from solver stretch without changing physics. No single remaining cause is asserted without those measurements.

**Showcase readiness: NO until owner runtime testing passes.**


### Pursuit route freshness

The pursuit planner can spend multiple ticks building a collision snapshot before the CPU-only A* worker runs. The target and terminal orientation may change during that interval. A completed path is therefore not applied blindly:

- if the captured goal moved beyond the existing replan threshold, a direct final leg from the old endpoint to the current target is checked against fresh collision geometry; if clear, the current target is appended as a new last waypoint, preserving the previously validated path edge;
- if the current target cannot be reached from the old endpoint, the stale route is discarded and a new request starts from the current tip/target;
- before any returned path gives its first steering target to the simulation, that first edge is revalidated against current world, Sable, peer-arm and current terminal-orientation clearance.

Each local check retains the existing 4,096-cell / 1.5 ms fail-closed cap. This does not change A* budgets or physical movement.


## 9. Explicit remaining feature gap: autonomous ship hunting

The existing Sable collision path is physical contact only. It finds nearby live SubLevels for OBB contacts and applies forces at contact points, but it does not identify a physical ship as an AI target. TentacleBrain.TargetCandidate and the current capture manager are still LivingEntity-only. ShipObservationProbe is diagnostic telemetry, not a ship classifier or acquisition system.

This audit does not invent vessel classification weights or thresholds. SHIP_PERCEPTION_RESEARCH.md remains the evidence source for the next dedicated feature pass. The missing work includes immutable vessel observations, a grounded classifier using propulsion/buoyancy/hull features, stable ship target identity, intercept selection, and multi-arm physical restraint coordination. These are separate from the current LivingEntity capture prototype. The periodic ShipObservationProbe itself is now bounded as diagnostics only: at most eight candidate SubLevels, 4,096 actor entries per candidate, and a 1 ms aggregate deadline checked between Sable broadphase calls and actor entries; a single broadphase call cannot be interrupted. Truncation is explicitly logged. This does not reduce or change physical Sable contact resolution.

**Ship hunting status: NOT IMPLEMENTED.** Do not present physical Sable contact as ship hunting.
