# Tentacle capture, combat and escape behavior

Status: owner-approved future behavior requirements, 2026-11-30. This document records the intended gameplay and procedural behavior. It does not claim that these mechanics are implemented.

## 1. Design principle

A tentacle must behave like a flexible, intelligent appendage that physically interacts with its surroundings. Captures and attacks are performed by the chain wrapping, contracting, bracing, moving and uncoiling. Do not replace these actions with passenger mounting, a target attached to the tip, teleportation, or a full-chain rigid animation.

The current idle and XPBD chain remain the baseline. New behavior supplies goals, constraints and physical impulses; the simulation remains responsible for the actual node motion and shape.

## 2. Escaping a block enclosure

A tentacle must recognize when it has become enclosed or effectively trapped by blocks. A square of blocks around it is the owner's example; the detector should identify a genuinely constrained/enclosed situation rather than trigger whenever a single segment brushes against an ordinary wall.

Intended response:

1. The tentacle recognizes sustained obstruction around its available movement paths and that ordinary movement cannot make progress.
2. It sharply recoils backward, moving the chain away from the blocked direction.
3. It braces its rear portion against the obstruction behind it. The rear contact is used as a physical brace, not as a teleport anchor.
4. It then performs a short, forceful forward burst. During this burst it breaks the permitted blocks directly in its path and pushes through the enclosure.
5. The burst uses the short sound cue previously agreed with the owner. Do not invent a different sound or substitute a generic explosion sound. The exact sound asset/registry ID must be recovered from the original discussion or existing assets before implementation; it is not recorded in the currently available design files.
6. After clearing the obstruction, it returns to its assigned task or normal behavior.

The purpose is to prevent a player from permanently sealing a tentacle inside a block cage. Block destruction is limited to the escape burst and the actual obstruction path. The exact block eligibility rules (for example, protected or unbreakable blocks) remain to be defined before implementation; do not silently make every block destroyable.

## 3. Wrapping and restraining Mobs and players

A successful capture is a **procedural wrap around the target's body**, using several appropriate chain segments and contact points. The tentacle must visibly curve around and close around the target, then tighten into a restrained state.

Explicit requirements:

- The target is not seated on the tentacle tip.
- Do not use vanilla passenger/vehicle mounting as the capture representation.
- Do not attach the target to a single point or teleport it to a fixed offset.
- The tentacle follows the target's body volume with multiple segment contacts; the chain itself forms the visible loop/coil.
- Closing and tightening are procedural. The tentacle continues to respond to the target's size, the current chain pose and contact constraints.
- A captured Mob or player is restrained and cannot simply walk or jump out through the coil.
- For a captured player, the intended escape counter is to sever/detach the tentacle that is holding them. Do not add an ordinary struggle timer or a simple movement-key escape unless the owner changes this rule.
- Capture and restraint state must be server-authoritative and synchronized; client animation must display the same wrap and release state.

The exact wrap topology and the number of segments required for different target sizes must be derived from the available rig and tests, not hardcoded to the current oversized model.

## 4. Slam attack

After wrapping a target, a tentacle may perform a slam:

1. Keep the target held by the wrap.
2. Move/lift the wrapped target with the chain.
3. Drive the target down onto a **solid supporting surface**.
4. The impact surface may be solid ground or a physical ship deck. It must be detected from actual block collision geometry or the ship's SubLevel collision geometry.
5. Do not count a hit against empty air or unsupported water as a valid slam impact.

The slam should be driven by the actual tentacle chain movement and target contact/impulse. Avoid teleporting the target to the deck or using a purely visual animation that has no physical result.

## 5. Throw attack and procedural release

A tentacle may throw a wrapped target. The target remains enclosed while the tentacle accelerates and positions the chain for release.

Release occurs as the chain **procedurally opens/uncoils**. At the moment the wrap opens enough to let the target go, the target receives the resulting motion: the tentacle's current release velocity/inertia plus the deliberate throw impulse. Do not simply set the target to a destination coordinate or apply an unrelated instantaneous teleport.

The capture controller must clearly distinguish the restrained phase, the opening/release phase and the post-release recovery phase so that a target is not released before the chain visibly opens.

## 6. Severed tentacle and ragdoll lifetime

When the tentacle holding a player is severed/detached:

- the player is released from that capture;
- the detached tentacle stops participating in Kraken tasks and attacks;
- it enters a loose ragdoll state and remains in the world for **10 minutes**;
- at 20 game ticks per second, the intended lifetime is 12,000 game ticks;
- while in water, the detached tentacle floats at the water surface rather than sinking away;
- after the 10-minute lifetime, the detached tentacle disappears.

The ragdoll must use the same model/segment rig and a physical loose-body response. This is a detached appendage state, not a new living AI agent. Exact collision, damage and persistence rules for the severing interaction remain implementation details.

## 7. Model resize and scale independence

The owner is resizing the current tentacle model smaller. The current model's size is temporary and must not become a gameplay constant.

Derive, from the actual model and simulation data:

- chain rest lengths and total reach;
- segment dimensions and collision geometry;
- target wrap/contact positions;
- retreat, brace and escape-burst distances;
- slam reach and throw release point;
- any radius/threshold used by target selection and obstacle detection.

Use the parsed Blockbench model, segment pivots, the shared SegmentPose, OBB geometry and chain rest lengths. When the asset is rescaled, behavior should follow the new dimensions without a manual rewrite of dozens of numeric constants. Any deliberately scale-independent timing or tuning parameter must be identified as such.

## 8. Suggested behavior-state extension

The current first AI pass only has IDLE, APPROACHING and CONTACT. A future implementation may extend it with explicit states such as:

- WRAPPING and RESTRAINING;
- SLAM_PREPARATION and SLAM_IMPACT;
- THROW_PREPARATION and RELEASING;
- ESCAPE_WINDUP and ESCAPE_BURST;
- SEVERED_RAGDOLL and RECOVERING.

