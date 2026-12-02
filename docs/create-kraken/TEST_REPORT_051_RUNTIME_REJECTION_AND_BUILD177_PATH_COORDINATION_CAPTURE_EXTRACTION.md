# Test Report 051 — Build #175 runtime rejection and Build #177 correction

Date: 2026-12-02  
Branch: rebuild/build104-foundation  
Final source commit: 0a61f337ca569e092d8e83d021542ce916363137  
GitHub Actions: [run 46899337221](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46899337221) — **SUCCESS**  
Artifact ID: 15615741457

## 1. Runtime result that rejected Build #175

The owner tested Build #175 and explicitly rejected it as not suitable for presentation. The supplied screenshot shows a loose, tangled-looking arrangement of large and small collision boxes around the ship deck rather than a clean visible wrap. The owner also reported that the arms interfere with each other, repeatedly fail to reach the Player, do not form a convincing terminal triangle, and fail to navigate through openings reliably.

The accompanying latest(4).log was inspected.

- The log contains 82 [Create Kraken mind] assignment entries.
- At lines 2425–2426, two tentacles select the same Player UUID as CAPTURE_TARGET on consecutive ticks, but under two different owner UUIDs. Both report mount=-1 and use their own tentacle UUID as owner. This proves that the two manually spawned tentacles were being processed by separate KrakenMind groups rather than one coordinated team.
- There are no FLANK_PLAYER entries anywhere in the supplied log. The intended primary/support role split therefore never happened in that test.
- The log contains 140 matching Player SAT resolver samples with two nearby tentacles and zero correction passes/remaining contacts in those samples. This is a sampled diagnostic, not proof of the cause of every missed approach.
- The log does not show a Create Kraken exception explaining the behavior failure.

This is a concrete team-identity failure, not merely a weak flank scoring weight: the coordinator never saw those two tentacles as members of the same owner group.

## 2. Additional code causes found in Build #175

1. While the tip followed a navigation waypoint, root orientation continued to focus the Player. The root motor and tip navigation could therefore pull the chain in different directions.
2. The navigation motor was weak while following route waypoints, and the old search budget was narrow for large three-dimensional detours.
3. Expanded world collision shapes were indexed only by their original block cell. When clearance-expanded geometry crossed into neighboring cells, a route segment could query the neighboring cell and miss that obstacle.
4. Capture geometry used a fixed initial target AABB while the captured entity was being transferred toward the segment-7 support point. The target and the desired triangle could therefore be evaluated around different positions.
5. The hold sequence transitioned directly to wind-up/throw. There was no whole-target path to an open destination, and no swept-volume check for the back-swing and release stroke.

## 3. Build #177 changes

### Team identity and navigation control

- Explicit attachToKraken(ownerUUID, mountIndex) remains authoritative.
- A manual kraken-team:<id> scoreboard tag remains an explicit way to create separate test groups.
- Otherwise, unmounted and untagged test tentacles now share a deterministic default test owner per dimension. This lets ordinary adjacent /summon test arms cooperate without proximity-based grouping. Separate test teams must use different tags; explicit mounted Kraken instances continue to use their real owner UUID.
- Root focus now prioritizes the current A* waypoint, retreat waypoint or extraction waypoint rather than always facing the target.
- Path-following, blocked and retreat states use stronger root turning and steering. Direct approach steering also starts stronger and ramps up near contact.
- The A* local margin increased to 8 blocks, its expansion budget to 4,096, and its world-cell/shape caps to 96,000/16,384.
- World collision shapes expanded by the terminal clearance are now indexed into every world cell they occupy, not only their source block cell.

### Triangle validation

- The capture bounds now follow the effective next position of the held entity during WRAPPING, LIFTING, HOLDING, EXTRACTING, WINDUP and THROWING.
- The solver exposes a world-space closure error for the actual final three-link triangle (nodes 7–10).
- WRAPPING does not advance to LIFTING until the target reaches the segment-7 support position and the measured triangle closure error is within tolerance.
- The previous timeout path that could release a failed hand-off without a closed triangle was removed. An incomplete triangle remains in WRAPPING rather than pretending capture succeeded.

