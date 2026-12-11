package memory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import model.Config;
import model.Instruction;
import model.LoadStoreBuffer;
import model.OpType;
import model.Register;
import model.RegisterFile;
import model.StationType;
import model.TimingRow;

/**
 * Standalone checks for the memory module (no JUnit, plain Java). Owner: Person 3.
 * NOTE: needs the model stubs filled in first (OpType helpers, RegisterFile.get,
 * TimingRow.copy, Config.defaults; Persons 1 and 2). Until then every test reports
 * "TODO Person N".
 * Run:  javac --release 17 -d out $(find src tests test -name "*.java")
 *       java -cp out memory.MemoryModuleTest
 *
 * The timing tests use a tiny fake core (Driver) that follows the cycle order of plan
 * section 1.4: write result, then execute, then issue (stalling while canIssue gives a
 * reason). Every expected number below was worked out by hand from those rules.
 */
public class MemoryModuleTest {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        run("memory: typed read/write round trip", MemoryModuleTest::memoryRoundTrip);
        run("memory: little-endian byte layout", MemoryModuleTest::littleEndian);
        run("memory: any start address works, outside memory is an error", MemoryModuleTest::memoryErrors);
        run("cache: address split", MemoryModuleTest::addressSplit);
        run("cache: 0, 8, 16, 0 = miss, hit, miss, hit", MemoryModuleTest::cacheHitMiss);
        run("cache: LRU eviction with 2 lines", MemoryModuleTest::lruEviction);
        run("cache: write-through + write-allocate", MemoryModuleTest::writePolicy);
        run("cache: bad sizes rejected", MemoryModuleTest::badCacheSizes);
        run("cache: access across two blocks = one hit or one miss", MemoryModuleTest::twoBlockAccess);
        run("overlap: byte ranges", MemoryModuleTest::overlapRanges);
        run("memory: default start values (bytes 0..79)", MemoryModuleTest::defaultMemory);
        run("memory: store 6.00 over 3.00 at 16..23 changes the bytes", MemoryModuleTest::storeChangesBytes);
        run("memory: list of stored values and where they are", MemoryModuleTest::valueLocations);
        run("timing: lecture L.D pair (latency 0, hit 2, penalty 0)", MemoryModuleTest::lectureLoads);
        run("timing: latency + hit (+ penalty) with default settings", MemoryModuleTest::latencyPlusCache);
        run("timing: miss, then same block while it is fetched", MemoryModuleTest::missThenHit);
        run("ports: two misses at once, a third access waits", MemoryModuleTest::twoPorts);
        run("settings: load/store latency 0 ok, hit latency 0 rejected", MemoryModuleTest::latencyLimits);
        run("quiz 3 V2: S.D clashing with L.D issues at 11", MemoryModuleTest::quiz3v2);
        run("clash: store -> load same address (RAW)", MemoryModuleTest::storeThenLoad);
        run("clash: load -> store same address (WAR)", MemoryModuleTest::loadThenStore);
        run("clash: store -> store same address (WAW)", MemoryModuleTest::storeThenStore);
        run("clash: stalls everything behind it (FIFO)", MemoryModuleTest::clashStallsQueue);
        run("clash: L.D 96 stalls behind SW 100 (overlap)", MemoryModuleTest::overlapWaits);
        run("clash: L.D 88 does not stall behind SW 100", MemoryModuleTest::noOverlapNoWait);
        run("issue: waits until the base register is ready", MemoryModuleTest::baseNotReady);
        run("issue: no free buffer", MemoryModuleTest::noFreeBuffer);
        run("structural: buffer reusable the cycle after it frees", MemoryModuleTest::bufferReuse);
        run("branch: blocked buffer waits, unblock acts next cycle", MemoryModuleTest::blockedThenUnblocked);
        run("branch: flush frees blocked buffers", MemoryModuleTest::flush);
        run("timing: L.D at 12 crosses two blocks, one miss penalty", MemoryModuleTest::crossBlockTiming);
        run("error: address outside memory at issue", MemoryModuleTest::outsideAtIssue);
        run("snapshot copies are independent", MemoryModuleTest::copiesIndependent);

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ==== Memory =======================================================================

