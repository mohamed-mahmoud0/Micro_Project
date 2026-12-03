# CSEN 702 Microprocessors — Project Requirements

Faculty of Media Engineering and Technology · Dept. of Computer Science and Engineering
Assoc. Prof. Milad Ghantous · Winter 2026 · **Groups of 6**

> Transcribed from the official `Project Requirements.pdf` for team reference. If anything here differs from the PDF, the PDF wins.

## Task

Develop a **GUI simulator for the Tomasulo algorithm**.

## Functional requirements

- The simulator accepts **MIPS instructions in assembly format** (the format used in Lectures 1, 2, 3) by **loading a text file** containing the code. It shows **step by step (cycle by cycle)** how the instructions are executed, together with the content of:
  - each reservation station / buffer
  - the register file
  - the cache
  - the queue
- It handles **all types of code**, with and without a loop, that may contain any combination of **RAW, WAR and WAW** hazards.
- Supported instructions:
  - **FP ALU ops:** add, sub, multiply, divide
  - **Integer ADDI / SUBI** (needed for loops)
  - **Loads and stores:** only `LW`, `LD`, `L.S`, `L.D` (and the same for stores: `SW`, `SD`, `S.S`, `S.D`)
  - **Branches**
- The user can enter the **cache hit latency** and **miss penalty**.
- **Cache misses** are modelled by letting the user choose the **block size** and the **cache size**. Only data misses count, not instruction misses. The **addressing strategy and locations must be well documented**.
- **Address clashes** must be handled in Tomasulo.
- The user can input the **latency of each type of instruction** before simulation starts.
- **All instructions (integer and floating) enter the architecture** (unlike the lecture). New reservation station types may be created for integer instructions.
- Use the **2-bit simple branch predictor**. Branches are integer only. **No speculation** is needed, but the branch outcome must be handled: if the prediction is wrong, the **wrongly issued instructions must be flushed**. The approach is our own and must be explained in the evaluation.
- The user can select the **size of all stations and buffers**.
- The register file can be **pre-loaded** with values or loaded by the user.
- When **two instructions want to publish their result on the bus in the same cycle**, this must be handled and the approach explained.
- The simulator must also simulate the code **without out-of-order execution (regular pipeline)**.

## Variables entered by the user

- Execution latency for each type of instruction
- Size of each reservation station and buffer
- Total cache size
- Cache block size
- Cache miss penalty
- Cache hit latency
- Register values (or pre-loaded in the register file)

## Example code that must run

```asm
ADDI R1, R0, #0
ADDI R2, R0, #32
LOOP:
L.D   F0, 0(R1)
MUL.D F2, F0, F4
ADD.D F2, F2, F6
S.D   F2, 0(R1)
ADDI  R1, R1, #8
BNE   R1, R2, LOOP
```

## Notes from the spec

- The memory component used by loads and stores is a **data cache**. It is **initially empty**, and hits and misses must be handled according to the executed instructions.
- The cache may be assumed **fully associative**.
- **Address clashes** occur when load and store instructions access the same effective memory address, and must be handled correctly.
- Memory is **byte-addressed**: an array of bytes, each element 8 bits.
- A **compulsory miss** occurs when an address is accessed in a block that is not in the cache.
- Accessing an address in a block that **is** in the cache is a **hit**.
- Two separate register files are required: one **floating-point** and one **integer**.

## Deliverables

- A **report** explaining the steps taken to develop, run and test the code: approach, code structure, test cases.
- A **demo** during evaluation with the TA.

## Submission

- **Deadline:** 10/12/2026 at 11:59 PM
- **Evaluations:** 12/12/2026 – 19/12/2026
- Submitted through a Google form (shared later). Team formation form on the CMS.
- Submit **one zipped folder named `TeamXX`** containing:
  - the report
  - the source code
  - a text file with names, IDs and tutorial numbers

## Rules

- Work must be divided equally among all members. **An equal grade for all members is not guaranteed.** Every member must be able to answer any question in the evaluation.
- Copying or sharing code between teams gives **zero for both parties**. An incomplete project is better than a copied one.
