# Test Report 041 — root yaw uses last-observed prey position

## Finding

Build #165 introduced a bounded sinusoidal root search sweep for the no-target state. However, while a target remained assigned, `updateBaseRotation()` still read `target.getBoundingBox().getCenter()` directly every tick. If the target moved behind an opaque wall, the base could visibly turn toward its hidden current position even when the distal sensory rays were blocked. This was separate from the new bounded idle sweep.

## Correction

- `TentacleBrain.facingFocusPosition()` returns a root focus reconstructed from the last observed feet position, observed target dimensions and bounded velocity estimate while the 50-tick target memory is valid.
- After target assignment ends, it returns only the frozen investigation point, if the 60-tick investigation is active.
- If neither observation memory nor investigation is available, it returns null. The existing bounded sinusoidal idle yaw sweep then takes over.
- `TentacleEntity.updateBaseRotation()` no longer reads the current target AABB center.
- The Build #165 96-degree sector, 180-tick period, per-tentacle phase, target-follow gain and capture yaw lock are unchanged.

## Verification boundary

Build #166 must pass GitHub Actions compilation and packaging. Runtime checklist:
1. Visible target acquisition still turns the base smoothly.
2. A target moving behind a solid wall does not pull the root toward its hidden current position.
3. After 50 ticks without a valid observation, root focus stops following the target and uses investigation/idle behavior.
4. The 60-tick frozen investigation point still takes priority over the idle sector.
5. Reacquisition restores target-facing rotation without a snap.
6. The Build #165 bounded idle sweep still reverses smoothly and starts a fresh sector after focus ends.

No Minecraft runtime result is claimed.
