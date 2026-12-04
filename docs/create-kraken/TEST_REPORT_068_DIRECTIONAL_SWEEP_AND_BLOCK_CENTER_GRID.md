# TEST_REPORT_068 — Directional sweep clearance and block-center route grid

Date: 2026-12-03  
Branch: `rebuild/build104-foundation`

## 1. Owner direction

The owner rejected the Build #207 wall re-approach maneuver in the Minecraft runtime and clarified the next action: do not remove or replace the physical tentacle system; improve the path calculation itself.

This change is intentionally limited to `entity/ai/TentaclePathfinder.java`.

## 2. Path calculation corrections

### 2.1 Align the 0.5-block grid with Minecraft block geometry

The previous grid converted a coordinate to `floor(position / 0.5)` and placed the node at `(index + 0.5) * 0.5`. That produced lattice coordinates 0.25, 0.75, 1.25, 1.75, and so on. A standard block center at n + 0.5 therefore fell between four grid columns rather than on a node.

The grid now maps positions to the nearest 0.5-block lattice coordinate and maps nodes back to `index * 0.5`. This includes block centers exactly. The step size remains 0.5 block; bounds are converted with ceil/floor to avoid creating nodes outside the bounded search volume. The heuristic now uses Euclidean world-space distance, consistent with the node positions and the actual edge cost.

### 2.2 Calculate terminal cross-section clearance per movement edge

The previous pathfinder derived one directional clearance from the initial start-to-goal vector and reused it for all candidate edges and smoothing segments. That was not accurate when A* routed laterally or vertically around a wall.

The path request now captures the model-derived terminal cross-section and its current orientation on the server thread as immutable vectors. For each candidate movement edge, the worker aligns the saved longitudinal axis with that edge's actual travel direction and projects the cross-section into world-axis clearance. Path smoothing performs the same direction-specific check for each proposed segment.

The collision snapshot and spatial indexes are still built with the circumscribed maximum cross-section radius. This preserves broadphase coverage for all possible directions, while the actual edge checks use the tighter oriented projection. Edge cache keys are now directional, so checking A→B cannot incorrectly stand in for B→A.

### 2.3 Keep the planner bounded

Unchanged:
- 0.5-block grid spacing and 26 movement neighbors;
- 8-block search margin and 4,096 expansion cap;
- 96,000 world-cell and 16,384 world-shape limits;
- one asynchronous worker and queue capacity 16;
- server-thread snapshot slices of 1,024 positions / 0.75 ms per request per entity tick;
- inline query limit of 4,096 cells / 1.5 ms, fail-closed;
- unloaded chunks, peer tentacles and Sable collision geometry remain obstacles.

## 3. Physical systems deliberately left untouched

No changes were made to:
- XPBD integration, solver iterations, compliance or contact resolution;
- chain nodes, segment lengths, root movement, movement caps or model hitbox dimensions;
- wall retreat / re-approach behavior added in the preceding change;
- capture on segments 9, 8 and 7, target hand-off 9→8→7 / 8→7, or the triangle closure gate;
- capture, lift, extraction, wind-up, throw or release logic.

The pathfinder still plans the terminal tip's swept cross-section through collision geometry. This is not a full configuration-space search over every articulated chain segment; actual chain motion and collision response remain the responsibility of the existing physical simulation.

## 4. Verification boundary

Source-level checks confirm that the pathfinder uses block-center-aligned nodes, world-space heuristic distance, direction-specific edge and smoothing clearance, and directed edge-cache keys. The existing worker, queue, snapshot and expansion budgets are unchanged.

GitHub Actions compile/package result and artifact verification will be appended after the workflow run completes. This report does not claim Minecraft runtime acceptance. The owner must test straight, offset, cornered and rotated apertures, too-small-hole rejection, moving Sable SubLevels, peer-arm obstacles, and fresh tick/pathfinding timings with the same number of tentacles.
 

## 5. Build #208 compile/package and artifact verification

Source commit: `aaf79cbe10d7def172199a5011a2945cd424c6fb`  
GitHub Actions Build #208: **SUCCESS**, run [47155498056](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47155498056).  
Runner: `windows-2022`, Temurin Java 21.  
Artifact ID: `15749324290`.

