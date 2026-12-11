# Rules: comments

- Every class starts with a `/** ... */` that says what it's for. Other files start with a line that says it.
- Every method and constant that isn't clear from its name is explained. Tests have names that explain themselves.
- Say what it does and why. Don't repeat the code.
- Explain anything surprising right where it happens, such as something that Minecraft does differently than you'd think.
- Plain, short English. Update the comment together with the code.

| Instead of               | Write                                                 |
| ------------------------ | ----------------------------------------------------- |
| `/** Sets the timer. */` | `/** Gives up after a minute without finding one. */` |
| `// Stop the event`      | `// The bundle stays in the player's hand.`           |
