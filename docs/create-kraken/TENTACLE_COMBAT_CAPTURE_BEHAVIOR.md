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


## 13. Revised fast wrap, lift, back-swing and throw prototype

**This section supersedes the implementation details in section 12 for Build #101.** The owner reported that the earlier approach was too slow, the target could repeatedly dodge, the coil did not visibly enclose the body and the player was not lifted.

The Build #104 behavior is:

1. Pursuit and sensing update every two ticks. Target steering gain is 0.16 and the goal can advance by 0.36 average link lengths per tick.
2. At near-body tip contact, the server immediately claims the LivingEntity. The player/Mob is restrained while the wrap closes, rather than being allowed to run for the full wrap timer.
3. Four chain links, nodes 6–10, trace a full circular 360-degree coil around the target's AABB. Coil radius derives from the actual four-link rest length and the target dimensions; a small vertical pitch distributes the loop over the body.
4. The target is moved with a server-authoritative desired-position controller through vanilla Entity.move collision clipping. It is not mounted, teleported or frozen in place for the whole attack.
5. The target is lifted at least 1.8 blocks (or 1.1 × its height), held for 4–8 ticks, drawn backward for 8 ticks, then thrown forward and released with a 2.25 horizontal / 0.78 vertical velocity plus a small capped tip-velocity component.
6. The horizontal launch is tuned for around 20 blocks in open air. Exact travel distance is affected by drag, user input and collision geometry.

The code is build-verified in GitHub Actions Build #104, but the new wrap geometry, lift, movement Mixin, multiplayer prediction and actual throw distance still require owner testing in Minecraft. The previous Build #101 55–145 tick hold and weak 0.52 horizontal release are no longer the active values.

See TEST_REPORT_022_FAST_WRAP_LIFT_BACKSWING_THROW.md for implementation values and the owner test matrix.

## 14. Tight wrap geometry and sustained throw

This section supersedes the Build #104 wrap and throw parameters in section 13.

The target is held on near-surface contact while the final four chain links form a closed four-sided loop. Each link gets an angular step derived from its own rest length, so the polygon's chord lengths match the model's actual link lengths. The loop is centered on the target AABB, with a small vertical pitch. The wrap controller uses a stronger spring so the links actively close around the body.

After the 18-tick wrap:
1. Lift the target for 12 ticks to at least 2.4 blocks, or 1.35 times target height.
2. Hold for 4–8 ticks.
3. Draw the target behind the tentacle over 10 ticks, at least 2.4 blocks or 1.35 average link lengths.
4. Snap forward over 6 ticks.
5. Launch using a 20-tick server movement trajectory: 1.25 horizontal blocks/tick, horizontal drag 0.98 and gravity 0.08. Open-air horizontal displacement is about 20.8 blocks before minor inherited tip velocity.
6. Return the chain through the 16-tick recovery phase.

The throw is executed through server-authoritative Entity.move calls with normal world collision clipping. A wall or other obstruction can reduce its range; the target does not pass through blocks. Player input is ignored during the 20-tick throw window and restored afterward. This is not a teleport or passenger mount.

Build #106 is build-verified but not owner runtime-approved. See TEST_REPORT_023_TIGHT_WRAP_AND_SUSTAINED_THROW.md.

## 15. Owner-numbered three-link triangular grip and whole-arm throw

This section supersedes the four-link wrap specification in section 14.

The owner numbers the last three visible links backward from the tip:
- 3: model segment_07, the anchor/contact side that receives the player;
- 2: model segment_08, which folds around the player;
- 1: model segment_9_tip, which closes the other side.

Together these three links form a near-triangular enclosure around the player's body. The preceding seven segments remain the supporting arm and actively move with the grip.

At the end of the 18-tick wrap, the simulation saves its current chain pose. The seven-segment proximal arm then follows one shared offset: upward during lift, held at height, pulled backward during wind-up, and driven forward during the snap. The offset grows quadratically toward the grip, so the base remains fixed and the chain bends progressively rather than moving as a rigid rod.

