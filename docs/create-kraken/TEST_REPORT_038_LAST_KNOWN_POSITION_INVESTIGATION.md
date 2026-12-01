# Test Report 038 — Last-known-position investigation

## Scope

When a living target is lost after its observation memory expires or the coordinator drops the assignment, the tentacle now spends a short period investigating the last position it actually observed before resuming its ordinary exploratory sweep.

## Behavior

- When a still-alive target is unassigned and a recent observation exists, the brain stores the last observed feet position plus 40% of the observed target height as a torso-height investigation point.
- It does not read the target's current hidden position. The investigation point is frozen at the last observation.
- For 60 ticks (3 seconds), the tip performs a small three-dimensional sweep around that point. Investigation steering is 0.045, above idle search 0.022 and below direct prey approach 0.16.
- The base yaws toward the remembered investigation point while investigating.
- If a block obstructs the tip-to-investigation line, the existing local detour candidate routine is used. If it cannot find a clear waypoint, the tip holds rather than pushing blindly into the block.
- A newly assigned target cancels the investigation immediately. Dead/removed targets do not create an investigation point. After 60 ticks the normal idle sweep resumes.
- This does not extend target tracking through walls: it only revisits a frozen last-known point.

## Verification boundary

Build #162 compilation and packaging must pass in GitHub Actions. Runtime review should verify that an occluded target is not followed through walls, the appendage searches the last observed area for about three seconds, obstacle contact remains stable, and a new visible target cancels the investigation without a pause. No Minecraft runtime result is claimed.


## GitHub Actions verification

Build #162 GitHub Actions compile/package: **SUCCESS** on code commit `edc9fce842672e60df7f36cf8b62c451cac846bb`; run [46745887271](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46745887271), artifact ID `15541405018`, artifact SHA-256 `dfa179a0ac9c0be2fa989651580526dea65f098c1867d8b011fc4f34366cfeb4`. This verifies CI compilation and packaging only; it does not claim Minecraft runtime acceptance.

Minecraft runtime behavior remains unverified.