### Mandatory whole-target extraction before throw

A new EXTRACTING capture phase now sits between HOLDING and WINDUP.

1. The preferred extraction direction is the reverse of the recorded tip ingress trail; the root direction is a fallback candidate.
2. Candidate destinations are tested for the full captured entity AABB, not just the tentacle tip.
3. The target's center follows a bounded A* route only when the full body volume fits through the opening. The route must remain within 95% of the proximal-chain reach available before the last three capture links.
4. A destination must provide 1.5 blocks of extra horizontal room. The ground directly under a standing target is not incorrectly treated as a requirement for empty space.
5. Before the target can enter WINDUP, the back-swing and forward release sweep are also checked using the whole target AABB.
6. If no safe extraction route or safe throw stroke exists, the target remains held and the route search retries. It is not thrown inside the hull merely because the hold timer expired.
7. Only after the body reaches the open destination, the triangle remains closed, and the wind-up/release sweep is clear does the brain transition to WINDUP.

Vertical extraction routes are permitted when the reverse path leaves through an overhead opening.

## 4. Final Build #177 artifact verification

- Artifact ZIP SHA-256: a206a72d20e7f4072c2acec29d4ed72eeb8f39a938a36d055e4859bd7dd8c482
- Mod JAR SHA-256: 86c9f0c046b9320de465ec80257d5a9687a7f76df0e79083c7669023eb5a659b
- Sources JAR SHA-256: 9b5f8e591cc8cab060e970d9fce46a724c4eef6b8a376ef1763ead8b6852424a

The downloaded ZIP, Mod JAR and Sources JAR were inspected. The compiled JAR includes TentaclePathfinder, TentacleBrain$State.EXTRACTING, SegmentCollisionRig$PathCollisionSnapshot and the updated capture/solver classes. Bytecode inspection confirms that findEntityPath uses maximumReachBeforeTerminalWrap() * 0.95 and that the brain's extraction, closure-error and moving capture-bounds methods are present.

This verifies compile/package and artifact contents only. It does not prove the new behavior in Minecraft.

## 5. Required runtime acceptance

1. Spawn two untagged standalone tentacles in the same dimension. Confirm they now log the same default owner UUID; one should become CAPTURE and one FLANK for the same visible Player.
2. Apply two different kraken-team:<id> tags to two separate pairs. Confirm the teams do not cross-assign targets. Confirm explicit attached Kraken owner UUIDs still take precedence over tags.
3. Put the Player behind a wide opening, a narrow opening and an offset opening. Confirm the tip searches laterally/vertically and does not clip through a too-small hole.
4. Repeat through a rotated/moving Sable SubLevel hull with an actual opening. Confirm both pathfinding and perception respect the transformed collision geometry.
5. Capture a Player and a Mob. Watch the physical nodes 7–10 converge into the triangle around the target, with segment 7 under the body as support.
6. Confirm the target follows the hand-off to segment 7 while the triangle follows its moving AABB. If closure does not complete, confirm there is no early throw.
7. Let the hold finish in a room with a clear exit. Confirm EXTRACTING physically moves the whole target through the opening, and the target reaches open space before WINDUP begins.
8. Put the target in a room with no body-sized exit. Confirm it remains held and does not throw into the wall.
9. Test the back-swing path against an adjacent wall and a low ceiling. Confirm the throw is withheld unless the complete target volume has room for the wind-up and release stroke.
10. Repeat with a vertical overhead opening and with an exit opposite the ingress direction.
11. Confirm the released Player still dismounts at the correct location and receives the existing synchronized throw velocity; repeat with a Mob.
12. Profile two, four and the intended final arm count. The larger A* budgets and several body-sized collision checks require runtime performance measurement.

## 6. Acceptance status

**Build #175 is runtime-rejected. Build #177 is compile/package-verified but not runtime-accepted. Showcase readiness remains NO.** Do not mark the branch presentation-ready until the runtime cases above are observed and logged.
