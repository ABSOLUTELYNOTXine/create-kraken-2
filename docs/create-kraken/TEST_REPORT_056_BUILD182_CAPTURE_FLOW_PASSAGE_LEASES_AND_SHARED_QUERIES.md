# TEST_REPORT_056 — Build #182 capture flow, passage yielding and shared route snapshots

**Status:** GitHub Actions compile/package SUCCESS; downloaded artifact and source parity verified; Minecraft runtime acceptance pending.  
**Branch:** `rebuild/build104-foundation`  
**Base:** Build #181 source commit `ef364e0d4cedae0ecfa83639ce0511b9b2015851`  
**Source commit:** `9d33e8d4ebaafc6bce1d1de9638a374e23295245`

## Evidence from Build #178 logs

The supplied Build #178 `latest.log` shows repeated `NO_SAFE_ROUTE` extraction failures followed by `RELEASE_WITHOUT_THROW`. The target is subsequently reacquired, producing a capture/reject/reacquire loop. The paired `debug.log` has no Create: Kraken exception explaining these route failures.

The same session's Sable probe reports `uniqueSubLevels=0` and no queried SubLevel collision geometry. It therefore does not validate extraction through a live, rotated or moving Sable hull. This remains an explicit test gap.

## Build #182 source changes

### Capture and extraction

- Retained the Build #179/180/181 phase order: close the capture triangle, assess the complete target AABB, skip extraction when the target is already in open space, otherwise extract the complete target AABB, then lift and validate a throw stroke.
- Retained the 75% lift target, measured from the bottom of the main `TentacleEntity` AABB. The target height remains reach-clamped against the proximal chain and its safety factor.
- Increased the allowed target-position movement cap during LIFTING from the default `0.65` to `1.0`; the actual motion remains constrained by the attachment target, reach limit, triangle closure and lift deadline.
- Reduced only the additional destination-space margin from 1.5 blocks per horizontal side to 0.20 blocks (and 0.15 vertical). The entire target AABB is still used for exit-space and route clearance. This is not permission to move a body through a smaller aperture.
- Reduced blocked-route retry from 10 to 6 ticks.
- Added `SPACE_PROBES` telemetry: number of clear horizontal sweeps (out of eight), upward sweep result, whether the collision snapshot was available, and the resulting OPEN/EXTRACT decision.

### Pathfinding cost

- Added a shared extraction planner that builds one local collision snapshot covering the bounded candidate-exit region.
- The same snapshot is reused for candidate destination checks and up to four full-body A* route searches; it avoids rebuilding block, Sable and tracked peer-chain collision geometry for each destination.
- The ordinary pathfinder still builds its own local snapshot for a separate navigation request. Cached routes continue to be revalidated against current geometry.
- Existing A* node/shape/query caps are retained. The new shared query does not force-load chunks and does not turn the route search into a world-wide scan.

### Teamwork and right-of-way

- Added owner-group passage leases over the final four waypoints of a route, with 12-tick expiry and 0.65-block corridor inflation.
- A second arm with an overlapping reserved approach keeps its cached route and waits; it does not repeatedly run A* while the route reservation is occupied. The lease is refreshed as the arm advances, and is released on capture, retreat, route completion or invalidation.
- Existing tracked peer BODY OBB checks remain authoritative for physical occupancy. Reservations communicate intent before the first arm's distal segments physically reach the aperture; they do not replace real collision checks.
- When the primary has captured the target, the FLANK helper drops its target assignment. Its existing retreat logic then uses its recorded ingress trail to withdraw instead of camping beside the capture and obstructing extraction.

## Limits and non-claims

- Source commit only. No successful Build #182 GitHub Actions run or compiled artifact is recorded in this report.
- No Minecraft runtime result is claimed.
- The corridor lease is a local owner-group right-of-way rule, not a global navigation solver or guaranteed FIFO queue. It requires testing with same-aperture and separate-aperture layouts.
- Build #178's Sable probes did not exercise SubLevel geometry; current Build #182 must be tested with an actually loaded, moved and rotated Sable SubLevel.
- A* has a bounded search budget. In an extremely cluttered layout it may reject a route; it must not silently clip the target through the obstruction.

## Runtime acceptance matrix

1. Open ground: capture, close triangle, skip extraction, lift the target to 75% of the main tentacle AABB, then throw and release.
2. Enclosed room with one fitting opening: extract the full player AABB, exit into genuinely open space, lift to 75%, then throw.
3. Repeat with a larger mob AABB and a narrower opening; it must reject a physically undersized opening.
4. One narrow opening and two tentacles: first arm reserves/enters; second arm logs `WAITING_FOR_PASSAGE`, remains outside, then proceeds after the lane is clear.
5. Two separate openings: both arms can make progress without a false shared reservation.
6. Primary capture while helper is flanking: helper reverses along its ingress trail and clears the primary's extraction corridor.
7. Target briefly occluded: primary uses only its finite recent observation memory. After memory expires, it must not track hidden current coordinates.
8. Repeat the opening test inside a loaded, moving and rotated Sable SubLevel; verify SubLevel queries report non-zero geometry.
9. Repeat on floor, ceiling, wall and diagonal openings. Confirm orientation-aware body clearance and no false collision from tangential floor contact.
10. Profile 2, 4 and intended final arm count during repeated extraction searches and passage contention. Record mean and worst server tick time.
11. Confirm failure still releases the passenger after bounded retries and does not cause an immediate reacquire loop.

**Acceptance rule:** Build #182 is not YouTube-ready until these runtime cases pass and the actual build artifact is compiled and inspected.


## Build #182 CI and artifact verification

Build #182 final source commit: `9d33e8d4ebaafc6bce1d1de9638a374e23295245`. GitHub Actions compile/package: **SUCCESS**, run [46924718580](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46924718580), artifact ID `15630918075`. Artifact ZIP SHA-256: `37ed852353dd6c4e319b2ca18273bd3963a7a6e1493f09d624a9e83da7ebcb11` (matches GitHub digest). Mod JAR SHA-256: `ce7e5d64d9dff70a1d09d1ee455fd9a5538f42751f534f2df6d70c196e2f7884`. Sources JAR SHA-256: `4e4583329f039a6408a74e00aba7245cf438a55296539b3289de997c7c867498`. ZIP integrity test passed. All 11 critical source files in Sources JAR were compared against the GitHub tree blob SHA and matched. Build/artifact verification does not establish runtime acceptance.


## Deep static audit

See [TEST_REPORT_057_BUILD182_DEEP_STATIC_AUDIT.md](TEST_REPORT_057_BUILD182_DEEP_STATIC_AUDIT.md). The audit found a P0 mismatch in the 75% lift calculation and P1 stale-geometry, directional edge-cache, full-chain navigation and perception-budget risks. These are not closed by the Build #182 movement-cap and shared-snapshot changes.