    static void memoryRoundTrip() {
        ByteMemory m = new ByteMemory(1024);
        m.writeDouble(0, 1.5);
        m.writeLong(8, 123456789012L);
        m.writeInt(16, -7);
        m.writeFloat(20, 2.25f);
        check("double", 1.5, m.readDouble(0));
        check("long", 123456789012.0, (double) m.readLong(8));
        check("int", -7, m.readInt(16));
        check("float", 2.25, m.readFloat(20));
        // op-based helpers used by loads/stores
        m.write(24, OpType.SW, 42.9);              // SW stores (int) 42.9 = 42
        check("LW after SW", 42.0, m.read(24, OpType.LW));
        m.write(32, OpType.S_D, 3.75);
        check("L.D after S.D", 3.75, m.read(32, OpType.L_D));
    }

    static void littleEndian() {
        ByteMemory m = new ByteMemory(1024);
        m.writeInt(100, 258);   // 258 = 1*256 + 2
        check("byte 100", 2, m.readByte(100));
        check("byte 101", 1, m.readByte(101));
        check("byte 102", 0, m.readByte(102));
        check("byte 103", 0, m.readByte(103));
    }

    static void memoryErrors() {
        ByteMemory m = new ByteMemory(1024);
        m.writeDouble(4, 2.5);          // not a multiple of 8: fine
        check("double at 4", 2.5, m.readDouble(4));
        m.writeInt(2, 77);
        check("word at 2", 77, m.readInt(2));
        expectThrows("past end", () -> m.readDouble(1024));
        expectThrows("last 8 bytes cross the end", () -> m.readDouble(1020));
        expectThrows("negative", () -> m.readInt(-4));
    }

    /** Project clarification 4.1: 4, 2, 3, 6, 5, 10, 7, 8, 9, 9 as doubles in bytes 0..79. */
    static void defaultMemory() {
        Driver d = new Driver(Config.defaults());
        double[] want = {4, 2, 3, 6, 5, 10, 7, 8, 9, 9};
        for (int i = 0; i < want.length; i++) check("M[" + i * 8 + "]", want[i], d.memory.readDouble(i * 8));
        check("bytes 0..7 = 4.00", true, sameBytes(d.memory.readBytes(0, 8), 4.0));
        check("byte 80 untouched", 0, d.memory.readByte(80));
    }

    /** Clarification 4 example: a store changes 16..23 from 3.00 to 6.00; all 8 bytes follow. */
    static void storeChangesBytes() {
        Driver d = new Driver(cacheOnly());
        check("3.00 before", true, sameBytes(d.memory.readBytes(16, 8), 3.0));
        d.regs.get("F2").value = 6.0;
        d.add(store(OpType.S_D, "F2", 16, "R0"));
        d.run(40);
        check("6.00 after", true, sameBytes(d.memory.readBytes(16, 8), 6.0));
        check("reads back", 6.0, d.memory.readDouble(16));
    }

    /** The Memory panel lists only stored values; a store over parts of two values replaces both. */
    static void valueLocations() {
        ByteMemory m = new ByteMemory(1024);
        Config cfg = Config.defaults();
        m.loadStartValues(cfg.startMemory);
        check("10 starting values", 10, m.valueLocations().size());
        check("at 16 a double", OpType.S_D, m.valueLocations().get(16));
        m.write(12, OpType.S_D, 1.5);                 // bytes 12..19 cut into 8..15 and 16..23
        java.util.Map<Integer, OpType> v = m.valueLocations();
        check("8 dropped", false, v.containsKey(8));
        check("16 dropped", false, v.containsKey(16));
        check("12 added", OpType.S_D, v.get(12));
        check("9 values now", 9, v.size());
        m.write(40, OpType.SW, 7);                    // int over the first half of 40..47
        check("40 is now an int", OpType.SW, m.valueLocations().get(40));
        check("1.5 reads back at 12", 1.5, m.readDouble(12));
    }

    // ==== Cache ========================================================================

