package memory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import model.Config;
import model.Instruction;
import model.LoadStoreBuffer;
import model.LoadStoreBuffer.Phase;
import model.OpType;
import model.Register;
import model.RegisterFile;
import model.StationType;
import model.TimingRow;

/** Load and store buffers. Owner: Person 3.
 *  Signatures are a proposal: Persons 2 and 3 agree on them on Day 1.
 *
 * How the core calls it inside one cycle t (plan section 1.4):
 *   1. Write result:  writeFinishedStores(t); pick the CDB winner (may be one of
 *                     loadsReadyForCdb(t)); broadcast with onCdb(tag, value, t);
 *                     if a load won, set its row.write and call free(tag, t).
 *   2. Execute:       executeCycle(t); then, if a branch resolves in this cycle,
 *                     unblockAll() or flushBlocked() (see the note on those two methods).
 *   3. Issue:         hasFree(op, t), then issue(...).
 *
 * Life of a load/store:
 *   a. Address: once the base register is ready, and once every earlier load/store has
 *      started its own address calculation (program order; calculations may overlap).
 *      Takes the op's latency.
 *   b. Clash check: a load waits for every earlier unfinished store whose bytes overlap;
 *      a store waits for every earlier unfinished load or store whose bytes overlap.
 *      "Unfinished" = still holds its buffer (a load until it wrote on the CDB, a store
 *      until it wrote memory). An earlier access whose address is still unknown also
 *      makes it wait, since it might overlap.
 *   c. Cache access: one at a time, oldest ready first. Hit latency on a hit, hit latency
 *      + miss penalty on a miss; hit/miss is decided when the access starts. A store also
 *      needs its value first. If the access takes 0 cycles (hit latency 0), it happens in
 *      the last address cycle, which reproduces the lecture trace.
 *   d. Load: waits for the CDB. Store: writes memory in the write-result step of the next
 *      cycle, records that as its write cycle, and frees its buffer (no CDB).
 *
 *  DISCUSS (in-order mode, see Open questions in docs/PROJECT_PLAN.md)
 *  - Persons 2, 3, 6: when does a load or store count as started?
 *    Suggestion: when its address calculation starts.
 *  - Persons 2, 3: how do the buffers follow the in-order start rule? executeCycle has no way
 *    to know whether earlier instructions in the other stations have started.
 */
public class LoadStoreUnit {

    private final Config config;
    private final ByteMemory memory;
    private final Cache cache;
    private final List<LoadStoreBuffer> loadBuffers = new ArrayList<>();
    private final List<LoadStoreBuffer> storeBuffers = new ArrayList<>();
    private final List<String> events = new ArrayList<>();
    private long nextSeq = 0;
    private int cacheFreeFrom = 1;   // first cycle a new cache access may start
    private int currentCycle = 0;    // cycle of the last executeCycle call

    public LoadStoreUnit(Config config, ByteMemory memory, Cache cache) {
        this.config = config;
        this.memory = memory;
        this.cache = cache;
        memory.loadStartValues(config.startMemory);
        for (int i = 1; i <= config.stationSize.get(StationType.LOAD); i++) {
            loadBuffers.add(new LoadStoreBuffer("L" + i, StationType.LOAD));
        }
        for (int i = 1; i <= config.stationSize.get(StationType.STORE); i++) {
            storeBuffers.add(new LoadStoreBuffer("S" + i, StationType.STORE));
        }
        for (LoadStoreBuffer b : allBuffers()) b.clear(1);
    }

    // ==== Issue ========================================================================

    /** Is there a free buffer for this instruction? */
    public boolean hasFree(OpType op, int cycle) {
        return findFree(op, cycle) != null;
    }

