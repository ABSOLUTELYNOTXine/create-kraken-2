# TEST_REPORT_071 — Build #239 continuous idle recovery

Date: 2026-12-04
Branch: `rebuild/build104-foundation`
Baseline: Build #238, source commit `d3f486eb97991e8e8f544ce500f405771acd81ba`
Fix commit: `45c224233add31f0502e24e797f12923f4b3c59c`

## Reported behavior

After losing a target, the tentacle began returning toward its neutral anchor, but visibly sagged before lifting back toward the idle pose. The final recovery also appeared uneven, with small repeated corrections.

## Source finding

`TentacleEntity.tick()` asks the brain whether idle restoration should run after `desiredTipPosition()` has updated the brain state. The predicate previously enabled idle restoration only for `SEARCHING` with no target.

A target-loss return enters `RETURNING` and uses the existing routed tip-steering behavior. During that entire route, the simulation therefore kept ordinary gravity and weak idle-muscle settings. The stronger 36-tick idle-restoration ramp did not begin until the route finished and the state changed to `SEARCHING`. This separated the recovery into two visible phases: tip navigation first, passive pose restoration second.

## Change

The existing `shouldRestoreIdlePose()` predicate now enables the same idle-restoration ramp in both `RETURNING` and `SEARCHING`, but only while there is no target.

The chain is now encouraged toward its stored rest nodes while the tip follows the already-existing return route. This overlaps the two phases rather than waiting for navigation to finish before posture recovery begins.

## Systems deliberately preserved

- The RETURNING route and its penultimate neutral anchor are unchanged.
- Reverse-ingress retreat, asynchronous A*, route validation, passage reservations, and obstacle checks are unchanged.
- XPBD substeps, solver iterations, chain lengths, hitboxes, collision handling, reach limits, and movement caps are unchanged.
- No teleport, chain reset, direct pose assignment, collision bypass, or target/capture behavior change was introduced.
- Acquiring a new target disables idle restoration through the existing no-target condition; the existing fade-out behavior remains in effect.

## Required runtime acceptance

1. Lose a target with zero, one, and multiple ingress samples.
2. Confirm the chain begins lifting toward the rest pose during RETURNING, not only after arrival.
3. Confirm no down-then-up transition or visible node/root snap occurs at the RETURNING-to-SEARCHING boundary.
4. Reacquire a target during RETURNING and confirm pursuit resumes without the rest spring fighting it.
5. Repeat near walls and with multiple tentacles; verify collision, route yielding, and movement remain correct.
6. Inspect the existing root-rotation and node/link/bend diagnostics if any visible oscillation remains.

## Verification status

This is a narrowly scoped source correction. GitHub Actions Build #239 must compile/package successfully, and the owner must still perform the in-game motion and collision checks above. CI success alone does not establish runtime acceptance.

**Showcase readiness: pending owner runtime testing.**
