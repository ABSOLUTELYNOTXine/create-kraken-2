# Test Report 046 — clear rejected obstacle waypoint on navigation reset

## Finding

The obstacle planner temporarily penalizes a waypoint after it makes no progress or becomes blocked. The rejection was stored as `rejectedWaypoint` plus an expiration tick, but `resetNavigation()` did not clear either field. When the brain changed targets or ended a capture sequence, the next target could inherit a penalty near the previous target's rejected obstacle route.

## Correction

- `resetNavigation()` now clears `rejectedWaypoint` and sets `rejectedWaypointUntil` to zero.
- Target-local rejection memory remains active during replanning for the same target.
- When an assignment changes, a capture sequence ends, or navigation is explicitly reset, old obstacle preferences are discarded.
- No changes to detour candidate scoring, target memory, capture or XPBD physics.

## Verification boundary

Build #171 must pass GitHub Actions. Runtime checks:
1. Force a detour to fail on one side of an obstacle.
2. Switch to another visible target requiring a route near the previously rejected point; confirm the old penalty is not inherited.
3. Keep the same target and obstruction; confirm the temporary rejected-side penalty still prevents immediate selection of the same failed waypoint.
4. Confirm target movement replanning still behaves as before.

No Minecraft runtime result is claimed.
