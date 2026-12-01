# Test Report 039 — physical sublevel observation telemetry

## Scope

The initial Build #163 attempt failed compilation due to direct imports of Aeronautics classes not present on the Kraken compile classpath and a missing `TentacleEntity` import. Build #164 corrected the compile boundary and is the verified implementation described below.

Build #164 adds a rate-limited diagnostic sampler for Sable physical objects near tracked tentacles. It does not classify them as ships, assign them as prey, steer toward them, or alter their physics.

## Data sampled

For each unique nearby live `ServerSubLevel`, once per server second:

- world-space bounds and approximate world extents;
- local plot bounds and plot bounding-cell volume;
- total mass and local/world center of mass;
- Sable rigid-body linear and angular velocity;
- total and active Sable propeller actor counts, raw thrust and airflow.

Candidates are discovered with the same Sable intersecting-sublevel query already used by the physical collision rig. The probe deduplicates candidates by object identity across all tracked tentacles and runs only behind the existing once-per-second level guard in `TentaclePhysicsHandler`. It does not run inside the XPBD substeps or scan every block in each plot.

## Interpretation

The values are raw features, not a ship score. A propeller-bearing contraption may have active thrust and still not be a vessel; a valid vessel may be unpowered and have no balloon. A plot bounding box includes empty cells and is not an occupied-volume measurement. A world AABB is an axis-aligned envelope and can overstate extents for rotated objects. These metrics must be paired with actual hull occupancy/connectivity and waterline sampling before a classifier is approved.

## Verification boundary

Build #164 GitHub Actions compile/package: **SUCCESS** on commit `ab3c874c5c142dd4ddfed3d54a15b3df88036e24`; run [46749059898](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46749059898), artifact ID `15541312866`, artifact SHA-256 `dbbdd0c540da973fafb5e3894bc34a6e23d13775dc2674ba3167a174b443ed02`.

 Owner runtime test should assemble a known Aeronautics ship, a standalone propeller contraption, a balloon-only structure and a large platform, then compare their log signatures. The probe is not a final classifier and does not alter target selection. Direct Aeronautics balloon classes are not on the Kraken compile classpath, so balloon/lift data is deliberately not sampled by this build. No Minecraft runtime or performance claim is made by this report.


## Build #164 artifact inspection

The workflow artifact was downloaded and its ZIP contents were inspected. The mod JAR contains the compiled `ShipObservationProbe.class`, `TentaclePhysicsHandler.class`, `TentacleBrain` classes, `SegmentCollisionRig` classes and `create_kraken.mixins.json`.

- Workflow: [Build #164](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46749059898)
- Artifact ZIP SHA-256: `dbbdd0c540da973fafb5e3894bc34a6e23d13775dc2674ba3167a174b443ed02`
- Mod JAR SHA-256: `485e1d475f757d851b2065b3f02a2693304ba1ca8727ced5b9d713266912b6c6`

This verifies packaging only. Minecraft runtime logging and classification remain unverified.
