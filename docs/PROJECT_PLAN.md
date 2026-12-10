# Tomasulo Simulator — Project Plan

CSEN 702 Microprocessors · Winter 2026 · Groups of 6

| Item | Date / choice |
|---|---|
| Submission (one zip named `TeamXX`) | Thu Dec 10, 2026, 11:59 PM |
| Evaluations | Dec 12 – Dec 19, 2026 |
| Language | Java 17+, Swing for the GUI (built into the JDK, nothing to install) |

## How to use this document

- **Part 1** explains the whole project: what the spec asks, how Tomasulo works, every design decision and the exact timing rules. **Everyone reads all of it**, because in the evaluation anyone can be asked anything.
- **Part 2** gives each person their exact tasks, what they hand over, and a definition of done.
- **Part 3** covers testing, the report and evaluation prep.
- The AI tutor prompts are in [`AI_PROMPTS.md`](AI_PROMPTS.md).
- The official spec is in [`REQUIREMENTS.md`](REQUIREMENTS.md).

## Revisions

| Date | Change | Where |
|---|---|---|
| Dec 3 | **Flush restores values, not just Qi tags.** The saved copy at branch issue holds each register's Qi *and* value; CDB writes during the wait update both. Without this, a pre-branch result can be lost after a flush (see example in 1.3). | 1.3 Branches, 1.5 model, Person 2, Person 4, Test 14 |
| Dec 3 | **Address calculations *start* in program order and may overlap.** The earlier wording ("only after every earlier load/store has one") contradicted the lecture trace (2nd L.D executes 3–4 while the 1st executes 2–3). | 1.4, Person 3 |
| Dec 3 | **Hit latency 0 defined:** the cache access takes no cycles and does not occupy the cache. | 1.4 |
| Dec 3 | Added open questions for the TA and a proposed workload rebalance. | [Open questions](#open-questions) |
| Dec 3 | **Address clashes stall issue, as in L13 slides 32–34 and Quiz 3.** A load/store issues only when a buffer is free, its base register is ready (load buffers have no Qj in the lecture) and no earlier unfinished load/store overlaps its bytes; otherwise issue stops (FIFO). The address is computed at issue. The clashing instruction issues the cycle after the earlier access writes back (Quiz 3 V2: `L.D` writes 10, `S.D` issues 11). The core calls `canIssue` before issuing a load/store. Replaces "address calculations start in program order". | 1.3, 1.4, 1.5, Person 2, Person 3 |
| Dec 3 | **Hit-under-miss** (Quiz 3): at most one miss and one hit in progress; a hit may run during a miss, a second miss waits. Replaces "only one cache access at a time". | 1.3, Person 3 |
| Dec 3 | **Load/store execute time = cache time only** (Person 3): hit latency on a hit, hit latency + miss penalty on a miss. The load/store latency setting is no longer used. Quiz 3 V2 is reproduced with hit 2, penalty 6. Side effect: L11–12 Example 1 (hit 2, penalty 0) gives the 2nd `L.D` 4…5 / 6, because the cache starts empty and two misses cannot overlap (asking the TA). | 1.4, Person 2 (Done when), Person 3, Open questions |
| Dec 10 | **No alignment needed** (Person 3): values may start at any address; an access across two blocks is one hit or one miss with one penalty. The starting-values loader accepts any address. | 1.3, Person 1, Person 3 |
| Dec 8 | **Hit latency must be at least 1** (the settings check rejects 0). Only the load/store latency may be 0. Replaces the Dec 3 "hit latency 0" row. | 1.4, Person 1 |
| Dec 8 | **Project clarification from the TA.** (1) Load/store execution = load/store latency + hit latency, + miss penalty on a miss; set the load/store latency to 0 for the lecture examples (cache time only). (2) Two memory operations execute at the same time, of any kind (replaces hit-under-miss); we may assume they touch different blocks. (3) Memory starts with 4, 2, 3, 6, 5, 10, 7, 8, 9, 9 as doubles in bytes 0–79 (`Config.defaults()`). (4) The settings check allows load/store latency 0. L11–12 Example 1 now matches the lecture table. Address clashes follow L13 Part 2 (slides 25–34), as we already do. | 1.3, 1.4, Person 2 (Done when), Person 3, Person 6, Open questions |
| Dec 3 | **Regular pipeline moved from Person 6 to Person 2.** It is now a switch in the same engine, not a second simulator; the `pipeline` package is gone. Person 6 keeps tests and the report, works out the expected in-order tables, and helps whoever is behind from Dec 6. Test 13 moves to Person 2. | 1.3, 1.5, Person 2, Person 5, Person 6, Part 3 |

---

# Part 1 — The project

## 1.1 What the spec asks for

We build a GUI simulator of the Tomasulo algorithm. It loads MIPS code from a `.txt` file and shows, cycle by cycle, how each instruction is issued, executed and written back, together with the contents of every structure.

| Requirement | What it means for us |
|---|---|
| Input | A `.txt` file of MIPS code in the Lecture 1–3 format, with or without loops, with any mix of RAW, WAR and WAW hazards. |
| Instructions | FP: `ADD.D`, `SUB.D`, `MUL.D`, `DIV.D` (and the `.S` versions). Integer: `ADDI`, `SUBI`. Loads: `LW`, `LD`, `L.S`, `L.D`. Stores: `SW`, `SD`, `S.S`, `S.D`. Branches: `BNE`, `BEQ` (integer registers only). |
| Integer in Tomasulo | Unlike the lecture, integer instructions also go through reservation stations. We add an Integer station type. |
| Show each cycle | Every reservation station and buffer, the FP and integer register files, the cache and the instruction queue. |
| Cache | Data cache only, starts empty, fully associative, byte-addressed memory. User sets cache size, block size, hit latency, miss penalty. Addressing strategy must be documented. |
| Address clashes | Loads and stores to the same address must stay correct. |
| Branches | 2-bit predictor. No speculation. On a wrong prediction, flush the wrongly issued instructions. We must explain our own approach. |
| CDB conflicts | When two results want the bus in the same cycle, handle it and explain how. |
| Regular pipeline | The same code must also be simulated with no out-of-order execution. |
| User inputs | Latency of each instruction type, size of each station and buffer, cache size, block size, hit latency, miss penalty, register values. |
| Deliverables | Zip `TeamXX`: source code, report (approach, code structure, test cases), text file with names, IDs, tutorial numbers. Live demo. |

## 1.2 Tomasulo in plain words

Think of a restaurant kitchen. Orders (instructions) come in one at a time, in order. Each order is handed to a free cook's station (a **reservation station**) that suits it: the FP adders, the FP multipliers, the integer station, or the load/store counters. If no station of the right type is free, the next order waits at the door (a **structural stall**).

An order may need ingredients that another cook is still preparing. Instead of waiting at the door, it takes the station and writes down who will produce each missing ingredient (a **tag**, such as `M1` or `L2`). When that cook finishes, they shout the result and their tag over a single loudspeaker, the **Common Data Bus (CDB)**. Every station waiting for that tag copies the value, and so does the register file.

This gives three properties:

- **RAW hazards are respected:** an instruction only starts once all its operands have arrived.
- **WAR and WAW hazards disappear:** values are copied into stations at issue, and each register remembers only the newest producer (its `Qi` tag). Old readers keep their copied values; an old writer cannot overwrite a newer one.
- **Out-of-order execution:** issue is in order, but execution and write-back happen whenever the operands are ready.

The three stages every instruction goes through:

| Stage | What happens |
|---|---|
| **Issue** | Take the head of the queue. If a station of the right type is free, put it there. For each source register: if its `Qi` is empty, copy the value into `Vj`/`Vk`; otherwise copy the tag into `Qj`/`Qk`. Then set the destination register's `Qi` to this station's tag. |
| **Execute** | When `Qj` and `Qk` are both empty, start counting down the latency. Loads and stores first compute their address, then access the cache. |
| **Write result** | Put (tag, value) on the CDB. Every station with that tag in `Qj`/`Qk` takes the value and clears the tag. Every register whose `Qi` equals the tag takes the value and clears `Qi`. Free the station. |

## 1.3 Design decisions

Each decision follows the lectures where they cover it. Where they don't, the decision is ours and must be defended in the evaluation.

### Stations and buffers

| Structure | Tags | Holds | Source |
|---|---|---|---|
| FP Add/Sub stations | A1, A2, … | ADD.D, SUB.D, ADD.S, SUB.S | L11–12 |
| FP Mul/Div stations | M1, M2, … | MUL.D, DIV.D, MUL.S, DIV.S | L11–12 |
| Integer stations | I1, I2, … | ADDI, SUBI, BNE, BEQ | Ours (spec allows it) |
| Load buffers | L1, L2, … | LW, L.S, LD, L.D | L11–12 |
| Store buffers | S1, S2, … | SW, S.S, SD, S.D | L13 |

- Station fields: `Busy, Op, Vj, Vk, Qj, Qk, A` (L11–12 slide 27). Store buffers also hold the value to store (`V`) or its tag (`Q`).
- Each station has its own functional unit, so an instruction starts as soon as its operands are ready.
- Two register files: FP `F0–F31` and integer `R0–R31`, each register with a value and a `Qi` tag. `R0` is always 0 and never gets a `Qi`.
- One tag namespace, one CDB. All sizes come from the user.

### Branches: issue, but don't execute until the branch resolves

The lecture's loop example (L13) never needed a prediction: integer instructions stayed outside Tomasulo and the branch resolved at once. In our project the branch waits in a station for its registers, so we need a rule for the instructions behind it.

- **Predictor (L10):** one 2-bit saturating counter per table entry, indexed by the lower bits of the branch address (address = instruction index × 4, drop the lowest 2 bits). States `00 → 01 → 10 → 11`. Counter `10` or `11` = predict taken. Initial value `10` (weakly taken), so a loop only mispredicts on its exit.
- **At branch issue:** the branch goes into an integer station. The predictor decides where to fetch next. We save a copy of **the `Qi` tag and the value of every register** in both register files. *(revised Dec 3)*
- **While it waits:** instructions after the branch may issue and capture operands, but are marked **blocked** and may not start executing. This is the textbook definition of Tomasulo without speculation.
- **When the branch finishes executing:** update its counter with the real outcome.
  - *Right guess:* clear the blocked flags. Those instructions may start executing from the next cycle.
  - *Wrong guess:* free every blocked station and buffer, **restore the saved `Qi` tags and values**, mark the flushed rows in the timing table, and continue fetching from the correct address the next cycle. *(revised Dec 3)*
- **Keeping the saved copy current:** if an instruction from before the branch writes on the CDB while the branch waits, then for every register whose **saved** `Qi` equals that tag, clear the saved `Qi` **and store the broadcast value in the saved copy**. Otherwise a restore would bring back a tag that has already written (readers wait forever) or an old value (the result is lost). *(revised Dec 3)*
- **One unresolved branch at a time.** If a second branch reaches the head of the queue, issue stalls.
- Nothing blocked ever executes, so a flush never has to undo the CDB, memory or cache.
- Branches resolve sooner because results needed by a waiting branch get CDB priority (see below).

**Why restore `Qi`?** Before the branch, `F0.Qi` is empty and `F0` holds 5.0. A wrongly issued `L.D F0, 0(R1)` goes into L2 and sets `F0.Qi = L2`. The flush deletes L2, but F0 still says "wait for L2", which will never write. Any later reader of F0 would wait forever. Restoring the saved copy puts F0 back to ready with 5.0.

**Why restore the value too?** *(added Dec 3)*

1. `MUL.D F2, …` issues before the branch into M1, so `F2.Qi = M1`. Then `BNE` issues; the saved copy has `F2: Qi = M1`.
2. A blocked `ADD.D F2, …` issues after the branch into A1, so `F2.Qi = A1`.
3. M1 writes on the CDB. The live F2 ignores it, because its `Qi` is A1 (correct WAW behaviour). The saved copy has `Qi = M1`, so it takes the value and clears its `Qi`.
4. The branch was mispredicted. The restore sets F2 to *ready with the MUL result*. If only `Qi` were saved, F2 would be ready with its **old** value and the MUL result would be lost.

### Cache and memory

- Memory is a byte array (default 64 KB). Word = 4 bytes (`LW`, `L.S`, `SW`, `S.S`); double = 8 bytes (`LD`, `L.D`, `SD`, `S.D`).
- Fully associative data cache, starts empty. Number of lines = cache size / block size.
- **Address split:** block number = address / block size; offset = address mod block size. Fully associative, so the tag is the whole block number and any line can hold any block.
- **Replacement:** LRU (L5–6 slide 28).
- **Writes:** write-through (memory always correct) and write-allocate (a store miss brings the block in).
- **No alignment needed** *(revised Dec 10)*: a value may start at any address, so one access can cross into the next block (a double at 12 uses blocks 0 and 1). It is a hit only if every block it touches is present; otherwise one miss brings in all missing blocks with **one** miss penalty. It counts as one hit or one miss. Only an address outside memory is an error. Starting values (`M[x]`) may also use any address.
- **Two memory operations at once** (project clarification): any two loads/stores may execute at the same time (two misses, two hits, or one of each); a third waits. We may assume the two touch different blocks, so there is no same-block rule. If several are ready, the oldest goes first. *(revised Dec 8, replaces hit-under-miss)*

### Address clashes (L13 slides 26–34)

- The clash check happens **at issue**, as in L13 slides 32–34: the address (offset + base) is computed when the load/store reaches the head of the queue, so its **base register must be ready** (load buffers have no Qj in the lecture). A store's *value* may still be pending (V/Q). *(revised Dec 3)*
- A **load** may not issue while an earlier, unfinished **store** overlaps its bytes (RAW through memory).
- A **store** may not issue while an earlier, unfinished **load or store** overlaps its bytes (WAR and WAW through memory).
- While it cannot issue, **issue stalls** and nothing behind it issues (FIFO). "Unfinished" lasts up to and including the earlier access's write cycle, so it issues the cycle after (Quiz 3 V2: `L.D` writes 10, `S.D` issues 11).
- **Overlap = the byte ranges intersect**, not just equal start addresses. An 8-byte `L.D` at 96 clashes with a 4-byte `SW` at 100.

### Two results on the CDB in the same cycle

- One CDB, one result per cycle.
- **Priority 1:** a result that a waiting branch needs (`Qj`/`Qk` of an unresolved branch).
- **Priority 2:** otherwise the oldest instruction (earliest issue cycle) wins.
- Losers keep their result in their station and try again next cycle. The station stays busy until it writes.

### Regular pipeline (no out-of-order)

- The spec's "no out-of-order" mode is a **switch in the same engine**, not a second simulator. Same stations, registers, cache, latencies and GUI tables.
- When it is on, two extra rules apply: an instruction may not start executing until every earlier instruction has started, and at a branch issue stops until the branch resolves (no prediction, so nothing is ever blocked or flushed).
- Running the same program in both modes shows how much time Tomasulo saves, for example an independent `ADD.D` that no longer waits behind a load that misses.

## 1.4 Timing rules

These rules reproduce the lecture traces (L11–12 Example 1, L13 loop). The code, the hand-worked test answers and the report must all use exactly these rules.

| Stage | Rule | Lecture check |
|---|---|---|
| Issue | One instruction per cycle, in order. Stalls if no free station of the right type, or if a second branch arrives while one is unresolved. A station freed in cycle *t* can take a new instruction from cycle *t+1*. | L.D issues 1, second L.D issues 2 |
| Execute start | No earlier than the cycle after issue, and no earlier than the cycle after the last operand arrived on the CDB. Never while blocked by a branch. | L2 writes at 5, SUB.D starts at 6 |
| Execute | Lasts the user's latency for that instruction type. | SUB.D (2 cycles): 6…7 |
| Write result | The cycle after execution ends, if it wins the CDB. Listeners receive the value that same cycle. | SUB.D ends 7, writes 8 |

### Loads and stores

1. **Issue** only when a buffer is free, the base register is ready and there is no clash (1.3); the address is computed at issue. *(revised Dec 3)*
2. **Execute**, from the cycle after issue, when one of the two memory ports is free (1.3): load/store latency + hit latency, + miss penalty on a miss. Hit or miss is decided, and the cache updated, when execution starts. *(revised Dec 8)* A load/store counts as *started* (for the regular-pipeline switch) when this access starts. *(revised Dec 3)*
4. A **load** then writes on the CDB like any result. A **store** writes memory at the end of its access, does not use the CDB, and records that cycle as its write cycle. A store needs its value (`V`) before step 3.

Total load/store time = load/store latency + hit latency (+ miss penalty). Defaults (latency 2, hit 1, penalty 10): 3 cycles on a hit, 13 on a miss. The lectures have no separate load/store latency, so for them set it to **0**: L13 = latency 0, hit 1, penalty 7 (miss 8, then 1); Quiz 3 = latency 0, hit 2, penalty 6 (2 cycles, first miss 8); L11–12 Example 1 = latency 0, hit 2, penalty 0. *(revised Dec 8)*

### Branches

Compare the two integer registers once both are ready, taking the integer latency. A branch does not use the CDB. It resolves in its last execute cycle; unblocked or refetched instructions act from the next cycle.

### Order inside one simulated cycle *t*

This order is what makes the rules above come out right.

1. **Write result:** pick the CDB winner among instructions whose execution ended before *t*; broadcast; free its station (reusable from *t+1*). Stores that finished their access write memory here.
2. **Execute:** for every busy, unblocked station whose operands arrived before *t* and that was issued before *t*: start it if not started, or count down. A branch that finishes resolves here (unblock or flush).
3. **Issue:** the head of the queue goes to a free station, reading the register file as it is after step 1.

## 1.5 Code architecture

Plain Java 17+ with no external libraries. The GUI uses Swing, which ships with the JDK, and only the GUI owner writes GUI code. One Git repo. Any IDE works (IntelliJ, Eclipse, or VS Code with the *Extension Pack for Java*); the build must not depend on IDE-specific files.

| Package | What lives there | Owner |
|---|---|---|
| `model` | Shared data classes: `OpType`, `StationType`, `Instruction`, `TimingRow`, `ReservationStation`, `LoadStoreBuffer`, `Register`, `RegisterFile`, `Config`, `CycleSnapshot` | Shared (Day 1 meeting), Person 2 keeps it |
| `input` | Reading the code file, the settings defaults and checks, loading starting values | Person 1 |
| `core` | The `Simulator`: the clock, issue, execute, write result, CDB choice, snapshots, and the in-order (regular pipeline) switch | Person 2 |
| `memory` | Byte memory, the cache, the load/store buffers | Person 3 |
| `branch` | The predictor and branch handling (blocking, flush, `Qi`/value restore) | Person 4 |
| `gui` | Settings window, main window with all tables, cycle buttons | Person 5 |
| `tests/` (folder) | Test programs, expected answers, the runner that checks them | Person 6 |

**The rule that lets six people work in parallel: the engine never touches the GUI, and the GUI never changes the engine.**

- The `Simulator` has one main function, `step`, which advances exactly one cycle and returns a **snapshot**: a full copy of every station, buffer, both register files, the cache, the queue, the predictor table, the timing table and a list of event messages for that cycle. Each shared class gets a copy method so snapshots never share objects with the running engine.
- The GUI keeps a list of snapshots. *Next* = ask for a new step and show it. *Previous* = show the earlier snapshot. No undo logic anywhere.
- Until the engine runs, the GUI uses a few hand-made fake snapshots.

### Shared data model (agree on Day 1; change only after telling everyone)

| Class | What it represents | Main fields |
|---|---|---|
| `StationType` | The five kinds of station | `FP_ADD, FP_MUL, INT, LOAD, STORE` |
| `OpType` | Every supported instruction | `ADD.D … BNE`, plus helpers: which station type it uses, is it a load / store / branch, how many bytes it accesses (4 or 8) |
| `Instruction` | One line of the program, as parsed (never changes) | index, address (index × 4), op, dest, src1, src2, imm, target label, target index, original text |
| `TimingRow` | One issued copy of an instruction (a loop issues the same line many times) | instruction, iteration, issue, exec start, exec end, write, flushed |
| `ReservationStation` | FP add, FP mul or integer station | tag, busy, op, Vj, Vk, Qj, Qk, the cycle each operand arrived, A (immediate), remaining cycles, started, done, blocked, result, timing row, free-from cycle |
| `LoadStoreBuffer` | Load or store buffer | tag, busy, op, base value or tag, offset, address (unknown until computed), store value or tag, phase, remaining cycles, blocked, hit or miss, result, timing row |
| `Register` / `RegisterFile` | The FP and integer registers | each register: value and Qi tag; the file: F0–F31 and R0–R31, get a register by name, **save all Qi tags and values, restore saved Qi tags and values** *(revised Dec 3)* |
| `Config` | Everything the user sets | latency per instruction type, size per station type, cache size, block size, hit latency, miss penalty, memory size, in-order switch, starting register values, starting memory values; a defaults function |
| `CycleSnapshot` | What the GUI shows for one cycle | cycle, finished, timing rows, stations, load and store buffers, registers, cache lines, hits, misses, queue, predictor table, events, what went on the CDB |

Simplest is to store every value as a `double` (integer registers too) and cast to an integer for `ADDI`/`SUBI` and addresses. `R0` is always 0.

### How the modules plug into the core

The names are suggestions; Persons 2, 3 and 4 agree on the exact methods on Day 1, and Person 2 announces any change in the group chat.

| Module | Ability | What it does |
|---|---|---|
| memory (`LoadStoreUnit`) | `canIssue` | null if this load/store may issue now; otherwise why not (no free buffer, base not ready, address clash), and issue stalls *(added Dec 3)* |
| | `hasFree` | Is there a free load or store buffer? |
| | `issue` | Put a load/store into a buffer; compute its address; read the store value or its tag |
| | `executeCycle` | Latency countdown and cache access, for all buffers |
| | `loadsReadyForCdb` | Loads that finished and want the CDB |
| | `onCdb` | Grab store values being broadcast |
| | `writeFinishedStores` | Finished stores write memory and free their buffer (no CDB) |
| | `free`, `unblockAll`, `flushBlocked` | Free a load after it wrote; unblock or flush after a branch |
| branch (`BranchUnit`) | `hasUnresolved` | Is a branch still waiting? |
| | `onIssue` | Predict, save the Qi tags and values, return the next instruction index to fetch |
| | `issueIsBlocked` | True while a branch waits: new instructions are marked blocked |
| | `onCdb` | Keep the saved copy up to date (clear the tag, store the value) |
| | `neededTags` | Tags the waiting branch needs (for CDB priority) |
| | `resolve` | Real outcome, update counter; returns -1 if the guess was right, otherwise the correct index (the core then flushes) |
| | `table` | Predictor rows for the GUI |

---

# Part 2 — Work split

Six owners, one module each. Every owner also writes their module's report section and demos it.

| # | Role | In one line | Starts |
|---|---|---|---|
| 1 | Input | Turns the `.txt` file and the user's settings into objects everyone uses | Day 1 |
| 2 | Tomasulo core | The clock: issue, execute, write result, CDB, snapshots, plus the regular-pipeline switch | Day 1 |
| 3 | Memory | Load/store buffers, address clashes, memory, cache | Day 1 (cache + memory need nobody) |
| 4 | Branches | Predictor, blocking, flush, Qi/value save and restore | Day 1 (predictor needs nobody) |
| 5 | GUI | Every screen and table, cycle navigation | Day 1 (fake snapshots) |
| 6 | Tests and report | Test programs with hand-worked answers, test runner, report, zip; helps whoever is behind | Day 1 (test programs) |

## Timeline

| Day | Milestone |
|---|---|
| Thu Dec 3 | 1-hour meeting: repo, JDK, data model, read Part 1 together. Everyone starts their independent piece. |
| Fri Dec 4 | Person 1: parser + Config done and pushed. Person 2: stations, registers, issue. |
| Sat Dec 5 | Person 2: execute + CDB + write. Persons 3/4: tested standalone pieces. Person 5: tables on fake snapshots. |
| Sun Dec 6 | Person 2: core skeleton runs FP + ADDI code. Persons 3 and 4 plug in. **Evening check-in: if the core is not running, Person 1 joins Person 2.** |
| Mon Dec 7 | Address clashes, flush + restore, cache/predictor panels, regular-pipeline switch (Person 2). |
| Tue Dec 8 | Integration day: GUI on the real engine, all tests run. |
| Wed Dec 9 | Bug fixing, final test run, report sections in, 30-minute walkthrough per module. |
| Thu Dec 10 | Buffer. Package the `TeamXX` zip and submit before 11:59 PM. |

If the core slips past Dec 6, Person 1 (lightest load after Dec 4) helps Person 2. From Dec 6, Person 6 also helps whichever module is behind. Persons 3 and 4 never wait: they build against the function list in 1.5 and test standalone.

## Person 1 — Input (parser + settings)

**Owns:** the `input` package, the `Config` defaults, sample code files.

- [ ] Read a `.txt` file line by line. Ignore blank lines and comments (after `;` or `#`). Op names in any case.
- [ ] Labels: on their own line (`LOOP:`) or before an instruction (`LOOP: L.D F0, 0(R1)`). A label points to the next instruction.
- [ ] Understand each format: `ADD.D F2, F0, F4` (destination and two sources) · `ADDI R1, R0, #8` or `ADDI R1, R0, 8` (destination, source, immediate) · `L.D F0, 0(R1)` (destination, offset, base) · `S.D F2, 0(R1)` (value register, offset, base) · `BNE R1, R2, LOOP` (two sources and a label).
- [ ] Check for errors: unknown op, FP register where an integer one is needed (and the reverse), register number above 31, undefined or duplicate label. Report the line number and the reason.
- [ ] Fill in each instruction's index, address (index × 4), target index for branches and original text.
- [ ] Default settings: L11–12 latencies (ADD/SUB 2, MUL 10, DIV 40, loads/stores 2, ADDI/SUBI/branches 1); sizes FP add 3, FP mul 2, integer 2, load 3, store 3; cache 256 B, block 16 B, hit 1, penalty 10.
- [ ] Settings checks: block size a power of 2; cache size a multiple of block size; latencies and sizes at least 1 (hit latency and miss penalty may be 0, to reproduce the lecture examples).
- [ ] Starting values: registers as lines like `F4=2.5` and `R2=32`; memory as lines like `M[0]=1.5` (doubles at addresses that are multiples of 8). Either from a small text file or typed into the GUI.
- [ ] Write 5 sample programs: the spec loop, L11–12 Example 1, the L13 loop, a clash example, a forward-branch example.
- [ ] Report section: input format, supported instructions, error handling.

**Hands over:** a function that turns a file into a list of `Instruction`s, and a `Config`. **Due Dec 4**, because everyone depends on it.

**Done when:** all sample programs parse; every error case gives a clear message; Person 5 can fill the settings window from the `Config`.

## Person 2 — Tomasulo core

**Owns:** the `core` package and the `model` package (keeps the shared classes in sync for everyone).

- [ ] Create the `Simulator` from the program and the `Config`: the stations with tags A1…, M1…, I1… in the configured numbers, both register files with their starting values, a `LoadStoreUnit` and a `BranchUnit`.
- [ ] Fetch: a `pc` (index of the next instruction). The queue shown in the GUI is the next few instructions from `pc`. After a branch issues, `pc` is the predicted index.
- [ ] `step`: write result, then execute, then issue (section 1.4), then return a snapshot.
- [ ] Issue: find a free station of the right type (free from the cycle after it was released). Read each operand as a value or a `Qi` tag; set the destination's `Qi`; create a `TimingRow`; mark it blocked if a branch is waiting. Loads and stores go to the `LoadStoreUnit`: call `canIssue` first and stall issue while it gives a reason (no free buffer, base not ready, address clash); branches call the `BranchUnit`.
- [ ] Execute: start an instruction when it is not blocked, it was issued in an earlier cycle, and both operands arrived in an earlier cycle. Count down the latency. Compute the result (FP add/sub/mul/div, ADDI/SUBI). Record the start and end cycles.
- [ ] Branch finished: ask the `BranchUnit` to resolve. Right guess: unblock everything. Wrong guess: free every blocked station and buffer, mark their rows flushed, **restore the saved Qi tags and values**, set `pc` to the correct index.
- [ ] Write result: among finished instructions, pick the winner (branch-needed tags first, then the oldest). Broadcast to stations, registers, the `LoadStoreUnit` and the `BranchUnit`. Free the station. Record the write cycle.
- [ ] A register takes a broadcast value only if its `Qi` equals that tag (this handles WAW).
- [ ] Finished = `pc` past the end of the program and nothing busy.
- [ ] A console printout of each cycle, so everyone can debug before the GUI exists.
- [ ] Regular pipeline as a **switch in the same engine** (the spec's "no out-of-order" mode), reusing everything else. When it is on, two extra rules apply: an instruction may not start executing until every earlier instruction has started, and at a branch issue stops until the branch resolves (no prediction, so nothing is ever blocked or flushed). Stations, registers, cache and the GUI tables stay the same. Person 6 works out the expected in-order tables to check it.
- [ ] Report section: the cycle order, the CDB rule, how renaming removes WAR and WAW, and the regular-pipeline switch.

**Done when:** L11–12 Example 1 with the lecture latencies (load/store latency 0, hit latency 2, miss penalty 0) gives the lecture's table: issue 1–6; `L.D` 2…3 / 4, `L.D` 3…4 / 5, `MUL.D` 6…15 / 16, `SUB.D` 6…7 / 8, `DIV.D` 17…56 / 57, `ADD.D` 9…10 / 11. Use load/store latency 0 (cache time only); the two `L.D` misses run at the same time, so the lecture table holds. *(revised Dec 8)*

## Person 3 — Memory (loads, stores, cache)

**Owns:** the `memory` package.

- [ ] Memory: a byte array of the configured size, with read/write helpers for 4-byte ints, 4-byte floats, 8-byte longs and 8-byte doubles (`java.nio.ByteBuffer` makes this easy). Load the starting values.
- [ ] Cache: number of lines = cache size / block size. Each line: valid, block number, last-used cycle, a copy of the block's bytes for display. An access says hit or miss; on a miss it fills an empty line or the least recently used one. Count hits and misses.
- [ ] Write-through + write-allocate: a store always updates memory; on a miss it also brings the block in; on a hit it updates the cached copy.
- [ ] Load buffers L1… and store buffers S1… in the configured numbers.
- [ ] `canIssue`: a free buffer, the base register ready, and no clash (section 1.3, overlapping byte ranges, against earlier unfinished accesses up to their write cycle). *(revised Dec 3)*
- [ ] Issue: compute the address (offset + base); stores also take the value register's value or tag; loads set the destination's `Qi`.
- [ ] Execute, from the cycle after issue: load/store latency + hit latency, plus the miss penalty on a miss. *(revised Dec 8)*
- [ ] Two memory operations at once, of any kind; if several are ready, the oldest goes first. *(revised Dec 8)*
- [ ] Starting memory: 4, 2, 3, 6, 5, 10, 7, 8, 9, 9 as doubles in bytes 0–79, little-endian IEEE-754 bytes (the evaluators check the 8 bytes of each value). *(Dec 8)*
- [ ] Loads: after the access, read the value and wait for the CDB. Stores: need their value before accessing; at the end of the access, write memory, record the write cycle, free the buffer.
- [ ] Range check: an access outside memory is an error. Any start address is allowed; an access across two blocks is one hit or one miss (one penalty). *(revised Dec 10)*
- [ ] Report section: how an address splits into block number and offset (with an example using your block size), LRU, write policy, the clash rule.

**Done when:** standalone checks pass (hit/miss sequences, LRU eviction, overlap detection), Quiz 3 V2 is reproduced (`L.D` 1 / 2…9 / 10, clashing `S.D` 11 / 12…13 / 14), and the L13 loop shows a first-load miss followed by hits.

## Person 4 — Branches

**Owns:** the `branch` package and the flush logic together with Person 2.

- [ ] Predictor: a table of 8 two-bit counters, all starting at `11` (strongly taken, project clarification 3.3; changed from `10` on Dec 11). Entry = (address ÷ 4) mod 8. Predict taken when the counter is `10` or `11`. Taken moves it up (max `11`), not taken moves it down (min `00`).
- [ ] On branch issue: predict, **save a copy of every register's Qi tag and value**, mark the branch unresolved, return where to fetch next (the target if predicted taken, the next line if not).
- [ ] While unresolved: every newly issued instruction is marked blocked; a second branch stalls issue.
- [ ] When something broadcasts on the CDB while the branch waits: for every register whose saved `Qi` matches, **clear the saved tag and store the broadcast value** in the saved copy.
- [ ] Give the core the tags the waiting branch needs, for CDB priority.
- [ ] Resolve: the real outcome (BEQ: equal, BNE: not equal), update the counter, clear unresolved. Wrong guess: restore the saved Qi tags and values and return the correct index; the core frees the blocked stations and the memory module flushes the blocked buffers.
- [ ] Event messages for the GUI: "BNE predicted taken (10)", "BNE actually not taken, flush 4 instructions", "counter 10 → 01".
- [ ] Predictor rows for the GUI's predictor table.
- [ ] Report section: our no-speculation approach, why blocked instructions don't execute, why Qi and values are restored and why the saved copy is updated.

**Done when:** the spec loop flushes exactly once (at the exit) and the register values are correct at the end; a branch waiting on a cache-miss load shows blocked instructions for the whole wait; Test 14 passes.

## Person 5 — GUI (Swing)

**Owns:** the `gui` package and the program's main class.

- [ ] Settings window: number boxes for every latency, every station/buffer size, cache size, block size, hit latency and miss penalty; a table to type starting register values; a button to choose the code file; a choice between Tomasulo and regular pipeline. It builds a `Config`.
- [ ] Main window, one table per structure (Swing's `JTable`), all refilled from the current snapshot: timing table (instruction, iteration, issue, execute, write); FP add, FP mul and integer stations; load and store buffers; FP and integer register files (value, Qi); cache lines plus hit/miss counts; instruction queue; predictor table; what went on the CDB this cycle; event log.
- [ ] Buttons: Next cycle, Previous cycle, Run to end, Reset, and a cycle counter. Keep the list of snapshots; Previous only moves back in that list.
- [ ] Colours: blocked rows in one colour, flushed rows greyed out, the CDB winner highlighted.
- [ ] Errors from the parser or the settings checks shown in a message box, never a crash.
- [ ] 3–4 hand-made fake snapshots so the GUI works before the engine does.
- [ ] Regular-pipeline mode: set the in-order switch in the `Config`; its timing table shows in the same timing panel.
- [ ] Report section: screenshots of each panel, how to run.

**Done when:** every panel shows real data on Dec 8, and a full run of the spec loop can be stepped forward and back without errors.

## Person 6 — Tests and report

**Owns:** the `tests/` folder, the test runner, the report and the zip.

**Load/store timing for the tests (Dec 8):** execution = load/store latency + hit latency, + miss penalty on a miss. For the lecture and quiz examples, which have no separate load/store latency, **set the load/store latency to 0** so it is just the cache time (L11–12 Example 1: latency 0, hit 2, penalty 0; Quiz 3 V2: latency 0, hit 2, penalty 6; L13 loop: latency 0, hit 1, penalty 7). With the defaults (L.D latency 2, hit 1, penalty 10) a miss takes 13 cycles and a hit 3. Two loads/stores can execute at once; a third waits. Memory starts with 4, 2, 3, 6, 5, 10, 7, 8, 9, 9 as doubles in bytes 0–79.

- [ ] Write the test programs in Part 3, each with a hand-worked expected table (issue / execute start…end / write) following section 1.4.
- [ ] A test runner that runs every test through the simulator without the GUI and compares with the expected answers; prints PASS/FAIL and the differences.
- [ ] Work out by hand the expected regular-pipeline tables for tests 1, 5 and 6, and check Person 2's in-order switch against them.
- [ ] From Dec 6: help whichever module is behind (most likely the core or the memory module).
- [ ] From Dec 8: run all tests after every fix, and report mismatches to the owner.
- [ ] Report: introduction, design decisions, timing rules, code structure, test chapter with expected vs actual and screenshots, work split. Collect each owner's section by Dec 9.
- [ ] Package `TeamXX.zip`: source, report, names/IDs/tutorials text file. Submit on Dec 10.

**Done when:** every test passes or has a documented reason, the report is complete, and the zip is submitted.

## Open questions

Settle these this week; until then, build to the rules above.

1. **Load/store timing. Settled Dec 8** by the project clarification: load/store latency + hit latency (+ miss penalty); load/store latency 0 for the lecture examples; two memory operations at once, so Example 1 matches the lecture. Hit latency must be at least 1; only the load/store latency may be 0.
2. **Meaning of "regular pipeline" (ask the TA).** Our proposal is the in-order switch in 1.3. The TA may mean the classic 5-stage IF/ID/EX/MEM/WB pipeline instead.
3. **Start order in regular-pipeline mode (Persons 2, 3 and 6).** Person 6 needs both answers before working out the Test 13 tables.
   - May two instructions start in the same cycle, or must the earlier one have started in an earlier cycle? In the lecture example, `MUL.D` and `SUB.D` both get their operand at 5: `SUB.D` starts at 6 if allowed, at 7 if not.
   - When does a load or store count as started? **Decided (Person 3):** when its cache access starts (the address itself is computed at issue).
4. **How the in-order switch reaches the other modules.** Persons 2 and 3: how load/store buffers follow the start rule. Persons 2 and 4: how a branch resolves with no prediction.

Items 3 and 4 are also marked `DISCUSS` in the code and test files. Delete the comment once the team decides.

---

# Part 3 — Tests, report and evaluation

## 3.1 Test plan

Each test is a `.txt` program plus a hand-worked expected table. The simulator must match it exactly. **Priority** shows the order to finish them if time runs short (1 = first).

| # | Test | Checks | Owner | Priority |
|---|---|---|---|---|
| 1 | L11–12 Example 1 with lecture latencies | Core timing matches the lecture trace | 2 | 1 |
| 2 | Straight-line WAR + WAW code | Renaming: later writer doesn't break earlier reader | 2 | 2 |
| 3 | Two instructions ending in the same cycle | CDB tie-break; loser writes next cycle | 2 | 3 |
| 4 | Station sizes = 1 | Issue stalls on structural hazards | 2 | 2 |
| 5 | Spec loop, 4 iterations | Loop, predictor, one flush at the exit, final register values | 4 | 1 |
| 6 | L13 loop with a first-load miss | Miss then hits; overlap across iterations | 3 | 2 |
| 7 | Store→load, load→store, store→store, same address | All three memory hazard cases | 3 | 1 |
| 8 | L.D at 96 with SW at 100 | Overlapping byte ranges | 3 | 3 |
| 9 | Small cache, many blocks | LRU eviction, miss count | 3 | 3 |
| 10 | Branch waiting on a load that misses | Long blocked period, Qi restore on mispredict | 4 | 1 |
| 11 | Forward branch over an if-block, taken and not taken | Counter changes, flush both ways | 4 | 2 |
| 12 | Bad input file | Clear errors, no crash | 1 | 2 |
| 13 | Tests 1, 5, 6 in regular pipeline mode | In-order switch, Tomasulo speed-up | 2 | 2 |
| 14 | Pre-branch instruction writes **during** the branch wait, a blocked instruction writes the same register, then the branch mispredicts | Restore brings back the pre-branch **value** (see 1.3) | 4 | 1 |

## 3.2 Report outline

1. Introduction and how to run
2. Design decisions and why (section 1.3)
3. Timing rules (section 1.4)
4. Code structure: packages, classes, `step()` and snapshots
5. Modules: Input; Core (including the regular-pipeline switch); Memory with the addressing strategy; Branches with our flush approach; GUI
6. Test cases: program, expected vs actual, screenshots
7. Work split

## 3.3 Questions every member must be able to answer

- [ ] How does Tomasulo remove WAR and WAW hazards? (Renaming through station tags and Qi.)
- [ ] What happens in issue, execute and write result, and exactly when can an instruction start executing?
- [ ] How do you handle two results on the CDB in one cycle, and why that rule?
- [ ] How do you detect and resolve an address clash? Show the overlapping-bytes case.
- [ ] How does an address map to a cache block? When is it a hit or a miss? Why LRU, write-through, write-allocate?
- [ ] How long does a load take on a hit and on a miss with our settings?
- [ ] How does the 2-bit predictor work? Trace it on the spec loop.
- [ ] Why don't blocked instructions execute, and why is that "no speculation"?
- [ ] Why must the saved Qi tags **and values** be restored after a flush, and why is the saved copy updated during the wait?
- [ ] How does the regular pipeline differ, and how much faster is Tomasulo on our tests?

**Dec 9 walkthrough:** each owner spends 30 minutes showing their module running and answering the others' questions.
