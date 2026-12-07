package gui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import memory.CacheLine;
import model.Config;
import model.CycleSnapshot;
import model.Instruction;
import model.LoadStoreBuffer;
import model.OpType;
import model.RegisterFile;
import model.ReservationStation;
import model.TimingRow;

/**
 * 4 hand-made snapshots, so the GUI works before the engine does. Owner: Person 5.
 *
 * They are cycles 1-4 of samples/spec_loop.txt with the default settings (ADDI 1 cycle,
 * hit 1, miss penalty 10) and samples/spec_loop_values.txt, worked out by hand with the
 * timing rules of the plan (section 1.4):
 *
 *   ADDI R1, R0, #0    issue 1, execute 2...2, write 3
 *   ADDI R2, R0, #32   issue 2, execute 3...3, write 4
 *   L.D  F0, 0(R1)     issue 3 (R1 written in cycle 3), cache miss: execute 4...14
 *   MUL.D F2, F0, F4   issue 4, waits for L1
 */
public class FakeSnapshots {

    public static List<CycleSnapshot> create() {
        List<CycleSnapshot> list = new ArrayList<>();
        for (int c = 1; c <= 4; c++) {
            list.add(cycle(c));
        }
        return list;
    }

    /** The program the demo snapshots belong to: samples/spec_loop.txt. */
    static List<Instruction> program() {
        List<Instruction> p = new ArrayList<>();
        p.add(new Instruction(0, OpType.ADDI, "R1", "R0", null, 0, null, -1, "ADDI R1, R0, #0"));
        p.add(new Instruction(1, OpType.ADDI, "R2", "R0", null, 32, null, -1, "ADDI R2, R0, #32"));
        p.add(new Instruction(2, OpType.L_D, "F0", "R1", null, 0, null, -1, "L.D F0, 0(R1)"));
        p.add(new Instruction(3, OpType.MUL_D, "F2", "F0", "F4", 0, null, -1, "MUL.D F2, F0, F4"));
        p.add(new Instruction(4, OpType.ADD_D, "F2", "F2", "F6", 0, null, -1, "ADD.D F2, F2, F6"));
        p.add(new Instruction(5, OpType.S_D, null, "R1", "F2", 0, null, -1, "S.D F2, 0(R1)"));
        p.add(new Instruction(6, OpType.ADDI, "R1", "R1", null, 8, null, -1, "ADDI R1, R1, #8"));
        p.add(new Instruction(7, OpType.BNE, null, "R1", "R2", 0, "LOOP", 2, "BNE R1, R2, LOOP"));
        return p;
    }

    /** The settings the demo snapshots use: the defaults plus samples/spec_loop_values.txt. */
    static Config config() {
        Config c = Config.defaults();
        c.startRegisters.put("F4", 2.0);
        c.startRegisters.put("F6", 1.0);
        c.startMemory.put(0, 1.0);
        c.startMemory.put(8, 2.0);
        c.startMemory.put(16, 3.0);
        c.startMemory.put(24, 4.0);
        return c;
    }

