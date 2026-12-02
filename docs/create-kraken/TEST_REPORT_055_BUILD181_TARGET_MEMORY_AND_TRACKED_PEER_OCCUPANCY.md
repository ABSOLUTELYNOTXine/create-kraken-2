# TEST_REPORT_055 — Build #181 target memory retention and tracked peer-chain path occupancy

**Status:** GitHub Actions compile/package SUCCESS; downloaded artifact and bytecode verified; Minecraft runtime acceptance pending.  
**Branch:** `rebuild/build104-foundation`  
**Base:** Build #180 commit `e9a7dac537e4b5f901d27a0a045c26700fbc1e74`.

## Why this increment exists

The Build #178 test log showed the coordinator assigning a primary `CAPTURE_TARGET`, then clearing it to `IDLE` while the target was temporarily absent from the current candidate list. The brain already retained recent observations, but KrakenMind did not consult that memory for primary assignments. The helper/FLANK path had memory retention; the primary path did not.

Build #179 added peer-tentacle OBB obstacles and two-tick route revalidation, but its peer discovery used `Level.getEntitiesOfClass(TentacleEntity.class, localBounds)`. That broadphase tests the root entity AABB. A flexible tentacle's distal BODY OBBs can enter a narrow passage while its root AABB remains outside the local query bounds, so the route query could miss the actual obstruction.

## Build #181 changes

### Primary target retention during temporary occlusion

- If the current primary target is still alive and assigned, but is absent from the current visible candidate list, KrakenMind now retains it while `brain.hasTargetMemory(gameTime)` is true.
- The target remains reserved to that primary arm and continues to be available to the FLANK assignment.
- This uses the brain's last observations and existing bounded prediction. It does not read the hidden current target position as new knowledge.
- The existing 100-tick target-memory expiry remains the upper bound. After memory expires, the primary assignment can be cleared/reassigned normally.
- Build #180's 60-tick extraction-failure cooldown remains in force.

### Full tracked peer-chain occupancy

- PathQuery now enumerates loaded/tracked tentacles through `TentaclePhysicsHandler.getTracked(level)`.
- It excludes the current arm and removed/dead arms.
- It indexes the other arms' actual BODY OBBs for segments 3–9 when their clearance-expanded bounds intersect the local query bounds.
- The existing 512 dynamic-shape cap remains in force.
- The existing two-tick cached-path revalidation now checks against these actual peer OBBs. When one arm moves into a passage, a cached path of the second arm should invalidate and enter the existing blocked/retry behavior.
- Separate openings remain independently routable. No unconditional global FIFO is introduced.

The scan iterates the tracked set, but expensive OBB tests remain spatially culled to the local path-query bounds and capped. This is a bounded local geometry check, not a world-wide block scan. No chunk is force-loaded.

## Runtime acceptance matrix

1. Player remains visible, then crosses behind a wall for less than 100 ticks: primary assignment must remain stable and pursuit must use the last observed anchor rather than hidden current coordinates.
2. Occlusion lasts beyond the 100-tick memory: assignment may expire; no permanent tracking through walls.
3. Two arms approach one narrow opening: the first enters; the second must stop/replan while the first arm's distal OBBs occupy the opening, then proceed after it clears.
4. Two separate openings: both arms should make progress independently.
5. Root AABB outside query bounds while distal chain crosses a route: the crossing OBB must still block the second arm.
6. Moving/rotated Sable SubLevel: repeat single- and dual-opening tests while the ship moves and rotates.
7. Re-run open-ground capture, enclosed extraction, Player and Mob lift to 75% of the main AABB, throw/release, and post-throw recovery.
8. Profile 2, 4 and intended final arm count during route planning and two-arm congestion. Record average and worst server tick cost.
9. Confirm Build #180's retry cap and 60-tick target cooldown still prevent repeated failed captures and permanent passenger locks.

## What this does not prove

CI compile/package and bytecode inspection do not establish in-game navigation quality. The geometric right-of-way model depends on up-to-date physics snapshots; it is not a centralized aperture reservation queue. Runtime tests remain mandatory, especially for long chains whose root is far from the opening.


## Build #181 CI and artifact verification

Source commit: `ef364e0d4cedae0ecfa83639ce0511b9b2015851`.

GitHub Actions compile/package: **SUCCESS**, run [46923211947](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46923211947), artifact ID `15631056106`.

Artifact ZIP SHA-256: `98f0b7fa78b429365d0ba4139b6c5b5b8590d3fa94b017bbe3b52d9228bd5f68` (matches the GitHub artifact digest).

Mod JAR SHA-256: `c10525936a4d9e30a587976af5290d5e68fecf9b8dd21318520daae33f29e9c6`.

Sources JAR SHA-256: `73bbfa1727a286c62cb05a87345ace5b95cc027d1696db976863893263fb3cf1`.

Artifact ZIP contains both Mod and Sources JARs. The source archive contains the primary-target recent-memory retention condition and `TentaclePhysicsHandler.getTracked(level)` peer enumeration. Compiled bytecode confirms calls to `TentacleBrain.hasTargetMemory` on the primary-retention branch and `TentaclePhysicsHandler.getTracked` during PathQuery peer indexing. Build #180 retry/cooldown limits and Build #179 75% AABB lift constants also remain in the Build #181 bytecode.

This verifies compilation, packaging and the expected code in the delivered artifact. It does not prove the in-game choreography. Runtime acceptance remains pending.