These are proposed state names, not a demand to use these exact enum identifiers. State transitions must be driven by actual chain progress, contacts, target state and obstruction results. Do not implement all transitions as timers alone.

## 9. Open implementation decisions

Before coding the corresponding mechanics, resolve and document:

- the exact already-agreed escape sound asset/registry ID;
- which block states are eligible for escape-burst destruction;
- how to detect an enclosure robustly without triggering against ordinary walls;
- the wrap/contact arrangement for the resized tentacle;
- the target support/impact test for ordinary terrain and Sable ship decks;
- the exact severing interaction, persistence and multiplayer ownership behavior.

Until those points are resolved by the asset, prior discussion or owner testing, do not invent values or substitute mechanics.

## 10. Current implementation boundary

As of the current controlled-capture pass, the approach brain targets Mobs and Players and adds a first procedural wrap, server-side hold and automatic throw. Slam, damage, block-breaking escape, severing and detached ragdoll are still design requirements only.


## 11. Player target testing and non-homing approach

Players are now eligible approach targets so the owner can test the tentacle directly. Spectator players are excluded. The initial approach does not mean capture: the tentacle only steers toward the near-facing surface of the player's bounding volume. It does not mount, restrain, teleport, or damage the player.

The approach brain intentionally avoids perfect auto-aim. It observes only a visible target surface point at discrete intervals, smooths a capped velocity estimate, predicts only briefly and uses last-seen memory for a short interval after the target becomes occluded. It does not continuously read a hidden player's position through walls. This is a sensing/approach layer, not a combat implementation.


## 12. Implemented first procedural capture and throw prototype

The first capture loop is implemented for both Mobs and Players:

1. Approach continues until the tip is within the surface-contact distance.
2. `WRAPPING`: over 24 ticks, the distal chain nodes are spring-guided around a coil calculated from the target AABB and the actual chain link lengths.
3. `HOLDING`: the server-side capture manager claims the LivingEntity and the Entity.move Mixin blocks its movement. The player collision-shape and SAT ejection paths are bypassed during the hold. Hold duration varies from 55 to 145 game ticks for each capture.
4. `THROWING`: the chain opens over 14 ticks. As the opening completes, the target is released with an outward impulse and a fraction of the tip's measured world velocity.
5. `RECOVERING`: the chain continues to uncoil for 18 ticks before normal searching resumes.

This is not a passenger mount and does not teleport the target. No damage is applied. The wrapping path currently guides the distal four nodes around the target's horizontal body bounds; it is a first procedural hold, not the final whole-body multi-coil capture rig. Slam, block-breaking escape, severing and detached ragdoll remain unimplemented.

The owner has changed the earlier persistent-capture escape requirement for this prototype: the initial behavior now releases and throws after a variable hold period. A future persistent hold mode may still use the severing/ragdoll counter, but it is not part of this pass.


## 13. Build #104 restart — preserve capture while adding terminal visual triangle

The Build #104 capture manager and Entity.move Mixin are retained unchanged. Player and Mob capture continues through the original LivingEntity claim and server movement substitution; this branch does not introduce passenger mounts, post-tick player controllers or scripted movement trajectories.

The final three physical links (model segment indices 7–9) form a triangular enclosure during WRAPPING. Angular geometry comes from their actual rest lengths, while only neighboring terminal bend constraints soften. Link-distance constraints and proximal-chain physics remain active. Player lift is raised to 2.4 blocks or 1.35 times player height; Mob lift stays on the original Build #104 value.

The base slowly rotates while searching, turns smoothly toward a target, then holds its yaw during all capture/release phases. Root entity collision is disabled; the root AABB remains a broad-phase/indexing envelope while the 42 model-derived OBBs remain the physical geometry. The model's light probe samples near the base, and renderer culling uses the union of model OBB bounds across the previous/current poses. See `TEST_REPORT_022_BUILD104_FOUNDATION_ROTATING_BASE_TRIANGLE_AND_CULLING.md`.


## Build #116 verification

Build #116 passed compilation and packaging on `rebuild/build104-foundation`, commit `c14caabe83688528879895854b5e4763d746fa51`; Actions run [46516192183](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46516192183), artifact ID `15425271574`. ZIP SHA-256: `50a3b8e2261866ad76b0b974286e1d5b43a6422ad43e192976504b2b3c61b2d4`. Runtime acceptance remains pending.


## 14. Build #117: body contact, triangle settle, shared lift and throw clearance

The target approach point is on the nearest X/Z side of the target bounds at its vertical center, not the upper AABB face. This prevents a tip above the target from treating the top of the head as the contact point. Capture starts when the final three segment OBBs SAT-intersect the target bounds. The contact solver skips outward impulse against the currently assigned target so the Mob is not pushed away from the arm trying to hold it.

The terminal three-link triangle has a stronger wrap spring and 30 ticks to close before lift begins. Player and Mob lift use the same `min(10 blocks, 65% of chain reach)` rule; LIFTING lasts 24 ticks to match the capture manager's existing 0.65-block-per-tick displacement limit.

At release, a Player moving outward quickly from the source tentacle is ignored by that tentacle's virtual OBB colliders and SAT separation. World-block collisions and other tentacles remain active. This is a directional collision filter, not a passenger, teleport or scripted movement controller.

Target selection now prioritizes base distance and can switch to a materially nearer candidate. Root yaw is eased with a damped angular velocity, entity tracking updates each tick, and culling OBB bounds are cached once per client tick. See `TEST_REPORT_023_TARGET_CONTACT_LIFT_AND_MOTION_STABILITY.md`. Build #117 compile/package verification passed; runtime acceptance is pending.


## 15. Build #124 — segment-3 anchor, absolute lift budget and Player movement attempt

This section supersedes the provisional lift rule and yaw description in section 14. Build #124 changes the target attachment point and its height budget:

- The last three links are indices 7–9. Counting from the tip: index 9 is wrap link 1, index 8 is wrap link 2, and index 7 is grip link 3.
- The target is positioned against the actual world-space midpoint/support surface of link 3 (segment index 7). It is not seated on the tip. Links 8 and 9 form the rest of the triangle.
- For `tentacle_small`, target feet are capped at 10 blocks above the tentacle root, not 10 blocks above the target's starting location. The limit is lowered further when horizontal distance or the first seven links' usable reach cannot support that height. The final three links are reserved for the wrap. `tentacle_big` scales this nominal cap by its model-scale ratio.
- The target follows the live segment-7 support point. The solver uses a fixed copy of the initial capture AABB plus the planned lift offset; it does not repeatedly move the already-moved live AABB.
- Captured ServerPlayers receive one ordinary `Entity.move` opportunity from `ServerPlayerCaptureMixin`, which reuses the existing capture manager and movement substitution. This is not yet owner-runtime-approved; verify client synchronization and server packet reconciliation before declaring Player lift fixed.
- Target-facing yaw uses a proportional wrapped-angle controller: clamp error to ±30 degrees and apply 0.36; idle sweep remains 0.12 degrees/tick.

Exact formula, code files, build hashes and owner test matrix: `TEST_REPORT_024_TERMINAL_ANCHOR_SAFE_LIFT_PLAYER_MOVEMENT_AND_ROTATION.md`. Build #124 compiles and packages successfully; Minecraft runtime behavior remains pending.

## 16. Build #138 — vertical support grip and upright Player passenger transport

This section supersedes the Build #124 attachment description in section 15 and older descriptions that explicitly prohibited passenger mounting.

The final three chain links form a vertical triangle. Segment index 7 (the third link counted from the tip) is the lower support bar under the target. Segment 8 runs from one end of the bar to the upper apex; segment 9 returns to the opposite end. The target feet follow the actual midpoint of segment 7 with a small clearance. The three points are generated from the real link lengths; no decorative triangle or replacement hitbox is used. During capture, the terminal bend constraints receive progressive extra compliance while the link-distance constraints remain active.

Mobs continue using the original capture-manager movement substitution. For Players, the existing TentacleEntity becomes a hidden passenger position carrier. Its synchronized CompoundTag anchor stores exact double-precision world coordinates and updates from the target's desired feet position, which follows segment 7. This normal passenger path replaces the old Player-only movement attempt and avoids depending on movement packets to advance a stationary Player.

The Player remains visually upright: the client pose Mixin injects at the head of `PlayerModel.setupAnim`, after vanilla has set the riding flag but before the model applies the sitting pose. It clears `EntityModel.riding` whenever the Player's vehicle is a `TentacleEntity`, so the result does not depend on synchronized capture-lock timing. The passenger anchor is the Player's feet position; the carrier adds the Player's own vehicle-attachment vector before returning the passenger-riding position, compensating for vanilla's later subtraction and keeping the Player at segment 7. The client collision path also skips tentacle OBB injection and SAT ejection for a Player riding that same `TentacleEntity`, while retaining physical OBB collision for all other Players. Shift/manual dismount is blocked on both client and server while capture is locked. On intentional release the lock is cleared before dismount, after which normal release velocity is applied. There is no visible Armor Stand, sitting animation, prompt or chat hint.

The root uses the Ancient Nature stationary follow factor (0.08) with a ±30-degree wrapped error cap; idle sweep remains 0.12 degrees per tick. Yaw stays locked while the target is wrapped, lifted, held or released.

Build #138 compile/package verification passed. Runtime acceptance is still pending. See `TEST_REPORT_025_VERTICAL_SUPPORT_TRIANGLE_PLAYER_ANCHOR_AND_STATIONARY_YAW.md`.

## 17. Build #150 — Player feet anchoring, standing controls and terminal wrap articulation

The Player remains an invisible passenger of the existing `TentacleEntity`, but the position contract now accounts for vanilla's passenger offset. The synchronized anchor stores the desired world-space feet point at segment 7. The carrier returns that point plus the passenger's own vehicle attachment vector; vanilla subtracts the latter during its passenger update, leaving the Player entity's feet at segment 7. The same tentacle's virtual OBB collision insertion and SAT ejection are skipped for that passenger so the collision resolver cannot push it away from the support bar. Other Players still collide with all tentacle OBBs.

The upright pose is applied at the head of `PlayerModel.setupAnim`, after the renderer sets its riding flag and before Humanoid/Biped animation applies seated limbs. During capture, Shift-to-crouch, `isCrouching` and `Pose.CROUCHING` are blocked; the capture manager resets the Player to `Pose.STANDING` on grab. Manual dismount remains blocked by the synchronized capture lock until intentional release. The user sees no seat entity, Armor Stand or Shift/chat prompt.

The three-link vertical wrap continues to use segment 7 as the lower support. The last two bend constraints (indices 7 and 8) are progressively softened to a maximum added compliance of 8.0; the transition bend (index 6) is softened by at most 0.35. Link-distance constraints remain unchanged. Wrap muscle strength is 2.8 and the wrap closure lasts 42 ticks before lifting. This lets the terminal joints fold around the target without making the links stretch.

Build #150 compiles and packages successfully, but runtime acceptance remains pending. See `TEST_REPORT_027_PASSENGER_POSE_ANCHOR_AND_OBB_SELF_COLLISION.md` for the exact owner matrix. The general approach/target selection algorithm was not broadly rewritten in this pass; target response still needs owner testing.


## 18. Player pose injection runtime contract

The Player-only pose branch is attached to `PlayerModel.setupAnim`, whose runtime descriptor expects a `LivingEntity` first parameter. The Mixin handler must therefore accept `LivingEntity`, then test `instanceof Player` and the `TentacleEntity` vehicle before clearing `EntityModel.riding`. A handler that accepts `Player` is rejected during client model-layer/resource reload and prevents startup from completing. This signature correction does not alter capture or passenger behavior; see `TEST_REPORT_028_PLAYER_POSE_MIXIN_DESCRIPTOR_FIX.md`.