    static void addressSplit() {
        Cache c = new Cache(256, 16, new ByteMemory(1024));
        check("block of 100", 6, c.blockNumber(100));
        check("offset of 100", 4, c.offset(100));
        check("lines", 16, c.lineCount());
        check("offset bits", 4, c.offsetBits());
        check("tag of 44 = 10|1100", 2, c.blockNumber(44));
        check("offset of 44", 12, c.offset(44));
    }

    static void cacheHitMiss() {
        Cache c = new Cache(256, 16, new ByteMemory(1024));
        check("0 miss", false, c.access(0, 8, 1));
        check("8 hit", true, c.access(8, 8, 2));
        check("16 miss", false, c.access(16, 8, 3));
        check("0 hit", true, c.access(0, 8, 4));
        check("hits", 2, c.hits());
        check("misses", 2, c.misses());
    }

    static void lruEviction() {
        Cache c = new Cache(32, 16, new ByteMemory(1024));   // 2 lines
        check("0 miss", false, c.access(0, 8, 1));
        check("16 miss", false, c.access(16, 8, 2));
        check("0 hit", true, c.access(0, 8, 3));            // block 1 is now LRU
        check("32 miss, evicts block 1", false, c.access(32, 8, 4));
        check("16 miss (was evicted)", false, c.access(16, 8, 5)); // evicts block 0 (used at 3)
        check("32 still there", true, c.access(32, 8, 6));
        check("0 was evicted", false, c.access(0, 8, 7));
    }

    static void writePolicy() {
        ByteMemory m = new ByteMemory(1024);
        m.writeDouble(64, 1.0);
        Cache c = new Cache(256, 16, m);
        check("store miss allocates", false, c.access(64, 8, 1));
        check("block now present", true, c.contains(64));
        m.writeDouble(64, 9.0);       // write-through: memory updated
        c.refresh(64, 8);              // cached copy follows
        CacheLine line = null;
        for (CacheLine l : c.copyLines()) if (l.valid && l.blockNumber == 4) line = l;
        check("cached bytes updated", true, line != null && sameDouble(line.data, 0, 9.0));
    }

    static void badCacheSizes() {
        ByteMemory m = new ByteMemory(1024);
        expectThrows("block not power of 2", () -> new Cache(240, 12, m));
        expectThrows("cache not multiple of block", () -> new Cache(40, 16, m));
    }

    static void twoBlockAccess() {
        ByteMemory m = new ByteMemory(1024);
        m.writeDouble(12, 6.5);                       // bytes 12..19 = blocks 0 and 1
        Cache c = new Cache(256, 16, m);
        check("first/last block", "0-1", c.firstBlock(12) + "-" + c.lastBlock(12, 8));
        check("both missing = one miss", false, c.access(12, 8, 1));
        check("counted once", 1, c.misses());
        check("block 0 in", true, c.contains(0));
        check("block 1 in", true, c.contains(16));
        check("both present = hit", true, c.access(12, 8, 2));
        check("hits", 1, c.hits());
        check("only block 2 missing = miss", false, c.access(28, 8, 3));   // blocks 1 and 2
        check("misses", 2, c.misses());
        m.writeDouble(12, 1.0);
        c.refresh(12, 8);                              // write-through updates both lines
        byte[] want = bytesOf(1.0);
        byte[] got = new byte[8];
        for (CacheLine l : c.copyLines()) {
            if (l.valid && l.blockNumber == 0) System.arraycopy(l.data, 12, got, 0, 4);
            if (l.valid && l.blockNumber == 1) System.arraycopy(l.data, 0, got, 4, 4);
        }
        check("both cached halves updated", true, java.util.Arrays.equals(want, got));
    }

    static void overlapRanges() {
        check("L.D 96 vs SW 100", true, LoadStoreUnit.overlaps(96, 8, 100, 4));
        check("L.D 96 vs S.D 96", true, LoadStoreUnit.overlaps(96, 8, 96, 8));
        check("L.D 96 vs SW 104", false, LoadStoreUnit.overlaps(96, 8, 104, 4));
        check("L.D 96 vs S.D 88", false, LoadStoreUnit.overlaps(96, 8, 88, 8));
        check("SW 100 vs LW 102 impossible but overlapping", true, LoadStoreUnit.overlaps(100, 4, 102, 4));
    }

