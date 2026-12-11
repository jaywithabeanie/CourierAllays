# The drop-off

A chest, barrel or shulker box directly on top of the note block. `Storage.java` finds it with `dropBox`, and
`CourierBrain.java` decides what goes there.

A note block is normally silent with something on top. `NoteBlockMixin.java` lets it play under storage, or a courier
couldn't be linked to it.

## Where things go

|                       | With a drop-off                 | Without                  |
| --------------------- | ------------------------------- | ------------------------ |
| Leftovers of an order | To the drop-off                 | Back into the storage    |
| Dropped items         | Collected, then to the drop-off | Left alone               |
| No room               | On top of the drop-off          | On top of the note block |

Leftovers go to the drop-off because the courier doesn't remember where it took them from. In the storage it does what a
player would: onto the same item first, then into a container that has that item, then into any free slot.

## Which dropped items

Only when there's no order, the `mobGriefing` game rule is on, and the courier can see the item. It leaves these alone:

- Items that another player threw, so that you can still throw things to a friend.
- Items that it left on the note block itself because there was no room. Otherwise it would pick them up again forever.
  This isn't saved, so after loading the world it tries them once more.
- Items it couldn't get to in time.

## Easy to break

- An allay normally picks up items that match what it holds. `AllayMixin.java` turns that off for couriers, so that all
  collecting goes through these rules.
- "For the order" and "to store" are each other's opposite (`isOrdered` and `isStorable`). An item that's neither would
  stay in the bundle forever.
