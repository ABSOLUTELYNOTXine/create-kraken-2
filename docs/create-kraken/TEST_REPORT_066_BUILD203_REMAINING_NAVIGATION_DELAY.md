# TEST_REPORT_066 — Build #203 remaining navigation response delay

Date: 2026-12-03  
Branch: rebuild/build104-foundation  
Code baseline: Build #203, b69b9a200c259367c88014cc03c247e64cbf9a0b  
Logs: ABSOLUTELYNOTXine/LOGS-AND-SHIT (latest_kraken.log, debug_kraken.log, latest_kraken2.log, debug_kraken1.log)

## 1. Session identity and comparability

| Session | Time window | Loaded Create: Kraken jar |
|---|---|---|
| Kraken 1 | 2026-12-03 16:02:44.520–16:04:02.108 | create_kraken-neoforge-1.21.1-1.3.3 (3).jar; exact build number not encoded |
| Kraken 2 | 2026-12-03 17:53:25.109–18:02:16.308 | create_kraken-neoforge-1.21.1-1.3.3-build203.jar |

The second sample summoned one tentacle at 17:56:15.355. The player switched to Spectator at 17:56:15.812. It is therefore not an apples-to-apples repetition of the earlier two-tentacle pursuit scenario.

## 2. Kraken 1 — old synchronous server-thread stalls

- 78 path search diagnostics; 76 NO_PATH and 2 PATH.
- Path elapsed time: median 97.7 ms, p90 217.3 ms, p95 238.7 ms, maximum 460.7 ms.
- Entity tick total: median 5.764 ms, p90 129.370 ms, p95 208.488 ms, maximum 461.427 ms.
- brainMicros: median 0.280 ms, p90 129.024 ms, p95 208.108 ms, maximum 461.091 ms.
- 37 of 78 path searches took at least 100 ms. The worst entity tick and worst path-search line occur together, identifying synchronous pathfinding as the main cause of the large measured stalls.
- One separate 104.306 ms solverMicros outlier occurred during initial resource/world loading. It is isolated and is not repeated in Kraken 2.

## 3. Kraken 2 / Build #203 — server-side timing is now healthy

- 361 entity-tick timing samples for one tracked tentacle.
- Entity tick total: median 0.524 ms, p90 0.805 ms, p95 0.952 ms, maximum 9.340 ms.
- brainMicros: median 0.245 ms, p95 0.603 ms, maximum 7.673 ms.
- solverMicros: median 0.246 ms, p95 0.397 ms, maximum 1.694 ms.
- Sable callbackMicros: p95 156 microseconds, maximum 1.619 ms.
- Ship collision probe elapsedMicros: p95 18 microseconds, maximum 93 microseconds.
- No Can't keep up warning appears in either Build #203 latest/debug log.

This is strong evidence that the Build #202 asynchronous planning change removed the repeated multi-hundred-millisecond pathfinding work from measured tentacle entity ticks. These client/integrated-server logs do not provide a full independent server MSPT/TPS profile, so do not overstate them as a complete server benchmark.

## 4. Remaining delay — requests mostly fail without taking an A* step

Build #203 logged 349 PathRequest completions:

| Result pattern | Count | Interpretation |
|---|---:|---|
| NO_PATH, expansions=1, edgeChecks=26, worker under 1 ms | 341 | First node expanded; all 26 neighboring candidates rejected |
| NO_PATH, expansions=4096 | 7 | Search reached the configured expansion cap without finding a route |
| PATH, expansions=397 | 1 | One route found |

Across all 349 requests:
- snapshotCells mean 11,540; median 11,550; p90 12,474; maximum 20,196.
- snapshotTicks mean 11.8; median 12; p90 13; p95 14; maximum 20.
- requestElapsedMicros mean 595,441; median 598,827; p90 649,258; p95 700,800; maximum 1,248,933.
- workerMicros median 41; p90 83; p95 129; maximum 365,760. Seven full A* searches account for the high worker-time tail.
- Median gap between path completion logs was approximately 0.899 seconds.

The 341 one-expansion results are particularly important. They mean the search did not find even one valid first movement cell from its start under the current node/edge collision-clearance tests. The log does not distinguish whether those 26 neighbors were rejected by world blocks, the isotropic model-derived tip clearance, peer-arm OBBs, unloaded chunks or Sable collision geometry. Add rejection-reason diagnostics before claiming one exact physical cause.

## 5. Why the arm still appears to pause

The Build #203 source explains the measured cadence:
- AsyncQueryRequest advances a full PathQueryBuilder by at most 1,024 block positions / 0.75 ms each tentacle entity tick.
- The typical 11,550-cell snapshot therefore needs about 12 entity ticks. At nominal 20 TPS that is roughly 0.6 seconds. requestElapsedMicros includes this multi-tick wall time; it is not 0.6 seconds of CPU spent in one tick.
- While navigationRequest is pending, TentacleBrain.navigate() returns the current tip position, marks the decision blocked and sets State.BLOCKED. steeringStrength(State.BLOCKED) is zero.
- When a request returns NO_PATH, the code sets nextBlockedRetryTick to the current tick plus six. Six more ticks at nominal 20 TPS add about 0.3 seconds before the next attempt.
- A typical failed request plus cooldown can therefore produce a repeated pause close to 18 ticks / 0.9 seconds, consistent with the observed median completion interval.

The current path query also uses one isotropic tip clearance derived from the model's maximum part bounding radius. It does not plan an articulated, orientation-aware chain feeding itself through a narrow aperture.

## 6. Relationship to the owner's wall-opening maneuver

The desired behavior — stop pushing into a wall, withdraw to regain room, aim the actual tip at the opening, enter tip-first, then feed the remaining chain through — is not present in the current blocked-pursuit state machine. Current RETREATING is used when a target is lost and follows the stored ingress trail. A normal NO_PATH during pursuit remains BLOCKED and retries rather than initiating a new physical approach angle.

This aligns with the owner's reported behavior. The logs show repeated failed path attempts, not evidence that an implemented withdrawal/re-approach strategy is merely too slow.

## 7. Recommended next pass and safety boundary

1. Preserve the current asynchronous server-thread/worker separation.
2. Instrument the bounded start-neighborhood test so the code reports whether the start is blocked and counts accepted/rejected first-step neighbors with reason categories.
3. Avoid rebuilding an 11k-cell snapshot when a bounded preflight can already prove that no first step is available; do not treat a blocked straight line alone as proof that no detour exists.
4. Add a deliberate withdrawal / alternate-angle / tip-first insertion state only after the owner finishes specifying the fundamental movement mechanics.
5. Do not globally raise the snapshot slice budget as a shortcut. That would shorten path latency by increasing server-thread work and could reintroduce TPS stalls.

**Conclusion:** the old severe server-thread stall is fixed in the measured Build #203 session. The remaining visible pause is a navigation-state delay: approximately 12 ticks to construct the collision snapshot, followed by a six-tick retry after the overwhelmingly common NO_PATH result. The larger behavioral defect is that 341 of 349 searches could not accept even one first grid step, and there is no wall-specific withdrawal/re-approach behavior yet.

No Java source or gameplay parameter was changed for this audit.