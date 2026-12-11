package memory;

import java.util.ArrayList;
import java.util.List;

/**
 * Fully associative data cache: LRU, write-through, write-allocate. Owner: Person 3.
 *
 * Address split, by bits: address = [ tag | offset ]. The lowest offsetBits bits are the
 * offset (offsetBits = log2(blockSize), 4 for 16-byte blocks) and the rest is the tag, which
 * is the block number. Fully associative, so there is no index field.
 * Example with 16-byte blocks: 44 = 10|1100 -> tag 2, offset 12 (block 2 = bytes 32..47).
 *
 * Values may start at any address, so one access can cover two blocks, e.g. a double at
 * 12 uses bytes 12..19 = blocks 0 and 1. Such an access is a hit only if every block it
 * touches is in the cache; otherwise it is ONE miss that brings in all the missing blocks
 * together (one miss penalty). It counts as one hit or one miss.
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
    private final int offsetBits;     // log2(blockSize)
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
        this.offsetBits = Integer.numberOfTrailingZeros(blockSize);
        this.memory = memory;
        this.lines = new CacheLine[cacheSize / blockSize];
        for (int i = 0; i < lines.length; i++) lines[i] = new CacheLine(blockSize);
    }

    /** The tag: every bit above the offset bits. */
    public int blockNumber(int address) { return address >>> offsetBits; }
    /** The lowest offsetBits bits. */
    public int offset(int address) { return address & (blockSize - 1); }
    public int offsetBits() { return offsetBits; }
    public int lineCount() { return lines.length; }
    public int hits() { return hits; }
    public int misses() { return misses; }

    /** True if the block holding this address is in the cache. Does not count or touch LRU. */
    public boolean contains(int address) {
        return find(blockNumber(address)) != null;
    }

    /** True if every block touched by bytes [address, address+size) is in the cache. Does not count or touch LRU. */
    public boolean contains(int address, int size) {
        for (int block = firstBlock(address); block <= lastBlock(address, size); block++) {
            if (find(block) == null) return false;
        }
        return true;
    }

    /** First and last block touched by bytes [address, address+size). */
    public int firstBlock(int address) { return blockNumber(address); }
    public int lastBlock(int address, int size) { return blockNumber(address + size - 1); }

    /**
     * Returns true on a hit (every block of [address, address+size) is present); on a miss
     * it brings in every missing block. Called when an access starts in `cycle`: counts one
     * hit or one miss and updates LRU for every block touched. Used for loads and stores
     * (write-allocate).
     */
    public boolean access(int address, int size, int cycle) {
        int first = firstBlock(address);
        int last = lastBlock(address, size);
        boolean hit = true;
        for (int block = first; block <= last; block++) {
            if (find(block) == null) hit = false;
        }
        if (hit) hits++;
        else misses++;
        for (int block = first; block <= last; block++) {
            CacheLine line = find(block);
            if (line == null) {
                line = victim();
                line.valid = true;
                line.blockNumber = block;
                line.data = memory.readBytes(block << offsetBits, blockSize);
            }
            line.lastUsed = cycle;
        }
        return hit;
    }

    /** After a store wrote memory (write-through), update the cached copy of every block it touched. */
    public void refresh(int address, int size) {
        for (int block = firstBlock(address); block <= lastBlock(address, size); block++) {
            CacheLine line = find(block);
            if (line != null) line.data = memory.readBytes(block << offsetBits, blockSize);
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