    // ==== Timing through the LoadStoreUnit =============================================

    /**
     * Lecture L11-12 Example 1 loads ("LD needs 2 cycles", no cache): latency 0, hit 2,
     * penalty 0. Both are cold misses but two memory operations run at once, so this matches
     * the lecture: L.D 2..3 / 4 and L.D 3..4 / 5.
     */
    static void lectureLoads() {
        Config cfg = cacheOnly();
        cfg.hitLatency = 2;
        cfg.missPenalty = 0;
        Driver d = new Driver(cfg);
        d.regs.get("R2").value = 0;
        d.regs.get("R3").value = 4;    // 44 + 4 = 48, aligned for a double
        TimingRow a = d.add(load(OpType.L_D, "F6", 32, "R2"));
        TimingRow b = d.add(load(OpType.L_D, "F2", 44, "R3"));
        d.run(20);
        checkRow("L.D F6", a, 1, 2, 3, 4);
        checkRow("L.D F2", b, 2, 3, 4, 5);
        check("F6 ready", null, d.regs.get("F6").qi);
    }

    /**
     * Default settings (L.D latency 2, hit 1, penalty 10). L.D 0 misses: 2 + 1 + 10 = 13
     * cycles. L.D 8 is in the same block and starts the next cycle: the block was put in the
     * cache when L.D 0 started, so it hits: 2 + 1 = 3 cycles.
     */
    static void latencyPlusCache() {
        Driver d = new Driver(Config.defaults());
        TimingRow a = d.add(load(OpType.L_D, "F0", 0, "R0"));
        TimingRow b = d.add(load(OpType.L_D, "F2", 8, "R0"));
        d.run(40);
        checkRow("L.D 0 (miss)", a, 1, 2, 14, 15);
        checkRow("L.D 8 (hit)", b, 2, 3, 5, 6);
        check("F0 = default 4.00", 4.0, d.regs.get("F0").value);
        check("F2 = default 2.00", 2.0, d.regs.get("F2").value);
    }

    /**
     * Cache time only (latency 0, hit 1, penalty 10). Clarification 2.2 lets us assume two
     * accesses at once never share a block, so there is no special rule: the block is in the
     * cache from the moment L.D 0 starts, and L.D 8 hits right away and writes first.
     */
    static void missThenHit() {
        Config cfg = cacheOnly();
        cfg.startMemory.put(0, 1.5);
        cfg.startMemory.put(8, 2.5);
        Driver d = new Driver(cfg);
        TimingRow a = d.add(load(OpType.L_D, "F0", 0, "R0"));
        TimingRow b = d.add(load(OpType.L_D, "F2", 8, "R0"));
        d.run(40);
        // a: miss 2..12 (1 + 10 cycles), CDB 13
        checkRow("L.D 0", a, 1, 2, 12, 13);
        // b: hit 3..3, CDB 4
        checkRow("L.D 8", b, 2, 3, 3, 4);
        check("F0", 1.5, d.regs.get("F0").value);
        check("F2", 2.5, d.regs.get("F2").value);
        check("misses", 1, d.cache.misses());
        check("hits", 1, d.cache.hits());
    }

    /** L.D 0 and L.D 32 miss at the same time; L.D 8 waits for a free port. */
    static void twoPorts() {
        Driver d = new Driver(cacheOnly());
        TimingRow a = d.add(load(OpType.L_D, "F0", 0, "R0"));
        TimingRow b = d.add(load(OpType.L_D, "F2", 32, "R0"));
        TimingRow c = d.add(load(OpType.L_D, "F4", 8, "R0"));
        d.run(40);
        checkRow("L.D 0 (miss)", a, 1, 2, 12, 13);
        // second miss runs next to the first: 3..13, CDB 14
        checkRow("L.D 32 (2nd miss, 2nd port)", b, 2, 3, 13, 14);
        // both ports busy until L.D 0 ends at 12; hit at 13, CDB 15 (L.D 32 is older, gets 14)
        checkRow("L.D 8 (waits for a port)", c, 3, 13, 13, 15);
    }