The player sequence remains: lift 12 ticks, hold 4–8 ticks, wind-up 10 ticks, forward snap 6 ticks, sustained 20-tick launch at 1.25 horizontal velocity with 0.98 drag and gravity 0.08, then 16-tick recovery. Actual throw distance remains dependent on block collision.

Build #107 is compile/package verified only. The actual triangular enclosure and whole-arm motion still require owner testing in Minecraft. See `TEST_REPORT_024_THREE_LINK_TRIANGULAR_GRIP_AND_WHOLE_ARM_SWING.md`.

## 16. Player passenger anchoring and strict triangular grip

Build #110 adds a Player-only passenger attachment during capture and throw. This addresses the difference between a Mob's server AI movement and a Player's client/server movement packet path. Mobs keep their existing movement controller.

At grip contact, CaptureData is registered and the Player becomes a passenger of the TentacleEntity. The tentacle's synced chain-state carries the desired player position. The server's positionRider callback moves the player using Entity.move; the client callback applies the synchronized rider position. This should keep the player with the moving grip while retaining ordinary world-block collision. At throw completion or cancellation, the player is dismounted and normal controls return.

The terminal three links make the triangular grip:
- segment_07 (owner link 3) anchors first;
- segment_08 (owner link 2) folds around one side;
- segment_9_tip (owner link 1) closes the other side.

Per-link angles are calculated from the three real rest lengths and close at 360 degrees. Terminal bend constraints are softened during wrapping, while distance constraints preserve link lengths.

Build #110 is compile/package verified only. In-game player lifting, synchronized passenger position, exact visual closure, Mob regression, dismount and collision behavior remain pending. See TEST_REPORT_025_PLAYER_PASSENGER_FIX_AND_CLOSED_TRIANGLE.md.

## 17. Build #112: segment-anchored capture without passenger mounting

This implementation refinement supersedes the Player passenger workaround described in section 16.

The Player is not a passenger, vehicle or rider of TentacleEntity. Capture is represented by a server-side desired position derived from the live midpoint of segment_07. The target's horizontal bounding-box support radius places its body just inside the terminal grip with the anchor link pressed against its near side. The final two links, segment_08 and segment_9_tip, close around the remaining sides.

The server Player path runs after ordinary player movement through PlayerTickEvent.Post. While controlled, normal Player movement input is suppressed, then one collision-aware move is applied toward the segment_07 anchor and the server position is synchronized to the client. The move still uses vanilla block collision clipping. Mob movement continues through the existing server Entity.move controller.

The chain pose, rather than an independent target waypoint, now supplies the capture movement:
- WRAPPING closes the final three links around the live target bounds while the target is drawn onto segment_07.
- LIFTING and HOLDING raise/retain the full arm pose.
- WINDUP moves all chain nodes toward the base, carrying the target backward.
- THROWING drives the whole chain forward; when the opening reaches its release point, the target inherits measured segment_07 velocity plus the forward launch impulse.
- RECOVERING unwinds the grip and restores the normal idle drive.

The simulation's idle muscle drive and traveling-wave range/frequency were increased because the owner reported that the Build #110 idle appeared nearly frozen. It remains a continuous procedural solver input. There is no keyframe animation clip.

Build #112 compile/package verification: **SUCCESS** on code commit `bfd7e6d21fc3af18ac2e1ec74923d69f9d331c40`, GitHub Actions run [46496759508](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46496759508), artifact ID `15413693448`. ZIP SHA-256: `c9407962b4d1a8945183da43a9af651d919e24275579fd7b1010a2c5634ce19b`; mod JAR SHA-256: `f3a2ebb7b3da7dfe788e317a7168a6cf7e0cbaa5181fea40ee3351c43d256c00`; Sources JAR SHA-256: `fbc70077528e8af4b986da5871e17f4dabf0cfc482af7356fa31818aa11b545d`. Compilation and packaging passed. The Player correction packet, collision response near walls/ceilings, Mob regression, visible three-link grip, throw and idle settling still require owner runtime testing.


## 18. Build #113 target acquisition and downward pursuit

Build #113 changes only the approach/search layer; the terminal triangular capture and release sequence remain unchanged.

