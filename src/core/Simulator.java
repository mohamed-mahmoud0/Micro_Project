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
import model.LoadStoreBuffer;
import model.Register;
import model.RegisterFile;
import model.ReservationStation;
import model.StationType;
import model.TimingRow;
import pipeline.PipelineSimulator;

/** The Tomasulo engine. It never touches the GUI. Owner: Person 2.
 *
 *  Regular pipeline (config.inOrder): the TA confirmed it is the classic 5-stage pipeline
 *  IF ID EX MEM WB with forwarding, so it is its own class, pipeline.PipelineSimulator (Person 5).
 *  This class only hands every step() to it, so the GUI, CoreDemo and the tests keep one entry point.
 */
public class Simulator {
    /** How many upcoming instructions the queue shows. */
    private static final int QUEUE_LENGTH = 6;

    private final List<Instruction> program;
    private final Config config;

    // Step 8: the regular pipeline (config.inOrder). When it is on, every cycle is handed to it.
    private final PipelineSimulator pipeline;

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
    private ReservationStation waitingBranch;   // the unresolved branch, or null
    private boolean flushedThisCycle;           // a wrong guess was found: no issue until next cycle

    public Simulator(List<Instruction> program, Config config) {
        this.program = program;
        this.config = config;
        this.pipeline = config.inOrder ? new PipelineSimulator(program, config) : null;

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
        if (pipeline != null) return pipeline.step();       // regular pipeline (step 8)
        cycle++;
        events.clear();
        cdbTag = null;
        cdbValue = 0;
        flushedThisCycle = false;

        writeResult();
        execute();
        issue();

        return snapshot();
    }

    /** One finished instruction that wants the CDB: from a station, or from a load buffer (station == null). */
    private record Finished(String tag, double value, TimingRow row, ReservationStation station) { }

    /**
     * Write result:
     *  1. Stores whose access ended write memory (they never use the CDB).
     *  2. Of the finished stations and loads, ONE wins the CDB and broadcasts (tag, value).
     *     Everyone waiting for that tag takes the value, and the winner's station or buffer is freed.
     *     Losers keep their result and try again next cycle. Branches never use the CDB (step 7).
     */
    private void writeResult() {
        // 1. Stores: write memory, record the write cycle, free the buffer (Person 3)
        loadStoreUnit.writeFinishedStores(cycle);

        // 2. Who wants the CDB: finished in an earlier cycle, not a branch
        List<Finished> candidates = new ArrayList<>();
        for (ReservationStation station : stations) {
            if (station.busy && station.done && !station.op.isBranch() && station.row.execEnd < cycle) {
                candidates.add(new Finished(station.tag, station.result, station.row, station));
            }
        }
        for (LoadStoreBuffer load : loadStoreUnit.loadsReadyForCdb(cycle)) {
            candidates.add(new Finished(load.tag, load.result, load.row, null));
        }
        if (candidates.isEmpty()) return;               // nobody: the CDB stays empty this cycle

        Finished winner = candidates.get(0);
        for (Finished c : candidates) {
            if (winsOver(c, winner)) winner = c;
        }
        for (Finished loser : candidates) {
            if (loser != winner) {
                events.add(loser.tag() + " lost the CDB to " + winner.tag() + ", tries again next cycle");
            }
        }

        // 3. Broadcast, record the write cycle, free the station or load buffer
        broadcast(winner.tag(), winner.value());
        winner.row().write = cycle;
        events.add(winner.tag() + " wrote " + winner.value() + " on the CDB (" + winner.row().instruction.text + ")");
        if (winner.station() != null) {
            freeStation(winner.station());
        } else {
            loadStoreUnit.free(winner.tag(), cycle);
        }
    }

    /**
     * CDB priority: 1) a result the waiting branch needs, 2) otherwise the oldest (earliest issue).
     * True if a should win over b.
     */
    private boolean winsOver(Finished a, Finished b) {
        boolean aNeeded = branchNeeds(a.tag());
        boolean bNeeded = branchNeeds(b.tag());
        if (aNeeded != bNeeded) return aNeeded;
        return a.row().issue < b.row().issue;
    }

    /** Is the unresolved branch waiting for this tag? (waitingBranch is set in step 7) */
    private boolean branchNeeds(String tag) {
        return waitingBranch != null && (tag.equals(waitingBranch.qj) || tag.equals(waitingBranch.qk));
    }

