# TEST_REPORT_067 — Wall re-approach, tip-led passage and three-link contact capture

Date: 2026-12-03  
Branch: `rebuild/build104-foundation`  
Code commit: `3b143319d050d942ae8d48e82d0c840e2d989858`  
Minecraft: 1.21.1 / NeoForge 21.1.x / Java 21

## 1. Owner request

The owner requested a physical maneuver for a tentacle that is pressing against a wall while pursuing a visible target through a crack/opening:

1. Recognize failed approach/progress instead of repeatedly pushing at the same blocked angle.
2. Withdraw the actual articulated chain, preferably along its recorded ingress trail. When no useful trail exists, move the tip backward from the last observed target direction by a bounded physical retreat goal.
3. Re-aim and approach again through the best currently available 3D route, entering tip-first and allowing the rest of the chain to follow through the opening.
4. Capture on any of terminal segments 9, 8 or 7. Contact on segment 9 transfers the target along segment 9 → 8 → 7; contact on segment 8 transfers directly toward 7; contact on segment 7 keeps the target at its original contact position while the wrap closes.

No teleport, root relocation, hitbox shrink or collision bypass is used to make the maneuver appear successful.

## 2. Wall retreat and re-approach

The existing `RETREATING` movement state is reused so the XPBD chain remains the sole authority for node motion.

- A blocked/stalled direct route, invalidated waypoint or completed `NO_PATH` request can start a bounded wall re-approach.
- If at least two recorded ingress samples exist, the tip follows that trail in reverse.
- Without a useful trail, the brain constructs a back-off goal 2.25 average link lengths away from the last observed target direction. A bounded local segment query accepts a clear first leg; otherwise it starts the existing asynchronous path request.
- After the physical withdrawal reaches its goal, the active target is retained, the previous route is discarded and normal perception/navigation resumes from the new tip position.
- Wall re-approach is capped at two attempts per navigation reset. It then returns to the existing blocked retry instead of oscillating indefinitely.
- Target-loss retreat remains unchanged in purpose: it returns along the ingress trail and then enters idle/searching.

The retreat goal is only a desired tip position. The tentacle does not teleport, overwrite its Verlet nodes or move its root to the destination.

## 3. Tip-led passage clearance and safe egress

The previous pathfinder used one isotropic sphere derived from the largest model-part radius. That could reject all first movement cells near a real opening even when the articulated chain could turn its cross-section toward the aperture.

The pursuit sweep now:

- derives the maximum local X/Z cross-section envelope from all model hitbox parts;
- aligns those extents to the current terminal-segment orientation and planned travel direction;
- projects that oriented cross-section into world-axis clearance for the query;
- retains exact block, peer-arm and Sable SubLevel collision checks for each route edge.

A first path edge may recover from a clearance-margin overlap only when the start is outside the actual obstacle (or within 0.025 blocks of its face), the proposed motion points outward from the nearest face and the endpoint leaves the expanded clearance. This exception is limited to the first edge. All later nodes/edges use the normal collision test. It does not permit a route to pass through a block or ship collider.

The A* request remains asynchronous. Existing server-thread snapshot slicing (1,024 positions / 0.75 ms per request per entity tick), bounded worker queue, search expansion/cell limits and local-query limits remain in force. No solver iterations, collision dimensions, chain reach or movement caps were reduced.

Path results now record which collision layer rejected candidates: world blocks, peer tentacles or Sable SubLevels. This makes a repeated one-expansion `NO_PATH` distinguishable by rejection category instead of treating all 26 failed first edges as one unknown result.

## 4. Three-link contact capture

`SegmentCollisionRig.terminalContactSegment()` identifies which of segments 7–9 is actually intersecting the target, using the model-derived OBB contact and shallowest penetration.

The capture hand-off now depends on that contact segment:

- **Segment 9 (tip):** the existing cubic hand-off moves the target from its contact point through the live segment-9 and segment-8 grip positions to the segment-7 support.
- **Segment 8:** a quadratic hand-off moves from the segment-8 contact point toward segment 7.
- **Segment 7:** the target remains at its original contact point. The triangle must still close within the existing tolerance before lift begins.

The existing server-authoritative capture manager and per-tick target movement remain in use. This is a continuous hand-off goal, not a one-time teleport. The capture/throw phases after closure are otherwise unchanged.

## 5. Server tick / TPS audit before this change

Reviewed the current owner log repository `ABSOLUTELYNOTXine/LOGS-AND-SHIT` on 2026-12-03.

### Old synchronous session — `latest_kraken.log`

The JAR name is `create_kraken-neoforge-1.21.1-1.3.3 (3).jar`; the log does not independently prove its exact source commit.

- 163 tentacle timing samples.
- Entity tick p50 5.764 ms, p90 129.370 ms, p95 208.488 ms, max 461.427 ms.
- `brainMicros` p90 129.024 ms, p95 208.108 ms, max 461.091 ms.
- 78 synchronous path diagnostics; 76 ended `NO_PATH`.
- No `Can't keep up` line was present in the supplied log, but the measured long main-thread ticks are still serious stalls.
- One isolated solver sample reached 104.306 ms during startup/resource loading; the later Build #203 sample does not repeat it.

