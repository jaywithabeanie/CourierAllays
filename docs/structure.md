# Structure

`CourierBrain.java` makes all the decisions and is the only big file. Rules that need no world are in small files of
their own, so they can be unit-tested.

| To change                                                             | Open                 |
| --------------------------------------------------------------------- | -------------------- |
| What a courier does and when: orders, tasks, visiting containers      | `CourierBrain.java`  |
| Which containers count, and from or into which slot items go          | `Storage.java`       |
| What fits in a bundle, and how much to take in one go                 | `TripPlanner.java`   |
| The way around a solid entity                                         | `Detour.java`        |
| Where a thrown item lands                                             | `Throwing.java`      |
| The settings in `config/courier_allays.json`                          | `CourierConfig.java` |
| What happens at startup                                               | `CourierAllays.java` |
| What other code can ask any allay (its courier, the item it holds up) | `CourierHolder.java` |

## Changes to Minecraft

In `mixin/`. Names of things we add start with `courierAllays$`.

| To change                                                             | Open                           |
| --------------------------------------------------------------------- | ------------------------------ |
| Right-clicking, saving, and turning the allay's own behaviour off     | `AllayMixin.java`              |
| What an allay does when it hears a note block                         | `AllayVibrationUserMixin.java` |
| That a note block plays with storage on top                           | `NoteBlockMixin.java`          |
| How the item it was just given looks in its hand (players' side only) | `AllayRendererMixin.java`      |

## The rest

- `src/main/resources/`: the mod's details, the list of mixins, and the icon, which is made from `art/icon.svg`.
- `curseforge/`: the text and picture of the mod's page on CurseForge. Changes have to be put there by hand.
- `foundation/`: a copy of the build setup in Beanie's Foundation that `gradlew build` refreshes. Never change it here.
