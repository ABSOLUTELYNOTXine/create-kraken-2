# Test Report 052 — Build #177 extraction deadlock and Build #178 bounded release

Date: 2026-12-02  
Branch: rebuild/build104-foundation  
Source commit: aa91917a2e6f98ef3d741f4c558d0fd53a69ee5c  
GitHub Actions: run 46908143905 — SUCCESS  
Artifact ID: 15619178538

## 1. Owner runtime finding from latest(5).log

The owner tested Build #177 and reported:
- a tentacle can leave the Player attached without ever releasing them;
- the defect is tied to extraction to open space;
- the tentacle task can return to IDLE too quickly / the team assignment is unstable.

The supplied latest(5).log contains 3,914 lines and identifies the loaded mod file as create-kraken-mod-177.jar on Minecraft 1.21.1, NeoForge 21.1.252 and Java 21. The session runs from 17:26:48 to 17:47:23 on 2026-12-02.

Relevant evidence:
- Several capture sequences reach TRIANGLE_CLOSED.
- Several extraction plans log ROUTE_FOUND. Some do not reach the subsequent COMPLETE transition in the supplied session. Build #177 had no target-progress watchdog after its route's final waypoint, so a target that never settled or whose terminal triangle never closed could remain in EXTRACTING forever.
- At 17:47:12.697 one tentacle logs NO_SAFE_ROUTE action=KEEP_HOLDING. The same tentacle logs the same result again roughly every second through 17:47:21.698. The code retries every 20 game ticks but had no maximum attempt count or total time limit. This is the confirmed permanent-hold path.
- FLANK_PLAYER assignments appear, so the shared default test group is now functioning. However, the log also shows assignment changes back to IDLE during the same Player encounter. The previous FLANK branch could clear the role when the candidate map temporarily omitted the target, even if the brain still retained recent target memory.
- When release removes the captured flag, KrakenMind previously could clear the primary target while the tentacle was still in RECOVERING. The coordinator did not reserve the active capture sequence as a whole.
- The log does not contain a Create: Kraken exception explaining these transitions. There are unrelated third-party loader warnings during startup, but they are not evidence of the stuck Player.

## 2. Build #178 code changes

### Bounded extraction

- Maximum consecutive extraction failures: 6.
- A target must make at least 0.18 blocks of progress within each 50-tick interval. Otherwise the route is replanned.
- Maximum total extraction duration: 200 ticks.
- NO_SAFE_ROUTE, DESTINATION_BLOCKED, THROW_STROKE_BLOCKED and NO_TARGET_PROGRESS use one shared retry path.
- Any progress resets the consecutive failure counter.
- After the retry cap or total time limit, abortExtraction() calls finishCaptureSequence(tentacle, true). The capture manager releases the Player with zero throw velocity, clears the capture claim and passenger state, and the tentacle begins retreating along its recorded ingress trail where one is available.
- The abort path is explicitly RELEASE_WITHOUT_THROW. It is not permission to throw the target through an obstructed hull.

### Assignment stability

- KrakenMind preserves a tentacle and reserves its current target while any capture phase is active, including RECOVERING. Release from the capture manager no longer causes the coordinator to drop the tentacle before its own recovery finishes.
- FLANK assignments persist while the target remains captured, is still in recent target memory, or remains in the current candidate set.
- Target memory increases from 50 to 100 ticks.
- Minimum target commitment increases from 30 to 80 ticks.

## 3. Build #178 verification

- Artifact ZIP SHA-256: bd8e3e72f0faa0bd8b6be48e5c2936e7bd7da0903befdb77782072127d752d35
- Mod JAR SHA-256: 094019e65fcbafb230746cda3cf50922962a40a237474b3cccfcf07df8392a08
- Sources JAR SHA-256: 2bbd552c8615b5b582dc4583b66e3c78da8c090a34257145074c28fe86a89d3b

