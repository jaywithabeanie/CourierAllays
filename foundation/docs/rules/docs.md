# Rules: docs

The docs are the first place to look, so that nobody has to search all the code. They only save work while they're short
and true. **(check)** means `gradlew build` refuses when it's wrong.

- One topic per page, at most 60 lines **(check)**. Facts go in tables.
- Every page is listed in `docs/README.md` as "to learn X, read Y" **(check)**.
- `docs/structure.md` is the map: every code file, and what it's for **(check)**.
- Links work, and files that are named exist **(check)**. Write the whole file name: `Something.java`.
- Every fact is in one place. Other pages link to it.
- Docs change in the same commit as the code they describe.
- Plain, short English, like the [comments](comments.md).

| Write down                              | Leave out                                    |
| --------------------------------------- | -------------------------------------------- |
| Which files to open to change something | Exact numbers: they're in the code           |
| How the parts work together             | Details of one file: they're in its comments |
| Why something is the way it is          | What the code shows at once                  |
| What's easy to break                    | Line numbers: they change all the time       |

## Other texts

- `README.md` is for players: what the mod is and how to start, in about 20 lines. It only changes with something
  important.
- `docs/changelog/<version>.md` has one line per change that a player notices, starting with `- `. It's also the text of
  the release. Old ones never change, and there's no need to read them.
