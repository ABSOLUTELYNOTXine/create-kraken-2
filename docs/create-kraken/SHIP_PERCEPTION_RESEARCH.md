# Ship Perception Research — Sable and Aeronautics

## Status and purpose

This document records what the current repository actually exposes for recognizing physical vessels. It is a research/design boundary, not a claim that ship hunting is already implemented.

The project pins `sable_version=2.0.4-37` and `sable_companion_version=1.6.0` in `Simulated-Project-main/Simulated-Project-main/gradle.properties`. The Kraken module already compiles against the Sable classes used below. The in-tree Aeronautics sources are part of this repository.

The project requirement remains the one in `PROJECT_SPEC.md` section 5: hunt real physical ships, not arbitrary structures that happen to be grouped into blocks. Exact scoring weights and acceptance thresholds are not approved. They must not be silently invented.

## What already exists in the Kraken code

### Physical vessel contact is already real

`SegmentCollisionRig.resolveSubLevelContacts` already handles Sable physical sublevels:

1. It queries intersecting sublevels for each of the 42 model-derived tentacle OBBs through `Sable.HELPER.getAllIntersecting`.
2. It keeps live `ServerSubLevel` candidates.
3. It transforms the OBB's world bounds into the sublevel's local coordinate space through `logicalPose().transformPositionInverse`.
4. It reads the actual block collision shapes from the sublevel plot, transforms those shapes back into world-space oriented hitboxes, and runs the existing SAT penetration test.
5. It calculates contact impulses at the actual hit point, converts the impulse into the sublevel's local frame, and sends it through `ForceTotal` and `RigidBodyHandle.applyForcesAndReset`.

That is a genuine physical contact-and-response path. It does **not** identify the contacted sublevel as a ship, acquire it at a distance, choose an intercept point, or keep a ship restrained over time. Current collision response is contact-driven and local.

### The AI target path is still LivingEntity-only

`TentacleBrain.TargetCandidate`, `TentacleBrain.target`, and the current capture manager use `LivingEntity`. A Sable sublevel is not a LivingEntity and cannot be passed into the current entity capture/handoff code without a separate target contract.

The current KrakenMind assignment path is an autonomous appendage assignment system, not a central Kraken body controller. Standalone summoned tentacles do not share a mounted Kraken owner. There is no implemented multi-tentacle ship restraint task.

## What Aeronautics exposes as useful evidence

### Propulsion actors

In-tree Aeronautics `PropellerBearingBlockEntity` implements both Sable's `BlockEntitySubLevelPropellerActor` and `BlockEntityPropeller`.

The propeller interface exposes:
- whether it is active;
- thrust and airflow;
- its direction and block position;
- scaled thrust, which accounts for airflow and physical context.

The Sable propeller actor queues propulsion forces into the containing sublevel. This is a strong *functional propulsion signal* when present.

It is not a ship identity test. A small propeller-bearing contraption or an otherwise unrelated mechanical assembly can also contain a propeller actor. Propellers may be absent on a valid vessel.

### Hot-air balloons and lift actors

Aeronautics keeps active balloon data in `BalloonMap`. A `Balloon` exposes its controller position, graph, bounds, capacity and height; the server implementation also tracks gas fill and applies lift to the containing Sable `ServerSubLevel`.

This is a useful *buoyancy/lift signal*. It is not proof of a complete ship. A balloon can exist without a usable hull, and a vessel need not use balloons.

### Block tags

Aeronautics tags such as `AIRTIGHT` and `ENVELOPE` describe block-level properties. They are not a vessel-level marker and must not be used as the sole classification condition.

## Candidate feature set to measure

The first ship-perception implementation should produce an immutable observation snapshot for each nearby live physical sublevel. Collect raw features first; do not bake unapproved weights into the sensor.

