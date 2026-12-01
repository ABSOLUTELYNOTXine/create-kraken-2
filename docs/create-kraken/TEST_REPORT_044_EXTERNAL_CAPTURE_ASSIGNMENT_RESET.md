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
