# TEST_REPORT_054 — Build #180 extraction retry budget and group target cooldown

**Status:** Build #180 compile/package and artifact/bytecode verification passed; in-game acceptance pending.  
**Branch:** `rebuild/build104-foundation`  
**Base:** Build #179 source commit `b579995acb8d2d74176dbf059a989d67f00c6736` plus the subsequent documentation record `c40d206448f0ec90a4d7c2f54d0ba8a0bfc48422`.

## Build #178 log evidence

The owner supplied both `latest.log` and `debug.log` from the Build #178 test session in the public log repository:

- [latest.log](https://github.com/ABSOLUTELYNOTXine/CREATE-KRAKEN/blob/main/latest.log)
- [debug.log](https://github.com/ABSOLUTELYNOTXine/CREATE-KRAKEN/blob/main/debug.log)

The relevant extraction sequence in `latest.log` contains five repeated `NO_SAFE_ROUTE` retries, numbered 1/6 through 5/6, from approximately 18:26:53 to 18:26:58, followed by `ABORTED RELEASE_WITHOUT_THROW` at 18:26:58.805 with `elapsedTicks=100`. Other captures in the same session did find routes and complete, so the failure depends on route geometry/planning rather than a universal failure to enter extraction.

The supplied logs contain no Create: Kraken exception explaining the failed route. Sampled Sable SubLevel probes show zero discovered SubLevels in the recorded intervals; those lines do not verify extraction through a live moving/rotated ship hull. This remains an explicit runtime test.

## Build #179 baseline retained

Build #179 source commit: `b579995acb8d2d74176dbf059a989d67f00c6736`. GitHub Actions run [46922269631](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46922269631) completed successfully; artifact ID `15630300000`.

Build #179's capture sequence is retained:

1. Close the capture triangle and transfer the target to the support segment.
2. Assess the full target AABB in its current space.
3. If already in open space, skip extraction.
4. If enclosed, find a body-sized route through a viable opening.
5. Lift the target to 75% of the main TentacleEntity AABB height measured from its bottom, clamped by safe proximal-chain reach.
6. Revalidate triangle closure and the full-body throw stroke before WINDUP, THROWING and RECOVERING.

The 30-tick nominal wrap, 84-tick closure ceiling, 20-tick nominal lift, 48-tick lift ceiling, and existing throw/recovery sequence remain unchanged in this incremental patch.

## Build #180 changes

### Bounded extraction retries

- Retry delay reduced from 20 to 10 ticks.
- Failed route/progress attempts reduced from 6 to 4.
- No-progress timeout reduced from 50 to 35 ticks.
- Total extraction lifetime reduced from 200 to 120 ticks.
- A no-progress replan uses the same 10-tick delay instead of retrying after one tick.
- An extraction-aborted target is remembered by UUID for 60 ticks. KrakenMind checks every tentacle in the same owner group before retaining or assigning that target. A helper therefore cannot immediately inherit and repeat the same failed capture.

The existing safe-abort behavior remains: when the bounded limits are reached, the captured entity is released without throw velocity and the tentacle starts its recorded retreat. The cooldown is temporary, not a permanent blacklist.

### Bounded path-search cost

- One extraction planning attempt performs at most four full-body `findEntityPath` A* searches.
- Cheap candidate-space checks remain bounded by four preferred directions and two destination distances.
- Existing A* expansion and obstacle-shape budgets are unchanged.
- The pathfinder is not invoked every tick for a target already following a cached extraction path. Normal cached navigation is revalidated at its existing two-tick interval.

This bounds the number of expensive searches per plan; it does not make worst-case A* free. The final intended arm count still requires in-game profiling.

### Cooperative passage behavior retained

Build #179's dynamic peer-OBB obstacle and cached-path revalidation behavior is retained. Another arm's distal BODY hitboxes participate in route-clearance checks. If an arm moves into an already planned passage, the second arm's cached segment fails validation and enters BLOCKED; it retries after the bounded blocked delay. If a separate opening is physically clear, the arm may use it instead of being forced into a global FIFO queue.

This is geometric right-of-way based on current physical occupancy, not an omniscient reservation of every opening.

## Static verification checklist

After CI, inspect the built Mod JAR and Sources JAR for:

- `EXTRACTION_RETRY_TICKS = 10`, `MAX_EXTRACTION_FAILURES = 4`, `EXTRACTION_STALL_TIMEOUT_TICKS = 35`, `MAX_EXTRACTION_DURATION_TICKS = 120`.
- Group-level `isExtractionCoolingDown` checks in retained-target handling and new candidate assignment.
- A maximum of four `findEntityPath` calls inside one extraction planning invocation.
- Retained 75% AABB lift goal, context-aware open-space assessment, quaternion-oriented tip clearance and dynamic peer-arm path obstacles.

CI compilation and bytecode checks establish that these changes are packaged, not that the runtime choreography is accepted.

## Required Minecraft runtime tests

1. Open ground: wrap, skip extraction, rise to the 75% AABB goal, then throw.
2. Enclosed room with side opening: extract the complete Player AABB, then lift and throw.
3. Ceiling hatch and offset/diagonal opening: confirm the whole body clears the geometry.
4. Player and Mob: both must release correctly after the lift.
5. No safe opening: no indefinite passenger lock; bounded retries release the target and the group does not immediately reselect it for 60 ticks.
6. Two arms, one narrow opening: one physically occupies the route, the other pauses/retries without pushing into the same passage, then proceeds after clearance.
7. Two arms, two clear openings: they should not serialize unnecessarily.
8. Moving/rotated Sable SubLevel: repeat side-port and hatch tests on a moving ship.
9. Performance: profile normal open-ground captures (which should skip A*), enclosed extractions and worst-case retries with 2, 4 and the intended final arm count.

**Decision:** Build #180 is a test candidate only after CI passes. It remains **NOT YouTube-ready** until the runtime tests above pass.


Build #180 final source commit: `e9a7dac537e4b5f901d27a0a045c26700fbc1e74`. GitHub Actions compile/package: **SUCCESS**, run [46922789840](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46922789840), artifact ID `15630670653`.

Artifact ZIP SHA-256: `f65d80c1138944a1d3f50d2e4459aab5a2ee6efaa0a0262215cfd9414e40a8fe`.

Mod JAR SHA-256: `4bae29c9cdaa1957fc8a0d16c66421fe3ffac8be1a09feeb1ef3f43490230e49`.

Sources JAR SHA-256: `440c7bf50c9a662ce28fc04dadb6f7a045889d755cd25ae9701329e20d95ab07`.

The downloaded artifact ZIP digest matches GitHub's reported SHA-256. Both JARs were extracted and inspected. `javap -constants` confirms retry/failure/stall/duration limits 10/4/35/120, cooldown 60, 75% target-height fraction, 30/84 wrap bounds and 20/48 lift bounds. Bytecode includes the group cooldown checks in KrakenMind and the bounded A* call in beginExtraction; the Sources JAR confirms its four-search loop guard. This proves source packaging and compilation, not in-game behavior.

Runtime status remains **pending owner testing**. Build #180 is not yet YouTube-ready.
