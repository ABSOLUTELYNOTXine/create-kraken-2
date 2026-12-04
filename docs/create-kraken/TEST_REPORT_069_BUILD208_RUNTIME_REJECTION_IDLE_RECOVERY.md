# TEST_REPORT_069 — Build #208 runtime rejection: idle recovery and motion stability

Date: 2026-12-04  
Branch: `rebuild/build104-foundation`  
Tested build: Build #208  
Source commit: `aaf79cbe10d7def172199a5011a2945cd424c6fb`  
GitHub Actions: [run 47155498056](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47155498056) — SUCCESS  
Artifact ID: `15749324290`

## 1. Owner runtime verdict

The owner tested Build #208 in Minecraft and explicitly rejected the result as unusable.

Reported symptoms:
- after losing the target, the tentacle does not return to its idle/rest pose;
- its movement is visibly jerky;
- additional severe behavior/visual defects were observed, but have not yet been individually itemized.

This supersedes the previous report's pending runtime status. The Build #208 compile/package, artifact integrity and exact source-to-artifact checks remain valid, but they do not make the behavior accepted.

**Runtime status: REJECTED. Showcase readiness: NO.**

## 2. Terminology and current idle behavior

There is no `IDLE` value in `TentacleBrain.State`. The no-target state is `SEARCHING`.

`TentacleBrain.shouldRestoreIdlePose()` returns true only when the state is `SEARCHING` and the target is null. `TentacleEntity.tick()` passes that flag to `TentacleSimulation.tick()`. The simulation ramps `idleRestoreProgress` across 36 ticks and blends damping, muscle strength and gravity compensation toward its idle-rest settings.

That mechanism pulls individual nodes toward stored `restNodes` with procedural idle waves. It is a passive spring-like restoration mode, not a planned route that explicitly returns the tip to a neutral/home anchor. Owner runtime observation says this does not currently produce an acceptable return.

## 3. Confirmed source-level target-loss defect

In `TentacleBrain.desiredTipPosition()`, an invalid target or expired target memory is handled in this order:

1. `clearTarget()` is called.
2. `beginRetreat()` is called.
3. If retreat returns false, the brain switches to `SEARCHING` and returns the tip's current position.

In `beginRetreat()`, when fewer than two ingress trail points are available, the code clears the trail and then rejects the fallback when `this.target == null || !hasRecentTargetMemory(...)`.

Because the caller has already cleared the target, the null-target condition is true. Therefore this fallback cannot create a back-off goal for a lost target when the ingress trail contains fewer than two points. The caller then stays at the current tip position and relies on the passive idle-restoration spring.

When two or more ingress samples exist, `beginRetreat()` can reverse the stored trail. This does not establish that the full recovery behavior works in-game; the owner rejected the overall result. The underfilled-trail path is a definite source defect, but it may not explain every observed failure.

## 4. Jerky motion — observed, cause not yet established

The jerky movement is recorded as an owner-observed runtime defect. The supplied description alone does not establish its exact cause.

The next audit must correlate the motion with:
- transition from target pursuit to `RETREATING` / `SEARCHING`;
- continuity and advancement of the retreat waypoint and filtered goal;
- the 36-tick idle-restoration ramp and procedural rest-node motion;
- root rotation rebasing and velocity preservation;
- solver contact corrections and chain constraints;
- server/client chain synchronization and interpolation.

Do not attribute the jerk to a single subsystem without a reproducing trace or measurements.

## 5. Required next development direction

Prioritize the fundamentals before further pathfinding precision work:

1. A lost target must reliably produce a return/recovery behavior even when the ingress trail is empty or has only one point.
2. The tentacle must finish at its defined neutral/rest configuration, not merely switch to a state named `SEARCHING`.
3. The transition from pursuit to return and then to idle must be continuous, without visible snapping or oscillation.
4. Verify that the chain remains collision-safe throughout recovery; do not teleport nodes or bypass block/Sable/peer-arm contacts.
5. Re-test target loss by ordinary invalidation, memory expiry, target captured by another tentacle, target removal/death, and interruption while navigating.
6. Only after recovery and motion stability are accepted should aperture navigation be re-evaluated.

Do not increase A* budgets as a substitute for repairing the no-target state transition. Do not reduce solver iterations, collision dimensions or physical clearance to hide the reported motion problem.

## 6. Change boundary

No Java source, physics parameter, hitbox or pathfinding budget was changed for this report. This is a record of owner runtime rejection and a focused source-level diagnosis to guide the next implementation.
