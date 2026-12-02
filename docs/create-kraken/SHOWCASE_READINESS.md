# Create: Kraken — presentation readiness

**Status: NOT READY — Build #179 is compile-verified but not runtime-approved.**

Current branch: rebuild/build104-foundation  
Current code base before this change: Build #178, commit aa91917a2e6f98ef3d741f4c558d0fd53a69ee5c  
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


## Build #180 verification record

GitHub Actions compile/package: **SUCCESS**, run [46922789840](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46922789840), artifact ID `15630670653`, source commit `e9a7dac537e4b5f901d27a0a045c26700fbc1e74`.

Artifact ZIP SHA-256: `f65d80c1138944a1d3f50d2e4459aab5a2ee6efaa0a0262215cfd9414e40a8fe`.

Mod JAR SHA-256: `4bae29c9cdaa1957fc8a0d16c66421fe3ffac8be1a09feeb1ef3f43490230e49`.

Sources JAR SHA-256: `440c7bf50c9a662ce28fc04dadb6f7a045889d755cd25ae9701329e20d95ab07`.

Both JARs were inspected; the compiled classes contain the bounded extraction and target cooldown code. **Runtime acceptance is still pending. Not YouTube-ready.** Full details: [TEST_REPORT_054](TEST_REPORT_054_BUILD180_EXTRACTION_RETRY_BUDGET_AND_TARGET_COOLDOWN.md).