    private static CycleSnapshot cycle(int c) {
        List<Instruction> p = program();
        CycleSnapshot s = InitialSnapshot.build(p, config());
        s.cycle = c;
        s.events.clear();
        RegisterFile reg = s.registers;

        // ---- timing table ----
        TimingRow r0 = row(p.get(0), 1);
        if (c >= 2) { r0.execStart = 2; r0.execEnd = 2; }
        if (c >= 3) { r0.write = 3; }
        s.timing.add(r0);

        TimingRow r1 = null;
        if (c >= 2) {
            r1 = row(p.get(1), 2);
            if (c >= 3) { r1.execStart = 3; r1.execEnd = 3; }
            if (c >= 4) { r1.write = 4; }
            s.timing.add(r1);
        }
        TimingRow r2 = null;
        if (c >= 3) {
            r2 = row(p.get(2), 3);
            if (c >= 4) { r2.execStart = 4; }
            s.timing.add(r2);
        }
        TimingRow r3 = null;
        if (c >= 4) {
            r3 = row(p.get(3), 4);
            s.timing.add(r3);
        }

        // ---- I1: ADDI R1, R0, #0 ----
        ReservationStation i1 = station(s, "I1");
        if (c <= 2) {
            i1.busy = true;
            i1.op = OpType.ADDI;
            i1.vj = 0;                       // R0
            i1.a = 0;
            i1.started = c >= 2;
            i1.done = c >= 2;
            i1.remaining = c >= 2 ? 0 : 1;
            i1.row = r0.copy();
            reg.get("R1").qi = "I1";
        } else {
            i1.freeFrom = 4;                 // wrote in cycle 3
        }

        // ---- I2: ADDI R2, R0, #32 ----
        ReservationStation i2 = station(s, "I2");
        if (c == 2 || c == 3) {
            i2.busy = true;
            i2.op = OpType.ADDI;
            i2.vj = 0;
            i2.a = 32;
            i2.started = c >= 3;
            i2.done = c >= 3;
            i2.remaining = c >= 3 ? 0 : 1;
            i2.result = c >= 3 ? 32 : 0;
            i2.row = r1.copy();
            reg.get("R2").qi = "I2";
        } else if (c == 4) {
            i2.freeFrom = 5;
            reg.get("R2").value = 32;
        }

        // ---- L1: L.D F0, 0(R1) ----
        if (c >= 3) {
            LoadStoreBuffer l1 = buffer(s, "L1");
            l1.busy = true;
            l1.op = OpType.L_D;
            l1.baseValue = 0;
            l1.offset = 0;
            l1.address = 0;
            l1.issueCycle = 3;
            l1.seq = 0;
            l1.row = r2.copy();
            if (c == 3) {
                l1.phase = LoadStoreBuffer.Phase.WAITING;
                l1.waitReason = "issued this cycle";
            } else {
                l1.phase = LoadStoreBuffer.Phase.ACCESS;
                l1.hit = false;
                l1.remaining = 10;           // 11 cycles (4...14), one done
            }
            reg.get("F0").qi = "L1";
        }

        // ---- M1: MUL.D F2, F0, F4 ----
        if (c >= 4) {
            ReservationStation m1 = station(s, "M1");
            m1.busy = true;
            m1.op = OpType.MUL_D;
            m1.qj = "L1";
            m1.vk = 2.0;                     // F4
            m1.remaining = 10;
            m1.row = r3.copy();
            reg.get("F2").qi = "M1";
        }

        // ---- cache: the miss of L1 brings in block 0 (bytes 0..15) in cycle 4 ----
        if (c >= 4) {
            CacheLine line = s.cache.get(0);
            line.valid = true;
            line.blockNumber = 0;
            line.lastUsed = 4;
            line.data = Arrays.copyOfRange(s.memory, 0, 16);
            s.misses = 1;
        }

        // ---- CDB ----
        if (c == 3) { s.cdbTag = "I1"; s.cdbValue = 0; }
        if (c == 4) { s.cdbTag = "I2"; s.cdbValue = 32; }

        // ---- queue: what is left to issue ----
        s.queue.clear();
        s.queue.addAll(p.subList(c, p.size()));

        // ---- events ----
        switch (c) {
            case 1 -> {
                s.events.add("DEMO DATA: hand-made snapshots of samples/spec_loop.txt (engine not connected yet)");
                s.events.add("Issue: ADDI R1, R0, #0 -> I1");
            }
            case 2 -> {
                s.events.add("Execute: I1 (ADDI) runs in cycle 2 (latency 1)");
                s.events.add("Issue: ADDI R2, R0, #32 -> I2");
            }
            case 3 -> {
                s.events.add("Write: I1 puts 0 on the CDB -> R1");
                s.events.add("Execute: I2 (ADDI) runs in cycle 3");
                s.events.add("Issue: L.D F0, 0(R1) -> L1, address 0");
            }
            default -> {
                s.events.add("Write: I2 puts 32 on the CDB -> R2");
                s.events.add("Execute: L1 misses in the cache (block 0, bytes 0-15): 1 + 10 = 11 cycles, 4...14");
                s.events.add("Issue: MUL.D F2, F0, F4 -> M1, waits for L1");
            }
        }
        return s;
    }

    private static TimingRow row(Instruction ins, int issue) {
        TimingRow r = new TimingRow();
        r.instruction = ins;
        r.iteration = 1;
        r.issue = issue;
        return r;
    }

    private static ReservationStation station(CycleSnapshot s, String tag) {
        for (ReservationStation rs : s.stations) {
            if (rs.tag.equals(tag)) {
                return rs;
            }
        }
        throw new IllegalStateException("no station " + tag);
    }

    private static LoadStoreBuffer buffer(CycleSnapshot s, String tag) {
        for (LoadStoreBuffer b : s.buffers) {
            if (b.tag.equals(tag)) {
                return b;
            }
        }
        throw new IllegalStateException("no buffer " + tag);
    }
}
