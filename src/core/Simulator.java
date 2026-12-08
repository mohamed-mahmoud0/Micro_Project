package core;

import branch.BranchUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import memory.ByteMemory;
import memory.Cache;
import memory.LoadStoreUnit;
import model.Config;
import model.CycleSnapshot;
import model.Instruction;
import model.RegisterFile;
import model.ReservationStation;
import model.StationType;
import model.TimingRow;

/** The Tomasulo engine. It never touches the GUI. Owner: Person 2.
 *
 *  TODO
 *  - issue of a load/store: call loadStoreUnit.canIssue(instruction, registers, cycle) first.
 *    null = issue it with loadStoreUnit.issue(...); otherwise (no free buffer, base register
 *    not ready, or an address clash) stall issue: nothing behind it issues this cycle (FIFO).
 *    Show the returned reason in the event log.
 *  - CDB choice: tags a waiting branch needs first, then the oldest instruction
 *  - right guess: unblock; wrong guess: flush, restore registers, set pc
 *  - config.inOrder (regular pipeline): an instruction may not start until every earlier one has
 *    started, and issue stops at a branch until it resolves (no prediction, no flush)
 *
 *  DISCUSS (in-order mode, see Open questions in docs/PROJECT_PLAN.md)
 *  - Persons 2, 3, 6: can two instructions start in the same cycle? In the lecture example MUL.D and
 *    SUB.D both get their operand at 5: SUB.D starts at 6 if yes, at 7 if no.
 *  - Persons 2, 3: how do load/store buffers follow the in-order start rule? (Decided by
 *    Person 3: a load/store counts as started when its execution, i.e. its latency, starts.)
 *  - Persons 2, 4: how does a branch resolve with no prediction?
 */
public class Simulator {
    /** How many upcoming instructions the queue shows. */
    private static final int QUEUE_LENGTH = 6;

    private final List<Instruction> program;
    private final Config config;

    // ---- the hardware ----
    private final List<ReservationStation> stations = new ArrayList<>();   // A1.., M1.., I1..
    private final RegisterFile registers = new RegisterFile();
    private final ByteMemory memory;
    private final Cache cache;
    private final LoadStoreUnit loadStoreUnit;                               // L1.., S1..
    private final BranchUnit branchUnit;

    // ---- the state of the run ----
    private int cycle = 0;           // the cycle just simulated (0 = not started)
    private int pc = 0;              // index of the next instruction to issue
    private final List<TimingRow> timing = new ArrayList<>();   // one row per issued instruction
    private final List<String> events = new ArrayList<>();      // messages for this cycle
    private String cdbTag;           // what went on the CDB this cycle (null = nothing)
    private double cdbValue;

    public Simulator(List<Instruction> program, Config config) {
        this.program = program;
        this.config = config;

        // 1. Reservation stations, in the sizes the user chose
        addStations(StationType.FP_ADD, "A");
        addStations(StationType.FP_MUL, "M");
        addStations(StationType.INT, "I");

        // 2. Starting register values (R0 always stays 0)
        for (Map.Entry<String, Double> start : config.startRegisters.entrySet()) {
            if (!start.getKey().equals("R0")) {
                registers.get(start.getKey()).value = start.getValue();
            }
        }

        // 3. Memory, then the cache on top of it, then the buffers that use both.
        //    LoadStoreUnit loads config.startMemory and creates L1.. and S1..
        memory = new ByteMemory(config.memorySize);
        cache = new Cache(config.cacheSize, config.blockSize, memory);
        loadStoreUnit = new LoadStoreUnit(config, memory, cache);

        // 4. Branch prediction
        branchUnit = new BranchUnit();
    }

    /** Creates the stations of one type, tagged prefix + 1, prefix + 2, ... */
    private void addStations(StationType type, String prefix) {
        int count = config.stationSize.get(type);
        for (int i = 1; i <= count; i++) {
            ReservationStation station = new ReservationStation();
            station.tag = prefix + i;
            station.type = type;
            stations.add(station);
        }
    }

    /** Advances exactly one cycle: write result, execute, issue. Returns a full copy of every table. */
    public CycleSnapshot step() {
        cycle++;
        events.clear();
        cdbTag = null;
        cdbValue = 0;

        writeResult();
        execute();
        issue();

        return snapshot();
    }

    /** Write result: one finished instruction puts its result on the CDB. (Step 5) */
    private void writeResult() {
    }

    /** Execute: start ready instructions and count down the running ones. (Step 4) */
    private void execute() {
    }

    /** Issue: the instruction at pc goes into a free station or buffer. (Step 3) */
    private void issue() {
    }

    /** True when every instruction has issued and nothing is still in a station or buffer. */
    public boolean isFinished() {
        if (pc < program.size()) return false;
        for (ReservationStation station : stations) {
            if (station.busy) return false;
        }
        return !loadStoreUnit.anyBusy();
    }

    /** A photo of every table. Only copies, so later cycles never change it. */
    private CycleSnapshot snapshot() {
        CycleSnapshot s = new CycleSnapshot();
        s.cycle = cycle;
        s.finished = isFinished();

        for (TimingRow row : timing) s.timing.add(row.copy());
        for (ReservationStation station : stations) s.stations.add(station.copy());
        s.buffers = loadStoreUnit.copyBuffers();
        s.registers = registers.save();

        s.cache = cache.copyLines();
        s.hits = cache.hits();
        s.misses = cache.misses();

        int end = Math.min(pc + QUEUE_LENGTH, program.size());
        for (int i = pc; i < end; i++) s.queue.add(program.get(i));

        // s.predictor: filled in step 7, once Person 4's BranchUnit is in main

        s.events.addAll(events);
        s.events.addAll(loadStoreUnit.drainEvents());
        s.cdbTag = cdbTag;
        s.cdbValue = cdbValue;
        return s;
    }
}
