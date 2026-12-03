# TEST_REPORT_063 — Build #198 chase hot-path optimization

Date: 2026-12-03  
Branch: `rebuild/build104-foundation`  
Code commit: `d5c917b9bd39cd047a5f05cd74d205256a80872d`  
Parent: `0444d7fb1a6d70b65e8c8c0c438c1a52e425972f`

## 1. Scope

This is a behavior-preserving optimization pass for chase/perception and contact-processing hot paths. It does not change target-sensing cadence, solver substeps/iterations, constraint compliance, model hitbox dimensions, collision clearances, contact selection rules, impulse coefficients or movement speeds.

The source-level performance opportunities came from the Build #196 forensic audit (TEST_REPORT_062). Runtime performance is not yet measured; this report records the implementation and CI/artifact verification.

## 2. Implemented optimizations

### 2.1 Reuse the Sable broadphase candidate list during one perception evaluation

Previously, `TentacleBrain.findPerception()` checked up to four chain sensor points against five target aim points. Every clear vanilla ray then called `isSegmentClearThroughSubLevels()`, which performed another Sable `getAllIntersecting` query.

Now the method computes the same 20 possible sensor/aim-point pairs first, forms an AABB covering their swept line bounds plus the unchanged 0.035 clearance, and asks `SegmentCollisionRig` for one `SubLevelSegmentQuery`. The candidate SubLevels are then reused for all rays in that perception evaluation. Each individual ray still:
- performs the same vanilla COLLIDER raycast first;
- checks only SubLevels whose world bounds intersect that ray's own clearance AABB;
- reads the same local block collision shapes;
- transforms shapes using the same `logicalPose()`;
- performs the same exact segment-vs-transformed-shape test at clearance 0.035.

This reduces repeated Sable broadphase lookups from up to one per candidate ray to one per perception evaluation. It does **not** claim to remove the required local block/shape checks when a ray crosses an actual SubLevel.

The existing public `isSegmentClearThroughSubLevels()` entry point now delegates through the same query object with a one-ray candidate bounds, preserving its per-ray behavior for other callers.

### 2.2 Skip target aim points that cannot beat the nearest visible point

After a visible aim point has been accepted, later points from the current sensor are skipped when their geometric distance is already no better than the current nearest distance. The method still returns the nearest visible point under the existing ordering and keeps the same target aim points and raycast/collision rules. No sensor or aim point was removed.

### 2.3 Reduce repeated hitbox-list and cache-key allocations

- `SegmentCollisionRig` counts model hitbox parts once when the rig is constructed; `partCount()` no longer creates a stream and sums groups every time.
- `transform()` returns an unmodifiable wrapper around its newly created local result list instead of copying all 42 references into a second list.
- `resolveBlockContacts()` first looks up the current mutable BlockPos in the per-tick block-shape cache. It only allocates an immutable BlockPos key on a cache miss. Cached VoxelShape AABBs and exact penetration checks are unchanged.

### 2.4 Reuse final solver hitbox transforms only when block resolution did not move the chain

The last XPBD iteration previously transformed all 42 OBBs for block contacts, applied any block corrections, then immediately transformed all 42 OBBs again for entity contacts.

The new `resolveFinalContacts()` performs the same sequence with a conditional reuse:
- build the current 42 OBBs;
- resolve block contacts and apply the same corrections;
- if any block contact was applied, rebuild the OBBs after the correction before entity contacts;
- if no block contact was applied, reuse the exact same unchanged OBB list for entity contacts.

Thus collision geometry is refreshed whenever the block pass changes chain positions. When no block correction occurs, the second transform was redundant and is now avoided. The order of block resolution followed by entity resolution is unchanged.

## 3. Unchanged behavior and physical parameters

No changes were made to:
- `SENSE_INTERVAL_TICKS`;
- route validation interval or target replan cadence;
- four solver substeps or ten solver iterations;
- XPBD distance/bend compliance;
- gravity, water response, damping, idle muscle or chase steering constants;
- 42 model-derived OBB parts, their extents or transforms;
- block/entity/Sable collision clearances, SAT tests, contact depth selection or impulses;
- capture, flank, passage reservation or throw movement rules.

The final-pass OBB reuse is explicitly conditional on no block contact being applied. A block correction still forces a fresh transform before entity contacts.

## 4. CI and artifact verification

### Build #197 — initial hot-path optimization

Source commit: `0444d7fb1a6d70b65e8c8c0c438c1a52e425972f`  
GitHub Actions run: [47107862652](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47107862652) — SUCCESS  
Artifact ID: `15721027155`  
ZIP SHA-256: `67aabe24523bbd1f014fe255f468f100437a93436127ebcc38007bb66843097a`

### Build #198 — final perception pruning and final-pass transform reuse

Source commit: `d5c917b9bd39cd047a5f05cd74d205256a80872d`  
GitHub Actions run: [47108295431](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47108295431) — SUCCESS  
Artifact ID: `15720278810`  
Artifact ZIP SHA-256: `6f32d318f8033a45ef6b7c70bac2578d5428e0c4ec3a8e4c55d9ae1f0c6afeb9`  
Mod JAR: `create_kraken-neoforge-1.21.1-1.3.3.jar`, 190,924 bytes  
Mod JAR SHA-256: `c1fcaa1daaf343ed9f59de091b8767a3ffb94b53f0d001af71d11e067b2119ea`  
Sources JAR SHA-256: `497eb87e064dcbe808daa3112fe89a32c947f83a0d0e595fa651fd5f87317a99`

The downloaded ZIP's SHA-256 matches the GitHub artifact digest and its ZIP integrity test passed. The three changed Java source entries in the Sources JAR were independently hashed as Git blobs and match the Build #198 commit:
- `TentacleBrain.java`: `7fe7b8f3e076a1059353c69c16c57b17f9c66a90`
- `SegmentCollisionRig.java`: `2def491fe2eca662125349f4743d1d29e22d5c70`
- `TentacleSimulation.java`: `357c66b679b63dcb8b2b2450e5ae07b003222d2f`

Bytecode inspection confirms `SubLevelSegmentQuery`, the cached part count, `resolveFinalContacts()`, and the updated TentacleSimulation final-iteration call are present in the compiled JAR. This proves CI compile/package and source-to-artifact parity.

## 5. Runtime acceptance remains pending

No FPS/TPS improvement is claimed yet. The next in-game run must use this Build #198 JAR and repeat the same two-arm player chase. Capture fresh `latest.log` and `debug.log` so the next step can compare:
- number and cost of perception evaluations and Sable candidates;
- `brainMicros` and `solverMicros` (from Build #196);
- long entity tick spikes and server catch-up warnings;
- normal pursuit, flank passage, capture and block/ship contacts.

Build #198 is CI/artifact verified, not runtime performance accepted.