| Feature group | Raw measurements | Why it matters |
|---|---|---|
| Identity and lifecycle | Stable sublevel identity, dimension, removed/valid state | Retain or discard a target safely |
| Geometry | World AABB, local plot bounds, local-to-world pose, principal extents | Estimate real size and approach surfaces |
| Structure | Occupied/collision volume, block connectivity, hull-like lower surface | Separate a vessel from sparse machinery or loose debris |
| Mass properties | Total mass, center of mass, inertia tensor | Predict load and select useful restraint points |
| Motion | Linear and angular velocity, short pose history | Intercept moving/rotating vessels rather than chase an old world-space point |
| Propulsion | Active propeller actor count, direction, thrust and airflow | Detect functional movement systems when present |
| Lift | Balloon count, controller positions, capacity, height and filled volume | Detect lift systems without requiring them for every vessel |
| Environment | Water contact beneath/around the structure, waterline and relative height | Distinguish a watercraft from an unrelated flying or land-based structure |
| Occupancy | Players and relevant entities actually inside/on the sublevel | Support later deck/player tasks, not as a substitute for hull classification |

Some Sable mass and rigid-body telemetry APIs were inspected in the upstream Sable source for design understanding. The exact source revision for the project's pinned `2.0.4-37` dependency was not available in the repository during this audit. Any additional method signatures beyond those already used by the Kraken module must be verified against the pinned dependency through the next Actions compile before code depends on them.

## Classification rules that follow from the evidence

1. A generic `ServerSubLevel` is only a physical object. It is not automatically a vessel.
2. One propeller actor does not prove that the whole object is a ship.
3. One balloon or airtight/envelope block does not prove that a usable hull exists.
4. Mass alone does not distinguish a vessel from a platform or mechanical contraption.
5. A vessel can be unpowered or stationary; motion and active thrust are evidence, not mandatory prerequisites.
6. A watercraft should be assessed against actual hull geometry and its relationship to water, not simply whether any part of its AABB overlaps a water block.
7. Missing optional systems must not make valid vessels categorically invisible.
8. Size limits and classification confidence must eventually be test-backed and explicitly chosen.

The sensor should therefore report independent features and confidence evidence. The classifier can be a separate policy layer that can be calibrated against real in-game examples. Its thresholds and weights remain intentionally unset here.

## Proposed implementation sequence

### Phase A — observation and telemetry

- Query nearby `ServerSubLevel` candidates in a bounded volume, using the Sable intersecting-sublevel query already used by Kraken collision code.
- Sample each candidate on a coarse server-tick interval, not on every XPBD solver substep.
- Extract identity, bounds, pose and available rigid-body data.
- Count actual Aeronautics propulsion and lift actors from the candidate's plot.
- Record water/hull samples and a short motion history.
- Log one compact snapshot per candidate at a rate-limited interval. Avoid logging every segment contact or rescanning every block every tick.

### Phase B — calibration set

Before adding a score, gather observations for:
- a moving Aeronautics ship with active propulsion;
- the same ship stationary and unpowered;
- a small vessel and a large vessel;
- a balloon-supported craft;
- a standalone propeller-bearing contraption (must not be accepted solely because it has propulsion);
- a balloon without a viable hull;
- a large floating platform or loose debris;
- an airborne structure not intended as a ship;
- a vessel assembled, disassembled, damaged and rotating.

Store observed raw metrics and the correct expected result. Only then choose and document classification thresholds.

### Phase C — a separate ship target contract

Do not overload `LivingEntity` capture state with a `ServerSubLevel`.

A ship target needs:
- stable physical-sublevel identity;
- local-space hull bounds and an approach point;
- current pose plus bounded linear/angular motion prediction;
- candidate validity and lifecycle checks;
- actual world-space contact points mapped into the target's local frame.

This target type must be handled independently from Player/Mob capture. Existing player passenger synchronization and entity throw behavior should remain unchanged.

### Phase D — physical restraint and cooperation

Ship restraint should remain a live physics problem. Use multiple real contact points and distributed forces/torques, allowing the ship to keep simulating. Do not freeze the rigid body, set its velocity to zero, or fake a grab by moving the entire ship.

