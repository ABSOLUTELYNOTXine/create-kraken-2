# Test Report 039 — physical sublevel observation telemetry

## Scope

Build #163 adds a rate-limited diagnostic sampler for Sable physical objects near tracked tentacles. It does not classify them as ships, assign them as prey, steer toward them, or alter their physics.

## Data sampled

For each unique nearby live `ServerSubLevel`, once per server second:

- world-space bounds and approximate world extents;
- local plot bounds and plot bounding-cell volume;
- total mass and local/world center of mass;
- Sable rigid-body linear and angular velocity;
- total and active propeller actor counts, raw thrust and airflow;
- active Sable propeller actor count, raw thrust and airflow.

Candidates are discovered with the same Sable intersecting-sublevel query already used by the physical collision rig. The probe deduplicates candidates by object identity across all tracked tentacles and runs only behind the existing once-per-second level guard in `TentaclePhysicsHandler`. It does not run inside the XPBD substeps or scan every block in each plot.

## Interpretation

The values are raw features, not a ship score. A propeller-bearing contraption may have active thrust and still not be a vessel; a valid vessel may be unpowered and have no balloon. A plot bounding box includes empty cells and is not an occupied-volume measurement. A world AABB is an axis-aligned envelope and can overstate extents for rotated objects. These metrics must be paired with actual hull occupancy/connectivity and waterline sampling before a classifier is approved.

## Verification boundary

Build #163 must pass GitHub Actions. Owner runtime test should assemble a known Aeronautics ship, a standalone propeller contraption, a balloon-only structure and a large platform, then compare their log signatures. The probe is not a final classifier and does not alter target selection. Direct Aeronautics balloon classes are not on the Kraken compile classpath, so balloon/lift data is deliberately not sampled by this build. No Minecraft runtime or performance claim is made by this report.
