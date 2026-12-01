# Test Report 036 — Progressive close-range tip lunge

## Scope

This pass makes target pursuit increase its physical steering as the tip closes on an already observed target. It uses the existing desired-tip motor and the existing dynamic node-speed cap in TentacleSimulation. It does not add a keyframe, animation track, teleport, new hitbox, impulse, or capture shortcut.

## Behavior

- Ordinary APPROACHING starts at steering strength 0.16.
- When the tip enters 2.5 average link lengths of its last observed/predicted target anchor, the steering strength rises smoothly.
- At 1.5 average link lengths or closer, it reaches 0.58.
- The change is active only while the brain state is APPROACHING and the bounded target memory is valid. NAVIGATING/BLOCKED states do not drive a blind lunge around obstacles.
- The existing TentacleSimulation speed tier activates its higher node-step cap only after steering crosses its existing threshold of 0.5. This confines the faster articulation to the final close-range part of the approach.
- Capture-phase steering, the wind-up/throw motor, idle muscle and damping are unchanged.

## Verification boundary

Build #160 must pass GitHub Actions compilation and packaging. Runtime review should verify a readable, smooth acceleration near the target without tip overshoot, oscillation, or a sudden visible snap. Because this is a new motor curve, it is not considered gameplay-approved until tested in Minecraft.
