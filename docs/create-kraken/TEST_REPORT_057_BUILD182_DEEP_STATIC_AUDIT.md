# TEST_REPORT_057 — Build #182 deep static audit

**Status:** completed static audit; Build #182 compile/package and artifact verification passed; Minecraft runtime acceptance pending.  
**Branch:** `rebuild/build104-foundation`  
**Audited source:** Build #182 commit `9d33e8d4ebaafc6bce1d1de9638a374e23295245`  
**Audit documentation base:** `1a311008f292f66bbbda4c676045b72f8d20576a`

## Build and artifact integrity

GitHub Actions compile/package: **SUCCESS**, run [46924718580](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46924718580), artifact ID `15630918075`.

- Artifact ZIP SHA-256: `37ed852353dd6c4e319b2ca18273bd3963a7a6e1493f09d624a9e83da7ebcb11`; this matches GitHub's artifact digest.
- Mod JAR SHA-256: `ce7e5d64d9dff70a1d09d1ee455fd9a5538f42751f534f2df6d70c196e2f7884`.
- Sources JAR SHA-256: `4e4583329f039a6408a74e00aba7245cf438a55296539b3289de997c7c867498`.
- ZIP integrity test passed; both JARs extracted successfully.
- Eleven critical source files in the Sources JAR were hashed as Git blobs and matched their exact source-commit blob SHA: TentacleCaptureManager, TentacleEntity, TentaclePhysicsHandler, TentacleSimulation, TentacleBrain, TentaclePathfinder, KrakenMind, SegmentCollisionRig and the three capture/collision mixins.

This proves Build #182 is compiled and the delivered artifact corresponds to the reviewed source. It does not prove its behavior in Minecraft.

## Blocking finding

### P0 — the implemented 75% lift target is mathematically unreachable at normal ground-level capture positions

The requested feet height is `rootAabb.minY + rootAabb.height * 0.75`. But `calculateLiftTargetFeetY` caps it to a vertical reach based on only the first seven links and multiplies that reach by `PRE_WRAP_REACH_SAFETY_FACTOR = 0.95`.

For the registered large tentacle:
- Entity AABB height: 20.0 blocks; requested lift: 15.0 blocks.
- The first seven rest links total 378.3515 model pixels after accounting for their small X offsets; at scale 0.634 their total rest length is approximately 14.9922 blocks.
- The 0.95 safety factor reduces maximum vertical reach to approximately 14.2426 blocks, even with zero horizontal offset.
- The shortfall is approximately 0.7574 blocks, larger than the `heightReached` tolerance of 0.45 blocks.

For the small tentacle:
- Entity AABB height: 15.8 blocks; requested lift: 11.85 blocks.
- The first seven rest links total approximately 11.8235 blocks.
- The same 0.95 factor reduces maximum vertical reach to approximately 11.2323 blocks.
- The shortfall is approximately 0.6177 blocks, again larger than the 0.45 tolerance.

Horizontal distance makes the cap lower still because the formula uses `sqrt(safeReach² - horizontalDistance²)`. Consequently, a ground-level target directly below the tentacle cannot satisfy the 75% threshold under this formula. The LIFTING state waits up to 48 ticks and then aborts with `LIFT_HEIGHT_NOT_REACHED`, releasing without a throw.

Build #182 increased the movement cap to 1.0 but did not change this reach calculation. This is a deterministic calculation defect, not a runtime-only suspicion. It blocks the requested capture/lift/throw showcase until the geometry is redesigned. Simply deleting the 0.95 factor would still leave little or no horizontal reach margin; the correct solution must reconcile the support-node geometry, proximal-chain length, target's horizontal offset and the required 75% feet height.

## High-priority weaknesses

### P1 — extraction paths are not revalidated while the captured target follows them

`beginExtraction` builds the route from a local collision snapshot. During `tickExtraction`, the target is moved waypoint-to-waypoint, progress is tracked, and the final destination is checked for open space. The remaining segment from the actual target position to the next waypoint is not rechecked against live block/SubLevel geometry.

If a Sable SubLevel moves or rotates after planning, or a block changes, the stored world-space path can become stale while the full target AABB continues along it. This is especially risky for Player capture because a Player is moved as a passenger anchor rather than through the ordinary Mob collision-resolved movement path. Revalidate the next full-AABB segment every one or two ticks against a fresh/current collision snapshot; on failure, stop movement and boundedly replan.

### P1 — the throw stroke is selected once and becomes stale during windup

`beginWindup` selects a clear stroke from the current collision snapshot. WINDUP then lasts eight ticks, followed by THROWING. During that interval, no fresh hull/peer-arm check confirms the back-swing and release corridor remain clear. A moving or rotating ship, or another arm entering the swing sector, can invalidate the chosen stroke. Recheck before each windup/throw movement step and abort/reselect if the sector closes.

### P2 — terminal orientation clearance does not bound the complete turning sweep

