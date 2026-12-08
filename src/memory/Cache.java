package memory;

import java.util.ArrayList;
import java.util.List;

/**
 * Fully associative data cache: LRU, write-through, write-allocate. Owner: Person 3.
 *
 * Address split:  block number = address / blockSize,  offset = address % blockSize.
 * Example with 16-byte blocks: address 100 -> block 6 (bytes 96..111), offset 4.
 *
 * The cache starts empty. Number of lines = cacheSize / blockSize.
 * - Hit or miss is decided, and the cache updated, when an access starts (see access()).
 * - Miss: the block is copied in from memory into an empty line, or else into the
 *   least recently used line.
 * - Write-allocate: a store miss also brings the block in.
 * - Write-through: a store always writes memory; refresh() then updates the cached copy.
 */
public class Cache {
    private final int blockSize;
    private final CacheLine[] lines;
    private final ByteMemory memory;
    private int hits;
    private int misses;

    public Cache(int cacheSize, int blockSize, ByteMemory memory) {
        if (blockSize <= 0 || Integer.bitCount(blockSize) != 1) {
            throw new IllegalArgumentException("Block size must be a power of 2");
        }
        if (cacheSize < blockSize || cacheSize % blockSize != 0) {
            throw new IllegalArgumentException("Cache size must be a multiple of block size");
        }
        this.blockSize = blockSize;
        this.memory = memory;
        this.lines = new CacheLine[cacheSize / blockSize];
        for (int i = 0; i < lines.length; i++) lines[i] = new CacheLine(blockSize);
    }

    public int blockNumber(int address) { return address / blockSize; }
    public int offset(int address) { return address % blockSize; }
    public int blockSize() { return blockSize; }
    public int lineCount() { return lines.length; }
    public int hits() { return hits; }
    public int misses() { return misses; }

    /** True if the block holding this address is in the cache. Does not count or touch LRU. */
    public boolean contains(int address) {
        return find(blockNumber(address)) != null;
    }

    /**
     * Returns true on a hit; on a miss it brings the block in.
     * Called when an access starts in `cycle`: counts the hit/miss and updates LRU.
     * Used for both loads and stores (write-allocate).
     */
    public boolean access(int address, int cycle) {
        int block = blockNumber(address);
        CacheLine line = find(block);
        if (line != null) {
            hits++;
            line.lastUsed = cycle;
            return true;
        }
        misses++;
        line = victim();
        line.valid = true;
        line.blockNumber = block;
        line.lastUsed = cycle;
        line.data = memory.readBytes(block * blockSize, blockSize);
        return false;
    }

    /** After a store wrote memory (write-through), update the cached copy if the block is present. */
    public void refresh(int address) {
        CacheLine line = find(blockNumber(address));
        if (line != null) {
            line.data = memory.readBytes(line.blockNumber * blockSize, blockSize);
        }
    }

    /** Copies, for the snapshot. */
    public List<CacheLine> copyLines() {
        List<CacheLine> out = new ArrayList<>();
        for (CacheLine l : lines) out.add(l.copy());
        return out;
    }

    private CacheLine find(int block) {
        for (CacheLine l : lines) {
            if (l.valid && l.blockNumber == block) return l;
        }
        return null;
    }

    /** The first empty line, otherwise the least recently used one. */
    private CacheLine victim() {
        CacheLine lru = null;
        for (CacheLine l : lines) {
            if (!l.valid) return l;
            if (lru == null || l.lastUsed < lru.lastUsed) lru = l;
        }
        return lru;
    }
}