    /**
     * Puts a load or store into a buffer and returns its tag (null if none is free).
     * Reads the base (and, for a store, the value) as a value or a tag; a load sets its
     * destination's Qi to the buffer's tag. Fills row.issue.
     */
    public String issue(Instruction instruction, RegisterFile registers, TimingRow row, boolean blocked, int cycle) {
        LoadStoreBuffer b = findFree(instruction.op, cycle);
        if (b == null) return null;

        b.busy = true;
        b.op = instruction.op;
        b.phase = Phase.WAIT_BASE;
        b.offset = instruction.imm;
        b.issueCycle = cycle;
        b.seq = nextSeq++;
        b.blocked = blocked;
        b.row = row;
        row.issue = cycle;

        Register base = registers.get(instruction.src1);       // base register
        if (base.qi == null) b.baseValue = base.value;
        else b.baseTag = base.qi;

        if (instruction.op.isStore()) {
            Register value = registers.get(instruction.src2);  // value register
            if (value.qi == null) b.storeValue = value.value;
            else b.storeTag = value.qi;
        } else if (!instruction.dest.equalsIgnoreCase("R0")) { // R0 never gets a Qi
            registers.get(instruction.dest).qi = b.tag;
        }

        events.add(b.tag + ": issued " + instruction.text + (blocked ? " (blocked by branch)" : ""));
        return b.tag;
    }

    private LoadStoreBuffer findFree(OpType op, int cycle) {
        List<LoadStoreBuffer> list;
        if (op.isLoad()) list = loadBuffers;
        else if (op.isStore()) list = storeBuffers;
        else throw new IllegalArgumentException(op + " is not a load or store");
        for (LoadStoreBuffer b : list) {
            if (!b.busy && b.freeFrom <= cycle) return b;
        }
        return null;
    }

    // ==== Write result step ============================================================

    /**
     * Grabs base registers and store values being broadcast. Blocked buffers take them
     * too; they just may not execute.
     */
    public void onCdb(String tag, double value, int cycle) {
        for (LoadStoreBuffer b : allBuffers()) {
            if (!b.busy) continue;
            if (tag.equals(b.baseTag)) {
                b.baseValue = value;
                b.baseTag = null;
                b.baseCycle = cycle;
            }
            if (tag.equals(b.storeTag)) {
                b.storeValue = value;
                b.storeTag = null;
                b.storeCycle = cycle;
            }
        }
    }

    /** Loads that finished and want the CDB (access ended before this cycle), oldest first. */
    public List<LoadStoreBuffer> loadsReadyForCdb(int cycle) {
        List<LoadStoreBuffer> out = new ArrayList<>();
        for (LoadStoreBuffer b : loadBuffers) {
            if (b.busy && b.phase == Phase.DONE && b.row.execEnd < cycle) out.add(b);
        }
        out.sort(Comparator.comparingLong(b -> b.seq));
        return out;
    }

    /** Frees a load buffer after it wrote (reusable from the next cycle). The core records row.write. */
    public void free(String tag, int cycle) {
        for (LoadStoreBuffer b : loadBuffers) {
            if (b.tag.equals(tag)) {
                b.clear(cycle + 1);
                return;
            }
        }
        throw new IllegalArgumentException("No load buffer " + tag);
    }

    /**
     * Finished stores write memory and free their buffer (no CDB): stores whose access
     * ended before this cycle write memory now (write-through; the cached copy is
     * refreshed) and record this cycle as their write cycle.
     */
    public void writeFinishedStores(int cycle) {
        for (LoadStoreBuffer b : sortedBySeq(storeBuffers)) {
            if (b.busy && b.phase == Phase.DONE && b.row.execEnd < cycle) {
                memory.write(b.address, b.op, b.storeValue);
                cache.refresh(b.address);
                b.row.write = cycle;
                events.add(b.tag + ": wrote " + b.storeValue + " to M[" + b.address + "]");
                b.clear(cycle + 1);
            }
        }
    }

    // ==== Execute step =================================================================

    /** Address calculation, clash check and cache access, for all buffers. */
    public void executeCycle(int cycle) {
        currentCycle = cycle;
        List<LoadStoreBuffer> busy = new ArrayList<>();
        for (LoadStoreBuffer b : allBuffers()) if (b.busy) busy.add(b);
        busy.sort(Comparator.comparingLong(b -> b.seq));

        addressStep(busy, cycle);
        continueAccess(busy, cycle);
        startOneAccess(busy, cycle);
    }