`tipSweepClearance` predicts the terminal segment orientation from the root quaternion and the current route-edge direction. It checks the resulting oriented cross-section along that edge, but it does not conservatively include the rotational volume between the segment's actual current orientation and the predicted travel orientation. When the tip turns sharply at an aperture, its body can sweep into the frame even when the straight edge test is clear. Use a swept rotational envelope or subdivide turns into bounded orientation steps and validate each against live geometry.

### P1 — the arm's own route is planned for the terminal tip, not the whole chain

Normal tentacle A* uses the terminal segment (segment 9) cross-section and its swept orientation as clearance. It does not reserve the swept volumes of this tentacle's proximal segments 0–8 along the route. The XPBD collision solver can push links against hulls/blocks, but that is reactive contact resolution, not a guarantee that the complete flexible chain can follow a path through a narrow opening. The tip may have a valid route while the following links jam against the frame. Whole-chain swept/corridor checks or a staged feed-through controller are needed for reliable insertion.

### P1 — candidate truncation does not bound perception work

`MAX_CANDIDATES = 16` is applied after every nearby LivingEntity has already been processed and sorted. For each candidate, `findPerception` can examine four sensor points (tip and segment midpoints 9, 8 and 7) against five body aim points, up to 20 line-of-sight checks. Each check performs a block raycast and a Sable SubLevel clearance query. With several arms and a crowded area, the actual work scales with the full nearby-entity count and arm count; the 16-candidate limit only limits the returned list. Stage cheap distance/score filtering before expensive visibility probes, add a bounded visibility budget, and profile the worst case.

## Teamwork and navigation gaps

### P2 — passage leases reserve the final four route edges, not the detected aperture

`reservePassage` selects `remainingPath.size() - 4` onward. Since A* paths are ordered from the current tip to the goal, this reserves the last four edges near the goal. It does not find the narrowest/choke-point segment and may leave the actual entrance to an opening unreserved. Dynamic peer BODY OBBs still provide physical occupancy checks, but the lease is not a reliable aperture reservation. The lease is also only used by normal `navigate`; the target's separate `EXTRACTING` A* route does not acquire the same passage lease. Build #182 therefore improves right-of-way, but does not guarantee one-at-a-time passage through every shared hole.

### P2 — recent observation memory can continue acting on a stale anchor

The memory window is 100 ticks, but target prediction is capped at three ticks. After that, the inferred anchor largely stops advancing and the arm can continue approaching a stale last-seen point for the remainder of the memory window. It does not read the hidden current coordinates, which is correct for the requested perception design, but confidence should affect task urgency/stop distance more explicitly as the observation ages.

### P2 — peer-arm path obstacles rely on the last entity-tick collision snapshot

PathQuery obtains peer BODY OBBs from each tracked tentacle's `collisionSnapshot`. Each snapshot is rebuilt at the end of that tentacle's own entity tick. A route query earlier in the level tick can therefore see a peer's previous-tick geometry; cached routes are revalidated every two ticks. The physics solver still resolves contacts, but right-of-way may be one or two ticks late during fast movement. A shared immutable per-level snapshot after all tentacle simulations, or a current transform from each tracked chain, would reduce order-dependent behavior.

### P2 — FLANK disengages at primary capture

Build #182 clears the FLANK assignment as soon as the primary has captured the target, then sends the helper into recorded-trail retreat. This is useful for avoiding a helper camping in the extraction corridor, but it means the second arm does not assist during extraction, lift or throw. Treat this as an explicit behavior choice rather than full multi-arm capture support; test that the helper clears the route without crossing the primary's chain.

## What improved in Build #182

- Open-space exit margin reduced from 1.5 to 0.20 horizontal / 0.15 vertical while retaining the full target AABB.
- Lifting movement request cap increased from 0.65 to 1.0.
- Extraction A* attempts reuse one collision snapshot, capped at four searches.
- Open-space telemetry now logs 8-way horizontal clearance, upward clearance and query availability.
- A local 12-tick owner-group passage lease was added.

These are real source improvements, but they do not close the P0 lift mismatch or the P1 stale-geometry / path-clearance problems above.

## Required next engineering order

1. Redesign the 75% lift geometry so the target can reach the exact requested feet height with realistic horizontal offsets; test both scale variants with the current model pivots before changing the threshold.
2. Add live full-AABB segment validation to EXTRACTING and live throw-corridor validation through WINDUP/THROWING, including moving/rotated Sable SubLevels.
3. Add a swept rotational clearance envelope for terminal turns and whole-chain route feasibility for narrow passages.
4. Reserve actual choke points, not an arbitrary tail of four waypoints; decide whether extraction routes also participate in team right-of-way.
5. Bound perception probes before the 16-candidate output cap and profile 2, 4 and intended final arm counts with many nearby entities.
6. Run the full Minecraft runtime matrix: ground/inside spaces; Player and several Mob AABBs; side/hatch/diagonal openings; one aperture/two arms; two apertures; moving/rotated Sable ship; failed path release; performance logs.

**Decision: Build #182 is compile/artifact verified but not a candidate for the final YouTube demo until the P0 lift defect is fixed and the P1 geometry/perception issues are addressed.**
