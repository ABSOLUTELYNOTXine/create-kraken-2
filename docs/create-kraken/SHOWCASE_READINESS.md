# Create: Kraken — presentation readiness

**Status: BUILD #186 COMPILE/ARTIFACT VERIFIED — runtime acceptance pending. Candidate for owner testing, not yet approved for final recording.**

Current branch: rebuild/build104-foundation  
Current source baseline before Build #182: Build #181, commit ef364e0d4cedae0ecfa83639ce0511b9b2015851  
Build #179 source changes: context-aware capture/lift state machine, dynamic peer-arm path obstacles, orientation-aware tip clearance and route revalidation. CI compile/package: SUCCESS, Actions run [46922269631](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46922269631), artifact ID 15630300000, source commit `b579995acb8d2d74176dbf059a989d67f00c6736`. Downloaded ZIP, mod JAR, Sources JAR and bytecode inspected; hashes are recorded in TEST_REPORT_053. Runtime behavior remains unverified.

## Why Build #178 was rejected

Owner runtime testing reported that targets were held too long, extraction did not reliably reach open space, and the computed lift height was not actually applied during LIFTING. The previous state flow always waited in HOLDING and always ran EXTRACTING, even when the target was already outdoors. The lift phase followed the live support point without applying the 70% height calculation.

The team also lacked dynamic passage occupancy: two arms could plan a route through the same opening without treating the other arm's physical links as an obstacle.

## Build #179 intended behavior

Capture flow:

1. **WRAPPING** closes the terminal triangle and transfers the target to segment 7.
2. **Space assessment** sweeps the full target AABB through eight horizontal directions and upward.
3. If already open, skip extraction. If enclosed, **EXTRACTING** moves the full target AABB through a body-sized route to an open destination.
4. **LIFTING** actively raises the target to 75% of the main tentacle entity AABB height measured from its bottom, capped by remaining proximal-link reach.
5. **WINDUP → THROWING → RECOVERING** only begins after height and triangle checks pass and a safe swing sector is found.
6. If the exit or swing is impossible, bounded failure handling releases safely without throwing. No permanent hold is allowed.

Team/pathfinding changes:

- A* uses segment-9's quaternion-oriented cross-section for tip clearance.
- Live peer tentacle BODY OBBs from distal segments are indexed as dynamic route obstacles.
- Active routes are checked against moving peer OBBs every two ticks. If a single aperture is occupied, another arm should wait and retry; if another route is genuinely clear, it may use that route instead.
- Local collision snapshots are used for short line checks and the open-space probe. Existing A* budgets remain bounded; unloaded chunks are treated as blocked and never force-loaded.

Detailed implementation and acceptance cases: TEST_REPORT_053_CONTEXTUAL_CAPTURE_LIFT_AND_DYNAMIC_PASSAGE_COORDINATION.md.

## Required runtime gate before showing

1. Open ground: after triangle closure, no extraction detour occurs; target is lifted to the 75%-of-main-AABB goal and thrown.
2. Enclosed cabin: target is extracted through a body-sized opening, fully clears the enclosure, then receives the same 75% lift and throw sequence.
3. Rotated/moving Sable SubLevel openings: entry and extraction use world-space transformed hull collision, not only block coordinates.
4. Vertical and offset openings: test a ceiling hatch, side port and diagonal passage.
5. Player and Mob: confirm both target types reach the lift goal, retain the triangle and release correctly.
6. One narrow opening / two arms: first arm claims the passage by physically occupying it; second arm detects peer OBBs, waits and proceeds after the first clears.
7. Two genuinely separate openings: arms may work simultaneously without being needlessly serialized.
8. Moving obstacle: a cached path is invalidated within the two-tick validation interval when a peer moves into it.
9. Throw-sector selection: no hull/floor/peer-arm strike during back-swing or forward release; if all sectors are blocked, release without throw rather than trapping the target.
10. Regression: no random HOLDING delay, no premature IDLE during RECOVERING, no indefinite passenger lock, and no stale capture claim.
11. Performance: profile 2, 4 and intended final arm count in an occupied scene; record average and worst tick cost during path replanning and capture.
12. Confirm no idle wandering or last-known-target 3D search has returned.