    /**
     * Quiz 3 V2 (loads/stores 2 cycles, first load misses and needs 8): L.D F3,0(R5) is
     * 1 | 2..9 | 10; S.D F5,8(R5) hits the same address (R5 was decreased by 8), so it can
     * issue only at 11, the cycle after the load wrote back: 11 | 12..13 | 14.
     * Settings: hit 2, penalty 6.
     */
    static void quiz3v2() {
        Config cfg = cacheOnly();
        cfg.hitLatency = 2;
        cfg.missPenalty = 6;
        Driver d = new Driver(cfg);
        d.regs.get("F5").qi = "A2";
        d.cdbAt(9, "A2", 3.0);                    // SUB.D writes F5 at 9
        TimingRow l = d.add(load(OpType.L_D, "F3", 0, "R5"));
        TimingRow s = d.add(store(OpType.S_D, "F5", 0, "R5"));
        d.run(30);
        checkRow("L.D F3, 0(R5)", l, 1, 2, 9, 10);
        checkRow("S.D F5, 8(R5)", s, 11, 12, 13, 14);
    }

    static void storeThenLoad() {
        Config cfg = cacheOnly();
        cfg.startMemory.put(0, 1.0);
        Driver d = new Driver(cfg);
        d.regs.get("F2").value = 7.5;
        TimingRow s = d.add(store(OpType.S_D, "F2", 0, "R0"));
        TimingRow l = d.add(load(OpType.L_D, "F4", 0, "R0"));
        d.run(40);
        // store: miss 2..12, writes memory 13
        checkRow("S.D", s, 1, 2, 12, 13);
        // load clashes, issues the cycle after the store wrote: 14, hit 15, CDB 16
        checkRow("L.D", l, 14, 15, 15, 16);
        check("load sees stored value", 7.5, d.regs.get("F4").value);
    }

    static void loadThenStore() {
        Config cfg = cacheOnly();
        cfg.startMemory.put(0, 1.0);
        Driver d = new Driver(cfg);
        d.regs.get("F2").value = 7.5;
        TimingRow l = d.add(load(OpType.L_D, "F4", 0, "R0"));
        TimingRow s = d.add(store(OpType.S_D, "F2", 0, "R0"));
        d.run(40);
        checkRow("L.D", l, 1, 2, 12, 13);
        // store issues the cycle after the load wrote back
        checkRow("S.D", s, 14, 15, 15, 16);
        check("load got the OLD value", 1.0, d.regs.get("F4").value);
        check("memory has new value", 7.5, d.memory.readDouble(0));
    }

    static void storeThenStore() {
        Driver d = new Driver(cacheOnly());
        d.regs.get("F2").value = 1.0;
        d.regs.get("F4").value = 2.0;
        TimingRow s1 = d.add(store(OpType.S_D, "F2", 0, "R0"));
        TimingRow s2 = d.add(store(OpType.S_D, "F4", 0, "R0"));
        d.run(40);
        checkRow("S.D 1", s1, 1, 2, 12, 13);
        checkRow("S.D 2", s2, 14, 15, 15, 16);
        check("last store wins", 2.0, d.memory.readDouble(0));
    }

    /** An independent load behind a clashing store cannot issue either. */
    static void clashStallsQueue() {
        Driver d = new Driver(cacheOnly());
        d.add(load(OpType.L_D, "F4", 0, "R0"));
        TimingRow s = d.add(store(OpType.S_D, "F2", 0, "R0"));
        TimingRow other = d.add(load(OpType.L_D, "F6", 64, "R0"));
        d.run(60);
        check("S.D issue", 14, s.issue);
        check("independent L.D issues only after it", 15, other.issue);
    }

    /** SW at 100 waits for its value (I1 on the CDB at 8); L.D at 96 overlaps, so it cannot issue. */
    static void overlapWaits() {
        Config cfg = cacheOnly();
        cfg.missPenalty = 0;   // hit 1, penalty 0 keeps the numbers small
        Driver d = new Driver(cfg);
        d.regs.get("R5").qi = "I1";
        d.cdbAt(8, "I1", 42);
        TimingRow s = d.add(store(OpType.SW, "R5", 100, "R0"));
        TimingRow l = d.add(load(OpType.L_D, "F4", 96, "R0"));
        d.run(30);
        // store: issues with its value pending, value at 8, access (miss, 1 cycle) 9, writes 10
        checkRow("SW 100", s, 1, 9, 9, 10);
        // load: bytes 96..103 overlap 100..103, issues at 11, hit 12, CDB 13
        checkRow("L.D 96", l, 11, 12, 12, 13);
        check("SW wrote 42", 42, d.memory.readInt(100));
    }

