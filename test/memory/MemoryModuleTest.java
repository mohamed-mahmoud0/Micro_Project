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
 * section 1.4: write result, then execute, then issue. Every expected number below was
 * worked out by hand from those rules.
 */
public class MemoryModuleTest {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        run("memory: typed read/write round trip", MemoryModuleTest::memoryRoundTrip);
        run("memory: little-endian byte layout", MemoryModuleTest::littleEndian);
        run("memory: alignment and range errors", MemoryModuleTest::memoryErrors);
        run("cache: address split", MemoryModuleTest::addressSplit);
        run("cache: 0, 8, 16, 0 = miss, hit, miss, hit", MemoryModuleTest::cacheHitMiss);
        run("cache: LRU eviction with 2 lines", MemoryModuleTest::lruEviction);
        run("cache: write-through + write-allocate", MemoryModuleTest::writePolicy);
        run("cache: bad sizes rejected", MemoryModuleTest::badCacheSizes);
        run("overlap: byte ranges", MemoryModuleTest::overlapRanges);
        run("timing: lecture L.D pair (hit 0, penalty 0)", MemoryModuleTest::lectureLoads);
        run("timing: first load misses, next hits", MemoryModuleTest::missThenHit);
        run("clash: store -> load same address (RAW)", MemoryModuleTest::storeThenLoad);
        run("clash: load -> store same address (WAR)", MemoryModuleTest::loadThenStore);
        run("clash: store -> store same address (WAW)", MemoryModuleTest::storeThenStore);
        run("clash: L.D 96 waits for SW 100 (overlap)", MemoryModuleTest::overlapWaits);
        run("clash: L.D 88 does not wait for SW 100", MemoryModuleTest::noOverlapNoWait);
        run("base register arrives on CDB", MemoryModuleTest::baseFromCdb);
        run("address calc starts in program order", MemoryModuleTest::addressInOrder);
        run("structural: buffer reusable the cycle after it frees", MemoryModuleTest::bufferReuse);
        run("branch: blocked buffer waits, unblock acts next cycle", MemoryModuleTest::blockedThenUnblocked);
        run("branch: flush frees blocked buffers", MemoryModuleTest::flush);
        run("error: unaligned address during execution", MemoryModuleTest::unalignedAtRuntime);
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
        expectThrows("unaligned double", () -> m.readDouble(4));
        expectThrows("unaligned word", () -> m.writeInt(2, 1));
        expectThrows("past end", () -> m.readDouble(1024));
        expectThrows("negative", () -> m.readInt(-4));
    }

    // ==== Cache ========================================================================

    static void addressSplit() {
        Cache c = new Cache(256, 16, new ByteMemory(1024));
        check("block of 100", 6, c.blockNumber(100));
        check("offset of 100", 4, c.offset(100));
        check("lines", 16, c.lineCount());
    }

    static void cacheHitMiss() {
        Cache c = new Cache(256, 16, new ByteMemory(1024));
        check("0 miss", false, c.access(0, 1));
        check("8 hit", true, c.access(8, 2));
        check("16 miss", false, c.access(16, 3));
        check("0 hit", true, c.access(0, 4));
        check("hits", 2, c.hits());
        check("misses", 2, c.misses());
    }

    static void lruEviction() {
        Cache c = new Cache(32, 16, new ByteMemory(1024));   // 2 lines
        check("0 miss", false, c.access(0, 1));
        check("16 miss", false, c.access(16, 2));
        check("0 hit", true, c.access(0, 3));            // block 1 is now LRU
        check("32 miss, evicts block 1", false, c.access(32, 4));
        check("16 miss (was evicted)", false, c.access(16, 5)); // evicts block 0 (used at 3)
        check("32 still there", true, c.access(32, 6));
        check("0 was evicted", false, c.access(0, 7));
    }

    static void writePolicy() {
        ByteMemory m = new ByteMemory(1024);
        m.writeDouble(64, 1.0);
        Cache c = new Cache(256, 16, m);
        check("store miss allocates", false, c.access(64, 1));
        check("block now present", true, c.contains(64));
        m.writeDouble(64, 9.0);       // write-through: memory updated
        c.refresh(64);                // cached copy follows
        CacheLine line = null;
        for (CacheLine l : c.copyLines()) if (l.valid && l.blockNumber == 4) line = l;
        check("cached bytes updated", true, line != null && sameDouble(line.data, 0, 9.0));
    }

    static void badCacheSizes() {
        ByteMemory m = new ByteMemory(1024);
        expectThrows("block not power of 2", () -> new Cache(240, 12, m));
        expectThrows("cache not multiple of block", () -> new Cache(40, 16, m));
    }

    static void overlapRanges() {
        check("L.D 96 vs SW 100", true, LoadStoreUnit.overlaps(96, 8, 100, 4));
        check("L.D 96 vs S.D 96", true, LoadStoreUnit.overlaps(96, 8, 96, 8));
        check("L.D 96 vs SW 104", false, LoadStoreUnit.overlaps(96, 8, 104, 4));
        check("L.D 96 vs S.D 88", false, LoadStoreUnit.overlaps(96, 8, 88, 8));
        check("SW 100 vs LW 102 impossible but overlapping", true, LoadStoreUnit.overlaps(100, 4, 102, 4));
    }

    // ==== Timing through the LoadStoreUnit =============================================

    /** Lecture L11-12 Example 1 loads: L.D 2..3 / 4 and L.D 3..4 / 5. */
    static void lectureLoads() {
        Config cfg = Config.defaults();
        cfg.hitLatency = 0;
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

    /** Default settings (L.D 2, hit 1, penalty 10): first access misses, same block then hits. */
    static void missThenHit() {
        Config cfg = Config.defaults();
        cfg.startMemory.put(0, 1.5);
        cfg.startMemory.put(8, 2.5);
        Driver d = new Driver(cfg);
        TimingRow a = d.add(load(OpType.L_D, "F0", 0, "R0"));
        TimingRow b = d.add(load(OpType.L_D, "F2", 8, "R0"));
        d.run(40);
        // a: address 2-3, miss 4..14 (1 + 10 cycles), CDB 15
        checkRow("L.D 0", a, 1, 2, 14, 15);
        // b: address 3-4, cache busy until 14, hit at 15, CDB 16
        checkRow("L.D 8", b, 2, 3, 15, 16);
        check("F0", 1.5, d.regs.get("F0").value);
        check("F2", 2.5, d.regs.get("F2").value);
        check("misses", 1, d.cache.misses());
        check("hits", 1, d.cache.hits());
    }

    static void storeThenLoad() {
        Config cfg = Config.defaults();
        cfg.startMemory.put(0, 1.0);
        Driver d = new Driver(cfg);
        d.regs.get("F2").value = 7.5;
        TimingRow s = d.add(store(OpType.S_D, "F2", 0, "R0"));
        TimingRow l = d.add(load(OpType.L_D, "F4", 0, "R0"));
        d.run(40);
        // store: address 2-3, miss 4..14, writes memory 15
        checkRow("S.D", s, 1, 2, 14, 15);
        // load: address 3-4, clash until store frees at 15, hit 15..15, CDB 16
        checkRow("L.D", l, 2, 3, 15, 16);
        check("load sees stored value", 7.5, d.regs.get("F4").value);
    }

    static void loadThenStore() {
        Config cfg = Config.defaults();
        cfg.startMemory.put(0, 1.0);
        Driver d = new Driver(cfg);
        d.regs.get("F2").value = 7.5;
        TimingRow l = d.add(load(OpType.L_D, "F4", 0, "R0"));
        TimingRow s = d.add(store(OpType.S_D, "F2", 0, "R0"));
        d.run(40);
        // load: miss 4..14, CDB 15 (frees its buffer)
        checkRow("L.D", l, 1, 2, 14, 15);
        // store waits until the load wrote back, accesses 15 (hit), writes memory 16
        checkRow("S.D", s, 2, 3, 15, 16);
        check("load got the OLD value", 1.0, d.regs.get("F4").value);
        check("memory has new value", 7.5, d.memory.readDouble(0));
    }

    static void storeThenStore() {
        Config cfg = Config.defaults();
        Driver d = new Driver(cfg);
        d.regs.get("F2").value = 1.0;
        d.regs.get("F4").value = 2.0;
        TimingRow s1 = d.add(store(OpType.S_D, "F2", 0, "R0"));
        TimingRow s2 = d.add(store(OpType.S_D, "F4", 0, "R0"));
        d.run(40);
        checkRow("S.D 1", s1, 1, 2, 14, 15);
        checkRow("S.D 2", s2, 2, 3, 15, 16);
        check("last store wins", 2.0, d.memory.readDouble(0));
    }

    /** SW at 100 waits for its value (I1 arrives on the CDB at 8); L.D at 96 must wait for it. */
    static void overlapWaits() {
        Config cfg = Config.defaults();
        cfg.missPenalty = 0;   // hit 1, penalty 0 keeps the numbers small
        Driver d = new Driver(cfg);
        d.regs.get("R5").qi = "I1";
        d.cdbAt(8, "I1", 42);
        TimingRow s = d.add(store(OpType.SW, "R5", 100, "R0"));
        TimingRow l = d.add(load(OpType.L_D, "F4", 96, "R0"));
        d.run(30);
        // store: address 2-3, value at 8, access 9, writes memory 10
        checkRow("SW 100", s, 1, 2, 9, 10);
        // load: address 3-4, clash until 10, access 10, CDB 11
        checkRow("L.D 96", l, 2, 3, 10, 11);
        check("SW wrote 42", 42, d.memory.readInt(100));
    }

    /** Same as above but L.D at 88 (bytes 88..95) does not touch 100..103: no wait. */
    static void noOverlapNoWait() {
        Config cfg = Config.defaults();
        cfg.missPenalty = 0;
        Driver d = new Driver(cfg);
        d.regs.get("R5").qi = "I1";
        d.cdbAt(8, "I1", 42);
        TimingRow s = d.add(store(OpType.SW, "R5", 100, "R0"));
        TimingRow l = d.add(load(OpType.L_D, "F4", 88, "R0"));
        d.run(30);
        checkRow("L.D 88", l, 2, 3, 5, 6);
        checkRow("SW 100", s, 1, 2, 9, 10);
    }

    static void baseFromCdb() {
        Config cfg = Config.defaults();
        cfg.missPenalty = 0;
        Driver d = new Driver(cfg);
        d.regs.get("R1").qi = "I1";
        d.cdbAt(4, "I1", 16);
        TimingRow l = d.add(load(OpType.L_D, "F0", 0, "R1"));
        d.run(20);
        // base arrives 4 -> address 5-6 -> access 7 -> CDB 8
        checkRow("L.D 0(R1)", l, 1, 5, 7, 8);
    }

    static void addressInOrder() {
        Config cfg = Config.defaults();
        cfg.missPenalty = 0;
        Driver d = new Driver(cfg);
        d.regs.get("R1").qi = "I1";
        d.cdbAt(4, "I1", 16);
        TimingRow a = d.add(load(OpType.L_D, "F0", 0, "R1"));
        TimingRow b = d.add(load(OpType.L_D, "F2", 8, "R0"));   // ready, but must not overtake
        d.run(20);
        checkRow("L.D 0(R1)", a, 1, 5, 7, 8);
        // b may start its address in the same cycle a starts (5-6); cache busy at 7, so 8; CDB 9
        checkRow("L.D 8(R0)", b, 2, 5, 8, 9);
    }

    static void bufferReuse() {
        Config cfg = Config.defaults();
        cfg.stationSize.put(StationType.LOAD, 1);
        cfg.hitLatency = 0;
        cfg.missPenalty = 0;
        Driver d = new Driver(cfg);
        TimingRow a = d.add(load(OpType.L_D, "F0", 0, "R0"));
        TimingRow b = d.add(load(OpType.L_D, "F2", 8, "R0"));
        d.run(20);
        checkRow("first", a, 1, 2, 3, 4);
        // L1 freed in 4, reusable from 5
        checkRow("second", b, 5, 6, 7, 8);
    }

    static void blockedThenUnblocked() {
        Config cfg = Config.defaults();
        cfg.missPenalty = 0;
        Driver d = new Driver(cfg);
        d.blocked = true;
        TimingRow l = d.add(load(OpType.L_D, "F0", 0, "R0"));
        d.stepTo(6);
        check("nothing started while blocked", 0, l.execStart);
        d.lsu.unblockAll();        // branch resolved in cycle 6 (right guess), after executeCycle(6)
        d.run(20);
        // acts from 7: address 7-8, access 9, CDB 10
        checkRow("unblocked L.D", l, 1, 7, 9, 10);
    }

    static void flush() {
        Config cfg = Config.defaults();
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
        // Restoring F0.Qi is the branch module's job (saved Qi copy), not memory's.
    }

    static void unalignedAtRuntime() {
        Driver d = new Driver(Config.defaults());
        d.add(load(OpType.L_D, "F0", 4, "R0"));
        expectThrows("L.D at 4", () -> d.run(10));
    }

    static void copiesIndependent() {
        Driver d = new Driver(Config.defaults());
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
            if (pc < program.size() && lsu.hasFree(program.get(pc).op, cycle)) {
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

    static Instruction load(OpType op, String dest, int offset, String base) {
        return new Instruction(0, op, dest, base, null, offset, null, -1,
                op + " " + dest + ", " + offset + "(" + base + ")");
    }

    static Instruction store(OpType op, String value, int offset, String base) {
        return new Instruction(0, op, null, base, value, offset, null, -1,
                op + " " + value + ", " + offset + "(" + base + ")");
    }

    static boolean sameDouble(byte[] data, int at, double expected) {
        return java.nio.ByteBuffer.wrap(data).order(ByteMemory.BYTE_ORDER).getDouble(at) == expected;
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