**Runtime status:** pending owner testing. CI compile/package, artifact inspection and bytecode verification do not prove the game behavior.

The central Kraken body entity/model, final mounts, authored tentacle clips, dedicated sounds, autonomous ship hunting/restraint and other presentation assets remain separate unfinished work.

**Current decision: keep developing. Not YouTube-ready.**


## Build #180 incremental safeguards

Build #180 tightens the Build #179 extraction behavior:

- Replans after 10 ticks rather than 20; four failures rather than six; no-progress timeout 35 rather than 50 ticks; total extraction time 120 rather than 200 ticks.
- A failed target is suppressed for 60 ticks across its KrakenMind owner group so a helper does not immediately take over and repeat the same failed extraction.
- One extraction planning call is capped at four full-body A* searches. Cached paths are still validated every two ticks, without rebuilding A* every tick.
- Dynamic peer-tentacle BODY OBBs remain route obstacles. A tentacle blocked by another arm retries after the bounded navigation delay; an independent clear opening can still be used in parallel.

**Build #180 status: test candidate only.** The runtime acceptance matrix remains mandatory before recording or presenting the mod. See [TEST_REPORT_054](TEST_REPORT_054_BUILD180_EXTRACTION_RETRY_BUDGET_AND_TARGET_COOLDOWN.md).


## Build #180 verification

Build #180 source commit: `e9a7dac537e4b5f901d27a0a045c26700fbc1e74`. GitHub Actions run [46922789840](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46922789840): **SUCCESS**, artifact ID `15630670653`. ZIP, Mod JAR and Sources JAR checksums are preserved in TEST_REPORT_054. This is build/artifact verification, not runtime acceptance.

## Build #181 verification

Build #181 source commit: `ef364e0d4cedae0ecfa83639ce0511b9b2015851`. GitHub Actions run [46923211947](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46923211947): **SUCCESS**, artifact ID `15631056106`. Artifact ZIP and both JARs were downloaded and inspected; hashes are in TEST_REPORT_055. Runtime acceptance remains pending.

Build #181 additionally stabilizes primary target assignment through short visibility gaps using the finite 100-tick observation memory, and includes the full loaded/tracked tentacle set in peer OBB path occupancy checks. It remains a test candidate. Do not mark YouTube-ready until the runtime gate above passes.


## Build #182 source candidate

Source commit: `9d33e8d4ebaafc6bce1d1de9638a374e23295245`.

Changes: full-target exit clearance with a smaller post-exit margin; faster movement toward the retained 75% main-AABB lift target; a single shared collision snapshot for up to four extraction A* attempts; local owner-group route leases for conflicting final approaches; and FLANK withdrawal along its recorded ingress trail after primary capture.

**Status: source committed only.** No Build #182 CI run or compiled artifact is recorded. Do not distribute as a verified build and do not mark the showcase ready until CI, artifact inspection, and the runtime matrix in TEST_REPORT_056 pass.


## Build #182 CI and deep audit

Build #182 final source commit: `9d33e8d4ebaafc6bce1d1de9638a374e23295245`. GitHub Actions compile/package: **SUCCESS**, run [46924718580](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46924718580), artifact ID `15630918075`. Artifact ZIP SHA-256: `37ed852353dd6c4e319b2ca18273bd3963a7a6e1493f09d624a9e83da7ebcb11` (matches GitHub digest). Mod JAR SHA-256: `ce7e5d64d9dff70a1d09d1ee455fd9a5538f42751f534f2df6d70c196e2f7884`. Sources JAR SHA-256: `4e4583329f039a6408a74e00aba7245cf438a55296539b3289de997c7c867498`. ZIP integrity test passed. All 11 critical source files in Sources JAR were compared against the GitHub tree blob SHA and matched. Build/artifact verification does not establish runtime acceptance.

