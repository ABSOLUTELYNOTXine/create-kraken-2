# Test Report 014 — Block-like player collision for tentacle hitboxes

Date: 2026-11-30

## Runtime diagnosis that motivated the change

The latest owner-provided `latest.log` was reviewed from the repository main branch. It contains 251 player collision probes, of which 44 reported at least one SAT contact.

The previous `PlayerTickEvent.Post` correction was moving the player after normal movement rather than adding the tentacle to Minecraft's normal movement collision set. The diagnostic values show that the server could move the player, but the player still remained inside several OBBs during the same post-tick correction:
- maximum pre-correction penetration: about 2.04 blocks;
- maximum accepted separation movement: about 2.31 blocks;
- maximum remaining penetration after the limited passes: about 1.53 blocks;
- zero passes were reported as blocked by world geometry.

This is not the desired "solid platform" behavior. It is a post-movement correction fighting with the rest of the movement pipeline, and it did not participate in client prediction.

## New collision path

The player collision has been moved into Minecraft's entity movement collider collection:

- A Mixin injects into `Entity.collectColliders(Entity, Level, List<VoxelShape>, AABB)`.
- It runs for player movement on both logical sides, so local client prediction and authoritative server movement use the same obstacle set.
- Active server-tracked tentacles and nearby loaded tentacle entities are gathered.
- Each of the 42 existing model-derived OBBs is converted to its world-axis-aligned bounds and appended as a `VoxelShape`.
- The normal vanilla movement solver now clips the player's requested movement against those shapes. This means horizontal movement, vertical collision, landing/standing, and vanilla step-up calculations all use the same collision pipeline as ordinary block obstacles.
- The old `PlayerTickEvent.Post` manual separation/push/crush handler has been removed so it cannot push against or fight the native collision response.

## Geometry trade-off

Minecraft's vanilla `VoxelShape` movement collision is axis-aligned. To make all 42 parts behave like solid block obstacles, this pass supplies the enclosing world AABB of each existing oriented hitbox as a collision shape. The authored model, OBBs, pivots, UVs, textures, chain solver and ship collision path are unchanged.

This is intentionally a conservative, block-like collision envelope. On strongly rotated parts the AABB can be wider than the visible OBB. That trade-off is explicit; it is preferable to a visual-only overlap test when the required behavior is walking and standing.

The collision shapes are generated at movement time from the current synchronized tentacle segment poses. They are not real placed blocks and do not modify world block states.

## Debug output

When server-side movement adds shapes, the mod logs:
`[Create Kraken player collision shapes] player=... nearbyTentacles=... addedVoxelShapes=... movementBounds=...`

A nonzero `addedVoxelShapes` confirms that native player movement received the custom obstacles.

## Build and runtime status

This change is implemented on `feature/kraken-tentacle-prototype`. It intentionally does not touch `main`.

CI must confirm the new Mixin target, refmap and metadata packaging. Even after a successful build, Minecraft runtime validation is still required:
- walk into the side of the tentacle;
- sprint into it;
- jump onto its upper surface and release movement keys to test standing;
- walk along the top while the tentacle idles;
- test both the base and the moving tip;
- verify that normal terrain collisions and Create Aeronautics ship contact still work.

Expected behavior: the player is blocked by the native collision solver rather than being moved out after clipping through the tentacle. Standing on a hitbox should set vanilla ground contact when its upper surface blocks downward movement.

This report records implementation and the verification boundary; it does not claim runtime acceptance.


### Build #84 verification

GitHub Actions run [#84](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46441297116) passed for commit `02adc0cecc23b495b55ee486f545e50ba1b7e971`. Inspection of the downloaded JAR confirmed that it contains `EntityPlayerCollisionMixin.class` and `create_kraken.mixins.json`, and the Mixin configuration is registered in `neoforge.mods.toml`.

The Mixin AP log states that no obfuscation data are available in this ModDevGradle compile environment and reports no obfuscation mapping for `collectColliders`. This does not establish runtime success or failure. The user's in-game test must verify that the config loads and that player movement is clipped by the virtual VoxelShapes. Artifact JAR SHA-256: `e946d64018fa8f69995049e2b88ee3da739b4d473d7dfc09b9cd95825ca00ae6`.

The owner's pre-change runtime log also reports the same missing-refmap warning for the existing Aeronautics, Simulated and Offroad Mixin configs. The log does not show a Mixin application failure for those configs. Therefore, a missing refmap warning is already part of this development runtime's baseline and is not by itself evidence that the new Mixin will fail. This still does not prove the new player collision Mixin applies; verify its own marker and behavior in-game.
