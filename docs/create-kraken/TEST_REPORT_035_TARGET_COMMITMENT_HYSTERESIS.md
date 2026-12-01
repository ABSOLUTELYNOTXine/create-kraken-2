# Test Report 035 — Target commitment and selection stability

## Scope

This pass adds a short commitment window to the existing KrakenMind assignment policy. It does not change the candidate visibility rules, scoring formula, one-target reservation policy, approach motor, or capture implementation from Build #158.

## Behavior

- A newly assigned visible target is retained for at least 30 game ticks (1.5 seconds) before a merely better-scoring alternative may replace it.
- The commitment is a switching hysteresis, not a target lock. Dead/removed targets, targets whose last-seen memory expires, and otherwise invalid candidates still leave the current assignment through the existing validation path.
- A target that is already captured remains reserved to its current holder under the existing capture-manager rule.
- The commitment timer is per TentacleBrain assignment. It is not shared across independent standalone summoned tentacles.

## Verification boundary

Build #159 compilation and packaging must be checked through GitHub Actions. Runtime review should check that a tentacle does not flicker between two nearby visible targets, but still changes to a genuinely available target after its current target is lost. No in-game result is claimed here.


## GitHub Actions verification

Build #159 GitHub Actions compile/package: **SUCCESS** on code commit `d2506440493f8a979b80743ae7bce01f79f2524d`; run [46744841585](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46744841585), artifact ID `15539723171`, artifact SHA-256 `772503f7b5ba8fbac76868cbe0ee7000b1b812a04b3a782744c7fffdc770c0de`. This verifies CI compilation and packaging only; it does not claim Minecraft runtime acceptance.

Minecraft runtime behavior remains unverified.