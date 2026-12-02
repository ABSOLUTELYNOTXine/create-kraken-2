# TEST_REPORT_053 — Context-aware capture, 75% AABB lift and dynamic passage coordination

## Status

Source change prepared for Build #179 on rebuild/build104-foundation. This report describes source-level changes and required tests. It does not claim runtime acceptance.

## Owner-reported failures in Build #178

- The target was held for too long before lift/throw.
- A target already outdoors still went through extraction.
- Confined targets were not reliably brought into open space.
- The computed relative lift was not visibly applied.
- Two tentacles could select the same narrow passage and interfere.

No new log was attached with this request. The corrections below are based on the source state at Build #178 and the owner's runtime report, not a newly observed exception.

## Capture sequence changes

The prior code had WRAPPING → LIFTING → HOLDING (36–56 random ticks) → EXTRACTING → WINDUP. EXTRACTING ran for every target regardless of surroundings. In LIFTING, the controller used the live terminal attachment position and did not apply the stored lift calculation.

Build #179 uses:

WRAPPING → SPACE_ASSESSMENT → [EXTRACTING if enclosed] → LIFTING → WINDUP → THROWING → RECOVERING

### Space assessment

TentaclePathfinder.isEntityInOpenSpace builds one local collision snapshot using the full target AABB. It checks eight horizontal directions at four blocks and one upward direction at four blocks. The target counts as open when at least seven horizontal sweeps clear, or at least five horizontal sweeps and the upward sweep clear. This is a bounded heuristic, not a guarantee that every possible extraction route exists. It respects ordinary block collision and transformed Sable SubLevel geometry. It intentionally does not treat other tentacles as environmental walls during this classification.

Open target: skip extraction. Enclosed target: plan extraction.

### Extraction

Whole-target path planning still uses the full captured entity AABB, ordinary voxel collision, Sable SubLevel OBB geometry and actual recorded ingress direction. The candidate set now includes the reverse ingress, base-facing direction and two lateral directions, with 5- and 3-block candidate distances. The extraction destination must have the configured clearance, and the whole-body A* path must exist.

The existing six-failure / 200-tick bound remains. Failure causes a zero-velocity release and retreat rather than an indefinite capture lock. This is a deliberate safety fallback; it is not counted as a successful extraction or throw.

### Lift

- Target height fraction: 0.75 of TentacleEntity.getBoundingBox().getYsize(), measured from getBoundingBox().minY.
- The target goal is clamped by the remaining reach before the terminal wrap, with the 0.95 safety factor and horizontal-distance budget.
- LIFTING now interpolates the captured target toward the absolute target-feet Y while retaining the segment-7 attachment X/Z. This applies the height goal rather than merely following the current support point.
- Nominal lift phase: 20 ticks. Maximum: 48 ticks. Completion requires both height error <= 0.45 blocks and terminal-triangle closure within the model-relative tolerance.
- If the reachable target height cannot be attained within the bounded phase, capture aborts safely without throwing.

### Throw stroke

After lift, one shared local collision snapshot evaluates candidate horizontal directions and up to three back-swing distances: 3.0, 2.25 and 1.5 average link lengths. It checks the back-swing position, back-swing path and forward release segment against the target's full AABB, blocks, Sable SubLevel geometry and peer tentacle OBBs. If no stroke clears, the target is released without a throw. This avoids requiring a throw corridor before extraction and lift.

## Navigation and team coordination

### 3D orientation-aware tip clearance

The final segment's BODY hitbox cross-section is read from the hitbox model. Its local X/Z axes are transformed using the tentacle's root quaternion and the planned movement direction. Each A* edge receives a projected world-space clearance rather than a direction-independent spherical radius. The existing physical segment OBB simulation remains authoritative after movement.

The longitudinal segment axis is treated as the travel direction; the path clearance models the swept cross-section of the tip. Actual full segment contact/collision remains handled by the physical rig.