    /** Same as above but L.D at 88 (bytes 88..95) does not touch 100..103: no stall. */
    static void noOverlapNoWait() {
        Config cfg = cacheOnly();
        cfg.missPenalty = 0;
        Driver d = new Driver(cfg);
        d.regs.get("R5").qi = "I1";
        d.cdbAt(8, "I1", 42);
        TimingRow s = d.add(store(OpType.SW, "R5", 100, "R0"));
        TimingRow l = d.add(load(OpType.L_D, "F4", 88, "R0"));
        d.run(30);
        checkRow("L.D 88", l, 2, 3, 3, 4);
        checkRow("SW 100", s, 1, 9, 9, 10);
    }

    static void baseNotReady() {
        Config cfg = cacheOnly();
        cfg.missPenalty = 0;
        Driver d = new Driver(cfg);
        d.regs.get("R1").qi = "I1";
        d.cdbAt(4, "I1", 16);
        TimingRow l = d.add(load(OpType.L_D, "F0", 0, "R1"));
        String why = d.lsu.canIssue(d.program.get(0), d.regs, 1);
        check("reason", true, why != null && why.startsWith("base R1 not ready"));
        d.run(20);
        // R1 arrives at 4 (write step comes before issue), access 5, CDB 6
        checkRow("L.D 0(R1)", l, 4, 5, 5, 6);
    }

    static void noFreeBuffer() {
        Config cfg = cacheOnly();
        cfg.stationSize.put(StationType.LOAD, 1);
        Driver d = new Driver(cfg);
        d.add(load(OpType.L_D, "F0", 0, "R0"));
        d.add(load(OpType.L_D, "F2", 8, "R0"));
        d.stepTo(1);
        check("reason", "no free load buffer", d.lsu.canIssue(d.program.get(1), d.regs, 2));
    }

    static void bufferReuse() {
        Config cfg = cacheOnly();
        cfg.stationSize.put(StationType.LOAD, 1);
        cfg.missPenalty = 0;
        Driver d = new Driver(cfg);
        TimingRow a = d.add(load(OpType.L_D, "F0", 0, "R0"));
        TimingRow b = d.add(load(OpType.L_D, "F2", 8, "R0"));
        d.run(20);
        checkRow("first", a, 1, 2, 2, 3);
        // L1 freed in 3, reusable from 4
        checkRow("second", b, 4, 5, 5, 6);
    }

    static void blockedThenUnblocked() {
        Config cfg = cacheOnly();
        cfg.missPenalty = 0;
        Driver d = new Driver(cfg);
        d.blocked = true;
        TimingRow l = d.add(load(OpType.L_D, "F0", 0, "R0"));
        d.stepTo(6);
        check("nothing started while blocked", 0, l.execStart);
        d.lsu.unblockAll();        // branch resolved in cycle 6 (right guess), after executeCycle(6)
        d.run(20);
        // acts from 7: access 7, CDB 8
        checkRow("unblocked L.D", l, 1, 7, 7, 8);
    }

    static void flush() {
        Config cfg = cacheOnly();
        cfg.stationSize.put(StationType.LOAD, 1);
        Driver d = new Driver(cfg);
        d.regs.get("F0").value = 5.0;
        d.blocked = true;
        TimingRow l = d.add(load(OpType.L_D, "F0", 0, "R0"));
        d.stepTo(3);
        check("F0.Qi points to L1", "L1", d.regs.get("F0").qi);
        d.lsu.flushBlocked();      // branch resolved wrongly in cycle 3, after executeCycle(3)
        check("row marked flushed", true, l.flushed);
        check("buffer not free in the flush cycle", false, d.lsu.hasFree(OpType.L_D, 3));
        check("buffer free next cycle", true, d.lsu.hasFree(OpType.L_D, 4));
        check("nothing executed", 0, l.execStart);
        check("memory module idle", false, d.lsu.anyBusy());
        Instruction st = new Instruction(1, OpType.S_D, null, "R0", "F2", 0, null, -1, "S.D F2, 0(R0)");
        check("flushed load no longer clashes", null, d.lsu.canIssue(st, d.regs, 4));
        // Restoring F0's Qi and value is the branch module's job, not memory's.
    }