Artifact checks:
- ZIP size: 287,639 bytes; SHA-256: `38e33e1824c07f465ce20c191233a5126582bb100f038dec4637624a15df5d85`; matches the artifact digest reported by GitHub; ZIP integrity passed.
- Mod JAR: `create_kraken-neoforge-1.21.1-1.3.3.jar`, 213,243 bytes; SHA-256: `685a0ad05db517975996654730b89ebfd0d8f7bf8318cd86b5e6d95ef1f261a8`; JAR integrity passed.
- Sources JAR: `create_kraken-neoforge-1.21.1-1.3.3-sources.jar`, 91,860 bytes; SHA-256: `b59070b49d94cd39ba7380ace5ea0be0ca1f2804fbfd1019f452797b80ba1bf8`; JAR integrity passed.
- `TentaclePathfinder.java` in the Sources JAR, after normalizing Windows CRLF to LF, has Git blob SHA-1 `0ca9fcaee0a24099fee8e4839104366fc2ef8d92`, exactly matching the source blob in commit `aaf79cbe10d7def172199a5011a2945cd424c6fb`.

Bytecode inspection confirms the compiled `SweepProfile`, per-segment `clearance` and `maximumClearance`, `nearestGrid`, `ceilGrid`, and the updated `computePathInQuery` signature. The compiled constants remain: grid step 0.5, 26 neighbors, 8-block search margin, 4,096 expansions, 96,000 world cells, 16,384 world shapes, 512 peer BODY OBBs, 4,096-cell/1.5 ms inline cap, and 1,024-position/0.75 ms async slice.

**Verification boundary:** this confirms CI build/package and artifact-to-source parity only. It does not confirm passage selection, chain feeding, runtime collision correctness, or post-change TPS/MSPT in Minecraft. Owner runtime acceptance remains pending.


## 6. Owner runtime rejection — Build #208

The owner tested Build #208 in Minecraft and rejected the result as unusable. The reported behavior is:
- after the target is lost, the tentacle does not return to its idle/rest pose;
- its movement is visibly jerky;
- additional severe behavior/visual defects were reported but have not yet been individually described.

The successful Build #208 compile, ZIP/JAR integrity checks and Sources-JAR-to-Git parity above remain valid build facts only. They must not be presented as gameplay success. **Build #208 is runtime-rejected; showcase readiness is NO.**

### Source audit notes for the next recovery pass

The implementation does not have a `State.IDLE`; its no-target state is named `SEARCHING`. `shouldRestoreIdlePose()` enables the simulation's idle-restoration flag only when `state == SEARCHING && target == null`. `TentacleSimulation` ramps this flag over 36 ticks and applies a spring-like muscle pull toward its stored rest nodes plus procedural idle motion. This is not an explicit route/goal for the tip to return to a neutral anchor.

There is also a concrete fall-through in target-loss recovery:
1. `desiredTipPosition()` clears an invalid/lost target before calling `beginRetreat()`.
2. When `ingressTrail.size() < 2`, `beginRetreat()` clears that trail and then checks `this.target == null || !hasRecentTargetMemory(...)`.
3. Because the target was already cleared, this condition is true and the method returns `false`.
4. The caller enters `SEARCHING` and returns the current tip position. No reverse-ingress waypoint or explicit home-return goal is produced for this case.

When at least two ingress points exist, the code can reverse the stored trail, but the owner reports that the overall target-loss-to-idle behavior is still not acceptable. The underfilled-trail case is a confirmed source-level defect, not a proven explanation for every runtime symptom.

The cause of the reported jerky motion is not established by the supplied observation alone. It must be investigated separately across return-goal continuity, idle-restoration forces, root rebasing, solver contacts and client synchronization. Do not disguise the symptom by adding more A* search budget or changing hitbox/physics dimensions.

**Next development priority:** repair target-loss recovery and deterministic return to neutral idle, then remove the visible jerk. Do not continue tuning aperture pathfinding until this baseline behavior is stable. No Java code was changed as part of this runtime-rejection record.