A future shared Kraken task board should allow several appendages to work on the same vessel with different roles. The current one-target-per-tendril LivingEntity reservation is not enough for a multi-point hull restraint task. The central body and its real mount locators are also still required before claiming coordinated tentacles attached to one animal.

## Runtime/performance validation gate

- Verify that sublevel discovery sees the same physical vessel that the existing OBB collision code contacts.
- Check that unrelated propeller-only machinery and balloon-only structures are rejected by the eventual classifier.
- Check both stationary and moving ships, including rotation.
- Confirm that navigation uses the moving vessel's current/predicted pose without reading through blocks.
- Verify that physical restraint applies force at real contact points and leaves Sable simulation active.
- Profile one, three and six mounted tendrils; feature extraction must not run inside every physics solver substep.
- Verify that dismantling/removing a sublevel immediately invalidates its ship target and clears references.

## Current conclusion

The project already has physical contact with Sable ships, and Aeronautics exposes meaningful propulsion/lift evidence. The missing piece is not another arbitrary `if (subLevel != null)` condition. It is a measured vessel observation model, a calibrated classifier, a separate moving-ship target contract, and a cooperative physical restraint controller. This document deliberately stops before inventing the ship classifier's numerical policy.


## Build #163 — first diagnostic observation snapshot

The repository now contains a rate-limited `ShipObservationProbe` that logs a raw feature snapshot for each unique nearby live ServerSubLevel once per server second. It records physical bounds, local plot dimensions, plot-cell volume, mass and center of mass, linear/angular velocity, active Aeronautics propeller actor count, raw thrust/airflow, and active hot-air balloon count/capacity/height.

This does not classify, rank or acquire vessels. In particular, plot bounding-cell volume is not a true occupied-volume measurement, and the world AABB can overstate dimensions for rotated hulls. Hull connectivity/occupancy and waterline sampling remain unimplemented. The probe exists to compare real ships against false-positive machinery/platforms before selecting numerical classification thresholds. Exact build/runtime checklist: `TEST_REPORT_039_PHYSICAL_SUBLEVEL_OBSERVATION_TELEMETRY.md`.


## Build #163/#164 compile correction — module boundary

Build #163 (commit `30bda010e7f5e488aa2f9b4a85952d5729f15f8e`) failed compilation because the Kraken module does not have Aeronautics balloon classes on its compile classpath, and the new probe omitted the parent-package `TentacleEntity` import. The source was corrected in Build #164 rather than adding an unapproved module dependency.

The Build #164 probe uses only the Sable types available to `kraken:neoforge`. Propeller actor telemetry remains available through Sable's public `BlockEntitySubLevelPropellerActor` contract, which Aeronautics propulsion-bearing actors implement in-tree. Build #164 compilation and packaging succeeded against the pinned project dependency graph: run [46749059898](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46749059898), artifact ID `15541312866`, artifact SHA-256 `dbbdd0c540da973fafb5e3894bc34a6e23d13775dc2674ba3167a174b443ed02`.

The Aeronautics balloon implementation remains valuable design evidence, but direct balloon metrics must be exposed through a shared Sable actor/API contract or an intentionally approved module dependency. Do not add a hidden reflection workaround. No Minecraft runtime result is claimed.


## Build #164 artifact verification

The successful Actions artifact was downloaded and inspected. Its mod JAR contains the compiled `ShipObservationProbe`, `TentaclePhysicsHandler`, `TentacleBrain`, `SegmentCollisionRig` and mixin configuration. This verifies packaging of the corrected telemetry class, not runtime logging or vessel classification.

- Workflow run: [46749059898](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46749059898)
- Artifact ID: `15541312866`
- Artifact ZIP SHA-256: `dbbdd0c540da973fafb5e3894bc34a6e23d13775dc2674ba3167a174b443ed02`
- Mod JAR SHA-256: `485e1d475f757d851b2065b3f02a2693304ba1ca8727ced5b9d713266912b6c6`
