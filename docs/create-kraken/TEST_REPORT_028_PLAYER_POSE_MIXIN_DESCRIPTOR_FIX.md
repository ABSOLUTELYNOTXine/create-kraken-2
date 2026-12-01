# Test Report 028 — Player pose Mixin handler descriptor correction

Date: 2026-12-01  
Branch: `rebuild/build104-foundation`  
Fixes the client startup/resource-reload failure reported while testing Build #150. It supersedes the Player pose handler signature recorded in Test Report 027; the passenger anchor, collision exclusion, crouch lock and triangle implementation are not changed here.

## 1. Runtime evidence

The owner supplied a PineconeMC / ElyPrismLauncher log from Minecraft 1.21.1, NeoForge 21.1.252, Java 21.0.7 and Create: Kraken 1.3.3.

At 16:39:35 on 2026-12-01, while Minecraft was creating model layers during resource reload, the log reported:

```text
Mixin apply for mod create_kraken failed
create_kraken.mixins.json:PlayerCapturePoseMixin
-> net.minecraft.client.model.PlayerModel
InvalidInjectionException: Invalid descriptor
Expected (LivingEntity;FFFFF;CallbackInfo)V
but found (Player;FFFFF;CallbackInfo)V
```

The failing path continues through `LayerDefinitions.createRoots` and `EntityModelSet.onResourceManagerReload`. The resource reload future then reports a critical MixinTransformerError and Minecraft logs that resource-pack loading failed. This is the cause of the red resource-loading screen remaining stuck; the log does not point to a graphics-device hang.

## 2. Root cause

Build #150's handler declared its first argument as `Player`. The actual `PlayerModel.setupAnim` target descriptor presented by the runtime is `LivingEntity`. The compile/package pipeline accepted the class, but Mixin rejected the handler when transforming `PlayerModel` at runtime. Merely confirming that the class exists in the JAR was not enough to validate the injection descriptor.

Other log messages are not the fatal cause:
- the missing Pride access-transformer file is logged earlier, but client initialization continues beyond it;
- missing optional Iris/Fabric classes and reference-map messages are warnings;
- the Realms authentication NullPointerException occurs later on an IO worker and is independent of the model Mixin failure.

## 3. Correction

The injection target and timing remain unchanged. The handler now accepts the exact target argument type, `LivingEntity`, and narrows to `Player` inside the method before reading the vehicle:

```java
@Inject(method = "setupAnim", at = @At("HEAD"), remap = false)
private void create_kraken$keepCapturedPlayerUpright(
        final LivingEntity entity,
        final float limbSwing,
        final float limbSwingAmount,
        final float ageInTicks,
        final float netHeadYaw,
        final float headPitch,
        final CallbackInfo ci
) {
    if (entity instanceof Player player && player.getVehicle() instanceof TentacleEntity) {
        ((EntityModel<?>) (Object) this).riding = false;
    }
}
```

This changes only the handler descriptor. The Player-only behavior, HEAD injection, `remap = false`, upright-pose assignment and vanilla passengers' normal pose remain unchanged.

## 4. Scope retained

No changes are made to:
- the synchronized segment-7 passenger feet anchor or its vanilla attachment-offset compensation;
- the passenger-specific OBB/self-ejection exclusion;
- Shift/crouch/manual-dismount locking and intentional release;
- the vertical three-link support triangle or its XPBD constraints;
- target acquisition, approach, visibility memory or pathfinding.

## 5. Build verification

Build verification: **SUCCESS**. GitHub Actions Build #151: **SUCCESS** on code commit `365a1e4644b120fd456e443d1c8cdd7f389c6804`; run [46660524612](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46660524612), artifact ID `15494666643`. Artifact ZIP SHA-256: `8f732567be7aa6c80a89174e58bb1d6f98ffd1996045323b0350d8aa062435ac`; Mod JAR SHA-256: `22d10dab42f408af8db47e6eabf0987866f49209ae62f552cb230e37dc32e75a`; Sources JAR SHA-256: `5454421cd09f6664fcff61ad4c4c117f1b56d4c4970b4aa0144070dc054d9b06`. The downloaded artifact was extracted and inspected. The Sources JAR contains the `LivingEntity` handler argument; `javap` confirms the compiled method descriptor is `(LivingEntity;FFFFF;CallbackInfo)V`, matching the expected runtime target descriptor from the owner's log. The client Mixin entry remains registered. This confirms build/package and bytecode contents only; Minecraft runtime launch and owner acceptance remain pending.

## 6. Owner runtime test matrix

1. Launch the modpack and confirm that resource/model loading completes and the title screen appears.
2. Confirm there is no `InvalidInjectionException` or `MixinTransformerError` for `PlayerCapturePoseMixin` / `PlayerModel`.
3. Capture a Player and verify the upright pose.
4. Verify segment-7 feet anchoring throughout lift and hold, no root-AABB snap, no crouch or manual dismount during capture, and normal intentional release.
5. Verify ordinary passengers on vanilla boats/horses retain their normal riding pose.
6. Recheck the triangle and Mob capture separately; this signature fix does not itself validate those runtime behaviors.

Owner runtime approval: **pending**.


## 7. Follow-up release synchronization issue

After Build #151, the owner confirmed that Player capture/lift works but the Player remains suspended and unable to move after the throw. Source inspection found that the dismount guard also cancelled client-side `stopRiding()`, which can reject the server's passenger-list removal while the synchronized capture lock is momentarily stale. The guard is now restricted to the logical server. See `TEST_REPORT_029_CLIENT_PASSENGER_RELEASE_FIX.md`; this follow-up is not covered by Build #151.


## 8. Follow-up Build #152 — post-throw passenger release

The owner subsequently confirmed that Build #151 lifts the Player correctly, but the Player remains suspended after throwing. The source-level cause and fix are recorded in `TEST_REPORT_029_CLIENT_PASSENGER_RELEASE_FIX.md`. Build #152 passed compilation and packaging; artifact bytecode inspection confirmed that the stopRiding guard is server-only. This follow-up does not yet have owner runtime approval.
