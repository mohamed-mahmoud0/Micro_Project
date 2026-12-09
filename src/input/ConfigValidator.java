package input;

import java.util.ArrayList;
import java.util.List;
import model.Config;
import model.OpType;
import model.StationType;

/** Checks the user's settings. Owner: Person 1. */
public class ConfigValidator {

    /** Returns the problems found; an empty list means the settings are fine. */
    public List<String> check(Config config) {
        List<String> problems = new ArrayList<>();

        // Every instruction needs a latency of at least 1 cycle, except loads and stores:
        // they also take the cache time, so 0 is allowed (0 = cache time only, as in the lectures)
        OpType[] allOps = OpType.values();               // all 20 instructions
        for (int i = 0; i < allOps.length; i++) {
            OpType op = allOps[i];
            Integer lat = config.latency.get(op);
            boolean memoryOp = op.isLoad() || op.isStore();
            int min = memoryOp ? 0 : 1;
            if (lat == null || lat < min) {
                problems.add("latency of " + op.name().replace('_', '.') + " must be at least " + min);
            }
        }

        // Every station type needs at least 1 station
        StationType[] allTypes = StationType.values();   // all 5 station types
        for (int i = 0; i < allTypes.length; i++) {
            StationType type = allTypes[i];
            Integer size = config.stationSize.get(type);
            if (size == null || size < 1) {
                problems.add("number of " + type + " stations must be at least 1");
            }
        }

        // Cache timing: a hit takes at least 1 cycle; the miss penalty may be 0
        // (for cache time only, set the load/store latency to 0 instead)
        if (config.hitLatency < 1) {
            problems.add("cache hit latency must be at least 1");
        }
        if (config.missPenalty < 0) {
            problems.add("cache miss penalty cannot be negative");
        }

        // Block size: a power of 2, and big enough for one double (8 bytes)
        if (!isPowerOfTwo(config.blockSize)) {
            problems.add("block size must be a power of 2 (8, 16, 32, ...)");
        } else if (config.blockSize < 8) {
            problems.add("block size must be at least 8 bytes (the size of one double)");
        }

        // Cache size: whole number of blocks
        if (config.cacheSize < config.blockSize) {
            problems.add("cache size must be at least the block size");
        } else if (config.blockSize > 0 && config.cacheSize % config.blockSize != 0) {
            problems.add("cache size must be a multiple of the block size");
        }

        // The cache can't be bigger than the memory
        if (config.cacheSize > config.memorySize) {
            problems.add("cache size cannot be bigger than the memory size");
        }

        return problems;
    }

    /** True for 1, 2, 4, 8, 16, ...: keep halving while even; a power of 2 ends at exactly 1. */
    private boolean isPowerOfTwo(int n) {
        if (n < 1) {
            return false;
        }
        while (n % 2 == 0) {
            n = n / 2;
        }
        return n == 1;
    }
}