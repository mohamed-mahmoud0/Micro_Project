package model;

/** Load or store buffer. Owner: shared (Person 2 keeps it, Person 3 uses it).
 *  Person 3 added: phase FREE, seq, issueCycle, addressDoneCycle, unblockedCycle, waitReason,
 *  copy(), clear(), isLoad(), lastByte(). Only the memory module changes these objects. */
public class LoadStoreBuffer {
    /** Where the buffer is in its life. */
    public enum Phase {
        FREE,        // not in use
        WAIT_BASE,   // issued; waiting for the base register and/or its turn to compute the address
        ADDRESS,     // computing offset + base (takes the op's latency)
        WAIT_CLASH,  // address known; waiting for a clash to clear, the cache, or (store) its value
        ACCESS,      // using the cache (hit latency, + miss penalty on a miss)
        DONE         // access finished: a load waits for the CDB, a store waits to write memory
    }

    public String tag;               // L1, S1, ...
    public StationType type;         // LOAD or STORE
    public boolean busy;
    public OpType op;
    public double baseValue;
    public String baseTag;           // null = base ready
    public int baseCycle;            // cycle the base arrived (0 = read from the register at issue)
    public int offset;
    public int address = -1;         // -1 = not computed yet
    public double storeValue;
    public String storeTag;          // null = value ready
    public int storeCycle;           // cycle the store value arrived (0 = read at issue)
    public Phase phase = Phase.FREE;
    public int remaining;
    public boolean blocked;
    public boolean hit;              // meaningful once the access has started
    public double result;
    public TimingRow row;
    public int freeFrom;

    // ---- added by Person 3 ----
    public long seq = -1;            // program order among loads/stores (lower = older)
    public int issueCycle;
    public int addressDoneCycle;     // last cycle of the address calculation (0 = not yet)
    public int unblockedCycle;       // cycle the branch unblocked it; it may act from the next one
    public String waitReason;        // why it waits this cycle, for the GUI / event log

    public LoadStoreBuffer() {
    }

    public LoadStoreBuffer(String tag, StationType type) {
        this.tag = tag;
        this.type = type;
    }

    public boolean isLoad() { return type == StationType.LOAD; }

    /** Last byte accessed (inclusive). Only valid once the address is known. */
    public int lastByte() { return address + op.accessBytes() - 1; }

    /** Empties the buffer; it may take a new instruction from cycle freeFromCycle. */
    public void clear(int freeFromCycle) {
        busy = false;
        op = null;
        baseValue = 0;
        baseTag = null;
        baseCycle = 0;
        offset = 0;
        address = -1;
        storeValue = 0;
        storeTag = null;
        storeCycle = 0;
        phase = Phase.FREE;
        remaining = 0;
        blocked = false;
        hit = false;
        result = 0;
        row = null;
        seq = -1;
        issueCycle = 0;
        addressDoneCycle = 0;
        unblockedCycle = 0;
        waitReason = null;
        freeFrom = freeFromCycle;
    }

    public LoadStoreBuffer copy() {
        LoadStoreBuffer b = new LoadStoreBuffer(tag, type);
        b.busy = busy;
        b.op = op;
        b.baseValue = baseValue;
        b.baseTag = baseTag;
        b.baseCycle = baseCycle;
        b.offset = offset;
        b.address = address;
        b.storeValue = storeValue;
        b.storeTag = storeTag;
        b.storeCycle = storeCycle;
        b.phase = phase;
        b.remaining = remaining;
        b.blocked = blocked;
        b.hit = hit;
        b.result = result;
        b.row = row == null ? null : row.copy();
        b.freeFrom = freeFrom;
        b.seq = seq;
        b.issueCycle = issueCycle;
        b.addressDoneCycle = addressDoneCycle;
        b.unblockedCycle = unblockedCycle;
        b.waitReason = waitReason;
        return b;
    }
}
