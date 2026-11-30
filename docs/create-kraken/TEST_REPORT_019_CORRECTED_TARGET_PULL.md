# Test Report 019 — Corrected target pull value

Date: 2026-11-30  
Branch: `feature/kraken-tentacle-prototype`  
Base commit: `a6636fd102e709e31ebd8e2dba8200aa79ab7562`  
Minecraft: 1.21.1 / NeoForge

## Owner clarification

The requested adjustment was to lower the Build #96 value `0.075` by `0.020`, producing `0.055`. The previous Build #97 change incorrectly interpreted the desired value as `0.020`.

## Correction

- `TARGET_MUSCLE_STRENGTH`: `0.020` → `0.055`.
- This is a coefficient correction only.
- Build #97 obstacle-aware local waypoint planning remains intact.
- Idle drive, XPBD constraints, gravity, damping, collision solvers and path-scoring logic remain unchanged.

Build #97 should not be used as the desired force balance. Build #98 is the corrected package. GitHub Actions compile/package success and owner in-game approval are recorded separately.