Build #151 compiled and packaged the corrected handler successfully; the bytecode descriptor matches the runtime's `LivingEntity` expectation. This does not validate Player capture at runtime. See `TEST_REPORT_028_PLAYER_POSE_MIXIN_DESCRIPTOR_FIX.md`.


## 19. Player release packet handling

The server removes the Player from the capture claim, clears the capture lock, stops riding the tentacle and then applies the throw velocity. The client must not cancel the server-authoritative passenger removal based on a stale synchronized lock. The stopRiding guard therefore runs only on the logical server; Shift/crouch suppression remains on both sides. See `TEST_REPORT_029_CLIENT_PASSENGER_RELEASE_FIX.md`. Runtime approval remains pending.


Build #152 compiled and packaged the server-authoritative dismount guard. The uploaded artifact and bytecode were inspected, confirming that only the logical server cancels `stopRiding` while capture-locked; the client accepts the server passenger removal. Minecraft runtime approval remains pending. See `TEST_REPORT_029_CLIENT_PASSENGER_RELEASE_FIX.md`.


## 20. Keep the throw release point clear of the releasing tentacle

The current passenger anchor and release velocity remain unchanged. Immediately after detaching a Player, the releasing tentacle's virtual segment collision shapes must not lift or displace that Player to the top of an AABB before the throw impulse takes effect. A short 12-tick grace excludes only that Player from the releasing tentacle's virtual OBB/AABB insertion and SAT correction. World blocks and other tentacles continue to collide normally. Build #153 adds this correction; runtime approval is pending. No new backward wind-up or forward strike phase is included in this pass. See `TEST_REPORT_030_RELEASE_AABB_SNAP_GRACE.md`.


Build #153 has passed compilation and packaging. The artifact's source and bytecode confirm a 12-tick release-only collision grace for the specific released Player and releasing tentacle. The current throw trajectory, release anchor and velocity are unchanged. Do not add the proposed backward wind-up/forward strike until the owner confirms that the AABB snap is fixed. See `TEST_REPORT_030_RELEASE_AABB_SNAP_GRACE.md`.


## 21. Player release: post-removal dismount callback and owner velocity packet

The saved segment-7 feet anchor remains authoritative through dismount. Vanilla calls the old vehicle's dismount-location method only after removing the Player from its passenger list, so the override must not gate the anchor on `hasPassenger`. The Player now always receives the stored anchor when the old vehicle is a tentacle. After `stopRiding` completes and the server applies the existing throw velocity, a direct motion packet is sent to the owning ServerPlayer connection; ordinary tracker flags remain set for observers. The Build #153 12-tick release grace, world-block collision and other-tentacle collision are unchanged. No root AABB resize or throw tuning change is included. See `TEST_REPORT_031_DISMOUNT_ANCHOR_AND_PLAYER_VELOCITY_SYNC.md`; Build #154 CI compile/package and artifact inspection passed; the owner later confirmed the Player release anchor and throw work in-game.


## 22. Procedural tip-to-support hand-off, forward wind-up and synchronized release

The terminal capture remains the three real links 7–9: link 9 is the tip, link 8 is the second link from the tip, and link 7 is the third link from the tip and the final support bar. The target is no longer held at its original capture position for all 42 WRAPPING ticks and then moved to segment 7 in one step.

During WRAPPING, the Player passenger anchor or Mob capture-manager destination follows a cubic hand-off path whose control points are the actual world-space midpoints of links 9 and 8, with the endpoint at the live segment-7 support feet position. The same 42-tick wrap progress drives the physical triangle closure. The hand-off is therefore tied to the real chain pose, not an independent animation. LIFTING starts only after the target is close to the segment-7 support. If that support is not reached within a further 16 ticks, the capture is released in place rather than snapping the target to the anchor.

WINDUP now moves both the target and the simulation's wrap bounds backward from the saved segment-7 grip point. THROWING advances the target and the triangle forward. The triangle begins opening during the forward stroke; release occurs at tick 8 of the 10-tick stroke, when the smooth forward trajectory is still moving quickly and the triangle is already substantially open. RECOVERING starts with the exact remaining open fraction from the release tick and continues toward fully open. It no longer resets wrap progress to a closed triangle after release.

Target sensing samples the visible target every game tick. Duplicate observations in one tick no longer blend a zero displacement back into the velocity estimate. The estimate also uses the LivingEntity's reported movement, has a higher bounded speed, and applies a short visible-target lead. Occluded-target memory remains capped at three ticks of prediction and 35 ticks of retention; this is not wall-hacking.

Build #155 compile/package and artifact inspection: **SUCCESS**. GitHub Actions Build #155: **SUCCESS** on code commit `795a5d9ca4783bf6bb7a5444974872281d6be610`; run [46715745302](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46715745302), artifact ID `15524860255`. Artifact ZIP SHA-256: `6fc8165611e22fa992a6e4bc2339808e5c07780057e294828acb89d7a9004575`; Mod JAR SHA-256: `0d0fc1a8d4114c6e31e8c72bec966e36013109c79cca626e3c6f624b0675a1b6`; Sources JAR SHA-256: `548909f1560b47d7b05271772554f275fd79146193a24a0001a14aaa34e44642`. The downloaded ZIP, Sources JAR and compiled bytecode were inspected. The artifact contains the model-pose-derived segment 9/8 midpoint hand-off, one-tick sensing, the tick-8 release and the continued-opening recovery progress. This verifies compilation, packaging and artifact contents only; owner runtime approval is pending. Owner runtime testing remains required. The segment-7 dismount anchor, Build #154 direct ServerPlayer motion packet, world-block collision and other-tentacle collision remain unchanged.


## 23. Build #156 — torso acquisition and tip-driven throw wind-up

Approach sensing now aims at an inset point inside the lower torso/body volume: 40% of the target AABB height from its feet, with the horizontal point moved inside the X/Z bounds. The capture transition still comes from real terminal OBB contact.

