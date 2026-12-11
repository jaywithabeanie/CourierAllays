# A courier's trip

All of this is in `CourierBrain.java`. `AllayMixin.java` runs it every tick, before the allay's own behaviour.

## When it's a courier

| It needs                                                                | Otherwise                                       |
| ----------------------------------------------------------------------- | ----------------------------------------------- |
| A bundle in its hand                                                    | It's a normal allay, and its order is gone      |
| A linked note block that's still there                                  | It's a normal allay that holds a bundle         |
| Its player alive, in the same world, and close enough to the note block | It waits as a normal allay, and keeps its order |

While all of that is true it's "active", and the allay's own behaviour doesn't run at all. Never let both run: they'd
both steer the same allay.

It links when its own player plays a note block. Redstone and other players are ignored, so music can't change the link.

## An order

1. The player gives it one item. That item goes into the bundle as a sample, and the courier holds it up for a moment.
2. `offer` refuses with a sound when it has an order already, when the item can't go in, or when the player has a full
   stack. It stays silent when it isn't taking orders at all.
3. `Order` remembers how many the player may still get, the sample included. That's what keeps it at one stack.

There's one order at a time. It's saved as a list because older worlds could have several: keep it a list.

## What it does next

Between tasks, `idle` takes the first of these that applies. **The order matters.**

|     | Task                                          | Why here                                              |
| --- | --------------------------------------------- | ----------------------------------------------------- |
| 1   | Put away what isn't for the order             | The whole order then fits in one trip                 |
| 2   | Search for what's still wanted                |                                                       |
| 3   | Pick up what the player left lying, all of it | Otherwise it would fly back and forth per item        |
| 4   | Bring the player what it has                  | A new round of 3 only starts once all of it is thrown |
| 5   | Close the order                               | From here on, what's left is a leftover               |
| 6   | Collect dropped items, then store everything  | Only when there's nothing better to do                |

See [searching](searching.md) for 2, [flying](flying.md) for 4, and [the drop-off](drop-off.md) for 1 and 6.

## Easy to break

- What it carries is inside the bundle itself. So taking the bundle back returns everything, and nothing can get lost.
- Every task must end. After too long in one task `reset` starts over, with the order kept.
- The items it throws are remembered until the order is closed. Only those are brought again, a few times at most.
- Only the link and the order are saved. After loading, it searches all containers again.
