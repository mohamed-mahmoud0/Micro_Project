package model;

/** Load or store buffer. Owner: shared (Person 2 keeps it, Person 3 uses it). */
public class LoadStoreBuffer {
    /** Starting point only: Person 3 may change the phases. */
    public enum Phase { WAIT_BASE, ADDRESS, WAIT_CLASH, ACCESS, DONE }

    public String tag;               // L1, S1, ...
    public StationType type;         // LOAD or STORE
    public boolean busy;
    public OpType op;
    public double baseValue;
    public String baseTag;           // null = base ready
    public int baseCycle;            // cycle the base arrived
    public int offset;
    public int address = -1;         // -1 = not computed yet
    public double storeValue;
    public String storeTag;          // null = value ready
    public int storeCycle;           // cycle the store value arrived
    public Phase phase;
    public int remaining;
    public boolean blocked;
    public boolean hit;
    public double result;
    public TimingRow row;
    public int freeFrom;

    public LoadStoreBuffer copy() {
        throw new UnsupportedOperationException("TODO Person 2");
    }
}