The throw preparation is now a motion of the appendage itself. The tip moves backward relative to its saved position by three average model-derived link lengths, while the wrap and captured target follow the same backward offset. The tip then accelerates forward and follows through 1.5 blocks beyond the grip while the triangle opens. Normal target movement remains capped at 0.65 blocks/tick; wind-up and throw use a 1.0-block/tick cap. Chain node velocity limits are raised only during target pursuit and whip states, not during the owner-approved idle motion.

Release impulses are applied at the target's own tick tail after Mob AI has completed. ServerPlayer motion is synchronized after that application. The bounded wrap-handoff timeout now releases with the outward/upward impulse rather than a zero-velocity drop.

Transient renderer disappearance is mitigated by rejecting non-finite client chain snapshots, filtering invalid OBB bounds from culling, and increasing the culling safety margin. This does not disable frustum culling or permit rendering through walls.

See `TEST_REPORT_033_BODY_AIM_DEFERRED_THROW_WHIP_AND_RENDER_CULLING.md`.


Build #157 GitHub Actions compile/package verification: **SUCCESS** on code commit `b5fe76ffe5fd3ae67d8bccbf1a2be04da7a47bc8`; run [46727602533](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46727602533), artifact ID `15532560360`. Artifact ZIP SHA-256: `4922e907614b5e48dd3c1398345853671c83f0eaf75b259373208150101c3911`; Mod JAR SHA-256: `03dba63552aef98664e100f7f9dcdf05ac5439643ddb9b43323b7c0d9d416317`; Sources JAR SHA-256: `c86f1c841312c14074b3ed494c80c72a3c65c08d22e77a62658f4b0f5391f167`. The downloaded artifact was extracted and inspected. The JAR contains the new `MobCaptureMixin` and registers it in `create_kraken.mixins.json`; `javap` confirms the deferred impulse helper, body-aim/whip methods and finite sync/culling code are compiled. This establishes compile/package and artifact contents only. Player/Mob runtime behavior and Mixin application remain pending owner testing.


## 24. Build #158–#162 — current hunting and capture behavior

This section is the current implementation snapshot and supersedes older values in the historical prototype sections above wherever they conflict.

### Perception and target memory

The tentacle searches eligible LivingEntity targets. It samples line of sight from four points on the real distal chain: the tip and model-segment midpoints 9, 8 and 7. Each point casts a block-collision ray toward an inset lower-torso point in the target AABB. At least one clear ray is required for a fresh observation; this is not through-wall detection.

The target memory window is 50 ticks (2.5 seconds). Motion prediction is bounded to at most three ticks, with a 1.25-tick lead while the target is currently visible. The candidate broad phase rejects targets whose closest AABB point is already outside 90% of model-derived maximum chain reach before the four perception rays are attempted. Maximum candidate list size is 16.

### Search, pursuit, and losing a target

Without a target, the tip follows a larger multi-frequency 3D sweep relative to average model link length: X amplitude 0.55 links, Y 0.18 links and Z 0.42 links. Search steering is 0.022; idle base yaw rotates 0.22 degrees per game tick.

A newly assigned target is held for at least 30 ticks before a merely better score can replace it. Invalid/dead targets and targets whose observation memory expires can still be dropped. On a direct, visible APPROACHING path, steering ramps from 0.16 to 0.58 as the tip closes from 2.5 to 1.5 average link lengths. This close-range motor does not run while navigating around an obstacle or in a blocked state.

When a still-living target is lost after a recent observation, the brain stores a frozen torso-height last-known point and investigates around it for 60 ticks (3 seconds). The base turns toward that point; the tip performs a small 3D sweep and uses the existing local detour routine if a block obstructs the goal. A newly acquired visible target cancels the investigation. The tentacle does not continue reading a hidden target's current position.

Obstacle navigation remains a local waypoint method around the first blocking collision shape, with stall detection and retry. It is not a global 3D pathfinder.

### Contact and capture

The capture transition now requires actual OBB contact from segment 9, the physical tip link. The following wrap closes the existing terminal triangle through segments 8 and 7. WRAPPING remains 42 ticks, the segment-9/8-to-segment-7 hand-off remains pose-derived, and the visible HOLDING interval is 36–56 ticks (1.8–2.8 seconds). Existing Player passenger/dismount synchronization and capture release code are not changed by Builds #158–#162.

### Physics and scope boundaries

These builds do not replace the XPBD solver, node constraints, damping, four physics substeps, ten solver iterations, the model-derived 42 OBBs, or Sable ship-contact force resolution.

This is still one autonomous tentacle brain. Standalone summoned tentacles have separate owner UUIDs; there is no central Kraken body, no shared group task board across real body mounts, and no multi-tentacle role allocation yet. The current target type is still LivingEntity; the AI does not yet classify or hunt Sable/Aeronautics ships. Sound assets, ship restraint, body integration, slam, structural damage, severing and detached ragdoll are not added here.

### Build verification and runtime boundary

Build #158 GitHub Actions compile/package: **SUCCESS** on code commit `bdddaacc883557a00d975e67dd735579981942f4`; run [46744484698](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46744484698), artifact ID `15538519057`, artifact SHA-256 `d7f3e6d9d6e014b4239d1e55391182aff4412b1f0c8585579ae204c2f4b69ff3`. This verifies CI compilation and packaging only; it does not claim Minecraft runtime acceptance.

Build #159 GitHub Actions compile/package: **SUCCESS** on code commit `d2506440493f8a979b80743ae7bce01f79f2524d`; run [46744841585](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46744841585), artifact ID `15539723171`, artifact SHA-256 `772503f7b5ba8fbac76868cbe0ee7000b1b812a04b3a782744c7fffdc770c0de`. This verifies CI compilation and packaging only; it does not claim Minecraft runtime acceptance.

