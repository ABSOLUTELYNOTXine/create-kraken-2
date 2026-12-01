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


## Build #166 CI and artifact verification

Build #166 GitHub Actions compile/package: **SUCCESS** on commit `6f8698ba517cd5d6afe533a5b45aa3bdd59ed917`; run [46750564789](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46750564789), artifact ID `15542950174`, artifact ZIP SHA-256 `a9bfa4404ecc345bf506edc660d37763db121467e8c839e3b618ff4aad5ba6e1`, mod JAR SHA-256 `153672826dc6c4bd7db2113fe78308fb7d06aa6f4e8546fce60c579465b2efe5`, Sources JAR SHA-256 `7119b99e4c7d9aace72b729be894e4f332c7ade1fd413f59d4bdb40944731a6d`.

The workflow artifact was downloaded and inspected. The mod JAR contains the updated `TentacleBrain` and `TentacleEntity` classes. `javap` confirms that the new helper reconstructs target focus from memory and that the root-rotation method invokes the helper; the compiled method no longer performs a direct live target AABB read.

This verifies compile/package and the targeted bytecode path, not runtime sensory behavior.
