package core;

import java.util.ArrayList;
import java.util.List;
import memory.CacheLine;
import model.CycleSnapshot;
import model.Instruction;
import model.LoadStoreBuffer;
import model.Register;
import model.ReservationStation;
import model.TimingRow;

/** Prints a snapshot, so everyone can debug before the GUI exists. Owner: Person 2. */
public class ConsolePrinter {

    public void print(CycleSnapshot s) {
        System.out.println("===== Cycle " + s.cycle + (s.finished ? " (finished)" : "") + " =====");
        printStations(s);
        printBuffers(s);
        printRegisters(s);
        printCache(s);
        printQueue(s);
        System.out.println("CDB:       " + (s.cdbTag == null ? "empty" : s.cdbTag + " = " + num(s.cdbValue)));
        for (String event : s.events) System.out.println("  * " + event);
        printTiming(s);
        System.out.println();
    }

    /** A1 free | M1 MUL_D Vj=2 Qk=L2 | ... */
    private void printStations(CycleSnapshot s) {
        List<String> parts = new ArrayList<>();
        for (ReservationStation st : s.stations) {
            if (!st.busy) {
                parts.add(st.tag + " free");
                continue;
            }
            String text = st.tag + " " + st.op
                    + (st.qj == null ? " Vj=" + num(st.vj) : " Qj=" + st.qj)
                    + (st.qk == null ? " Vk=" + num(st.vk) : " Qk=" + st.qk);
            if (st.blocked) text += " blocked";
            if (st.started && !st.done) text += " (" + st.remaining + " left)";
            if (st.done) text += " done=" + num(st.result);
            parts.add(text);
        }
        System.out.println("Stations:  " + String.join(" | ", parts));
    }

    /** L1 L_D M[32] EXECUTE | S1 free | ... */
    private void printBuffers(CycleSnapshot s) {
        List<String> parts = new ArrayList<>();
        for (LoadStoreBuffer b : s.buffers) {
            if (!b.busy) {
                parts.add(b.tag + " free");
                continue;
            }
            String text = b.tag + " " + b.op + " M[" + b.address + "] " + b.phase;
            if (!b.isLoad()) text += b.storeTag == null ? " V=" + num(b.storeValue) : " Q=" + b.storeTag;
            if (b.blocked) text += " blocked";
            parts.add(text);
        }
        System.out.println("Buffers:   " + String.join(" | ", parts));
    }

    /** Only registers that are not 0 or are waiting for a tag, to keep it short. */
    private void printRegisters(CycleSnapshot s) {
        List<String> parts = new ArrayList<>();
        for (Register[] file : new Register[][] {s.registers.fp, s.registers.integer}) {
            for (Register r : file) {
                if (r.qi != null) parts.add(r.name + "=" + r.qi);
                else if (r.value != 0) parts.add(r.name + "=" + num(r.value));
            }
        }
        System.out.println("Registers: " + (parts.isEmpty() ? "all 0" : String.join(" | ", parts)));
    }

    private void printCache(CycleSnapshot s) {
        List<String> parts = new ArrayList<>();
        for (CacheLine line : s.cache) {
            if (line.valid) parts.add("block " + line.blockNumber);
        }
        System.out.println("Cache:     " + (parts.isEmpty() ? "empty" : String.join(", ", parts))
                + "  (hits " + s.hits + ", misses " + s.misses + ")");
    }

    private void printQueue(CycleSnapshot s) {
        List<String> parts = new ArrayList<>();
        for (Instruction ins : s.queue) parts.add(ins.text);
        System.out.println("Queue:     " + (parts.isEmpty() ? "empty" : String.join(" ; ", parts)));
    }

    /** instruction | iteration | issue | exec start-end | write; 0 = not yet, shown as "-". */
    private void printTiming(CycleSnapshot s) {
        if (s.timing.isEmpty()) return;
        System.out.printf("  %-22s %4s %6s %9s %6s%n", "instruction", "iter", "issue", "execute", "write");
        for (TimingRow r : s.timing) {
            String exec = r.execStart == 0 ? "-" : r.execStart + "-" + (r.execEnd == 0 ? "" : r.execEnd);
            System.out.printf("  %-22s %4d %6s %9s %6s%s%n", r.instruction.text, r.iteration,
                    cell(r.issue), exec, cell(r.write), r.flushed ? "  FLUSHED" : "");
        }
    }

    private static String cell(int cycle) {
        return cycle == 0 ? "-" : String.valueOf(cycle);
    }

    /** 2.0 -> "2", 2.5 -> "2.5" */
    private static String num(double v) {
        return v == Math.rint(v) && Math.abs(v) < 1e15 ? String.valueOf((long) v) : String.valueOf(v);
    }
}