Build #160 GitHub Actions compile/package: **SUCCESS** on code commit `14ada375b20f6fffeb0db98a96924fe627d34ee5`; run [46745114011](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46745114011), artifact ID `15538259390`, artifact SHA-256 `ba00d6ced1aae16de93a8966efc8b8fad8285e704d6a8fd767911abaaa5bfcfc`. This verifies CI compilation and packaging only; it does not claim Minecraft runtime acceptance.

Build #161 GitHub Actions compile/package: **SUCCESS** on code commit `e893e018846aefa58ef93b01d9169cdb447a8dee`; run [46745334554](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46745334554), artifact ID `15539089146`, artifact SHA-256 `f84cbcbd5b884a397a0109275ca0f6cc4457ae43ff0bf05c2201e507deb4779a`. This verifies CI compilation and packaging only; it does not claim Minecraft runtime acceptance.

Build #162 GitHub Actions compile/package: **SUCCESS** on code commit `edc9fce842672e60df7f36cf8b62c451cac846bb`; run [46745887271](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46745887271), artifact ID `15541405018`, artifact SHA-256 `dfa179a0ac9c0be2fa989651580526dea65f098c1867d8b011fc4f34366cfeb4`. This verifies CI compilation and packaging only; it does not claim Minecraft runtime acceptance.

All five builds passed compilation and packaging. Minecraft runtime acceptance for the new hunting behavior remains pending owner testing. Performance claims also remain pending; profile one, three and six attached tentacles in a populated scene before claiming a tick-cost improvement.


## 25. Search orientation update

Build #165 replaces the old constant one-direction yaw increment during idle search with a bounded sinusoidal sector scan. The base sweeps 48 degrees to either side of its heading over a 180-tick (9-second) period, then reverses smoothly. Each tentacle has a UUID-derived phase offset. When it has a visible target or is investigating a last-known position, the existing focus-follow turn takes priority. Capture-phase yaw lock is unchanged.


### Build #165 CI verification

Build #165 GitHub Actions compile/package: **SUCCESS** on commit `4c377717d136a9df9ba2800a3c5886639124c084`; run [46749774435](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46749774435), artifact ID `15541478273`, artifact ZIP SHA-256 `c761ea1bda0a2e3a4b61bd270e12524f80f232d5a7fe05201f9bdb98e7b0c15d`, mod JAR SHA-256 `aa366e6f97c48c29b316ba18d2900f96cdeae73a2a223eaeea627906bb8eedcf`. The downloaded artifact was inspected and contains the compiled `TentacleEntity.class`. This is compile/package verification, not Minecraft runtime acceptance.


## 26. Root yaw uses last-observed target memory

The root's target-facing turn must not read a LivingEntity's current bounding-box center after it has become occluded. `TentacleBrain.facingFocusPosition()` now reconstructs root focus from the stored last-seen feet position, observed dimensions and bounded velocity estimate for at most the existing 50-tick memory window. After the target assignment is dropped it may use the frozen 60-tick investigation point. With no valid focus, `TentacleEntity.updateBaseRotation()` falls back to the Build #165 bounded sinusoidal sector search. The sector width/period, target-follow gain and capture-phase yaw lock are not changed.


### Build #166 CI and artifact verification

Build #166 GitHub Actions compile/package: **SUCCESS** on commit `6f8698ba517cd5d6afe533a5b45aa3bdd59ed917`; run [46750564789](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46750564789), artifact ID `15542950174`, artifact ZIP SHA-256 `a9bfa4404ecc345bf506edc660d37763db121467e8c839e3b618ff4aad5ba6e1`, mod JAR SHA-256 `153672826dc6c4bd7db2113fe78308fb7d06aa6f4e8546fce60c579465b2efe5`, Sources JAR SHA-256 `7119b99e4c7d9aace72b729be894e4f332c7ade1fd413f59d4bdb40944731a6d`.

The mod JAR was downloaded and inspected. Bytecode confirms `updateBaseRotation()` calls `TentacleBrain.facingFocusPosition()`; the latter returns a focus reconstructed from recorded target observations and bounded velocity prediction while memory is valid, otherwise the frozen investigation position if active. The bounded idle search path remains the fallback. This is compile/package and bytecode verification only; Minecraft runtime acceptance remains pending.


## 27. Restore-safe root search phase

The per-tentacle phase for the bounded idle yaw sweep must derive from the entity's persisted UUID, not a temporary constructor UUID. The phase is now initialized lazily on the first server search tick and cached. The sector width, period, focus override and capture yaw lock are unchanged. A save/reload test should confirm phase identity and a smooth first scan from the current heading.


## 28. Capture ownership across independent tentacles

A target marked captured is not automatically captured by the current brain's tentacle. The capture manager stores an exact holder reference. `TentacleBrain.findCandidates()` must reject targets held by another holder, and `KrakenMind` must reserve a captured target only when `TentacleCaptureManager.isCapturedBy(target, thisTentacle)` is true. A stale assignment to a target held by a different tentacle is cleared so the appendage can select another visible candidate. A holder keeps its own target reserved during the full capture sequence. This does not grant separate tentacles permission to share a single ordinary entity capture, and it does not implement multi-point ship restraint.


## 29. External capture is not a lost-target investigation

When the current target is captured by a different TentacleEntity, KrakenMind clears that assignment using `clearTargetBecauseAnotherTentacleCapturedIt()`. This releases the stale target, navigation and observation state without creating a last-known-position investigation. The normal 60-tick investigation remains reserved for a target that was genuinely lost after recent observation. The holder continues its own existing capture sequence.


## 30. Replan immediately when a direct route becomes clear

When the tentacle has an active obstacle waypoint, the brain checks the direct tip-to-target block-collision ray. If the obstruction is removed and the direct path becomes clear, it drops the stale waypoint and resumes direct approach in the same tick. When the route remains blocked, the existing waypoint and stall/retry logic are preserved. This is local route recovery, not a global pathfinder.


## 31. Reset rejected obstacle preference with navigation context

The temporary rejected-waypoint penalty is scoped to the current target/navigation context. `resetNavigation()` now clears both the rejected point and its expiration tick. Same-target replanning still retains the penalty until expiry; target changes and capture-sequence resets no longer inherit stale obstacle preferences.


