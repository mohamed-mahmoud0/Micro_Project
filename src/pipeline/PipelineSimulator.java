package pipeline;

import core.Alu;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import memory.ByteMemory;
import memory.Cache;
import memory.MemoryAccessException;
import model.Config;
import model.CycleSnapshot;
import model.Instruction;
import model.OpType;
import model.RegisterFile;
import model.TimingRow;

/**
 * The regular pipeline (step 8): the classic in-order 5-stage pipeline IF ID EX MEM WB with full
 * forwarding, used when config.inOrder is true (core.Simulator hands every step to this class).
 * Owner: Person 5.
 *
 * Rules (lecture slides on pipelining and FP pipelines, Practice Assignment 2 Ex. 1 and 2, TA notes):
 *  1. In order, one instruction per stage: IF and ID hold one instruction each. An instruction that
 *     cannot move on keeps the one behind it where it is. Every waiting cycle is an "s" in the table.
 *  2. Execution: integer instructions, loads, stores and branches use the integer EX stage
 *     (ADDI/SUBI for their latency, loads/stores 1 cycle to compute the address). FP instructions
 *     use pipelined units with as many stages as their latency, DIV.D included (TA notes):
 *     A1..An for ADD.D/SUB.D, M1..Mn for MUL.D, DIV1..DIVn for DIV.D.
 *  3. Forwarding: a result can be used from the cycle after it is made: the end of EX (integer),
 *     the end of MEM (loads), the end of the last FP stage. An instruction waits in ID until the
 *     values its first execution stage needs are ready. A store needs the value it stores only in
 *     MEM, so it waits after EX. A branch needs its registers in ID.
 *  4. Branches: no prediction (team notes, step 8). A branch is decided at the end of ID (PA2 Ex. 1
 *     C and D); the next instruction is fetched the cycle after, from the right place, so nothing is
 *     ever flushed.
 *  5. MEM: a load or store uses the cache there for latency + hit latency (+ miss penalty on a miss),
 *     the same time as in Tomasulo mode; the cache is write-through and allocates on a write miss, as
 *     in Person 3's LoadStoreUnit. Other instructions only pass through MEM in one cycle. The integer
 *     pipeline's MEM holds one instruction at a time; FP instructions pass through without using it
 *     (PA2 Ex. 2: "cycle 10 is ok since only one of them is trying to use the memory").
 *  6. Structural hazards (TA: "special hardware for structural hazard detection") are checked in
 *     ID: an instruction leaves ID only if the integer EX and MEM will be free when it gets there and
 *     the register file's write port is free in its WB cycle (one register write per cycle, PA2
 *     Ex. 2 cycle 11). Writes to the same register stay in program order (WAW). Otherwise it waits in ID.
 *
 * An instruction's timing depends only on the instructions before it, so each one is planned in
 * full when it is fetched. step() then plays the plan back cycle by cycle for the GUI: the cache is
 * accessed when MEM starts, memory is written at the end of a store's MEM, registers at WB.
 */
public class PipelineSimulator {
    /** How many upcoming instructions the queue shows. */
    private static final int QUEUE_LENGTH = 6;

    /** One fetched instruction: the cycle of every stage, and the value it produces. */
    private static final class Slot {
        Instruction ins;
        TimingRow row;
        int fetch;               // IF
        int decode;              // the cycle shown as ID (for a branch: the cycle it is decided)
        int exStart, exEnd;      // first and last execution stage
        int memStart, memEnd;    // MEM
        int wb;                  // WB
        int ready;               // last cycle of the stage that makes the result (usable from ready+1)
        boolean writesRegister;
        double result;           // what WB writes (loads: the value read)
        double storeValue;
        int address = -1;
        boolean hit;
        String unit;             // "EX", "A", "M" or "DIV"
        final Map<Integer, String> waits = new HashMap<>();   // first cycle of a wait -> why
    }

    private final List<Instruction> program;
    private final Config config;

    // ---- planning: the machine as it will be, in program order ----
    private final RegisterFile planRegisters = new RegisterFile();
    private final ByteMemory planMemory;
    private final Cache planCache;
    private final Map<String, Slot> lastWriter = new HashMap<>();  // register -> newest planned writer
    private final Set<Integer> writePortUsed = new HashSet<>();    // cycles in which a register is written
    private final Map<Instruction, Integer> timesFetched = new HashMap<>();
    private final List<Slot> slots = new ArrayList<>();             // every fetched instruction, in order
    private int pc = 0;                  // next instruction to fetch
    private int nextFetch = 1;           // the earliest cycle it can be fetched
    private Slot last, lastInt;          // the last planned instruction / integer-pipeline instruction

