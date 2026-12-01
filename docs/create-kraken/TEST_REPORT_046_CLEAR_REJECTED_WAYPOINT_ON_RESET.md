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


## Build #171 Actions and artifact verification

Build #171: **GitHub Actions SUCCESS**; code commit `7aeb22b4526518046ad5a0eddf149fbcf3e1675b`; run [46752530612](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46752530612); artifact ID `15543690964`; ZIP SHA-256 `ca7c0633077b1cff896b9c5f9daeacc544bb6b8874cbcd03a64b5ce3f41b6df1`; mod JAR SHA-256 `7e04ddbe8be93e96122de4cba5dc24885b3929a97705a15e4e9cf141c4e3ffd4`; sources JAR SHA-256 `db178207c66f39988d020db826b58f57e3f5162216621c38cecb15b2d88a879b`. CI proves compile/package, not Minecraft runtime acceptance.

The ZIP and mod JAR were downloaded and hashed. Bytecode inspection confirms `resetNavigation()` clears the failed waypoint and its expiry tick. The temporary rejected-waypoint penalty is still stored and consulted by the same-target detour planner before reset.