The downloaded ZIP contains the Mod JAR and Sources JAR. Both were inspected. The compiled Brain class contains retryExtraction, abortExtraction, tickExtraction, isCaptureSequenceActive and hasTargetMemory(long). Bytecode contains the RELEASE_WITHOUT_THROW branch. The compiled KrakenMind invokes the two target/capture retention accessors.

This proves compile/package and inclusion of the inspected logic only. It does not prove the Player dismount or physical retreat works in Minecraft.

## 4. Required runtime acceptance

1. Reproduce the successful wide-opening extraction. The target must reach open space, enter WINDUP, be thrown, dismount correctly and receive no lingering passenger lock.
2. Reproduce a room with no body-sized exit. The target must remain held while the bounded retries execute, then be released without a throw. The tentacle should retreat rather than remain wrapped indefinitely.
3. Reproduce a route that exists but whose final target position / triangle settle does not complete. Confirm the 50-tick watchdog replans and the total 200-tick cap prevents a permanent hold.
4. Confirm the failure count resets only after actual target movement and that repeated no-route attempts eventually abort.
5. Confirm RECOVERING is retained by KrakenMind until the brain ends the capture sequence. There should be no premature IDLE assignment.
6. Briefly occlude the Player while one arm is CAPTURE and another is FLANK. The FLANK assignment should persist through the extended observation memory and resume when visible.
7. Repeat with a Mob and check capture-manager cleanup and release.
8. Recheck distinct owner/team groups, ordinary block openings, transformed Sable SubLevel openings and server performance.

## 5. Acceptance status

**Build #178 is compile/package-verified, not yet runtime-accepted.** The permanent-hold path is bounded in code, and the coordinator's premature assignment clearing is corrected in code. The owner must verify the actual dismount, release and retreat behavior in Minecraft before this build can be accepted. Showcase readiness remains NO.

## 6. Additional debug.log corroboration

The owner also supplied debug(1).log from the same session. It confirms the tested file was create-kraken-mod-177.jar, not Build #178. The file contains 10,191 lines and spans 17:26:48–17:47:23.

- EntityPlayerCollisionMixin is mixed into net.minecraft.world.entity.Entity. The debug trace enumerates the Create: Kraken injections, including addTentacleColliders, preventCapturedPlayerDismount, the captured-player pose/input guards and the corner-penetration resolver. No Mixin apply failure or InvalidInjectionException is present. The corner-penetration injection's unused CallbackInfo notices are normal Mixin diagnostics, not an injection failure.
- This confirms the deliberate dismount guard was loaded in Build #177. While TentacleCaptureManager still marks the Player captured and mounted, that guard prevents a manual dismount. The permanent lock therefore follows the capture state not being released, rather than a missing mixin.
- One Player SAT resolver sample at 17:41:31.180 reports addedVoxelShapes=1, blockedCandidates=1, remainingContacts=1; the surrounding periodic samples generally report zero. This is a single unresolved collision sample, worth tracking, but it does not explain the later repeated extraction lock on its own.
- The periodic ship-collision probes for the two tentacles report uniqueSubLevels=0, queryResults=0, arbitraryPhysicsObjects=0 in the sampled ticks. Therefore this session does not demonstrate the tentacles negotiating actual Sable SubLevel ship collision geometry; the tested scene's probe did not find a Sable SubLevel candidate.
- The timeline independently confirms the state issue: after extraction COMPLETE at 17:43:01.088, KrakenMind logs IDLE at 17:43:02.076, then assigns CAPTURE_TARGET again at 17:43:05.876. The same pattern recurs after COMPLETE at 17:47:02.284 and IDLE at 17:47:03.326. This supports preserving the arm through RECOVERING in Build #178.
- The final no-route sequence is unchanged from latest(5).log: nine consecutive NO_SAFE_ROUTE action=KEEP_HOLDING warnings from 17:47:12.697 to 17:47:21.698. Because the installed JAR is Build #177, this log cannot verify Build #178's new retry cap.

No new Create: Kraken exception or Mixin failure was found. The debug log strengthens the diagnosis but does not add a separate crash/root cause.
