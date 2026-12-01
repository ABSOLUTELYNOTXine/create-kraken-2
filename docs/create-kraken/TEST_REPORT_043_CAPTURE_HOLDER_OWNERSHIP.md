# Test Report 043 — capture ownership is holder-specific

## Finding

The capture manager already stores the exact TentacleEntity holding each LivingEntity, but the AI exposed only the generic `isCaptured(target)` query. KrakenMind interpreted any captured target as captured by the current tentacle. Because independently summoned tentacles have distinct owner UUIDs and distinct KrakenMind groups, a second appendage could retain a target already held by another appendage and repeatedly attempt a capture that must fail.

## Correction

- `TentacleCaptureManager.isCapturedBy(target, holder)` now exposes the exact holder identity from the existing CaptureData record.
- `TentacleBrain.findCandidates()` ignores targets currently held by any other tentacle, regardless of whether that entity is still the brain's previous target.
- `KrakenMind.think()` keeps an assignment only when the target is captured by that exact tentacle. If another tentacle holds it, the stale assignment is released and the coordinator can allocate another eligible target.
- Same-holder capture remains reserved throughout the existing WRAPPING/LIFTING/HOLDING/WINDUP/THROWING sequence.
- No capture motion, Player passenger, hand-off, hold timing, throw, or collision behavior was changed.

## Verification boundary

Build #168 must pass GitHub Actions. Runtime matrix:
1. Spawn two standalone tentacles near one visible LivingEntity.
2. Confirm only one becomes the capture holder and the other does not continue pressing the same target.
3. Keep a second eligible target in range and confirm the unassigned tentacle may select it.
4. Verify the holder retains its assignment during the full capture sequence.
5. Repeat with two tentacles attached to one owner UUID once body mounting is available.

This fixes capture ownership and duplicate capture attempts; it does not implement cooperative multi-point restraint of one large ship.
No Minecraft runtime result is claimed.


## Build #168 Actions and artifact verification

Build #168: **GitHub Actions SUCCESS**; code commit `233ba3b1f04a96566c24ff155f0fb5693232ebd2`; run [46751481325](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46751481325); artifact ID `15541009693`; ZIP SHA-256 `481b81d4a1eb08a034874edb14418bef2c17b174ef4c5bab8bfe9127dceabf58`; mod JAR SHA-256 `446f2dece2df9cce24eed3d6d752c15275774b650e46f0df550a968e90b3ab8a`; sources JAR SHA-256 `fc3c3b0fc7181acbb7825666f244056bdba9fac4586c5e5f1bd4c87a4842a587`. CI proves compile/package, not Minecraft runtime acceptance.

The ZIP and mod JAR were downloaded and hashed. Bytecode inspection confirms exact holder reference comparison in `isCapturedBy()`, filtering of targets held by another tentacle, and holder-specific retention in KrakenMind.