### Builds #167–#171 CI and artifact verification

Build #167: **GitHub Actions SUCCESS**; commit `08e39d403f61f2d281b34e5bfd8c78ba892ccf9a`; run [46751198838](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46751198838); artifact ID `15542932091`; ZIP SHA-256 `ca54495395a4803fc1b5dffb40ccfe7de0c48d4dd82f687c826747f76fe214b5`; mod JAR SHA-256 `27ca1c57f979e87ecb52317fca7d0bb26e13a392a1ce1b9f772805b554d379b1`; sources JAR SHA-256 `68ec08aa45e45804547619e490f0f679dfb8511d4630b79782556c528137c5e5`.

Build #168: **GitHub Actions SUCCESS**; commit `233ba3b1f04a96566c24ff155f0fb5693232ebd2`; run [46751481325](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46751481325); artifact ID `15541009693`; ZIP SHA-256 `481b81d4a1eb08a034874edb14418bef2c17b174ef4c5bab8bfe9127dceabf58`; mod JAR SHA-256 `446f2dece2df9cce24eed3d6d752c15275774b650e46f0df550a968e90b3ab8a`; sources JAR SHA-256 `fc3c3b0fc7181acbb7825666f244056bdba9fac4586c5e5f1bd4c87a4842a587`.

Build #169: **GitHub Actions SUCCESS**; commit `4023881d43fdcf08df5859a5a9b98fa4daebd43c`; run [46751999223](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46751999223); artifact ID `15543112935`; ZIP SHA-256 `3c7f79e3dcfdce85ecac409990b75aafd73d8d02f8cb4f26ca9a3d6c176c329e`; mod JAR SHA-256 `2bf5ce5aad332fa1b647334ab7391638af191b4e18bcc9d67fbcf7a75dc91e37`; sources JAR SHA-256 `637cc6bd982503979b20078ed9ecce8afc071a441b2e1a1f6eec46f092935dda`.

Build #170: **GitHub Actions SUCCESS**; commit `6ff1186b366b62aa2b8a0574eef200d9637b21ff`; run [46752292365](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46752292365); artifact ID `15541919911`; ZIP SHA-256 `3c49cc34745fed7bead61baee0360f971aa02f536d50d52c2419d08f970c7c2a`; mod JAR SHA-256 `17c769f0a13f7218634ccf644fd133f94a67a38aac7385ebba63ec3a599ce914`; sources JAR SHA-256 `b72f97d09442dcad115581dc6888b9ec9139b75cdaff7ca3c7a0ca6a69da507f`.

Build #171: **GitHub Actions SUCCESS**; commit `7aeb22b4526518046ad5a0eddf149fbcf3e1675b`; run [46752530612](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46752530612); artifact ID `15543690964`; ZIP SHA-256 `ca7c0633077b1cff896b9c5f9daeacc544bb6b8874cbcd03a64b5ce3f41b6df1`; mod JAR SHA-256 `7e04ddbe8be93e96122de4cba5dc24885b3929a97705a15e4e9cf141c4e3ffd4`; sources JAR SHA-256 `db178207c66f39988d020db826b58f57e3f5162216621c38cecb15b2d88a879b`.

Each artifact was downloaded and inspected. Build #167 bytecode confirms lazy UUID-derived root search phase. Build #168 confirms exact capture-holder identity is used in candidate discovery and KrakenMind. Build #169 confirms a target held by another appendage is cleared without creating an investigation. Build #170 confirms stale detours are dropped when the direct ray clears. Build #171 confirms rejected waypoint memory is reset with navigation context.

These are compile/package and bytecode checks only. Minecraft movement, capture ownership in multiplayer, save/reload behavior and showcase quality remain pending runtime testing.

## 25. Owner correction — no free exploration and model-relative lift

The owner rejected the autonomous exploratory movement because unassigned tentacles drifted into the floor, ship surfaces or water instead of staying available for a useful target. Builds after this correction must not reintroduce tip-probing or idle root scanning.

- With no assigned LivingEntity target, the brain returns the current simulated tip position as its goal and reports zero target steering. The XPBD solver's ordinary baseline idle muscle and physical contacts remain; this change removes only the intentional directed search sweep.
- Last-known-position investigation is removed. Losing a target no longer creates a 60-tick 3D scan around its former position.
- The former ±48-degree idle sector sweep remains removed. Build #174 aligns the quaternion using the actual first-link rest direction and returns the root smoothly to identity when target focus is lost.
- Target perception remains active: KrakenMind evaluates eligible visible LivingEntity candidates from the four distal sensor points, with multiple body aim points and world/SubLevel line-of-sight. Target pursuit uses the bounded volumetric pathfinder documented in section 26; the old single-block detour is removed. Capture reservation and terminal links 9–8–7 remain.
- Sable ship-observation telemetry is not part of this movement behavior. `ShipObservationProbe` only logs nearby physical SubLevel measurements and does not steer or assign a target; it is intentionally unchanged.
- Capture lift now targets the target-feet height at 70% of the tentacle entity hitbox, measured from the hitbox bottom. The previous 70%→25% interpolation is removed. The requested delta is capped by the remaining proximal-chain reach after horizontal distance and the 0.95 safety factor.
- WRAPPING, the pose-derived segment-7 hand-off, LIFTING timing, HOLDING, wind-up, throw/release and recovery remain unchanged.

See `TEST_REPORT_048_EXPLORATION_REMOVAL_AND_MODEL_RELATIVE_LIFT.md` for the search-removal history. Build #174's root-axis correction and 70%-from-hitbox-bottom lift supersede its earlier interpolation rule; see `TEST_REPORT_049_NEUTRAL_POSE_RESTORE_AXIS_AND_SEVENTY_PERCENT_LIFT.md`.
## 26. Volumetric passage, reverse route and cooperative Player pursuit

