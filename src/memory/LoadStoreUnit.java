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
 *   3. Issue:         if canIssue(...) returns null, issue(...); otherwise issue stalls
 *                     and nothing behind this instruction issues either (FIFO).
 *
 * Rules (lectures L11-12 slides 17-23, L13 slides 26-34, Quiz 3):
 *   Issue   A load/store issues only when (1) a buffer of its kind is free, (2) its base
 *           register is ready (load buffers have no Qj, as in the lecture), and (3) no earlier
 *           unfinished load/store clashes with it. The address (offset + base) is computed at
 *           issue and shown in the buffer straight away. A store's VALUE may still be pending
 *           (V/Q fields), as in the lecture.
 *   Clash   A load clashes with an earlier store, a store with an earlier load or store, when
 *           their byte ranges overlap. "Unfinished" lasts up to and including the earlier
 *           access's write cycle, so the stalled instruction issues the cycle after
 *           (Quiz 3 V2: L.D writes at 10, the clashing S.D issues at 11).
 *   Execute Starts the cycle after issue (never while blocked by a branch) and takes the op's
 *           latency; then the cache access takes the hit latency, plus the miss penalty on a
 *           miss. Hit or miss is decided, and the cache updated, when the access starts. A
 *           0-cycle access (hit latency 0 on a hit) happens in the last latency cycle.
 *   Cache   Hit-under-miss: at most one miss and one hit in progress at a time; a hit may run
 *           while a miss is being served, a second miss waits. An access to the block that
 *           the current miss is still bringing in waits for that miss to finish. When several
 *           buffers are ready, the oldest goes first. A store also needs its value first.
 *   Finish  A load writes on the CDB like any result. A store writes memory in the
 *           write-result step of the next cycle, records that as its write cycle, and frees
 *           its buffer (no CDB).
 *
 *  DISCUSS (in-order mode, see Open questions in docs/PROJECT_PLAN.md)
 *  - Decided (Person 3): a load or store counts as started when its execution starts
 *    (the first cycle of its latency).
 *  - Persons 2, 3: how do the buffers follow the in-order start rule? executeCycle has no way
 *    to know whether earlier instructions in the other stations have started.
 */
public class LoadStoreUnit {

    /** An access that just finished but still counts as "unfinished" in its write cycle. */
    private static final class Retiring {
        final String tag;
        final boolean isLoad;
        final int address;
        final int bytes;
        final int writeCycle;

        Retiring(LoadStoreBuffer b, int writeCycle) {
            this.tag = b.tag;
            this.isLoad = b.isLoad();
            this.address = b.address;
            this.bytes = b.op.accessBytes();
            this.writeCycle = writeCycle;
        }
    }

    private final Config config;
    private final ByteMemory memory;
    private final Cache cache;
    private final List<LoadStoreBuffer> loadBuffers = new ArrayList<>();
    private final List<LoadStoreBuffer> storeBuffers = new ArrayList<>();
    private final List<Retiring> retiring = new ArrayList<>();
    private final List<String> events = new ArrayList<>();
    private long nextSeq = 0;
    private int missBusyUntil = 0;   // last cycle of the miss in progress (0 = none)
    private int missBlock = -1;      // block that miss is bringing in
    private int hitBusyUntil = 0;    // last cycle of the hit in progress (0 = none)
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
     * Can this load/store issue in this cycle? Returns null if yes, otherwise the reason it
     * must wait (no free buffer, base register not ready, or an address clash). While it
     * returns a reason, the core stalls issue. Throws MemoryAccessException if the address
     * is unaligned or outside memory.
     */
    public String canIssue(Instruction instruction, RegisterFile registers, int cycle) {
        OpType op = instruction.op;
        if (findFree(op, cycle) == null) {
            return "no free " + (op.isLoad() ? "load" : "store") + " buffer";
        }
        Register base = registers.get(instruction.src1);
        if (base.qi != null) {
            return "base " + instruction.src1 + " not ready (waits for " + base.qi + ")";
        }
        int address = addressOf(instruction, base);
        return clashWith(op.isLoad(), address, op.accessBytes(), cycle);
    }

    /**
     * Puts a load or store into a buffer and returns its tag, or null if canIssue says it
     * may not issue. Computes the address; a store reads its value as a value or a tag;
     * a load sets its destination's Qi to the buffer's tag. Fills row.issue.
     */
    public String issue(Instruction instruction, RegisterFile registers, TimingRow row, boolean blocked, int cycle) {
        if (canIssue(instruction, registers, cycle) != null) return null;
        LoadStoreBuffer b = findFree(instruction.op, cycle);
        Register base = registers.get(instruction.src1);

        b.busy = true;
        b.op = instruction.op;
        b.phase = Phase.WAITING;
        b.baseValue = base.value;
        b.offset = instruction.imm;
        b.address = addressOf(instruction, base);
        b.issueCycle = cycle;
        b.seq = nextSeq++;
        b.blocked = blocked;
        b.row = row;
        row.issue = cycle;

        if (instruction.op.isStore()) {
            Register value = registers.get(instruction.src2);  // value register
            if (value.qi == null) b.storeValue = value.value;
            else b.storeTag = value.qi;
        } else if (!instruction.dest.equalsIgnoreCase("R0")) { // R0 never gets a Qi
            registers.get(instruction.dest).qi = b.tag;
        }

        events.add(b.tag + ": issued " + instruction.text + ", address = " + b.offset + " + "
                + (int) b.baseValue + " = " + b.address + " (block " + cache.blockNumber(b.address)
                + ", offset " + cache.offset(b.address) + ")" + (blocked ? ", blocked by branch" : ""));
        return b.tag;
    }

