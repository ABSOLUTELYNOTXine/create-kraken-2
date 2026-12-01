# Test Report 033 — body aim, deferred throw impulse, tip-driven whip and culling stability

Date: 2026-12-01  
Branch: `rebuild/build104-foundation`  
Baseline: Build #155; Build #154 Player release anchor and direct motion synchronization remain protected

## 1. Owner runtime findings

The owner reports that Build #155 improved the capture but:
- the approach can stop just short of a Player/Mob body;
- the target is sometimes released without a visible throw impulse;
- the backward wind-up is only about 1.5 blocks and moves the target instead of clearly pulling the tentacle tip back;
- some tentacles very rarely disappear for a few ticks;
- the idle motion also needs review.

## 2. Source inspection

- The current approach helper placed its point on the nearest X/Z side surface at AABB mid-height. It was not aiming at the upper AABB face, but it still did not place the goal inside the target body volume.
- The terminal contact transition already uses the actual model-derived OBBs for segments 7–9. The contact solver excludes the assigned target from outward pushing. The correction therefore keeps that physical contact test and moves the approach point inward/lower instead of increasing a generic hit radius.
- The release manager applied velocity immediately inside the tentacle's tick. A target Mob can still execute its own AI/movement tick afterward and overwrite that velocity. Separately, the bounded hand-off timeout called the generic cleanup path, which released a valid captured target with `Vec3.ZERO`.
- Wind-up moved the target and translated the wrap bounds, but there was no explicit desired-tip goal during WINDUP/THROWING: capture phases returned the current tip and disabled steering. The configured backward offset was only `max(1.2, averageLinkLength * 0.75)`.
- The original idle wave constants still match the owner-approved prototype and the Build #104 baseline. The owner-approved idle is therefore preserved rather than retuned without a visual diagnosis.
- Client culling is based on transformed OBB bounds. One non-finite transformed OBB could poison the entire AABB union; the sync reader also accepted arbitrary float coordinates without validating the complete snapshot.

## 3. Implementation

### Body aim and contact
- Target point: 40% of the target AABB height above the feet.
- X/Z are clamped to an inset region inside the target AABB, so the goal is in the body volume rather than on the outer side face.
- Candidate scoring, visible target sensing and remembered target prediction share this same body point.
- The transition to WRAPPING still requires terminal model-OBB contact. No broad artificial contact radius was introduced.

### Tip-led wind-up and forward whip
- Pullback distance is now three average model-derived link lengths (approximately six blocks for the current large scale, proportionally less for the small scale).
- The tip has an explicit backward world-space goal from its saved position, then moves through the grip and 1.5 blocks beyond it during the forward stroke.
- The target and terminal wrap continue to translate with the same wind-up/forward offsets.
- WINDUP/THROWING target movement may reach 1.0 block per tick; normal capture remains at 0.65.
- Chain node velocity caps increase only during target pursuit and explicit whip steering. Idle and normal capture keep the existing cap.

### Reliable throw impulse
- Release velocity is queued and applied at the end of the target's own tick.
- ServerPlayer uses the existing direct motion packet, now sent after that deferred application.
- A Mob tick-tail Mixin applies queued impulses after that Mob's AI/movement logic.
- The bounded hand-off timeout releases a still-valid target with the outward/upward throw impulse rather than zero velocity.
- Build #154's segment-7 Player dismount anchor, collision grace, and throw velocity constants are not changed.

### Culling and idle review
- The client accepts a synchronized chain snapshot only when all 11 node coordinates are finite.
- Culling skips non-finite OBB bounds and falls back to a reach-expanded root bound if no finite part is available.
- The culling safety margin is widened to 0.75 blocks plus the existing yaw-interpolation margin. Frustum culling remains active.
- The approved idle wave constants, damping, base sweep and idle node-speed cap remain unchanged.

## 4. Build verification

**GitHub Actions Build #157: SUCCESS.**

- Code commit: `b5fe76ffe5fd3ae67d8bccbf1a2be04da7a47bc8`
- Run: [46727602533](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46727602533)
- Artifact ID: `15532560360`
- Artifact ZIP SHA-256: `4922e907614b5e48dd3c1398345853671c83f0eaf75b259373208150101c3911`
- Mod JAR SHA-256: `03dba63552aef98664e100f7f9dcdf05ac5439643ddb9b43323b7c0d9d416317`
- Sources JAR SHA-256: `c86f1c841312c14074b3ed494c80c72a3c65c08d22e77a62658f4b0f5391f167`

The downloaded artifact was extracted and inspected. The JAR contains `MobCaptureMixin`, and `create_kraken.mixins.json` registers it. Compiled bytecode inspection confirms the deferred release-impulse helper and the updated targeting, whip, finite-sync and culling methods. This establishes compile/package and artifact contents only; it does not establish that Mixin injection or gameplay behavior works in a live Minecraft session.

## 5. Owner runtime matrix

1. Approach a stationary Player and several differently sized Mobs. Confirm the tip enters the torso/body volume instead of stopping above or just outside it.
2. Repeat while moving laterally and forward. Confirm the tip tracks the lower body point without hovering or overshooting.
3. Confirm the terminal three OBBs still make actual contact before WRAPPING begins.
4. Watch the backward wind-up. The visible tip itself should pull back about six blocks at the large scale; the captured target and terminal triangle should move with the grip rather than being dragged backward by themselves.
5. Watch the forward stroke. The tip should accelerate forward past the grip, the triangle should open, and the Player/Mob should receive a clear outward/upward throw.
6. Repeat multiple captures with Player and Mob targets. Confirm the throw vector is not overwritten by the target's own tick and the target does not merely fall.
7. Exercise the hand-off settle timeout deliberately. A still-valid target must receive the outward/upward recovery release rather than dropping with zero velocity.
8. Watch idle with no targets for at least one minute. Confirm the approved smooth sway remains unchanged.
9. Move the camera around the full bent chain and across chunk/frustum edges. Confirm no brief model disappearance; also confirm off-screen entities are still correctly culled.
10. Verify block collisions, the 42 OBBs, Player upright pose, segment-7 anchor and other-tentacle collisions remain intact.

Owner runtime approval: **pending**.

## 6. Notes / limits

No Minecraft runtime session was available to this source-editing pass. The new behavior must be checked by the owner in the game. The code change intentionally does not resize the root AABB, alter the model, modify the approved idle wave, or modify the Build #154 dismount anchor contract.
