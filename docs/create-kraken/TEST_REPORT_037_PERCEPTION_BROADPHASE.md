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
