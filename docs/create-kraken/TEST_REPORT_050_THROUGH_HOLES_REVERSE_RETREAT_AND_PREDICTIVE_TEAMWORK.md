# Test Report 050 — Through-hole navigation, reverse retreat and predictive teamwork

Date: 2026-12-02  
Branch: `rebuild/build104-foundation`  
Feature source commit: `3fdb7c5fb4656d4a8629d568889afb3947e52c52`  
Final ingress-trail compaction commit: `4e6365784606cca9d109f1c9c9957cf4aa4dec49`

## 1. Owner request

Prepare a showcase behavior pass demonstrating:
- a tentacle finding and entering a real opening instead of repeatedly pushing against the roof;
- the tentacle returning through the same route after pursuit/capture;
- coordinated multi-arm Player pursuit;
- Player prediction from visible behavior only, without exact hidden coordinates;
- performance controls suitable for a multi-tentacle Kraken.

## 2. Pathfinding architecture

`TentaclePathfinder` replaces the old one-waypoint obstacle detour. It uses bounded 3D A* over a 0.5-block grid with 26 neighbors, a local 4-block search margin and a maximum of 512 expanded nodes. The cumulative route is capped at 96% of model-derived maximum chain reach.

Each query snapshots static world block collision shapes and transformed Sable SubLevel shapes once. The tip clearance radius is derived from the terminal segment BODY hitbox and model scale. A* and path smoothing check the full swept clearance against the cached shapes. The actual XPBD chain continues to resolve contacts; the pathfinder supplies goals and does not animate or teleport the chain.

Bounds: 24,000 world cells and 8,192 collision shapes per snapshot. Unloaded world chunks are treated as blocked rather than being loaded by pathfinding. Queries over their caps fail closed. Paths are cached; a direct route is retained while valid, and a blocked/stalled route is replanned after a limited retry window.

Sable SubLevel hull shapes are transformed through the existing `logicalPose()` path and spatially indexed by world block cell. This gives both navigation and visibility checks awareness of moving ship geometry.

## 3. Reverse ingress path

The brain stores actual simulated tip positions while it approaches a target. Points are sampled at a minimum 0.45-block separation. The list is capped at 32 points; compaction evenly removes intermediate samples while preserving the initial entry point and latest tip point.

When target observation memory expires, the target is invalidated, or the capture/release sequence completes, the list is reversed and followed outwards. If the route becomes obstructed or stalls, only the active return leg is replanned. If no useful trail exists, the appendage does not invent a return route and remains in non-exploratory idle.

## 4. Cooperative team tasks

KrakenMind now collects the nearby LivingEntity broadphase once for the owner group and shares that list with each arm's candidate evaluation.

For a visible Player, one arm is retained/assigned as CAPTURE. One uncommitted arm may receive FLANK, selected with a score that penalizes approaching from the same side as the primary. The support arm moves to a far-side position and does not call the capture manager. It remains a support task while the Player is captured by the primary and can resume moving if the observed Player changes position.

The feature remains scoped to arms with the same owner UUID. No proximity-based grouping was added. For manually spawned showcase arms, the common scoreboard tag `kraken-team:<id>` provides a deterministic test owner; explicit `attachToKraken(ownerUUID,mountIndex)` ownership overrides it.

## 5. Player inference boundaries

Each tentacle's four distal sensor points (tip and segment midpoints 9, 8 and 7) test several points across the Player body: torso, lower, upper and side. A sensor point is visible only when both the normal world collision ray and the Sable SubLevel geometry query are clear.

Velocity and acceleration estimates update from visible observations only. Player facing direction is sampled only while visible and adds a small directional bias only when measured horizontal motion is almost zero. Prediction is capped at three ticks; confidence declines to zero across the 50-tick observation-memory window. After memory expires, the arm stops pursuing the hidden target and begins reverse retreat. This is bounded inference, not omniscient tracking.

## 6. Performance review

- One broadphase entity query per KrakenMind owner group every two ticks, not one per arm.
- Per-plan static collision-shape snapshots and cached route waypoints.
- SubLevel OBBs are spatially indexed by world cells; duplicate OBB tests are suppressed within each segment query.
- A* has an explicit expansion cap; world cells, collision shapes and unloaded chunks are bounded/fail-closed.
- Pathfinding is server-side and does not run a full-world search.

Remaining cost hotspot to measure in runtime: visible perception performs multiple line-of-sight tests per nearby candidate and per arm. The number of target aim points is deliberately small and the broadphase list is shared; profiling with the final body/arm count is still required before micro-optimizing further.

## 7. Files changed

