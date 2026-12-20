# Courier Allays

An allay with a bundle fetches items for its player from the storage around a note block.

Start here and read only the page you need. Details of a single file are in that file's own comments.

| To learn                                                       | Read                                                      |
| -------------------------------------------------------------- | --------------------------------------------------------- |
| Which file does what                                           | [structure.md](structure.md)                              |
| When an allay is a courier, and how it decides what to do next | [trip.md](trip.md)                                        |
| How it searches containers and how much it takes               | [searching.md](searching.md)                              |
| What happens with leftovers and dropped items                  | [drop-off.md](drop-off.md)                                |
| How it flies, gets around a happy ghast and throws items       | [flying.md](flying.md)                                    |
| How to test, and what goes wrong in tests                      | [tests.md](tests.md)                                      |
| What changed in a version                                      | [changelog/](changelog/), one file per version            |
| How to keep these docs short and true                          | [rules/docs.md](../foundation/docs/rules/docs.md)         |
| What to explain in comments                                    | [rules/comments.md](../foundation/docs/rules/comments.md) |

## Always true

- It feels like vanilla: vanilla sounds, speeds and animations, and no new blocks, items or menus.
- Only the courier's own player can link it, order from it, or have their dropped items collected.
- An order never gives the player more than one stack.

## Commands

| Command                               | Does                                                         |
| ------------------------------------- | ------------------------------------------------------------ |
| `gradlew build`                       | Runs the tests, checks the docs, and refreshes `foundation/` |
| `gradlew runClient`                   | Plays the mod                                                |
| `gradlew -q startVersion -Pto=1.2.3`  | Starts a version on its own branch, `release/1.2.3`          |
| `gradlew -q renameVersion -Pto=1.3.0` | Gives that version another number                            |
| `gradlew -q checkVersion`             | Says what's missing before it can be released                |
| `gradlew -q finishVersion`            | Merges it into `main` and waits until it is on GitHub and CurseForge |
