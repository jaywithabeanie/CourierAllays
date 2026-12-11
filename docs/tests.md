# Tests

`gradlew build` runs both kinds. The in-world tests alone: `gradlew runGameTest --rerun`.

| To test                              | Add it to                |
| ------------------------------------ | ------------------------ |
| Amounts and what fits in a bundle    | `TripPlannerTest.java`   |
| Slots, and which container is chosen | `StorageTest.java`       |
| The way around an entity             | `DetourTest.java`        |
| Where a thrown item lands            | `ThrowingTest.java`      |
| The settings                         | `CourierConfigTest.java` |
| Anything a courier does in a world   | `CourierGameTests.java`  |

Rules that need no world go in a file of their own, with a unit test. Everything a player notices gets a test in a
world.

## Unit tests

A test that uses items extends `MinecraftTest.java`. Minecraft normally fills in things like stack sizes when a world
loads, and that class does it without one.

## Tests in a world

`setup` makes the same place every time: a floor, a chest, a note block, a player and an allay. `handIn` gives the
courier an item like a player would.

- **The player isn't a real one:** it doesn't pick anything up by itself. Call `pickUpDeliveries`, or leave it out to
  test a player who doesn't take the items.
- **The player has to be in survival.** In creative, giving an item doesn't use it up.
- **There are walls around the place** that the courier can't see or fly through.
- **The search is random**, so a test can pass by luck. After changing the search, run them about six times.
- `describe()` says what a courier is doing. Put it in the message of a test that fails.
