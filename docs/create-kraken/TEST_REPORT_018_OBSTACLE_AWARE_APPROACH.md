# Test Report 018 — Obstacle-aware Mob approach

Date: 2026-11-30  
Branch: `feature/kraken-tentacle-prototype`  
Base commit: `342bb6b78e782a46c87370a6ccb7b42be98365ca`  
Minecraft: 1.21.1 / NeoForge

## Owner request

The Build #96 target pull used strength `0.075`, which the owner asked to reduce to approximately `0.015`–`0.055`. The tentacle should also reason about movement instead of continuously pressing its tip into a wall or an impossible bend.

## Changes

### Target pull

- `TARGET_MUSCLE_STRENGTH`: `0.075` → `0.055`.
- The parameter only scales target-driven acceleration.
- Idle muscle, XPBD distance/bend constraints, damping, gravity and collision solving are unchanged.

### Local obstacle-aware planning

- Before approaching a Mob directly, `TentacleBrain` ray-tests the segment from the current tip to the target against actual block collision shapes.
- When blocked, it examines candidate waypoints around the first obstructing block's collision-shape bounds.
- Candidates must be reachable from the current tip through a clear first leg and remain within the chain's model-derived reach from the base.
- Scoring prefers a clear onward route and penalizes unnecessary detours and sharp changes from the current tip tangent.
- A selected waypoint is retained while its first leg remains clear. It is reconsidered if the target moves substantially, the waypoint is reached, or the route becomes obstructed.
- If no waypoint is viable, the brain enters `BLOCKED`, supplies the current tip as the desired goal (no target-directed pull) and retries after six ticks.
- New brain states: `NAVIGATING` and `BLOCKED`.

## Limits

This is a local first-obstacle waypoint planner, not a global 3D pathfinder. It can route around a nearby obstruction when a usable detour exists, but it does not promise navigation through complex mazes, sealed spaces or corridors too narrow for the chain. XPBD and the existing physical collision solver remain authoritative; the planner never teleports or directly edits chain nodes.

No player targeting, wrapping, restraint, slam, throw, block breaking, severing or ragdoll behavior was added.

## Runtime checklist

1. Put one solid block between a summoned tentacle's tip and a nearby Mob. Verify it selects a route around the block instead of continuously pushing straight into it.
2. Build a short wall and check that it can make progress around an exposed end rather than repeatedly switching sides.
3. Move the Mob while the tentacle follows a waypoint. Verify a substantial target move causes a replan.
4. Put the target behind a sealed or unreachable obstruction. Verify the tentacle stops target-directed pushing instead of visibly grinding into the wall, then retries.
5. Remove the obstruction and verify direct approach resumes.
6. Verify pull is softer than Build #96 and idle movement remains visually unchanged.

GitHub Actions compile/package verification and owner Minecraft runtime approval must be recorded separately.


## Correction after owner clarification

The previous wording interpreted the requested reduction incorrectly. The owner meant subtract 0.020 from 0.075, resulting in **0.055**, not set the strength to 0.020. Build #98 supersedes the erroneous 0.020 tuning. The obstacle-aware waypoint planning from this report is unchanged.
