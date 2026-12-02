# TEST_REPORT_058 — Build #183 capture reliability hardening

**Source commit:** `183bd593c474dfe67e4458c8dd6964e66c7e8d20`  
**Branch:** `rebuild/build104-foundation`  
**CI validation:** [GitHub Actions run #191](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46928728258)  
**Status:** GitHub Actions compile/package SUCCESS; downloaded artifact and source parity verified; runtime acceptance pending.

## 1. Lift reachability

Build #182 clamped the 75% feet target to 95% of the first seven links. This produced a target lower than the explicit gameplay contract and, for both registered sizes, a height shortfall larger than the arrival tolerance.

Build #183 removes that silent clamp. The target feet height remains `tentacleAabb.minY + tentacleAabb.height * 0.75`. During the lift, the captured body is progressively moved horizontally toward the tentacle root center while its feet rise. This reduces the diagonal reach demand and allows the proximal chain to work closer to its available vertical length. The captured full AABB is collision-checked along each requested lift segment; a blocked movement safely aborts.

The model-space first-seven-link lengths are approximately 14.992 blocks for the large variant and 11.824 blocks for the small variant. Their differences from the requested 15.0 and 11.85 block rises are approximately 0.008 and 0.026 blocks, respectively, within the existing 0.45 block arrival tolerance. This arithmetic supports the revised geometry but is not a substitute for observing the live support triangle and XPBD solver.

## 2. Live collision validation

- EXTRACTING checks the next segment from the actual target AABB center to the next waypoint using `hasEntityClearSegment` immediately before movement. A blocked segment enters bounded retry/replanning.
- WINDUP checks the actual-to-requested target movement segment each tick. If the corridor closes, it aborts with `WINDUP_CORRIDOR_BLOCKED`.
- THROWING checks the actual-to-requested movement segment each tick. If the corridor closes, it aborts with `THROW_CORRIDOR_BLOCKED`.
- LIFTING also checks the full captured AABB movement segment and aborts with `LIFT_CORRIDOR_BLOCKED` if the root-centering movement is blocked.

Each check constructs a current path query, so changed blocks and moving/rotating SubLevel collision should be considered. This still needs an actual moving Sable SubLevel runtime test.

## 3. Perception work bound

Candidate eligibility and range filtering now happen before expensive perception. Eligible entities are sorted by cheap squared distance, and only the nearest 16 proceed to visibility checks. The currently assigned target is retained if it would otherwise fall outside the bounded set. Given four sensor points and five aim points, the expensive stage is bounded to at most 320 point-pair visibility probes per tentacle per sense tick, rather than scaling with every nearby LivingEntity.

Trade-off: a farther but better-occluded tactical candidate can be excluded by the nearest-16 broadphase. Profile crowded scenes and tune the cap only from measurements.

## 4. Passage coordination and chain clearance

Passage leases now reserve a rolling window of the next four route segments instead of the last four segments near the destination. The lease is refreshed as EXTRACTING advances and released when the capture sequence ends. This reduces the chance that two arms enter the same approach corridor together while avoiding a huge allocation for the entire route.

Route clearance uses a cached model-space bounding radius derived from the widest collision-rig part. The resulting sphere is orientation-independent and conservative for all segment cross-sections. It avoids recomputing transformed hitboxes per A* edge.

Important limitation: this is a conservative cross-section envelope, not a complete time-dependent articulated-chain simulation. It can reject a passage that a carefully bent chain might fit through. The XPBD solver and live collision contacts remain responsible for actual chain motion. Verify that the conservative bound does not make ordinary passages unusable.

Passage leases are a rolling owner-group right-of-way mechanism, not a semantic choke-point detector or strict global FIFO queue. Validate one-opening/two-arm yielding and two-opening parallel movement.

## 5. Remaining behavior gaps

- FLANK still retreats when the primary captures the target; it does not actively assist extraction/lift/throw.
- Observation memory can retain a last-known anchor for a long window. Occlusion behavior needs a deliberate runtime test to ensure the arm does not chase a stale point indefinitely.
- The current audit does not establish behavior on a moving/rotating Sable SubLevel because the previous supplied logs had no live SubLevel probes.
- No Minecraft runtime result is claimed by this report.

## 6. Required runtime acceptance

1. Player and Mob, both tentacle size variants: achieve the exact 75% feet target, maintain closure, and throw.
2. Open ground: skip extraction and proceed to lift.
3. Enclosed cabin: extract the full target AABB, then lift and throw.
4. Side port, ceiling hatch and diagonal opening: validate both successful passage and safe rejection when too narrow.
5. Moving/rotating Sable SubLevel: block geometry moves during extraction and during windup; target must stop/replan or release safely, never clip through the hull.
6. One opening/two arms: one arm reserves the upcoming corridor; the other waits and advances after lease/physical occupancy clears.
7. Two separate openings: arms can still operate in parallel.
8. Peer arm enters a cached route: dynamic peer BODY OBBs cause route invalidation without repeated A* thrashing.
9. Blocked throw sector: no target movement through the hull and no false successful throw.
10. Crowded scene: profile 2, 4 and intended final arm count; verify bounded perception and A* budgets do not create tick spikes.
11. Failure recovery: invalid target, unloaded chunk, path timeout, blocked corridor and lease contention all release safely without permanent hold or immediate reacquisition loops.

**Decision:** Build #183 is a substantially hardened showcase candidate once its exact CI artifact passes integrity/source checks. It is not runtime-approved until the above matrix has been exercised in Minecraft and logs confirm the expected phase transitions.


## 7. Exact CI and artifact verification

**Build #183 CI/artifact verification:** GitHub Actions run [46928728258](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46928728258), run #191, **SUCCESS**, source commit `183bd593c474dfe67e4458c8dd6964e66c7e8d20`, artifact ID `15631824039`. ZIP SHA-256 `5941206275ee44dd4f5573e577c047b09e7a1f59f983094d856238374655d637`; mod JAR SHA-256 `6793fa6cf5639257f6957ef91eab1d96881bff43f684762b28943dca3a88048c`; Sources JAR SHA-256 `9baec9fa40428cf8492350173d04b3298b93a3b271193907d89f3a966b70c282`. ZIP integrity passed. Seven critical Java source files in the Sources JAR were independently hashed as Git blobs and exactly matched the source commit. Bytecode inspection confirmed the lift, live extraction/lift/throw corridor guards, passage reservation and cached maximum segment clearance methods.

- ZIP archive test: passed, no corrupt entries.
- Mod JAR and Sources JAR: extracted successfully.
- Seven critical Java files matched the GitHub source-commit blob SHA exactly: TentacleBrain, TentaclePathfinder, TentacleCaptureManager, TentaclePhysicsHandler, TentacleSimulation, KrakenMind and SegmentCollisionRig.
- Bytecode inspection confirmed the new live corridor guards and maximum segment clearance method are present in the compiled JAR.

Compile/artifact verification is complete. Minecraft runtime acceptance remains pending.