    /** a. Address calculation, started in program order. */
    private void addressStep(List<LoadStoreBuffer> busy, int cycle) {
        boolean allEarlierStarted = true;
        for (LoadStoreBuffer b : busy) {
            if (b.phase == Phase.WAIT_BASE && canAct(b, cycle)) {
                if (b.issueCycle >= cycle) {
                    waitFor(b, "just issued");
                } else if (b.baseTag != null) {
                    waitFor(b, "waiting for base from " + b.baseTag);
                } else if (b.baseCycle >= cycle) {
                    waitFor(b, "base arrived this cycle");
                } else if (!allEarlierStarted) {
                    waitFor(b, "earlier load/store has not started its address");
                } else {
                    b.phase = Phase.ADDRESS;
                    b.remaining = config.latency.get(b.op);
                    b.row.execStart = cycle;
                    b.waitReason = null;
                }
            }
            if (b.phase == Phase.ADDRESS) {
                b.remaining--;
                if (b.remaining == 0) computeAddress(b, cycle);
            }
            if (b.phase == Phase.WAIT_BASE) allEarlierStarted = false;
        }
    }

    private void computeAddress(LoadStoreBuffer b, int cycle) {
        b.address = (int) b.baseValue + b.offset;
        try {
            memory.checkAccess(b.address, b.op.accessBytes());
        } catch (MemoryAccessException e) {
            events.add("ERROR " + b.tag + ": " + e.getMessage());
            throw new MemoryAccessException(b.tag + " (" + b.row.instruction.text + "): " + e.getMessage());
        }
        b.addressDoneCycle = cycle;
        b.phase = Phase.WAIT_CLASH;
        events.add(b.tag + ": address = " + b.offset + " + " + (int) b.baseValue + " = " + b.address
                + " (block " + cache.blockNumber(b.address) + ", offset " + cache.offset(b.address) + ")");
    }

    /** Counts down the access already using the cache (at most one). */
    private void continueAccess(List<LoadStoreBuffer> busy, int cycle) {
        for (LoadStoreBuffer b : busy) {
            if (b.phase == Phase.ACCESS && b.remaining > 0) {
                b.remaining--;
                if (b.remaining == 0) finishAccess(b, cycle);
            }
        }
    }

    /** c. Lets the oldest ready buffer start its cache access, if the cache is free. */
    private void startOneAccess(List<LoadStoreBuffer> busy, int cycle) {
        for (LoadStoreBuffer b : busy) {
            if (b.phase != Phase.WAIT_CLASH || !canAct(b, cycle)) continue;

            String reason = accessBlocker(b, busy, cycle);
            if (reason != null) {
                waitFor(b, reason);
                continue;
            }
            b.waitReason = null;
            b.hit = cache.access(b.address, cycle);
            int time = accessTime(b.hit);
            cacheFreeFrom = cycle + Math.max(time, 1);
            events.add(b.tag + ": cache " + (b.hit ? "hit" : "miss") + " on block "
                    + cache.blockNumber(b.address) + " (address " + b.address + "), " + time + " cycle(s)");
            if (time == 0) {
                finishAccess(b, cycle);
            } else {
                b.phase = Phase.ACCESS;
                b.remaining = time - 1;    // this cycle is the first access cycle
                if (b.remaining == 0) finishAccess(b, cycle);
            }
            return;   // one cache access at a time
        }
    }

