package memory;

/**
 * One cache line. Owner: Person 3.
 * Fully associative: the tag is the whole block number, and any line can hold any block.
 */
public class CacheLine {
    public boolean valid;
    public int blockNumber = -1;     // the tag: the address bits above the offset
    public int lastUsed = -1;        // cycle, for LRU
    public byte[] data;              // copy of the block, for display

    public CacheLine() {
        data = new byte[0];
    }

    public CacheLine(int blockSize) {
        data = new byte[blockSize];
    }

    public CacheLine copy() {
        CacheLine c = new CacheLine();
        c.valid = valid;
        c.blockNumber = blockNumber;
        c.lastUsed = lastUsed;
        c.data = data == null ? null : data.clone();
        return c;
    }
}