    /** Puts (tag, value) on the CDB: every station, register and store buffer waiting for tag takes it. */
    private void broadcast(String tag, double value) {
        cdbTag = tag;
        cdbValue = value;

        // Stations: take the value, clear the tag, remember when it arrived (usable from next cycle)
        for (ReservationStation station : stations) {
            if (!station.busy) continue;
            if (tag.equals(station.qj)) {
                station.vj = value;
                station.qj = null;
                station.vjCycle = cycle;
            }
            if (tag.equals(station.qk)) {
                station.vk = value;
                station.qk = null;
                station.vkCycle = cycle;
            }
        }

        // Registers: only if this tag is still the NEWEST writer (Qi == tag). This is what handles WAW.
        for (int i = 0; i < 32; i++) {
            takeIfMine(registers.fp[i], tag, value);
            takeIfMine(registers.integer[i], tag, value);
        }

        // Store buffers waiting for the value they will store
        loadStoreUnit.onCdb(tag, value, cycle);

        // The saved register copy of the waiting branch (Person 4): so a restore never loses this value
        if (waitingBranch != null) branchUnit.onCdb(tag, value);
    }

    private void takeIfMine(Register register, String tag, double value) {
        if (tag.equals(register.qi)) {
            register.value = value;
            register.qi = null;
        }
    }

    /** Empties a station. It may take a new instruction from the next cycle. */
    private void freeStation(ReservationStation station) {
        station.busy = false;
        station.op = null;
        station.vj = 0;
        station.vk = 0;
        station.qj = null;
        station.qk = null;
        station.a = 0;
        station.remaining = 0;
        station.started = false;
        station.done = false;
        station.blocked = false;
        station.result = 0;
        station.row = null;                             // the timing table keeps the row itself
        station.freeFrom = cycle + 1;
    }

    /**
     * Execute: every busy station that is ready starts, and every running one counts down one cycle.
     * Each station has its own functional unit, so any number can run at the same time.
     * Loads and stores run their cache access in Person 3's LoadStoreUnit.
     * A branch that finishes is resolved at the END of execute, so the instructions it unblocks
     * cannot also start in this cycle (they act from the next one).
     */
    private void execute() {
        loadStoreUnit.executeCycle(cycle);                  // start / count down every cache access

        ReservationStation finishedBranch = null;
        for (ReservationStation station : stations) {
            if (!station.busy || station.done) continue;       // empty, or finished and waiting for the CDB

            if (!station.started) {
                if (!canStart(station)) continue;               // still waiting for something
                station.started = true;
                station.remaining = config.latency.get(station.op);
                station.row.execStart = cycle;
                events.add("Started " + station.row.instruction.text + " in " + station.tag
                        + " (" + station.remaining + " cycles)");
            }

            station.remaining--;                                // this cycle counts as one execute cycle
            if (station.remaining == 0) {
                station.result = Alu.compute(station.op, station.vj, station.vk, station.a);
                station.done = true;
                station.row.execEnd = cycle;
                events.add("Finished " + station.row.instruction.text + " in " + station.tag
                        + " = " + station.result);
                if (station.op.isBranch()) finishedBranch = station;
            }
        }

        if (finishedBranch != null) resolveBranch(finishedBranch);   // after executeCycle, as Person 3 needs
    }

    /**
     * The branch has its real outcome. Person 4's BranchUnit updates the predictor and says whether
     * the guess was right; on a wrong guess it has already restored the saved Qi tags and values.
     *  - right guess: everything blocked may start from the next cycle
     *  - wrong guess: everything blocked is thrown away (it never executed, so nothing to undo),
     *    and fetching restarts at the correct line in the next cycle
     */
    private void resolveBranch(ReservationStation branch) {
        String text = branch.row.instruction.text;
        String outcome = branch.result == 1 ? "taken" : "not taken";
        int correctIndex = branchUnit.resolve(branch, registers);   // -1 = the guess was right

        if (correctIndex == -1) {
            for (ReservationStation station : stations) {
                if (station.busy) station.blocked = false;
            }
            loadStoreUnit.unblockAll();
            events.add(text + " was " + outcome + ": guess right, blocked instructions may start next cycle");
        } else {
            for (ReservationStation station : stations) {
                if (station.busy && station.blocked) {
                    station.row.flushed = true;
                    events.add("Flushed " + station.row.instruction.text + " from " + station.tag);
                    freeStation(station);
                }
            }
            loadStoreUnit.flushBlocked();
            pc = correctIndex;
            flushedThisCycle = true;
            events.add(text + " was " + outcome + ": guess WRONG, registers restored, fetch restarts at instruction "
                    + (correctIndex + 1) + " next cycle");
        }

        freeStation(branch);            // a branch writes nothing, so it leaves as soon as it resolves
        waitingBranch = null;
    }

    /**
     * May this station start executing in this cycle? Only if:
     *  - both operands have arrived (no Qj, no Qk),
     *  - it was issued in an earlier cycle,
     *  - each operand arrived in an earlier cycle (a value taken from the CDB in cycle t is used from t+1),
     *  - it is not blocked behind an unresolved branch.
     * Step 8 adds the regular-pipeline rule here.
     */
    private boolean canStart(ReservationStation station) {
        return station.qj == null && station.qk == null
                && station.row.issue < cycle
                && station.vjCycle < cycle
                && station.vkCycle < cycle
                && !station.blocked;
    }

