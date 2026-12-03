# TEST_REPORT_065 — Restore pre-Build185 articulated movement speed

Date: 2026-12-03  
Branch: rebuild/build104-foundation  
Code commit: b69b9a200c259367c88014cc03c247e64cbf9a0b  
Parent: Build #202 documentation commit 1ac01acc47f8fb3605dc1cce7a1062d7647ce2c0

## 1. Owner feedback and scope

The owner confirmed that the Build #202 asynchronous pathfinding now works in Minecraft. The remaining issue was that the articulated tentacles moved much too slowly. This pass restores the movement-speed profile from before Build #185. It does not attempt to design the missing fundamental movement mechanics; that design discussion is intentionally left for the owner's next description.

## 2. Exact historical regression

Build #185 changed the Verlet node displacement cap from per-substep limits to smaller per-game-tick limits divided across four substeps:

| Steering band | Pre-Build185 cap, each substep | Build185 cap, each substep | Build203 |
|---|---:|---:|---:|
| High (steeringStrength >= 0.5) | 0.18 link lengths | 0.10 / 4 = 0.025 | 0.18 |
| Medium (steeringStrength >= 0.1) | 0.11 link lengths | 0.07 / 4 = 0.0175 | 0.11 |
| Passive | 0.075 link lengths | 0.04 / 4 = 0.01 | 0.075 |

The change was verified directly against the Build #185 commit diff (562af42d3aa580f2241b1ab0624945f991e1e408), which changed these values from 0.18 / 0.11 / 0.075 to 0.10 / 0.07 / 0.04 and introduced division by SUBSTEPS.

## 3. Build #203 code change

Only TentacleSimulation.java changed:

- MAX_NODE_STEP_SPEED_FACTOR: 0.04 -> 0.075.
- High steering cap: 0.10 -> 0.18.
- Medium steering cap: 0.07 -> 0.11.
- Removed division of the movement cap by SUBSTEPS, restoring the old per-substep clamp.

Explicitly preserved:
- four physics substeps and ten solver iterations;
- target muscle strength, velocity damping and acceleration limit;
- XPBD constraints, model-derived hitboxes, block/entity/Sable collision checks and contact response;
- Build #185 rebaseRootRotation() continuity fix;
- Build #202 asynchronous path requests, bounded snapshots, worker executor and pathfinding envelope.

No change was made to the desired target-goal smoothing or to capture/throw phase timings. This is strictly a restoration of the previous articulated-node velocity cap.

## 4. CI and artifact verification

**GitHub Actions Build #203: SUCCESS**  
Source commit: b69b9a200c259367c88014cc03c247e64cbf9a0b  
Workflow run: https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47127821073  
Artifact ID: 15731999196

- Artifact ZIP: create-kraken-build203.zip, 279,377 bytes.
- ZIP SHA-256: 423f7a09949b716eaacd0ad8a4bd462fabf38bf638fb6119753de0e8be41ebca; matches the GitHub artifact digest.
- ZIP integrity test: passed.
- Mod JAR: create_kraken-neoforge-1.21.1-1.3.3.jar, 207,563 bytes; SHA-256 26dc0f7008fa57cd619c8b70bfc5bf9eb515ed412a5e492e74a82596e440bc6b.
- Sources JAR: 89,059 bytes; SHA-256 38f952b9c8027ba748aec9f72fc791c4715109ed5ef2ef88540c7d254e4dc618.

The TentacleSimulation.java entry in the Sources JAR hashes to Git blob 54734464b89ceabfe0a8467b50230ea52ef08bf0, exactly matching the source commit. javap inspection of the compiled Mod JAR confirms the 0.18, 0.11 and 0.075 values are in the active Verlet clamp and are multiplied directly by the rest-link length without division by four.

## 5. Runtime verification still required

This build proves compilation, packaging and source-to-artifact parity. It does not prove the owner-perceived speed is now correct in-game. Test:

1. idle movement and recovery to idle;
2. direct pursuit against a moving target;
3. acceleration and turning around a target;
4. turns near solid walls and narrow openings;
5. contact stability and no tunneling through blocks, peer arms or moving Sable hulls;
6. compare the same tentacle count and situation against the known older build pacing.

Do not change solver iterations, hitbox dimensions, collision clearances or pathfinding budgets to tune movement feel. If the restored caps reveal contact instability, record it separately and wait for the owner's fundamental movement-mechanics specification before making a broader motion-system change.

**Acceptance status:** GitHub Actions CI and the Build #203 artifact are verified. Owner runtime acceptance of the restored speed is pending.