# Create: Kraken — presentation readiness

**Status: NOT READY**

Current branch: rebuild/build104-foundation  
Current source candidate: Build #178, commit aa91917a2e6f98ef3d741f4c558d0fd53a69ee5c  
Build verification: GitHub Actions run 46908143905 passed compile/package.

## Runtime status

Build #175 was rejected by the owner. Build #177 improved coordination and introduced whole-target extraction, but the owner then reported that a Player could remain held indefinitely and that task assignments could return to IDLE too quickly.

The supplied latest(5).log confirms repeated NO_SAFE_ROUTE action=KEEP_HOLDING entries at one-second intervals, as well as extraction plans that did not log completion. It also records FLANK and IDLE assignment transitions. No Create: Kraken exception explains the behavior; this is a state-machine / retry-policy defect.

Build #178 is the current compile-verified candidate. It bounds extraction failures and time, retries stalled routes, then releases the target without throwing if extraction cannot succeed. KrakenMind now preserves active capture/recovery assignments and recent FLANK memory. Target memory is 100 ticks and minimum target commitment is 80 ticks.

## What Build #178 changes

- Six failed extraction attempts or 200 total extraction ticks cause a safe abort, not a permanent hold.
- No 0.18-block target progress for 50 ticks triggers a replan.
- When aborted, the target is released with zero throw velocity, the capture claim is cleared, and the tentacle retreats along its ingress route when available.
- KrakenMind reserves the capture target and preserves the primary arm throughout WRAPPING, LIFTING, HOLDING, EXTRACTING, WINDUP, THROWING and RECOVERING.
- FLANK remains assigned while the target is captured, in recent target memory or still a current candidate.
- Recent target memory is 100 ticks; minimum target commitment is 80 ticks.

Full runtime evidence and test matrix: TEST_REPORT_052_BUILD178_BOUNDED_EXTRACTION_RELEASE_AND_CAPTURE_TASK_STABILITY.md.

## Required runtime gate before showing

1. Open exit: target is extracted, reaches open space, then enters wind-up and is released normally.
2. No body-sized exit: target is not thrown into the hull; after bounded failures it is released without throw and the tentacle retreats.
3. Blocked final waypoint / triangle settle: the target cannot remain mounted forever; retry and timeout paths are logged.
4. Player dismount: correct position, no collision trap, no lingering passenger lock.
5. Mob release: no stale capture claim or zero-motion lock.
6. RECOVERING: coordinator does not clear the active tentacle or return it to IDLE before recovery/retreat completes.
7. FLANK role: short occlusion does not drop the assignment immediately; it resumes if the Player becomes visible again.
8. Distinct teams and explicit owner UUIDs remain isolated.
9. Retest openings in ordinary blocks and rotated/moving Sable SubLevels.
10. Profile two, four and the intended final arm count.

The central Kraken body entity/model, final mounts, authored tentacle clips, dedicated sounds, autonomous ship hunting/restraint and other presentation assets remain separate unfinished work.

**Current decision: keep developing. Not YouTube-ready.**
