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