- `entity/ai/TentaclePathfinder.java` — bounded 3D path search, smoothing and cached world/SubLevel collision query.
- `entity/hitbox/SegmentCollisionRig.java` — transformed SubLevel snapshot, spatial index and segment-vs-OBB line test.
- `entity/ai/TentacleBrain.java` — route following, actual ingress trail, reverse retreat, flank role, multiple body perception points and bounded Player inference.
- `entity/ai/KrakenMind.java` — shared entity broadphase, one capture owner plus one flank assistant, task logging.
- `entity/TentacleEntity.java` — deterministic scoreboard-tag team identity for manually summoned test arms, subordinate to explicit owner UUID.

## 8. Runtime acceptance matrix

1. Place a wall with a small opening in front of an unblocked tentacle and a visible Player behind it. Confirm the arm searches laterally/vertically and enters the opening only when the terminal body clearance fits.
2. Repeat with the hole too small. Confirm the tip stops/chooses another route and does not clip through the collision shape.
3. Repeat on a Sable ship hull with a moving/rotated SubLevel and an opening through its geometry.
4. Let the tip pass several blocks into a corridor, then remove/occlude the Player. Confirm the tip follows the recorded path backward rather than finding a new exit through the roof.
5. Complete a capture/throw after entering through an opening. Confirm retreat uses the ingress trail from the post-recovery tip pose.
6. Change or close a block along the saved return route. Confirm only the blocked return leg is replanned, with no teleportation or chunk loading.
7. Summon two arms, apply the same `kraken-team:showcase` tag and make a Player visible. Confirm one arm logs `CAPTURE_TARGET` and the other `FLANK_PLAYER`.
8. Confirm the flank arm positions on the far side, does not duplicate the capture claim, and resumes repositioning when the Player moves.
9. Hide the Player behind solid geometry. Confirm visual candidate discovery stops, short prediction confidence decays, and the arm eventually retreats.
10. Place the Player behind an offset opening. Confirm only a real clear sensor ray through the opening refreshes the last-visible anchor.
11. Repeat with distinct team tags and distinct explicit owner UUIDs. Confirm separate Krakens do not share target assignments.
12. Profile CPU cost with the intended final number of arms, visible candidate count and moving Sable SubLevels. Check A* expansion/shape caps and perception cost.
13. Recheck capture triangle closure, segment-7 support, 70%-from-hitbox-bottom lift, Player synchronization, throw/release, baseline idle and root-neutral return.

## 9. Verification boundary

The first feature source commit §3fdb7c5fb4656d4a8629d568889afb3947e52c52§ passed compile/package run [46888780078](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46888780078), artifact ID §15608332355§. The final source commit §4e6365784606cca9d109f1c9c9957cf4aa4dec49§ passed GitHub Actions compile/package run [46889058820](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46889058820), artifact ID §15606783354§.

Final artifact hashes:
- Artifact ZIP SHA-256: §2dd09149bd40ce9a2a4db60e564e3ddf1bbfa30be06d30bac112ee5c08b87323§
- Mod JAR SHA-256: §16df57f02b3d38fbdbc11d82b4e62809002d4b1218a5d6b1c70792b91f040d9d§
- Sources JAR SHA-256: §db0ccd5dd6cc90fb612637bde22115d2f5638f5a1aa025ae43b641214b9bdf65§

The final archive was downloaded and inspected. The Sources JAR includes the bounded 3D A* pathfinder, SubLevel path snapshot, final 32-point ingress compaction, reverse retreat, flank support role, multi-point body sensing and bounded prediction. The compiled Mod JAR contains §TentaclePathfinder§, §PathCollisionSnapshot§, §RETREATING§, §FLANK§ and §SUPPORTING§; bytecode inspection confirms the brain invokes A* for both approach and stalled retreat, the visibility path checks Sable SubLevel geometry, KrakenMind uses the shared candidate-list overload and emits the CAPTURE/FLANK task labels, and TentacleEntity resolves the scoreboard owner tag.

Compile/package and artifact inspection do not prove in-game opening selection, reverse movement stability, SubLevel geometry correctness or pincer quality. Owner Minecraft runtime acceptance remains pending the matrix above. Do not describe the feature as YouTube-ready until those scenarios are observed in game.
 
## Runtime rejection and superseding correction

The owner later tested Build #175 and rejected its coordination, navigation, terminal triangle and capture presentation. The actual runtime diagnosis and the Build #177 fixes superseding this report are recorded in TEST_REPORT_051_RUNTIME_REJECTION_AND_BUILD177_PATH_COORDINATION_CAPTURE_EXTRACTION.md. Report 050 remains a record of the earlier implementation, not evidence that those behaviors were accepted.