The increased idle muscle from Build #112 had been restoring the chain toward its upright rest pose at full strength during target pursuit. The same idle wave now stays full while searching, but its restoring component is scaled to 12% while active target steering is supplied. In BLOCKED state the brain returns steering to zero while retrying its existing local route.

Candidate reach is measured from the tentacle root to the nearest target AABB surface, with a 90%-of-physical-chain-reach cap for bend margin. The score prioritizes root distance, includes a smaller tip-distance term, and penalizes targets near maximum extension. KrakenMind now reevaluates all candidate pairs every two ticks, gives the existing target a small retention bonus, and still reserves captured/thrown targets. It assigns one active tentacle per target in the same owner group.

Build #113 compile/package verification succeeded on code commit `3c392ab8f6a3932daf6440a26f85fa5736e9266e`; GitHub Actions run [46499082078](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46499082078), artifact ID `15416405855`. ZIP SHA-256: `ebd9b6ba4d2b78345f6ce983a43c38992dd57a6ccc74fa5b22812a6b160980e2`; mod JAR SHA-256: `5ff8c25250097058e8e730963074334f7ddc92f7795f54b6bba13d2128c0e41f`; Sources JAR SHA-256: `11591215a7cbb1f39f40daf12138ef5d2b9e9a3175cab8f317803f8bf74ce330`. Compilation and packaging passed. Runtime checks remain pending: the owner must verify downward pursuit, selection of a closer newly visible Mob, stable target retention, and unchanged idle after targets disappear. See `TEST_REPORT_027_ADAPTIVE_REACH_AND_TARGET_SELECTION.md`.


## 19. Build #114: contact-driven grip and impulse-only throw

This section supersedes the Build #113 point-distance capture trigger and fixed-duration target movement override.

The assigned target is no longer repelled by the tentacle's entity-contact solver. The capture sensor checks transformed terminal OBBs for segment indices 7–9 against an expanded target AABB. Contact with any of those final three segments starts WRAPPING immediately; it does not require the model tip to reach within 0.12 average link lengths of the target surface. The same query handles Players and Mobs.

The Player controller computes a collision-aware movement delta directly toward the current segment_07 anchor. It executes through an explicit Mixin movement context and is not deduplicated against ordinary Player movement. Repeated server teleport corrections are throttled to one per four ticks, rather than being issued on every captured move.

At the end of the backward wind-up and six-tick forward arm snap, the target is released and receives one velocity assignment (2.05 outward horizontal, 0.90 upward, plus capped measured segment_07 velocity). The `THROWN` map, fixed 20-tick movement replacement and per-tick scripted trajectory are removed. From that point onward the entity is moved by vanilla physics and world collision.

See `TEST_REPORT_028_CONTACT_CAPTURE_PLAYER_SYNC_AND_IMPULSE_THROW.md`. Build #114 compile/package status and owner runtime acceptance remain pending.


### Build #115 compile/package verification

**SUCCESS** on code commit `503fe7b26830ef533efb6b8070592948f06186cb`; GitHub Actions [Build #115](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46506603813), artifact ID `15419949320`.

- Artifact ZIP SHA-256: `077ce96367cad59b864ae8d6b7af4f4dfc033582a0db52486552da9924421da4`
- Mod JAR SHA-256: `bafd1230313831ae57e49d5e04f150607e5c3832241cd17a5f170220be87c6b2`
- Sources JAR SHA-256: `3ab50e6717fecdbeb8e71493cc3924ee25cb7bb06f04b4d356aa2f06a81b82cf`

The downloaded ZIP and both JARs were inspected. Compiled classes include the updated capture manager, brain, entity, collision rig and player movement Mixin. The Sources JAR confirms the `THROWN` trajectory controller is absent, terminal OBB contact triggers wrapping, Player movement corrections are throttled to one per four ticks, and release applies a single velocity plus a ServerPlayer motion packet. Build #114's initial compile attempt failed only because the new rig import was missing; Build #115 includes that correction and passed. This verifies compilation and packaging only. Owner runtime acceptance remains pending.
