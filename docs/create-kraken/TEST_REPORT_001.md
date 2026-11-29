# Prototype 001 — build verification report

Date: 2026-11-30  
Branch: `feature/kraken-tentacle-prototype`  
Build commit: `0af5951cbf7477650ec69b3ca7dc13d2478eb7f8`

## Result

<badge>Successful Gradle build</badge>

GitHub Actions workflow run: [46319098640](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46319098640)

- Task: `:kraken:neoforge:build`
- Minecraft: 1.21.1
- Java: 21
- NeoForge: 21.1.247
- Result: `BUILD SUCCESSFUL`
- Compile: successful
- Jar task: successful
- Artifact upload: successful

Artifact:
- Name: `create-kraken-neoforge-1.21.1`
- Artifact ID: `15333520740`
- Size: 57,942 bytes
- Contains two uploaded JAR files: the built mod JAR and sources JAR.
- [Download the Actions artifact](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46319098640/artifacts/15333520740)

## What this proves

The new Gradle modules configure correctly. The Java sources compile against the repository's Minecraft 1.21.1 / NeoForge 21.1.247 setup. Resources process successfully, and Gradle produces the mod JAR and source JAR.

The first compilation attempt found an incorrect EntityType builder argument: 1.21.1 expects the string id in `EntityType.Builder.build(String)`, not a `ResourceKey`. The code was corrected to `build("tentacle")`, and the successful build above is from the corrected commit.

## Warnings

The successful build reports two Java deprecation warnings on the current `@EventBusSubscriber` `bus()` / `Bus` attributes in `KrakenClientEvents`. They do not fail compilation, but should be migrated when the project's NeoForge event-registration approach is next reviewed.

Gradle also reports that deprecated Gradle features are used somewhere in the overall build and that the build may not be compatible with Gradle 10. This is not currently isolated to Create: Kraken; it may originate in the existing multi-mod build logic or plugins.

## What this does not prove

No Minecraft client or dedicated server was launched as part of this workflow. No in-game summon or visual inspection was performed by CI.

The owner still needs to test:
- `/summon create_kraken:tentacle`;
- model and embedded texture loading;
- face UV orientation and lighting;
- the visible orientation and anchor at `segment_00_base`;
- the full ten-segment silhouette and joins;
- idle motion amplitude and smoothness;
- whether the renderer remains visible at expected camera distances.

This is a compiled first prototype, not yet an owner-approved visual baseline and not a ship-physics implementation.