Build #182 is **compile/artifact verified but not runtime-approved**. The static audit found that the current 0.95 proximal-reach safety factor makes the requested 75% main-AABB lift unreachable even at zero horizontal offset for both registered scale variants. Live extraction/throw revalidation, whole-chain route feasibility and bounded perception work also remain open. Keep the demo gate closed. See [TEST_REPORT_057](TEST_REPORT_057_BUILD182_DEEP_STATIC_AUDIT.md).


## Build #183 capture reliability hardening

Source commit: `183bd593c474dfe67e4458c8dd6964e66c7e8d20`. Validation: [GitHub Actions run #191](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46928728258).

Implemented: exact 75% lift target with horizontal centering over the tentacle root; live full-AABB validation during lift, extraction, windup and throw; pre-LOS candidate filtering and hard candidate cap; sliding four-segment passage leases also applied to extraction; conservative rotation-independent clearance derived from the widest collision-rig part.

Known limitations requiring runtime verification:
- The conservative chain cross-section sphere may reject passages that the articulated chain could negotiate. Test both safe rejection and ordinary doorway/hatch access.
- The planner still does not solve a full time-dependent articulated-chain trajectory; collision resolution remains the final physical constraint.
- Passage leases are a rolling right-of-way window, not a strict FIFO manager or a semantic aperture detector. Verify two-arm yielding in one opening and parallel travel through separate openings.
- The FLANK helper still retreats after primary capture rather than assisting the lift/throw. Observation-memory aging also needs an in-game test under occlusion.
- No moving/rotating Sable SubLevel runtime log has yet established the dynamic collision cases.

Do not label this build showcase-approved until the exact Actions artifact is inspected and the runtime gate below passes with Player and Mob targets, open ground, enclosed cabin, side/hatch/diagonal apertures, moving ship geometry, one/two-arm coordination, failed-route recovery and tick-cost profiling.

See [TEST_REPORT_058](TEST_REPORT_058_BUILD183_CAPTURE_RELIABILITY_HARDENING.md).


## Build #183 verified artifact

**Build #183 CI/artifact verification:** GitHub Actions run [46928728258](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46928728258), run #191, **SUCCESS**, source commit `183bd593c474dfe67e4458c8dd6964e66c7e8d20`, artifact ID `15631824039`. ZIP SHA-256 `5941206275ee44dd4f5573e577c047b09e7a1f59f983094d856238374655d637`; mod JAR SHA-256 `6793fa6cf5639257f6957ef91eab1d96881bff43f684762b28943dca3a88048c`; Sources JAR SHA-256 `9baec9fa40428cf8492350173d04b3298b93a3b271193907d89f3a966b70c282`. ZIP integrity passed. Seven critical Java source files in the Sources JAR were independently hashed as Git blobs and exactly matched the source commit. Bytecode inspection confirmed the lift, live extraction/lift/throw corridor guards, passage reservation and cached maximum segment clearance methods.

The delivered mod is the compiled artifact from the exact source commit above. ZIP integrity, JAR extraction and source-to-Git blob parity passed. Bytecode inspection confirms the intended guards are present. This is still not proof of in-game behavior. Keep the final recording gate closed until the runtime acceptance matrix is passed.


## Build #184 — physical idle recovery and reduced per-tick collision scan

Source commit: `bd67d0cf446cd622f95bbd0dd80eaefb3cda97af`. GitHub Actions Build #192: **SUCCESS**, run [47090487114](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47090487114), artifact ID `15710975682`. Artifact ZIP, Mod JAR and Sources JAR were downloaded and inspected. ZIP integrity passed; all four modified Java files in the Sources JAR matched the Git blob SHA values in the source commit. Exact hashes and checks are recorded in [BUILD_184_IDLE_RESTORE_AND_COLLISION_BUDGET](BUILD_184_IDLE_RESTORE_AND_COLLISION_BUDGET.md).

The no-target SEARCHING state now ramps the physical chain toward its rest pose over 36 ticks, with stronger rest-muscle force, damping and gravity compensation. The entity tick keeps a current 42-part peer-arm OBB snapshot without repeating the separate full block/entity contact scan. The XPBD block/entity resolvers, Sable SubLevel contacts and player collider injection remain in place.

**Runtime acceptance remains pending.** In particular, verify upright recovery and re-acquisition, peer-arm yielding, block and moving Sable SubLevel collision, and performance at 2, 4, and the intended final arm count. Build #184 is not showcase-approved until these in-game tests pass.


## Build #185 — motion budget and lift-corridor reliability

Source commit: `562af42d3aa580f2241b1ab0624945f991e1e408`. GitHub Actions Build #193: **SUCCESS**, run [47095363381](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47095363381), artifact ID `15710974493`. The artifact ZIP and both JARs were downloaded and inspected; ZIP integrity passed and all four changed Java sources in Sources JAR matched the source commit's Git blob SHAs. Exact hashes and bytecode checks are in [TEST_REPORT_059](TEST_REPORT_059_BUILD185_MOTION_AND_LIFT_CORRIDORS.md).

The per-node movement budget is now divided across four physics substeps; root-frame changes rebase the articulated chain's node state to preserve world-space positions; direct-lift preflight checks the requested vertical distance and peer-arm BODY OBBs; a newly blocked lift falls back to bounded extraction/replanning instead of immediately releasing the target.

**Runtime acceptance remains pending.** Verify controlled movement speed, turns near walls, wall/hull contacts, narrow passages, 2/3-arm coordination, lift/extraction fallback, and upright idle recovery in Minecraft. Build #185 is not showcase-approved until the owner test passes.


## Build #186 — tick budget and smooth tentacle synchronization

Source change set is being compiled by GitHub Actions from the latest `rebuild/build104-foundation` branch. Changes consolidate the 42 per-hitbox Sable broadphase lookups into one whole-arm query while retaining every per-hitbox narrow-phase contact; gate KrakenMind group/candidate work to its 2-game-tick think interval; cache static world-block collision AABBs across the 12 XPBD contact passes within one tentacle tick; and use sequence-gated, receive-time interpolation for the chain and root rotation. Per-entity and per-Sable-callback timing diagnostics are included. Runtime acceptance remains pending and requires testing the intended arm count, moving Sable SubLevels, world blocks, target capture and smooth client rendering.


## Build #186 verified artifact

Source commit: `6984068884b3d815385d327f4a7262c2db4327cb`. GitHub Actions Build #195: **SUCCESS**, run [47098936342](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47098936342), artifact ID `15715615786`. The ZIP and both JARs were downloaded and inspected; ZIP integrity passed and all five modified Java sources in Sources JAR matched the final source commit's Git blob SHAs. Exact hashes and bytecode checks are in [TEST_REPORT_060](TEST_REPORT_060_BUILD186_TICK_BUDGET_AND_SMOOTH_SYNC.md).

The build now performs one whole-chain Sable broadphase lookup per tentacle per 0.025-second callback, then preserves all per-hitbox narrow-phase collision tests and impulses. It gates the KrakenMind coordinator to its two-game-tick think interval and caches static world-block collision AABBs across the 12 solver contact passes for one entity tick. The client accepts only new `SyncSequence` snapshots and interpolates the chain/root over the observed receive interval instead of restarting interpolation on repeated stale state.

**Runtime acceptance remains pending.** Test no sustained `Can't keep up`, stable tick timing, smooth visual motion, unchanged world-block and moving/rotating Sable contacts, and capture/navigation with the intended arm count. Build #186 is not showcase-approved until these tests pass in Minecraft.


## Build #196 — chase pathfinding budget

Build #196 targets the dominant remaining chase-triggered stalls seen in the fresh latest.log. The previous Sable broadphase is already cheap in that log. The source now checks a narrow direct route before constructing the full padded A* obstacle snapshot, preserves full collision checks on blocked routes, debounces target-motion replans to six entity ticks, and separates AI/pathfinding time from XPBD solver time. A slow-search diagnostic is included. CI and artifact verification are separate from the owner runtime gate; do not mark showcase-ready until player pursuit, wall/ship collision, capture, and flank coordination remain correct without tick stalls.


## Build #196 verified artifact — runtime pending

Source commit: `9ab5d5b36b012d21d018c9431317a7ea491f1f19`. GitHub Actions Build #196: **SUCCESS**, run [47102701523](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47102701523), artifact ID `15715894480`. ZIP integrity passed, and all three modified Java files in the Sources JAR match their Git blob SHAs. Exact hashes and checks are in [TEST_REPORT_061](TEST_REPORT_061_BUILD196_CHASE_PATHFINDING_BUDGET.md).

Build #196 tests a narrow direct route before constructing the full A* search snapshot, debounces target-motion replans, and separates AI/pathfinding time from XPBD solver time. The full blocked-route A* and live collision validation remain enabled.

**Runtime acceptance remains pending.** Repeat player chase with two arms and verify that pathfinding no longer creates long stalls, routes still avoid walls and ship geometry, and capture/flank/passage behavior is unchanged. Build #196 is not approved for final recording until that test passes.


## Build #206 — wall re-approach, tip-first passage and three-link capture

Source commit: `3b143319d050d942ae8d48e82d0c840e2d989858`. The pursuit brain now physically backs the chain along its ingress trail, or toward a bounded back-off goal when no useful trail exists, before attempting the route again. Passage clearance is derived from the maximum cross-section of all model hitbox parts and aligned to the intended tip travel direction. The first route edge may only leave a shallow existing clearance overlap in the outward direction; it does not ignore block, peer-arm or Sable collision geometry.

Target contact on terminal segments 9, 8 or 7 starts the wrap. The target hand-off is segment-specific: 9→8→7, 8→7, or position hold when first contacted by segment 7. The triangle closure gate remains required before lift.

The existing Build #203 logs show entity tick p95 0.952 ms and max 9.340 ms for one tracked arm, with no `Can't keep up` warnings. That is the pre-change baseline, not proof of this new implementation's runtime TPS. Compare fresh logs with the same scenario after the final artifact.

**Runtime acceptance pending.** Verify narrow/offset/rotated apertures, wall-face withdrawal, too-small-hole rejection, moving Sable hulls, peer-arm yielding, each of the three capture contact segments, and tick cost. See [TEST_REPORT_067](TEST_REPORT_067_WALL_REAPPROACH_TIP_FIRST_PASSAGE_AND_THREE_LINK_CAPTURE.md). Do not mark showcase-ready based on CI alone.


## Build #207 — final artifact verified; runtime gate remains open

GitHub Actions Build #207 succeeded on source commit `3b143319d050d942ae8d48e82d0c840e2d989858`, run [47146654132](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47146654132), artifact ID `15748120974`. The downloaded ZIP and both JARs passed integrity checks. All three modified Java sources in the Sources JAR match the source commit after normalizing Windows line endings; bytecode inspection confirms the new wall re-approach, full-model directional clearance, terminal-contact selection and safe first-edge egress methods.

This is compile/package and artifact verification only. **Runtime acceptance remains pending.** Test wall withdrawal, narrow/offset/rotated apertures, too-small-hole rejection, Sable SubLevels, peer-arm collisions, Player/Mob capture from segments 9/8/7, and collect fresh timing logs with the same number of tentacles. The Build #203 measurements in TEST_REPORT_067 are the pre-change baseline, not proof that Build #207 has identical runtime TPS.


## Build #208 — route calculation precision pass

After the owner rejected the Build #207 wall maneuver in runtime, the next pass keeps the existing physical system and changes only `TentaclePathfinder`: block-center-aligned 0.5-block nodes, per-edge oriented terminal cross-section clearance, directional smoothing checks, and direction-aware edge caching. The XPBD simulation, capture, retreat/re-approach state machine, model hitboxes and all worker/snapshot limits remain unchanged.

**Runtime acceptance pending.** Verify a straight one-block aperture, offset and cornered openings, narrow openings that should remain blocked, and moving/rotating Sable hull openings. Compare path result/rejection categories and fresh timing logs against the same scene. A successful CI build is not proof that the route works in Minecraft.


## Build #208 — path calculation compiled; runtime gate open

Source commit `aaf79cbe10d7def172199a5011a2945cd424c6fb`, GitHub Actions run [47155498056](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47155498056) — **SUCCESS**. The downloaded artifact ZIP and both JARs passed integrity checks, and the `TentaclePathfinder.java` source in the Sources JAR exactly matches the Git source after CRLF normalization. Artifact ID: `15749324290`.

The source change is limited to route-grid anchoring and direction-specific tip sweep calculations. **Runtime acceptance remains pending.** The owner must verify narrow, offset, cornered and rotated apertures, too-small-hole rejection, chain passage behavior and fresh timing logs. Do not treat Build #208 CI success as proof of in-game correctness.


## Build #208 — owner runtime rejected

The owner tested Build #208 in Minecraft and rejected it as unusable. Reported symptoms: after losing the target the tentacle does not return to idle/rest; movement is visibly jerky; additional severe defects were observed but not individually itemized. Successful CI and artifact verification are not gameplay acceptance.

The current no-target state is named `SEARCHING`, not `IDLE`. A source audit found that the target-loss path clears the target before calling `beginRetreat()`; when fewer than two ingress samples exist, `beginRetreat()` then sees a null target and returns false, leaving no reverse-ingress route. Idle restoration afterwards is only a spring-like simulation mode, not an explicit home route for the tip. See [TEST_REPORT_069](TEST_REPORT_069_BUILD208_RUNTIME_REJECTION_IDLE_RECOVERY.md).

**Showcase readiness: NO.** The next fix must first make target-loss recovery and smooth return to the neutral pose reliable. Jerky movement needs a separate root-cause audit. Do not continue treating aperture/pathfinder precision as the current primary task.


## Build #208 rejection and Build #209 AI recovery candidate

Build #208 remains runtime-rejected. The next source pass introduces a pending target-loss transition, reverse-ingress retreat followed by explicit neutral rest-tip return, bounded/cached Sable perception, and bounded nearest-target selection. It preserves the physical chain, collision rig, capture rules and pathfinding budget contract.

**Runtime status: pending owner test. Showcase readiness remains NO.** Verify target loss with 0/1/many ingress samples, target claimed by another arm, death/removal, memory expiry, capture/throw completion, moving Sable geometry during perception, and two-/four-arm tick timings. Do not claim the jerk is fixed until the owner tests the artifact in Minecraft.


## Build #209 full AI hardening — runtime and feature boundary

The source branch now contains target-loss recovery, current-geometry reverse-ingress validation, bounded perception/Sable checks, capture-request lifecycle cleanup, player collision query reductions, motion diagnostics, and live freshness checks before applying async pursuit routes.

**Runtime status: pending owner test. Showcase readiness remains NO.** Build/Actions success does not verify idle return, smoothness, capture behaviour, performance at multiple tentacles, or collision correctness in Minecraft.

**Autonomous physical ship hunting: NOT IMPLEMENTED.** Current AI target acquisition and restraint remain LivingEntity-only; current Sable ship contact is collision/force response, not target selection or autonomous hunting. Keep this explicit in any demo/feature claims.
