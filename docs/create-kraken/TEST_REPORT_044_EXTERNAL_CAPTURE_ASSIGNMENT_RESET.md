# Test Report 044 — no false investigation after another tentacle captures prey

## Finding

Build #168 correctly prevents a tentacle from retaining an entity held by another TentacleEntity. However, KrakenMind cleared that assignment with the normal `assignTarget(null)` path. That path deliberately creates a last-known-position investigation when a still-living prey is genuinely lost. A prey held by a neighboring tentacle is not lost; it is already secured. The old path could therefore make the unassigned appendage investigate and orbit the exact same held prey for three seconds instead of resuming search or acquiring another eligible target.

## Correction

- Added `TentacleBrain.clearTargetBecauseAnotherTentacleCapturedIt()`.
- This path clears target identity, assignment time, navigation state, observation velocity/memory and any existing investigation, then returns to SEARCHING.
- KrakenMind uses this path only when the current target is captured by a different TentacleEntity.
- The normal target-loss path still creates the 60-tick frozen last-known-position investigation for genuine occlusion/loss.
- Exact-holder recognition and candidate exclusion from Build #168 remain unchanged.

## Verification boundary

Build #169 must pass GitHub Actions. Runtime checks:
1. Two tendrils near one target; the first captures it.
2. The second tendril stops focusing the captured entity and resumes its search sector without circling the held prey.
3. If another eligible target is visible, the second tendril can acquire it normally.
4. A target that is genuinely lost behind a wall still triggers the intended last-known-position investigation.
5. The capturing tentacle retains its own target and completes the capture sequence.

This is assignment-state correction only. It does not implement multi-tentacle wrapping of a single target.
No Minecraft runtime result is claimed.


## Build #169 Actions and artifact verification

Build #169: **GitHub Actions SUCCESS**; code commit `4023881d43fdcf08df5859a5a9b98fa4daebd43c`; run [46751999223](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46751999223); artifact ID `15543112935`; ZIP SHA-256 `3c7f79e3dcfdce85ecac409990b75aafd73d8d02f8cb4f26ca9a3d6c176c329e`; mod JAR SHA-256 `2bf5ce5aad332fa1b647334ab7391638af191b4e18bcc9d67fbcf7a75dc91e37`; sources JAR SHA-256 `637cc6bd982503979b20078ed9ecce8afc071a441b2e1a1f6eec46f092935dda`. CI proves compile/package, not Minecraft runtime acceptance.

The ZIP and mod JAR were downloaded and hashed. Bytecode inspection confirms the external-capture branch calls `clearTargetBecauseAnotherTentacleCapturedIt()` instead of normal target-loss unassignment; the new method clears observation/investigation state and sets SEARCHING.