    // ---- what the GUI sees, cycle by cycle ----
    private final RegisterFile registers = new RegisterFile();
    private final ByteMemory memory;
    private final Cache cache;
    private int cycle = 0;
    private final List<String> events = new ArrayList<>();

    public PipelineSimulator(List<Instruction> program, Config config) {
        this.program = program;
        this.config = config;
        for (Map.Entry<String, Double> start : config.startRegisters.entrySet()) {
            if (!start.getKey().equals("R0")) {
                planRegisters.get(start.getKey()).value = start.getValue();
                registers.get(start.getKey()).value = start.getValue();
            }
        }
        planMemory = new ByteMemory(config.memorySize);
        planMemory.loadStartValues(config.startMemory);
        planCache = new Cache(config.cacheSize, config.blockSize, planMemory);
        memory = new ByteMemory(config.memorySize);
        memory.loadStartValues(config.startMemory);
        cache = new Cache(config.cacheSize, config.blockSize, memory);
    }

    // =====================================================================================
    // One cycle
    // =====================================================================================

    /** Advances one cycle and returns a copy of everything the GUI shows. */
    public CycleSnapshot step() {
        cycle++;
        events.clear();

        // Plan every instruction fetched in this cycle (at most one: IF holds one instruction)
        while (pc < program.size() && nextFetch <= cycle) {
            plan();
        }

        // Play back what happens in this cycle, oldest instruction first
        for (Slot s : slots) {
            if (s.fetch == cycle) events.add("IF:  " + s.ins.text);
            String wait = s.waits.get(cycle);
            if (wait != null) events.add("Stall: " + wait);
            if (s.decode == cycle && s.ins.op.isBranch()) {
                boolean taken = s.result == 1;
                events.add("ID:  " + s.ins.text + " decided: " + (taken ? "taken" : "not taken")
                        + ", next fetch is instruction " + ((taken ? s.ins.targetIndex : s.ins.index + 1) + 1)
                        + " in cycle " + (cycle + 1));
            }
            if (s.exStart == cycle && !s.ins.op.isBranch()) {
                events.add(stageName(s, cycle) + ": " + s.ins.text + " starts executing"
                        + (s.exEnd > s.exStart ? " (" + (s.exEnd - s.exStart + 1) + " stages, until cycle " + s.exEnd + ")" : ""));
            }
            if (isMemoryOp(s) && s.memStart == cycle) {
                boolean hit = cache.access(s.address, s.ins.op.accessBytes(), cycle);
                events.add("MEM: " + s.ins.text + " cache " + (hit ? "hit" : "miss") + " on block "
                        + cache.blockNumber(s.address) + " (address " + s.address + "), MEM until cycle " + s.memEnd);
            }
            if (s.ins.op.isStore() && s.memEnd == cycle) {
                memory.write(s.address, s.ins.op, s.storeValue);
                cache.refresh(s.address, s.ins.op.accessBytes());
                events.add("MEM: " + s.ins.text + " wrote " + s.storeValue + " to M[" + s.address + "]");
            }
            if (s.writesRegister && s.wb == cycle) {
                registers.get(s.ins.dest).value = s.result;
                events.add("WB:  " + s.ins.text + " -> " + s.ins.dest + " = " + s.result);
            }
        }
        return snapshot();
    }

    /** True when every instruction has been fetched and the last one has left the pipeline. */
    public boolean isFinished() {
        if (pc < program.size()) return false;
        for (Slot s : slots) {
            if (s.wb > cycle) return false;
        }
        return true;
    }

    // =====================================================================================
    // Planning one instruction
    // =====================================================================================

