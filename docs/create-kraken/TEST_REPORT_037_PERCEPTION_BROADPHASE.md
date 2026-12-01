# Test Report 037 — Perception broad-phase range rejection

## Scope

Avoid four line-of-sight raycasts for LivingEntity candidates whose AABBs cannot be reached by the tentacle base. The existing acquisition and perception behavior remains unchanged.

## Implementation

- For each eligible LivingEntity, the brain computes the closest point on its bounding box to the tentacle base.
- If that lower-bound distance exceeds 90% of the chain's model-derived maximum reach, the candidate is rejected before any sensory raycast.
- Candidates that pass still require at least one clear ray from one of the four distal sensor points to the inset torso anchor.
- Final reach validation and candidate scoring remain unchanged.

## Verification boundary

This is intended to reduce unnecessary raycasts in crowded areas; no runtime performance claim is made without profiling. Check compile/package in GitHub Actions and measure server tick cost with one, three and six tendrils in a populated scene before claiming a performance improvement.


## GitHub Actions verification

Build #161 GitHub Actions compile/package: **SUCCESS** on code commit `e893e018846aefa58ef93b01d9169cdb447a8dee`; run [46745334554](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46745334554), artifact ID `15539089146`, artifact SHA-256 `f84cbcbd5b884a397a0109275ca0f6cc4457ae43ff0bf05c2201e507deb4779a`. This verifies CI compilation and packaging only; it does not claim Minecraft runtime acceptance.

Minecraft runtime behavior remains unverified.