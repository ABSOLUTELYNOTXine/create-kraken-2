# Test Report 040 — bounded exploratory root yaw

## Scope

Replace the indefinite constant-rate root rotation during idle search with a bounded scan pattern. The tip's existing 3D search goal, its physical motor, target-facing behavior and capture logic remain unchanged.

## Behavior

- During ordinary SEARCHING, the base yaw target oscillates smoothly within ±48 degrees of the heading held when that search interval begins.
- One full out-and-back cycle has a period of 180 game ticks (9 seconds).
- A UUID-derived phase offset prevents separate tendrils from beginning every search sweep in exact synchronization.
- When a live target is assigned or a frozen last-known investigation point is active, the existing focus-facing rotation takes over; the idle sweep is reinitialized only after focus ends.
- WRAPPING, LIFTING, HOLDING, WINDUP, THROWING and RECOVERING retain the current yaw lock.

## Verification boundary

Build #165 must pass GitHub Actions compile/package. Runtime review should compare idle search with the previous one-direction rotation, check transitions to/from target focus, and confirm that two independently spawned tendrils are not perfectly synchronized. No Minecraft runtime claim is made by this report.


## GitHub Actions and artifact verification

Build #165 GitHub Actions compile/package: **SUCCESS** on commit `4c377717d136a9df9ba2800a3c5886639124c084`; run [46749774435](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46749774435), artifact ID `15541478273`, artifact ZIP SHA-256 `c761ea1bda0a2e3a4b61bd270e12524f80f232d5a7fe05201f9bdb98e7b0c15d`, mod JAR SHA-256 `aa366e6f97c48c29b316ba18d2900f96cdeae73a2a223eaeea627906bb8eedcf`. The downloaded artifact was inspected and contains the compiled `TentacleEntity.class`. This is compile/package verification, not Minecraft runtime acceptance.
