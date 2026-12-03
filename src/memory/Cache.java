package memory;

import java.util.List;

/** Fully associative data cache: LRU, write-through, write-allocate. Owner: Person 3. */
public class Cache {
    public Cache(int cacheSize, int blockSize, ByteMemory memory) {
        // TODO Person 3
    }

    /** Returns true on a hit; on a miss it brings the block in. */
    public boolean access(int address, int cycle) {
        throw new UnsupportedOperationException("TODO Person 3");
    }

    public int hits() {
        throw new UnsupportedOperationException("TODO Person 3");
    }

    public int misses() {
        throw new UnsupportedOperationException("TODO Person 3");
    }

    /** Copies, for the snapshot. */
    public List<CacheLine> copyLines() {
        throw new UnsupportedOperationException("TODO Person 3");
    }
}
