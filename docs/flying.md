# Flying and throwing

The speeds and distances in `CourierBrain.java` are those of a normal allay. Keep them the same, so a courier moves like
any other allay.

## Getting somewhere

- Everything flies through `moveTo`. It only looks for a new path when the target moved or the old path ended: looking
  every tick makes the allay stutter.
- Without anything to do it drifts around near its player, and only flies back when it gets too far away.

## Around solid entities

Minecraft's paths go around blocks but ignore entities. Some of those are solid, such as a happy ghast that someone
stands on, a boat or a shulker. The courier would keep bumping into it.

`Detour.java` looks at the straight line to the target. When something solid is in it, it gives one spot to fly to
first. It's asked again all the time, so a way around is made of these steps:

1. Under, above or inside it: out past the side that makes the shortest way.
2. Next to it: up along the side, or down when the target is below it.
3. Past its top or bottom: straight across.

A target inside the entity, like a player on a ghast, counts as just above or below it. When walls block every side
there's no detour, and it follows the normal path.

## Throwing

An allay throws an item a fixed distance, which is often past the player. `Throwing.java` keeps the same arc and works
out the sideways speed with which the item stops at the player's feet, sliding included.

- It only counts with an ordinary block under the item. On ice it still slides too far.
- Only the courier's own player can pick up what it throws.
- It throws one item per tick, like a normal allay, and stops when the player has a full stack or no room.