    /** Why b may not start its cache access in this cycle, or null if it may. */
    private String accessBlocker(LoadStoreBuffer b, List<LoadStoreBuffer> busy, int cycle) {
        int time = accessTime(cache.contains(b.address));
        if (time > 0 ? b.addressDoneCycle >= cycle : b.addressDoneCycle > cycle) {
            return "address just computed";
        }
        if (!b.isLoad()) {
            if (b.storeTag != null) return "waiting for value from " + b.storeTag;
            if (b.storeCycle >= cycle) return "value arrived this cycle";
        }
        for (LoadStoreBuffer e : busy) {
            if (e.seq >= b.seq) break;               // only earlier ones matter
            if (b.isLoad() && e.isLoad()) continue;  // two loads never clash
            if (e.address < 0) return "address of earlier " + e.tag + " unknown";
            if (overlaps(b.address, b.op.accessBytes(), e.address, e.op.accessBytes())) {
                return "clash with " + e.tag + " (bytes " + e.address + ".." + e.lastByte() + ")";
            }
        }
        if (cacheFreeFrom > cycle) return "cache busy";
        return null;
    }

    private void finishAccess(LoadStoreBuffer b, int cycle) {
        b.phase = Phase.DONE;
        b.row.execEnd = cycle;
        if (b.isLoad()) {
            b.result = memory.read(b.address, b.op);
            events.add(b.tag + ": read " + b.result + " from M[" + b.address + "], waits for CDB");
        } else {
            events.add(b.tag + ": access done, writes memory next cycle");
        }
    }

    private int accessTime(boolean hit) {
        return hit ? config.hitLatency : config.hitLatency + config.missPenalty;
    }

    /** True if byte ranges [a, a+aSize) and [b, b+bSize) share at least one byte. */
    public static boolean overlaps(int a, int aSize, int b, int bSize) {
        return a < b + bSize && b < a + aSize;
    }

    private boolean canAct(LoadStoreBuffer b, int cycle) {
        return !b.blocked && b.unblockedCycle < cycle;
    }

    /** Records why b waits; adds an event only when the reason changes, to keep the log short. */
    private void waitFor(LoadStoreBuffer b, String reason) {
        if (!reason.equals(b.waitReason)) events.add(b.tag + ": " + reason);
        b.waitReason = reason;
    }

    // ==== Branch support ===============================================================
    // OPEN QUESTION (to settle with Person 2): these take no cycle, as in the skeleton, so
    // they use the cycle of the last executeCycle() call. That is right only if the core
    // calls them in the execute step AFTER executeCycle(t). Otherwise pass the cycle in.

    /** Right guess: clears every blocked flag. Those buffers may act from the next cycle. */
    public void unblockAll() {
        for (LoadStoreBuffer b : allBuffers()) {
            if (b.busy && b.blocked) {
                b.blocked = false;
                b.unblockedCycle = currentCycle;
            }
        }
    }

    /**
     * Wrong guess: frees every blocked buffer (reusable from the next cycle) and marks its
     * timing row flushed. Blocked buffers never executed, so memory and cache need no undo.
     */
    public void flushBlocked() {
        for (LoadStoreBuffer b : allBuffers()) {
            if (b.busy && b.blocked) {
                b.row.flushed = true;
                events.add(b.tag + ": flushed");
                b.clear(currentCycle + 1);
            }
        }
    }

    // ==== Snapshots and helpers for the core ===========================================

    /** Copies, for the snapshot: load buffers first, then store buffers. */
    public List<LoadStoreBuffer> copyBuffers() {
        List<LoadStoreBuffer> out = new ArrayList<>();
        for (LoadStoreBuffer b : allBuffers()) out.add(b.copy());
        return out;
    }

    /** True while any buffer is in use (for the core's "finished" check). */
    public boolean anyBusy() {
        for (LoadStoreBuffer b : allBuffers()) if (b.busy) return true;
        return false;
    }

    /** Event messages since the last call, then cleared. */
    public List<String> drainEvents() {
        List<String> out = new ArrayList<>(events);
        events.clear();
        return out;
    }

    private List<LoadStoreBuffer> allBuffers() {
        List<LoadStoreBuffer> all = new ArrayList<>(loadBuffers);
        all.addAll(storeBuffers);
        return all;
    }

    private List<LoadStoreBuffer> sortedBySeq(List<LoadStoreBuffer> list) {
        List<LoadStoreBuffer> out = new ArrayList<>(list);
        out.sort(Comparator.comparingLong(b -> b.seq));
        return out;
    }
}