    /** Plans the instruction at pc: the cycle of every stage, its value, and where fetch goes next. */
    private void plan() {
        Instruction ins = program.get(pc);
        Slot s = new Slot();
        s.ins = ins;
        s.row = new TimingRow();
        s.row.instruction = ins;
        s.row.iteration = timesFetched.merge(ins, 1, Integer::sum);
        s.unit = unitOf(ins.op);
        int stages = stagesOf(ins.op);
        boolean intPipe = s.unit.equals("EX");

        // IF, then ID: ID holds one instruction, so this one moves in when the one ahead moves on
        s.fetch = nextFetch;
        int enterId = Math.max(s.fetch + 1, last == null ? 0 : last.exStart);
        if (enterId > s.fetch + 1) {
            s.waits.put(s.fetch + 1, ins.text + " stays in IF: ID is busy with " + last.ins.text);
        }

        // Compute the value now, in program order (every earlier instruction is already planned)
        compute(s);

        if (ins.op.isBranch()) {
            // A branch is decided at the end of ID, so its registers must be ready by then
            int needed = enterId;
            for (String reg : new String[]{ins.src1, ins.src2}) {
                int ready = readyCycle(reg) + 1;
                if (ready > needed) {
                    needed = ready;
                    s.waits.put(enterId, ins.text + " waits before ID: needs " + reg + " from "
                            + lastWriter.get(reg).ins.text + " (forwarded after cycle " + (ready - 1) + ")");
                }
            }
            s.decode = needed;
        } else {
            s.decode = enterId;
        }

        // Leave ID: the first cycle in which the operands are there and nothing will collide later
        int earliest = s.decode + 1;
        List<String> why = new ArrayList<>();
        if (!ins.op.isBranch()) {
            for (String reg : sourcesAtExecute(ins)) {
                int ready = readyCycle(reg) + 1;
                if (ready > earliest) {
                    earliest = ready;
                    why.add("needs " + reg + " from " + lastWriter.get(reg).ins.text
                            + " (forwarded after cycle " + (ready - 1) + ")");
                }
            }
        }
        if (intPipe && lastInt != null && lastInt.memStart > earliest) {
            earliest = lastInt.memStart;
            why.add("EX is busy with " + lastInt.ins.text);
        }

        int storeReady = ins.op.isStore() ? readyCycle(ins.src2) + 1 : 0;
        int memTime = 1;
        if (isMemoryOp(s)) {
            s.hit = planCache.contains(s.address);
            memTime = Math.max(1, config.latency.getOrDefault(ins.op, 0) + config.hitLatency
                    + (s.hit ? 0 : config.missPenalty));
        }

        int e = earliest;
        while (true) {
            int exEnd = e + stages - 1;
            int memStart = Math.max(exEnd + 1, storeReady);
            int memEnd = memStart + memTime - 1;
            int wb = memEnd + 1;
            String conflict = null;
            if (intPipe && lastInt != null && memStart <= lastInt.memEnd) {
                conflict = "MEM is busy with " + lastInt.ins.text + " until cycle " + lastInt.memEnd;
            } else if (s.writesRegister && writePortUsed.contains(wb)) {
                conflict = "the register write port is taken in cycle " + wb;
            } else if (s.writesRegister && lastWriter.containsKey(ins.dest) && lastWriter.get(ins.dest).wb >= wb) {
                conflict = "must write " + ins.dest + " after " + lastWriter.get(ins.dest).ins.text + " (WAW)";
            }
            if (conflict == null) {
                s.exStart = e;
                s.exEnd = exEnd;
                s.memStart = memStart;
                s.memEnd = memEnd;
                s.wb = wb;
                break;
            }
            if (!why.contains(conflict)) why.add(conflict);
            e++;
        }
        if (s.exStart > s.decode + 1) {
            s.waits.put(s.decode + 1, ins.text + " waits in ID: " + String.join("; ", why));
        }
        if (ins.op.isStore() && s.memStart > s.exEnd + 1) {
            s.waits.put(s.exEnd + 1, ins.text + " waits before MEM: needs " + ins.src2 + " from "
                    + lastWriter.get(ins.src2).ins.text + " (forwarded after cycle " + (storeReady - 1) + ")");
        }

        // When the result can be forwarded
        s.ready = ins.op.isLoad() ? s.memEnd : s.exEnd;

        // The cache and memory change in program order, exactly as the playback will do it
        if (isMemoryOp(s)) {
            planCache.access(s.address, ins.op.accessBytes(), s.memStart);
            if (ins.op.isStore()) {
                planMemory.write(s.address, ins.op, s.storeValue);
                planCache.refresh(s.address, ins.op.accessBytes());
            }
        }

        // Book the write port, remember the newest writer of the destination
        if (s.writesRegister) {
            writePortUsed.add(s.wb);
            lastWriter.put(ins.dest, s);
            planRegisters.get(ins.dest).value = s.result;
        }

        // Stage labels for the Tutorial 2 table
        fillStages(s);
        s.row.issue = s.decode;
        s.row.execStart = s.exStart;
        s.row.execEnd = s.exEnd;
        s.row.write = s.wb;

        // Where fetch goes next
        if (ins.op.isBranch()) {
            pc = s.result == 1 ? ins.targetIndex : ins.index + 1;
            nextFetch = s.decode + 1;                  // no prediction: fetch once the branch is decided
        } else {
            pc++;
            nextFetch = Math.max(s.fetch + 1, s.decode);   // IF frees when this one moves into ID
        }

        slots.add(s);
        last = s;
        if (intPipe) lastInt = s;
    }