    static void latencyLimits() {
        input.ConfigValidator v = new input.ConfigValidator();
        check("load/store latency 0 accepted", true, v.check(cacheOnly()).isEmpty());
        Config bad = cacheOnly();
        bad.hitLatency = 0;
        check("hit latency 0 rejected", List.of("cache hit latency must be at least 1"), v.check(bad));
    }

    /** Cache time only (hit 1, penalty 10): L.D at 12 misses on blocks 0 and 1, one penalty. */
    static void crossBlockTiming() {
        Config cfg = cacheOnly();
        cfg.startMemory.put(12, 6.5);
        Driver d = new Driver(cfg);
        TimingRow a = d.add(load(OpType.L_D, "F0", 12, "R0"));
        TimingRow b = d.add(load(OpType.L_D, "F2", 20, "R0"));   // bytes 20..27, block 1: now a hit
        d.run(40);
        checkRow("L.D 12 (miss, 2 blocks)", a, 1, 2, 12, 13);
        checkRow("L.D 20 (hit)", b, 2, 3, 3, 4);
        check("F0", 6.5, d.regs.get("F0").value);
        check("one miss", 1, d.cache.misses());
    }

    static void outsideAtIssue() {
        Driver d = new Driver(cacheOnly());
        d.add(load(OpType.L_D, "F0", 65530, "R0"));   // bytes 65530..65537, past the end
        expectThrows("L.D at 65530", () -> d.run(10));
    }

    static void copiesIndependent() {
        Driver d = new Driver(cacheOnly());
        d.add(load(OpType.L_D, "F0", 0, "R0"));
        d.stepTo(5);
        List<LoadStoreBuffer> snap = d.lsu.copyBuffers();   // L1 is first
        snap.get(0).address = 999;
        snap.get(0).row.issue = 999;
        check("engine buffer unchanged", 0, d.lsu.copyBuffers().get(0).address);
        check("engine row unchanged", 1, d.lsu.copyBuffers().get(0).row.issue);
        List<CacheLine> lines = d.cache.copyLines();
        lines.get(0).valid = false;
        check("engine cache unchanged", true, d.cache.copyLines().get(0).valid);
    }

    // ==== Fake core ====================================================================

    /** Just enough of a core to drive the LoadStoreUnit through the plan's cycle order. */
    static class Driver {
        final Config cfg;
        final ByteMemory memory;
        final Cache cache;
        final LoadStoreUnit lsu;
        final RegisterFile regs = new RegisterFile();
        final List<Instruction> program = new ArrayList<>();
        final List<TimingRow> rows = new ArrayList<>();
        final Map<Integer, Object[]> externalCdb = new HashMap<>();
        boolean blocked = false;
        int pc = 0;
        int cycle = 0;

        Driver(Config cfg) {
            this.cfg = cfg;
            this.memory = new ByteMemory(cfg.memorySize);
            this.cache = new Cache(cfg.cacheSize, cfg.blockSize, memory);
            this.lsu = new LoadStoreUnit(cfg, memory, cache);
        }

        TimingRow add(Instruction partial) {
            Instruction i = new Instruction(program.size(), partial.op, partial.dest, partial.src1,
                    partial.src2, partial.imm, null, -1, partial.text);
            program.add(i);
            TimingRow r = new TimingRow();
            r.instruction = i;
            r.iteration = 1;
            rows.add(r);
            return r;
        }

        /** Pretend another station (e.g. I1) broadcasts in this cycle. */
        void cdbAt(int cycle, String tag, double value) {
            externalCdb.put(cycle, new Object[]{tag, value});
        }