    /**
     * Issue: the instruction at pc goes into a free station or buffer, at most one per cycle,
     * in program order. If it cannot, issue stalls and nothing behind it issues (FIFO).
     * Throws memory.MemoryAccessException for an out-of-range load/store address.
     */
    private void issue() {
        if (pc >= program.size()) return;               // nothing left to issue
        if (flushedThisCycle) return;                   // wrong guess this cycle: refetch from next cycle
        Instruction ins = program.get(pc);
        boolean blocked = waitingBranch != null;        // issued behind an unresolved branch: may not start

        // Only one unresolved branch at a time: a second one waits (and so does everything behind it)
        if (ins.op.isBranch() && waitingBranch != null) {
            events.add("Stall: " + ins.text + " waits, " + waitingBranch.tag + " is still unresolved");
            return;
        }

        // Loads and stores go to Person 3's buffers
        if (ins.op.isLoad() || ins.op.isStore()) {
            String reason = loadStoreUnit.canIssue(ins, registers, cycle);
            if (reason != null) {
                events.add("Stall: " + ins.text + " cannot issue (" + reason + ")");
                return;
            }
            TimingRow row = newRow(ins);
            String tag = loadStoreUnit.issue(ins, registers, row, blocked, cycle);  // also sets the load's Qi
            events.add("Issued " + ins.text + " into " + tag);
            pc++;
            return;
        }

        // Everything else goes to a reservation station
        ReservationStation station = findFreeStation(ins.op.stationType());
        if (station == null) {
            events.add("Stall: no free " + ins.op.stationType() + " station for " + ins.text);
            return;
        }

        station.busy = true;
        station.op = ins.op;
        station.a = ins.imm;
        station.started = false;
        station.done = false;
        station.remaining = 0;
        station.result = 0;
        station.blocked = blocked;

        // 1. Read the sources FIRST: a value if it is ready, otherwise the tag to wait for
        Register j = registers.get(ins.src1);
        station.qj = j.qi;
        station.vj = j.qi == null ? j.value : 0;
        station.vjCycle = cycle;

        if (ins.src2 != null) {                         // ADDI/SUBI have no second register
            Register k = registers.get(ins.src2);
            station.qk = k.qi;
            station.vk = k.qi == null ? k.value : 0;
        } else {
            station.qk = null;
            station.vk = 0;
        }
        station.vkCycle = cycle;

        // 2. THEN rename the destination: later readers wait for this station
        //    (ADD.D F2, F2, F6 must read the old F2 before F2 points to itself)
        if (ins.dest != null && !ins.dest.equals("R0")) {   // R0 never gets a Qi
            registers.get(ins.dest).qi = station.tag;
        }

        station.row = newRow(ins);
        station.row.issue = cycle;
        events.add("Issued " + ins.text + " into " + station.tag);

        if (ins.op.isBranch()) {
            // Person 4: predict, save every Qi tag and value, and say where to fetch next
            pc = branchUnit.onIssue(ins, station, registers);
            waitingBranch = station;
            events.add("Predicted " + ins.text + " " + (pc == ins.targetIndex ? "taken" : "not taken")
                    + ", fetching instruction " + (pc + 1) + "; what follows is blocked until it resolves");
        } else {
            pc++;
        }
    }

    /** A free station of this type that may take a new instruction this cycle, or null. */
    private ReservationStation findFreeStation(StationType type) {
        for (ReservationStation station : stations) {
            if (station.type == type && !station.busy && station.freeFrom <= cycle) return station;
        }
        return null;
    }

    /** Adds a timing-table row; iteration counts how many times this line has issued. */
    private TimingRow newRow(Instruction ins) {
        TimingRow row = new TimingRow();
        row.instruction = ins;
        row.iteration = 1;
        for (TimingRow earlier : timing) {
            if (earlier.instruction == ins) row.iteration++;
        }
        timing.add(row);
        return row;
    }

    /** True when every instruction has issued and nothing is still in a station or buffer. */
    public boolean isFinished() {
        if (pipeline != null) return pipeline.isFinished();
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
        s.memory = memory.readBytes(0, memory.size());   // the raw bytes, for the Memory panel

        int end = Math.min(pc + QUEUE_LENGTH, program.size());
        for (int i = pc; i < end; i++) s.queue.add(program.get(i));

        try {
            s.predictor = branchUnit.table();
        } catch (UnsupportedOperationException notMergedYet) {
            // main still has the stub BranchUnit: remove this try once Person 4's branch is merged
        }

        s.events.addAll(events);
        s.events.addAll(loadStoreUnit.drainEvents());
        s.cdbTag = cdbTag;
        s.cdbValue = cdbValue;
        s.memory = memory.readBytes(0, config.memorySize);   // for the GUI's Memory panel (TA notes)
        return s;
    }
}
