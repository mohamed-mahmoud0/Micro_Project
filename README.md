# Tomasulo Simulator (CSEN 702)

Java 17+, Swing, no external libraries. Read [docs/PROJECT_PLAN.md](docs/PROJECT_PLAN.md) first.

## Who works where

| Person | Role | Folders |
|---|---|---|
| 1 | Input | `src/input`, `samples`, the defaults in `src/model/Config.java` |
| 2 | Tomasulo core | `src/core`, `src/model` |
| 3 | Memory | `src/memory` |
| 4 | Branches | `src/branch` |
| 5 | GUI | `src/gui` |
| 6 | Regular pipeline, tests, report | `src/pipeline`, `tests`, `report`, `TEAM.txt` |

Test programs and report sections name their owner at the top of each file.

`src/model` is shared: tell everyone before changing it. Method signatures are the proposal from plan section 1.5. Every method that throws `TODO Person N` is waiting for that person.

## Build and run

Run from the repo root (macOS, Linux or Git Bash on Windows):

```bash
javac --release 17 -d out $(find src tests -name "*.java")
java -cp out gui.Main      # the simulator
java -cp out TestRunner    # the tests
```

In an IDE, mark `src` and `tests` as source folders.

## Git

Work on your own branch, and make sure the project compiles before you merge into `main`.

```bash
git checkout -b person3-memory
git add src/memory
git commit -m "Add LRU replacement"
git push -u origin person3-memory
```