    private int addressOf(Instruction instruction, Register base) {
        int address = (int) base.value + instruction.imm;
        try {
            memory.checkAccess(address, instruction.op.accessBytes());
        } catch (MemoryAccessException e) {
            events.add("ERROR " + instruction.text + ": " + e.getMessage());
            throw new MemoryAccessException(instruction.text + ": " + e.getMessage());
        }
        return address;
    }

    /** The earlier unfinished access that clashes with [address, address+bytes), or null. */
    private String clashWith(boolean isLoad, int address, int bytes, int cycle) {
        for (LoadStoreBuffer e : allBuffers()) {
            if (!e.busy || (isLoad && e.isLoad())) continue;   // two loads never clash
            if (overlaps(address, bytes, e.address, e.op.accessBytes())) {
                return "address clash with " + e.tag + " (M[" + e.address + ".." + e.lastByte() + "])";
            }
        }
        retiring.removeIf(r -> r.writeCycle < cycle);
        for (Retiring r : retiring) {
            if (isLoad && r.isLoad) continue;
            if (overlaps(address, bytes, r.address, r.bytes)) {
                return "address clash with " + r.tag + " (writes back this cycle)";
            }
        }
        return null;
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

    /** Grabs store values being broadcast. Blocked buffers take them too. */
    public void onCdb(String tag, double value, int cycle) {
        for (LoadStoreBuffer b : storeBuffers) {
            if (b.busy && tag.equals(b.storeTag)) {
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
                retiring.add(new Retiring(b, cycle));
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
                retiring.add(new Retiring(b, cycle));
                b.clear(cycle + 1);
            }
        }
    }

    // ==== Execute step =================================================================

    /** Latency countdown and cache access, for all buffers. */
    public void executeCycle(int cycle) {
        currentCycle = cycle;
        List<LoadStoreBuffer> busy = new ArrayList<>();
        for (LoadStoreBuffer b : allBuffers()) if (b.busy) busy.add(b);
        busy.sort(Comparator.comparingLong(b -> b.seq));

        for (LoadStoreBuffer b : busy) countLatency(b, cycle);
        for (LoadStoreBuffer b : busy) continueAccess(b, cycle);
        for (LoadStoreBuffer b : busy) tryStartAccess(b, cycle);   // oldest first
    }

    private void countLatency(LoadStoreBuffer b, int cycle) {
        if (b.phase == Phase.WAITING && canAct(b, cycle) && b.issueCycle < cycle) {
            b.phase = Phase.EXECUTE;
            b.remaining = config.latency.get(b.op);
            b.row.execStart = cycle;
            b.waitReason = null;
        }
        if (b.phase == Phase.EXECUTE) {
            b.remaining--;
            if (b.remaining == 0) {
                b.phase = Phase.WAIT_CACHE;
                b.execDoneCycle = cycle;
            }
        }
    }

    private void continueAccess(LoadStoreBuffer b, int cycle) {
        if (b.phase == Phase.ACCESS && b.remaining > 0) {
            b.remaining--;
            if (b.remaining == 0) finishAccess(b, cycle);
        }
    }

    private void tryStartAccess(LoadStoreBuffer b, int cycle) {
        if (b.phase != Phase.WAIT_CACHE || !canAct(b, cycle)) return;
        String reason = accessBlocker(b, cycle);
        if (reason != null) {
            waitFor(b, reason);
            return;
        }
        b.waitReason = null;
        b.hit = cache.access(b.address, cycle);
        int time = accessTime(b.hit);
        int lastCycle = cycle + Math.max(time, 1) - 1;
        if (b.hit) {
            hitBusyUntil = lastCycle;
        } else {
            missBusyUntil = lastCycle;
            missBlock = cache.blockNumber(b.address);
        }
        events.add(b.tag + ": cache " + (b.hit ? "hit" : "miss") + " on block "
                + cache.blockNumber(b.address) + " (address " + b.address + "), " + time + " cycle(s)");
        if (time == 0) {
            finishAccess(b, cycle);
        } else {
            b.phase = Phase.ACCESS;
            b.remaining = time - 1;    // this cycle is the first access cycle
            if (b.remaining == 0) finishAccess(b, cycle);
        }
    }

    /** Why b may not start its cache access in this cycle, or null if it may. */
    private String accessBlocker(LoadStoreBuffer b, int cycle) {
        if (!b.isLoad()) {
            if (b.storeTag != null) return "waiting for value from " + b.storeTag;
            if (b.storeCycle >= cycle) return "value arrived this cycle";
        }
        int block = cache.blockNumber(b.address);
        if (missBusyUntil >= cycle && block == missBlock) {
            return "block " + block + " is still being brought in by a miss";
        }
        boolean hit = cache.contains(b.address);
        int time = accessTime(hit);
        if (time > 0 ? b.execDoneCycle >= cycle : b.execDoneCycle > cycle) {
            return "latency just finished";
        }
        if (hit && hitBusyUntil >= cycle) return "cache busy with another hit";
        if (!hit && missBusyUntil >= cycle) return "cache busy with another miss";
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
     * timing row flushed. Blocked buffers never executed, so memory and cache need no undo,
     * and a flushed access no longer counts for address clashes.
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
