# Test Report 026 — Player pose Mixin startup crash correction

Date: 2026-12-01  
Branch: `rebuild/build104-foundation`  
Supersedes the Player-pose redirect described in Test Report 025 and AI_START_HERE section 40.

## 1. Runtime failure reproduced from owner log

Build #138 compiled and packaged, but the owner's Minecraft client crashed during startup on 2026-12-01 at 02:26:11. The runtime used Minecraft 1.21.1, NeoForge 21.1.252, Java 21.0.7 and Create: Kraken 1.3.3.

The critical error was:

```
Critical injection failure: Redirector create_kraken$keepCapturedPlayerUpright
in create_kraken.mixins.json:PlayerCapturePoseMixin failed injection check,
(0/1) succeeded. Scanned 0 target(s). No refMap loaded.
```

The redirect targeted `Entity.isPassenger()` inside `HumanoidModel.setupAnim`. Mixin found no matching invocation, and because the config requires the Mixin, the client aborted during class transformation. No in-world capture or passenger behavior was reached.

## 2. Corrected pose hook

The redirect is removed. `PlayerCapturePoseMixin` now injects at the tail of `HumanoidModel.prepareMobModel`, using the project's direct-name `remap = false` convention.

The handler changes the prepared model state only when all three conditions hold:

1. The model entity is a `Player`.
2. Its vehicle is the existing `TentacleEntity`.
3. `TentacleEntity.isCapturePassengerLocked()` is true.

When all conditions match, the Mixin clears the inherited `EntityModel.riding` flag. Vanilla `setupAnim` then receives the prepared model state without the passenger sitting pose. It does not cancel mounting, change passenger coordinates, or alter the synchronized anchor.

Ordinary players and passengers, plus captured Mobs, do not enter this branch.

## 3. Unchanged capture behavior

This correction intentionally does not change:

- the final-three-link vertical support triangle;
- segment 7 as the actual lower support bar and target anchor;
- the synchronized double-precision passenger position anchor;
- the hidden `TentacleEntity` carrier;
- the client/server `stopRiding` lock while capture is active;
- clearing the lock before intentional release;
- the original capture-manager movement substitution for Mobs;
- the Build #138 stationary root yaw tuning.

There is still no visible Armor Stand, custom seat model, Shift prompt or chat hint.

## 4. Build verification

GitHub Actions Build #139: **SUCCESS**.

- Run ID: `46594680385`
- Run URL: https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46594680385
- Code commit: `1557ee5590f87a7f85c1f11695065415cbb9b7fa`
- Artifact ID: `15459509809`
- Artifact ZIP SHA-256: `e3c9717193052e4ccf0647f4286df57c09c67a92c6e00e964b38e0aeae92848d`
- Mod JAR SHA-256: `1486bd01c8df04503eab205f8a8ea47f59b81ec1f8f29682f9bead127ea5feb3`
- Sources JAR SHA-256: `d1548b41e248d3761ad6e4544dc983c0cb30de6b4702c06cf49e1894e9e5e65c`

The downloaded artifact ZIP was extracted and both JARs inspected. The Mod JAR contains `PlayerCapturePoseMixin.class` and the client Mixin configuration entry. The Sources JAR contains the new `prepareMobModel` TAIL injection; bytecode inspection confirms that the handler writes `EntityModel.riding = false` after checking Player, TentacleEntity vehicle and synchronized capture lock. The previous `@Redirect` targeting `Entity.isPassenger()` is absent.

The same corrected source was rebuilt again after restoration on the active branch. GitHub Actions Build #141: **SUCCESS** on code commit `84db92c0b9b21d21fd7ac1db980adb6cfda4809d`; run [46595310983](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46595310983), artifact ID `15461346877`. The artifact ZIP SHA-256 is `abf418f45834f621e70c7cfa292326e444d051d8ec857a881d64c3efe797c00c`. Its Mod JAR and Sources JAR hashes are identical to Build #139: `1486bd01c8df04503eab205f8a8ea47f59b81ec1f8f29682f9bead127ea5feb3` and `d1548b41e248d3761ad6e4544dc983c0cb30de6b4702c06cf49e1894e9e5e65c`. The downloaded Build #141 archive was independently extracted and checked; the corrected source, client Mixin registration and bytecode assignment to `EntityModel.riding` were confirmed again.

Build #139 verifies compilation, packaging and the exact archive contents. It does **not** prove that Minecraft runtime Mixin application succeeds. The previous Build #138 artifact crashed at client startup, so runtime acceptance still requires a fresh launch with Build #139 and completion of the owner test matrix below.

## 5. Owner runtime test matrix

1. Launch Minecraft with the corrected JAR. Confirm the client reaches the title screen and the log contains no critical failure for `PlayerCapturePoseMixin`.
2. Load a world and summon/use the tentacle. Confirm idle movement and rendering remain unchanged.
3. Capture a Player. Confirm the Player rises with the segment-7 support anchor and remains visually upright.
4. Hold Shift during capture. Confirm the Player stays mounted without a prompt or chat message.
5. Allow normal release. Confirm the lock clears, the Player dismounts and the intended release velocity is applied.
6. Check an ordinary Player passenger on a vanilla mount; its normal riding pose must remain unchanged.
7. Capture a Mob. Confirm the original Mob movement/hold/throw behavior still works.
8. Observe from a second client if available; confirm passenger anchor and upright pose are synchronized.
9. Recheck terminal triangle shape, segment-7 feet clearance, root yaw and normal idle motion.

Owner runtime approval: **pending**.

> **Runtime status update:** The owner subsequently tested Build #141 and reported that the Player still used the sitting pose and was displaced away from the segment-7 support point. The Build #139/141 implementation described in this report is therefore not runtime-approved. Test Report 027 supersedes its pose hook and documents the corrected vanilla passenger-offset contract plus client-side OBB self-collision exclusion.