### Async session — `latest_kraken2.log`, explicitly Build #203

- 361 timing samples for one tracked tentacle.
- Entity tick p50 0.524 ms, p90 0.805 ms, p95 0.952 ms, max 9.340 ms.
- `brainMicros` p50 0.245 ms, p95 0.603 ms, max 7.673 ms.
- `solverMicros` p50 0.246 ms, p95 0.397 ms, max 1.694 ms.
- Sable callback p95 0.156 ms, max 1.619 ms; ship collision probe p95 0.018 ms, max 0.093 ms.
- No `Can't keep up` warning was present.

The 349 async path results contained 341 `NO_PATH` requests with one A* expansion and 26 edge checks, seven requests reaching the 4,096 expansion cap, and one successful path. Snapshot construction had median 12 ticks; request wall time median was approximately 599 ms. A failed request followed by the six-tick retry explained the observed median completion interval of approximately 0.899 seconds.

**Interpretation:** the prior measured multi-hundred-millisecond server-thread pathfinding stalls were removed by Build #202/203. The remaining visible pause was largely multi-tick snapshot/retry latency, not a demonstrated ongoing TPS collapse. These are local-session tentacle timing probes, not a full dedicated-server MSPT/TPS benchmark.

## 6. Build and runtime verification boundary

GitHub Actions Build #204 compiled and uploaded an artifact for the first implementation commit. Builds #205 and #206 validate the follow-up support-link and exact-wall-contact corrections. The final code source for this report is `3b143319d050d942ae8d48e82d0c840e2d989858`.

CI compile/package success does not prove Minecraft runtime behavior. The owner must test:

1. Direct approach to a target visible through a wide opening.
2. Wall contact with an offset/narrow opening; verify the tentacle actually backs away, changes angle and enters tip-first.
3. Opening too small for the model-derived cross-section; verify no clipping.
4. A tip initially touching a wall face; verify only outward clearance recovery works.
5. A moving/rotating Sable SubLevel opening and peer-arm obstruction.
6. Repeated blocked routes; verify at most two wall re-approaches before the bounded retry.
7. Capture initiated by segments 9, 8 and 7 separately for both Player and Mob.
8. Segment-9 → 8 → 7 transfer, segment-8 → 7 transfer, and segment-7 position retention; verify the triangle closes before lift.
9. Compare `brainMicros`, `solverMicros`, snapshot-slice cost, rejection categories, MSPT/TPS and `Can't keep up` with the same scene and number of tentacles.

**Status:** source implementation and GitHub Actions compilation are being verified. Minecraft runtime behavior and post-change performance are not owner-accepted yet. Do not label the showcase/runtime gate accepted until the owner tests the final artifact and supplies fresh logs.


### Build #207 final compile/package and artifact inspection

Source commit: `3b143319d050d942ae8d48e82d0c840e2d989858`. GitHub Actions Build #207: **SUCCESS**, run [47146654132](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47146654132). The project workflow uses the GitHub-hosted `windows-2022` runner and Java 21.

Artifact ID: `15748120974`, artifact name `create-kraken-neoforge-1.21.1`, size 286,379 bytes. Downloaded artifact ZIP SHA-256: `b569d15b6ff56a94ce2388d21a82c206739dcd20411a9ec92c453a8efc6d28e5`. ZIP integrity test passed. It contains:
- Mod JAR `create_kraken-neoforge-1.21.1-1.3.3.jar`, 211,874 bytes; SHA-256 `9e4b4f77a71f3a62db8f137dd5db703bbde13a54bb485d2a6d7ff143541083ad`.
- Sources JAR `create_kraken-neoforge-1.21.1-1.3.3-sources.jar`, 91,793 bytes; SHA-256 `040d6e76da0122cce90955786490f04120e4b6ef115686926b3a4aec88b6b434`.

The Sources JAR's three changed Java files were compared to the Git blobs for the source commit after normalizing Windows CRLF line endings to the repository's LF form. All three match exactly:
- `TentacleBrain.java`: `41668069c13e911e723ef209dd59018bd172e7e5`
- `TentaclePathfinder.java`: `3dfd2e0dd22b86be54c9d93247db436dc7fe5f49`
- `SegmentCollisionRig.java`: `d9652065de6d6580fd530a14c411f8d062ec7677`

Compiled Mod JAR bytecode inspection confirms the physical `beginWallReapproach` brain path, model-derived `sweptChainCrossSectionHalfExtents`, `terminalContactSegment`, and the bounded first-edge egress collision query are present.

**Verification boundary:** Build #207 verifies compilation, packaging, ZIP/JAR integrity, source-to-artifact parity and presence of the inspected bytecode. It does not launch Minecraft. Owner runtime validation of opening traversal, physical withdrawal, all three terminal capture contacts, and post-change TPS/MSPT remains pending.