    /** Works out the instruction's value with the registers and memory as they are in program order. */
    private void compute(Slot s) {
        Instruction ins = s.ins;
        OpType op = ins.op;
        if (op.isLoad() || op.isStore()) {
            s.address = (int) planRegisters.get(ins.src1).value + ins.imm;
            try {
                planMemory.checkAccess(s.address, op.accessBytes());
            } catch (MemoryAccessException e) {
                throw new MemoryAccessException(ins.text + ": " + e.getMessage());
            }
            if (op.isLoad()) {
                s.result = planMemory.read(s.address, op);
                s.writesRegister = !ins.dest.equals("R0");
            } else {
                s.storeValue = planRegisters.get(ins.src2).value;
            }
            return;
        }
        double vj = planRegisters.get(ins.src1).value;
        double vk = ins.src2 == null ? 0 : planRegisters.get(ins.src2).value;
        s.result = Alu.compute(op, vj, vk, ins.imm);
        s.writesRegister = !op.isBranch() && ins.dest != null && !ins.dest.equals("R0");
    }

    /** The registers needed at the first execution stage (a store's value is needed later, in MEM). */
    private static List<String> sourcesAtExecute(Instruction ins) {
        List<String> regs = new ArrayList<>();
        if (ins.src1 != null) regs.add(ins.src1);
        if (ins.src2 != null && !ins.op.isStore()) regs.add(ins.src2);
        return regs;
    }

    /** The last cycle of the stage that makes this register's newest value, or 0 if it is ready. */
    private int readyCycle(String reg) {
        if (reg == null || reg.equals("R0")) return 0;
        Slot writer = lastWriter.get(reg);
        return writer == null ? 0 : writer.ready;
    }

    private static boolean isMemoryOp(Slot s) {
        return s.ins.op.isLoad() || s.ins.op.isStore();
    }

    private static String unitOf(OpType op) {
        return switch (op) {
            case ADD_D, SUB_D, ADD_S, SUB_S -> "A";
            case MUL_D, MUL_S -> "M";
            case DIV_D, DIV_S -> "DIV";
            default -> "EX";
        };
    }

    /** Number of execution stages: the latency for FP and integer ALU ops, 1 for loads/stores/branches. */
    private int stagesOf(OpType op) {
        if (op.isLoad() || op.isStore() || op.isBranch()) return 1;
        return Math.max(1, config.latency.getOrDefault(op, 1));
    }

    /** IF, s..., ID, s..., EX / A1.. / M1.. / DIV1.., s..., MEM..., WB. */
    private void fillStages(Slot s) {
        TreeMap<Integer, String> st = s.row.stages;
        st.put(s.fetch, "IF");
        for (int c = s.fetch + 1; c < s.decode; c++) st.put(c, "s");
        st.put(s.decode, "ID");
        for (int c = s.decode + 1; c < s.exStart; c++) st.put(c, "s");
        for (int c = s.exStart; c <= s.exEnd; c++) st.put(c, stageName(s, c));
        for (int c = s.exEnd + 1; c < s.memStart; c++) st.put(c, "s");
        for (int c = s.memStart; c <= s.memEnd; c++) st.put(c, "MEM");
        st.put(s.wb, "WB");
    }

    private static String stageName(Slot s, int c) {
        return s.unit.equals("EX") ? "EX" : s.unit + (c - s.exStart + 1);
    }

    // =====================================================================================
    // Snapshot
    // =====================================================================================

    /** A copy of what the machine looks like at the end of this cycle (nothing from the future). */
    private CycleSnapshot snapshot() {
        CycleSnapshot snap = new CycleSnapshot();
        snap.cycle = cycle;
        snap.finished = isFinished();
        for (Slot s : slots) {
            if (s.fetch > cycle) continue;
            TimingRow r = s.row.copy();
            r.stages.tailMap(cycle, false).clear();
            if (r.issue > cycle) r.issue = 0;
            if (r.execStart > cycle) r.execStart = 0;
            if (r.execEnd > cycle) r.execEnd = 0;
            if (r.write > cycle) r.write = 0;
            snap.timing.add(r);
        }
        snap.registers = registers.save();
        snap.cache = cache.copyLines();
        snap.hits = cache.hits();
        snap.misses = cache.misses();
        snap.memory = memory.readBytes(0, config.memorySize);
        snap.memoryValues = memory.valueLocations();

        // The queue: what will be fetched next. Unknown while a fetched branch is not decided yet.
        boolean branchPending = last != null && last.ins.op.isBranch() && last.decode >= cycle;
        if (!branchPending) {
            int end = Math.min(pc + QUEUE_LENGTH, program.size());
            for (int i = pc; i < end; i++) snap.queue.add(program.get(i));
        }
        snap.predictor = null;             // the regular pipeline does not predict branches
        snap.events.addAll(events);
        return snap;
    }
}
