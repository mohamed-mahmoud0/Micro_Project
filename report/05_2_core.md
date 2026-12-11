# Tomasulo core

Owner: Person 2

The core (`src/core`) is the simulator's clock. Each press of **Next** calls `Simulator.step()`, which runs one cycle and returns a `CycleSnapshot`: a copy of every table. Loads and stores go to the memory module (5.3), prediction and flush to the branch module (5.4), and the GUI only reads the snapshots.

## Cycle order

Each cycle runs `write result -> execute -> issue`, then takes the snapshot. A value broadcast in cycle *t* can be read by an instruction issuing in *t*, but is only **used** from *t+1*. An instruction starts executing when its operands are present, it issued in an earlier cycle, its operands arrived in an earlier cycle, and it is not blocked by a branch. The start cycle counts as the first execute cycle. A station freed in cycle *t* can be used again from *t+1*.

## Issue and renaming (WAR, WAW)

One instruction per cycle, in order, into a free station (`A1..`, `M1..`, `I1..`); if none is free, issue stalls. The core first **reads the sources**: the value if it is ready, otherwise the `Qi` tag to wait for. It **then renames** the destination (`Qi` = this station's tag), so `ADD.D F2, F2, F6` reads the old F2. WAR disappears because readers copied their values at issue; WAW disappears through the register check in the CDB rule below. Loads and stores go through the memory module's `canIssue`/`issue`. `Alu` computes FP (`.S` rounded to float), `ADDI`/`SUBI`, and branch outcomes.

## CDB rule

One result per cycle. Priority: **(1)** a tag the waiting branch needs, because it unblocks everything behind the branch; **(2)** otherwise the **oldest** instruction (smallest issue cycle). Losers retry next cycle. Stores and branches never use the CDB. The broadcast updates waiting stations, store buffers and the branch's saved copy. A register takes the value **only if its `Qi` still equals the tag**. This is the WAW fix: with `DIV.D F0` (M1) followed by `ADD.D F0` (A1), F0 keeps A1's value when M1 writes later.

## Branches (no speculation)

At issue, the branch module predicts and saves every register's `Qi` and value. Later instructions issue as **blocked**: they never execute. A second branch stalls issue. When the branch resolves: on a **right guess**, the core unblocks everything; on a **wrong guess**, the registers are restored, and the core frees the blocked stations and buffers, marks their rows flushed, sets `pc`, and issues nothing that cycle. Nothing executed, so nothing else needs undoing.

## Snapshots and regular pipeline

`snapshot()` deep-copies every structure, so **Previous** can show any past cycle. In regular-pipeline mode (`config.inOrder`), `step()` hands each cycle to Person 5's 5-stage `PipelineSimulator`, so there is a single entry point for both modes.

## Check against the lecture

L11–12 Example 1 with load/store latency 0, hit 2, penalty 0 gives exactly the lecture's table (Test 1 passes):

| | L.D F6 | L.D F2 | MUL.D | SUB.D | DIV.D | ADD.D |
|---|---|---|---|---|---|---|
| Issue | 1 | 2 | 3 | 4 | 5 | 6 |
| Execute | 2–3 | 3–4 | 6–15 | 6–7 | 17–56 | 9–10 |
| Write | 4 | 5 | 16 | 8 | 57 | 11 |