### Dynamic peer-arm obstacles

- Other live TentacleEntity snapshots are collected in the path query bounds.
- BODY hitboxes on segment indices 3–9 are spatially indexed into world cells, with a 512-shape cap.
- The current tentacle is excluded.
- A* and whole-target extraction route checks test the peer OBBs in addition to world and Sable collision.
- Cached approach paths are revalidated every two ticks against the next waypoint. If a peer arm occupies the route, the path is discarded and the arm enters existing BLOCKED retry handling (10 ticks).
- When the peer clears, the waiting arm replans. If another route is clear, A* can use it; there is no forced global single-file queue.

This is geometric right-of-way/yielding, not a separate FIFO reservation manager. It relies on the actual collision shape of the first arm and frequent revalidation of the second arm's route.

### Bounded cost

- A* expansion budget: 4,096.
- Search block budget: 96,000.
- World shape budget: 16,384.
- Peer-arm BODY shape budget: 512 per path snapshot.
- Short line/point tests now build local segment bounds with a 0.25-block margin rather than the full 8-block A* search margin.
- Open-space assessment uses one collision snapshot for all nine probes.
- Unloaded chunks are treated as blocked; no chunk is force-loaded.

These are explicit work bounds, not measured performance results. Profile in a populated scene before claiming an optimization.

## Source-level checks and remaining risk

Check that:
- the old random 36–56 tick HOLDING delay is absent;
- the 75% target height is used by the LIFTING controller;
- open-space path skips EXTRACTING;
- closed-space path enters EXTRACTING before LIFTING;
- cached route validation includes peer OBBs;
- extraction timeout, wrap timeout and lift timeout release the target safely;
- no Euler yaw is used as the root-orientation fallback in capture initialization.

CI compile/package and downloaded artifact/bytecode inspection should be recorded below after Build #179 completes.

## Required in-game matrix

1. Open ground, Player: skip extraction, lift to 75%, wind-up, throw, release.
2. Open deck on a ship: same behavior with transformed SubLevel collision.
3. Closed cabin with a side port: extract full Player AABB, exit into open space, lift to 75%, throw.
4. Same cabin with overhead hatch: vertical extraction.
5. Diagonal / offset opening: path and cross-section clearance must match actual tentacle orientation.
6. Mob capture: no Player-only passenger assumptions; same extraction/lift/release semantics.
7. One narrow aperture, two arms: one arm enters; the other stops outside and waits, then enters after the first clears.
8. Two separate apertures: independent progress remains possible.
9. Peer arm moves into a cached path: blocked route invalidates within two ticks and replans.
10. All exits blocked: no permanent capture; safe release after bounded failures.
11. Back-swing sector partially blocked: select a different clear direction or shorter stroke.
12. All swing sectors blocked: release without throw; no wall launch.
13. Player dismount position, collision grace and passenger lock.
14. RECOVERING task ownership and FLANK retention.
15. Profile 2, 4 and final intended arm count; record average/worst server tick cost.

## Build record

Build #179 final source commit: `b579995acb8d2d74176dbf059a989d67f00c6736`.

GitHub Actions compile/package: **SUCCESS**, run [46922269631](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46922269631), artifact ID `15630300000`.

Artifact ZIP SHA-256: `2026f7c193a702f438d1a90d64705a192336c995e9cf95d99b1be25005b45f96`.

Mod JAR SHA-256: `7c40f304c1bacf9fe6230c936c70d1fe46b81ea7235a24b6be155ae0e03bcee5`.

Sources JAR SHA-256: `cc25d979ad44dcf3155b8e2d4e9768a3a6eda67d023cc5c5be2f0525249ce350`.

The downloaded artifact ZIP, mod JAR and Sources JAR were inspected. `javap` confirms compiled space assessment, active lift target handling, throw-stroke selection and dynamic peer-OBB path query. This verifies compilation, packaging and bytecode content only. Runtime acceptance remains pending owner testing.