The initial single-block detour is superseded by the bounded volumetric pathfinder. An arm tests candidate movement against actual world collision shapes and Sable SubLevel collision geometry, searches for a passable 3D route through an opening, follows cached waypoints, and records its actual tip trajectory. On target-memory expiry or after a completed capture/release sequence, it reverses that saved trajectory; only a return leg that becomes blocked or stalls is replanned.

For a Player, KrakenMind may assign one arm as the primary CAPTURE arm and one arm as a FLANK assistant. The helper approaches the far side relative to the primary and does not start a duplicate capture. This is team positioning, not multiple capture claims on one target.

Perception uses discrete distal sensors and several candidate body-surface points. Ordinary block and Sable SubLevel occlusion are both respected. Visible samples update bounded velocity/acceleration and Player-facing estimates; hidden movement is only extrapolated briefly with declining confidence. No hidden live target coordinates are used as a steering goal after observation memory expires.

For manually summoned showcase arms, apply the same scoreboard tag `kraken-team:<id>` to put them in one coordination group. The explicit body-owner UUID/mount-index attachment remains the production authority and overrides this test grouping. See `TEST_REPORT_050_THROUGH_HOLES_REVERSE_RETREAT_AND_PREDICTIVE_TEAMWORK.md` for limits and runtime cases. Compilation/package success is not a substitute for in-game opening, retreat, pincer and Sable SubLevel tests.
 
## 27. Build #177 — route-driven root control, closure-gated capture and mandatory open-space extraction

Build #175 was rejected by the owner in runtime testing. The supplied log showed two manual tentacles with mount=-1 under different owner UUIDs, both selecting the same Player as CAPTURE_TARGET, with no FLANK_PLAYER assignments. The root also continued to focus the Player while the tip followed route waypoints, creating conflicting control targets. The screenshot showed a loose terminal wrap rather than a convincing triangle.

Build #177 applies these corrections:

- Manual standalone tentacles without an explicit owner or team tag share a deterministic default test owner per dimension. kraken-team:<id> creates an explicit test group; distinct IDs separate groups. attachToKraken(ownerUUID,mountIndex) remains the production authority and takes precedence.
- facingFocusPosition() prefers the active path waypoint while navigating, retreating or extracting. Root turn speed and XPBD tip steering are stronger during navigation, blocked recovery and retreat.
- The A* search is wider and has a higher bounded expansion budget. Expanded world-block collision shapes are spatially indexed into all cells they actually overlap.
- captureBounds(tentacle) follows the target's effective next position during the procedural support hand-off. The solver exposes actual world-space closure error for the nodes that form the final triangle. LIFTING requires segment-7 support and closure within tolerance; the failed-handoff timeout no longer releases a target into a throw with an open triangle.

### Mandatory EXTRACTING phase

The sequence is now WRAPPING → LIFTING → HOLDING → EXTRACTING → WINDUP → THROWING → RECOVERING.

EXTRACTING:
1. Prefers the reverse of the actual ingress trail; root direction is a fallback.
2. Uses findEntityPath() with the full captured entity AABB, not the tip-clearance radius.
3. Rejects passages the Player/Mob body cannot fit through.
4. Caps the extraction path at 95% of maximumReachBeforeTerminalWrap(), reserving links 7–9 for the capture triangle.
5. Requires a clear destination with horizontal room, validates the entire body-sized path and checks the complete back-swing and release stroke.
6. Keeps the entity held if no safe route or throw stroke is available. It retries rather than throwing into the wall.
7. Allows vertical exits when an overhead opening is the viable reverse route.

Build #177 passed compile/package and artifact inspection; Minecraft runtime acceptance remains pending. See TEST_REPORT_051_RUNTIME_REJECTION_AND_BUILD177_PATH_COORDINATION_CAPTURE_EXTRACTION.md. Do not mark this feature presentation-ready until its acceptance matrix passes.

## 28. Build #178 — bounded extraction abort and capture-state retention

The owner reported that Build #177 could leave a Player held indefinitely when extraction had no viable route, or when the target never settled at the final extraction point. The same runtime log showed the coordinator clearing assignments during/around capture recovery and dropping FLANK assignments when the helper temporarily lacked a current candidate.

Build #178 changes:
- A no-route, blocked destination, blocked throw stroke or stalled target now increments a bounded extraction failure counter.
- No visible target progress of at least 0.18 blocks for 50 ticks triggers a route replan.
- Total extraction time is capped at 200 ticks and the retry/failure cap is six.
- On exhaustion, the tentacle aborts capture and releases the target with zero throw velocity. It does not throw into the hull. The target reservation is cleared and the tentacle retreats along its recorded ingress path where possible.
- KrakenMind preserves the active tentacle and reserves the current target for every capture phase, including RECOVERING. It no longer clears the primary assignment simply because the capture manager has already released the Player.
- FLANK is retained while the target remains captured, in recent observation memory or still a current candidate.
- Recent target memory increases from 50 to 100 ticks and minimum target commitment from 30 to 80 ticks.

Build #178 passed compile/package and bytecode inspection. It is not yet runtime-accepted. See TEST_REPORT_052_BUILD178_BOUNDED_EXTRACTION_RELEASE_AND_CAPTURE_TASK_STABILITY.md.


## 13. Terminal-link contact hand-off update — 2026-12-03

The latest implementation starts capture when the model-derived OBB contact is first registered on any of the last three links:

- Segment 9 begins the distal-to-proximal hand-off through segment 8 to the segment-7 support.
- Segment 8 begins a shorter hand-off directly toward segment 7.
- Segment 7 preserves the target's original contact position while the terminal triangle closes.

The capture phase still requires the existing triangle-closure tolerance before lift begins. This changes only the approach/contact start and hand-off path; it does not add a separate target entity, target teleport, collision bypass or new wrap geometry. See `TEST_REPORT_067_WALL_REAPPROACH_TIP_FIRST_PASSAGE_AND_THREE_LINK_CAPTURE.md`.
