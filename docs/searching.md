# Finding and taking items

`Storage.java` knows the containers, `TripPlanner.java` the amounts, and `CourierBrain.java` does the visits.

## Which containers

- Chests of every kind, barrels and placed shulker boxes around the note block. They're looked up again every few
  seconds, so a new chest isn't found at once.
- A double chest is one container. Otherwise it would be searched twice.
- A chest that can't open, such as with a block on top, is skipped, like a copper golem does.
- The [drop-off](drop-off.md) is never one of them, so nothing is ever taken out of it.

## The search

It picks a random container that it hasn't searched yet for this order. It remembers nothing between orders, on purpose:
a courier that knows where everything is would feel like a machine.

A container counts as searched only when the courier left it **still wanting more and with room for it**. When all are
searched, the order is "exhausted": it brings what it found, or only the sample.

## How much

- Wanted is the smallest of what the order allows and what fits in the player's stack, minus what's in the bundle.
- It's worked out again for each container, because the player can get or use items in the meantime.
- A bundle counts in units: an item that stacks to 64 costs one, an item that stacks to 16 costs four.
- Items that don't stack, bundles and bee nests with bees are never carried.

`TripPlanner.java` can divide a bundle over several items. Now there's only ever one, since there's one order.

## Opening a container

A visit is: fly there, open, wait a moment, one slot at a time, wait a moment, close. Storing items works the same way.

- Minecraft keeps a container open while someone says they have it open. So `AllayMixin.java` makes every allay a
  `ContainerUser`, like the copper golem.
- **Every way out of a visit goes through `endVisit`**, which closes the container. Otherwise a chest stays open.
- A shulker box doesn't check who has it open, so it's always closed directly.
- A container that takes too long to reach is skipped for the rest of the task. One that was removed is forgotten.
