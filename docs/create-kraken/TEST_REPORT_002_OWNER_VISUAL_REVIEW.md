# Prototype 001 — owner in-game visual review

Date: 2026-11-30  
Branch: `feature/kraken-tentacle-prototype`  
Tested build commit: `0af5951cbf7477650ec69b3ca7dc13d2478eb7f8`  
Actions run: [46319098640](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46319098640)  
Artifact: [create-kraken-neoforge-1.21.1](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46319098640/artifacts/15333520740)

## Owner result

The owner tested the first tentacle prototype in Minecraft and reported:

- the prototype works in-game;
- the tentacle visibly performs continuous procedural swaying;
- the movement looks high quality;
- the first visual result is approved enthusiastically.

Owner's message (original Russian): "это идеально! тут всё работает она качается выглядит как очень качественная анимация".

This confirms the first prototype's visual idle is accepted as the current baseline by the owner.

## What this test confirms

- the delivered build is usable in the owner's game setup;
- the summoned tentacle appears and renders;
- the procedural idle is active and visibly changes the chain pose;
- the current motion quality is acceptable to the owner.

## What this test does not confirm

This owner review was a visual/runtime review, not a physics collision test. It does not prove:
- collision with blocks or entities;
- a per-segment hitbox or collision rig;
- Sable/SubLevel integration;
- physical contact with Aeronautics ships;
- server-authoritative multiplayer synchronization under multiple clients;
- eight-tentacle performance;
- segment damage, severing, grabbing or ship forces.

## Accepted baseline

Keep the current one-tentacle procedural idle behavior as the visual baseline. Future collision-rig work must consume the same segment poses and must not degrade this approved movement.

Do not change idle amplitude, frequency, damping, chain shape or model hierarchy merely while implementing the collision rig. Any intentional motion change needs a separate owner review and test report.