        void step() {
            cycle++;
            // 1. write result
            lsu.writeFinishedStores(cycle);
            String tag = null;
            double value = 0;
            TimingRow winnerRow = null;
            if (externalCdb.containsKey(cycle)) {
                tag = (String) externalCdb.get(cycle)[0];
                value = (Double) externalCdb.get(cycle)[1];
            } else {
                List<LoadStoreBuffer> ready = lsu.loadsReadyForCdb(cycle);
                if (!ready.isEmpty()) {
                    tag = ready.get(0).tag;
                    value = ready.get(0).result;
                    winnerRow = ready.get(0).row;
                }
            }
            if (tag != null) {
                lsu.onCdb(tag, value, cycle);
                for (int n = 0; n < 32; n++) {
                    for (String name : new String[]{"F" + n, "R" + n}) {
                        Register r = regs.get(name);
                        if (tag.equals(r.qi)) { r.value = value; r.qi = null; }
                    }
                }
                if (winnerRow != null) {
                    winnerRow.write = cycle;
                    lsu.free(tag, cycle);
                }
            }
            // 2. execute
            lsu.executeCycle(cycle);
            // 3. issue
            if (pc < program.size() && lsu.canIssue(program.get(pc), regs, cycle) == null) {
                lsu.issue(program.get(pc), regs, rows.get(pc), blocked, cycle);
                pc++;
            }
            lsu.drainEvents();
        }

        void stepTo(int lastCycle) {
            while (cycle < lastCycle) step();
        }

        void run(int maxCycles) {
            while (cycle < maxCycles && (pc < program.size() || lsu.anyBusy())) step();
        }
    }

    // ==== Helpers ======================================================================

    /** Default settings with load/store latency 0, so execution is the cache time only. */
    static Config cacheOnly() {
        Config c = Config.defaults();
        for (OpType op : OpType.values()) if (op.isLoad() || op.isStore()) c.latency.put(op, 0);
        return c;
    }

    static boolean sameBytes(byte[] got, double expected) {
        return java.util.Arrays.equals(got, bytesOf(expected));
    }

    /** The 8 bytes of a double: its IEEE-754 bits, lowest byte first. */
    static byte[] bytesOf(double value) {
        long bits = Double.doubleToLongBits(value);
        byte[] out = new byte[8];
        for (int i = 0; i < 8; i++) out[i] = (byte) (bits >>> (8 * i));
        return out;
    }

    static Instruction load(OpType op, String dest, int offset, String base) {
        return new Instruction(0, op, dest, base, null, offset, null, -1,
                op + " " + dest + ", " + offset + "(" + base + ")");
    }

    static Instruction store(OpType op, String value, int offset, String base) {
        return new Instruction(0, op, null, base, value, offset, null, -1,
                op + " " + value + ", " + offset + "(" + base + ")");
    }

    static boolean sameDouble(byte[] data, int at, double expected) {
        return Double.longBitsToDouble(ByteMemory.bitsAt(data, at, 8)) == expected;
    }

    static void checkRow(String what, TimingRow r, int issue, int start, int end, int write) {
        String got = r.issue + " | " + r.execStart + ".." + r.execEnd + " | " + r.write;
        String want = issue + " | " + start + ".." + end + " | " + write;
        check(what + " (issue | exec | write)", want, got);
    }

    static void check(String what, Object expected, Object actual) {
        boolean ok = expected == null ? actual == null
                : (expected instanceof Number && actual instanceof Number)
                    ? ((Number) expected).doubleValue() == ((Number) actual).doubleValue()
                    : expected.equals(actual);
        if (!ok) throw new AssertionError(what + ": expected " + expected + ", got " + actual);
    }

    static void expectThrows(String what, Runnable r) {
        try {
            r.run();
        } catch (MemoryAccessException | IllegalArgumentException e) {
            return;
        }
        throw new AssertionError(what + ": expected an exception");
    }

    static void run(String name, Runnable test) {
        try {
            test.run();
            passed++;
            System.out.println("PASS  " + name);
        } catch (Throwable t) {
            failed++;
            System.out.println("FAIL  " + name + "\n      " + t);
        }
    }
}
