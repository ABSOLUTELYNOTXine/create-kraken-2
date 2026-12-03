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
