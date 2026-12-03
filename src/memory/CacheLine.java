package memory;

/** One cache line. Owner: Person 3. */
public class CacheLine {
    public boolean valid;
    public int blockNumber;
    public int lastUsed;             // cycle, for LRU
    public byte[] data;              // copy of the block, for display

    public CacheLine copy() {
        throw new UnsupportedOperationException("TODO Person 3");
    }
}
