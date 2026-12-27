# How the sensitivity is calculated

Code: `drag/DragMath.kt`. No AI model, nothing random: the same drags always give the same advice.

## Measured in every drag

- **Reaction**: from the target appearing until the finger has moved 3 dp. Under 90 ms counts as a guess and the drag is dropped.
- **Speed**: the fastest 24 ms.
- **Distance**: length of the finger's path. **Straightness**: direct distance divided by the path.
- **First stroke**: ends when the finger slows to 20% of its top speed. `f` is how far it carried the crosshair, as a share of the way to the head. 1.0 is exactly at the head.
- **Hit**: head if the crosshair is released within the head's radius, else body or miss. **Accuracy** is hits divided by all targets, also those without a drag.

## Recommendation, for each sight

8 targets, 4 near and 4 far. At least 4 clear drags are needed, otherwise there is no advice.

    off     = mean( ln(median f of near drags), ln(median f of far drags) )
    spread  = 1.4826 * median( |f - median f| )
    weight  = n / (n + 2) / (1 + (spread / 0.3)^2)
    change  = clamp( -off * weight, -ln 1.30, +ln 1.30 )
    new     = round( old * e^change ), between 1 and the game's maximum

- If `off` is within 5%, the value stays.
- One test never moves a value more than 30%.
- Confidence: high from weight 0.60, medium from 0.35, else low.
- If near drags go too far and far drags stop short, or the reverse, the app says that one setting cannot fix both.

Example: 8 drags, first strokes stop at 0.77 near and far, almost no spread. `off = -0.26`, `weight = 0.8`, so 100 becomes about 123.

## Score, 0 to 100

50 hits (a body hit counts 0.35), 20 closeness, 12 steady length, 10 direction, 8 reaction.

## Limits

Garena does not publish how far a drag turns the view at a given setting, so the simulator has a speed that the player matches to the game by eye. The result is a starting point, not a promise.
