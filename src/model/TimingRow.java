package model;

import java.util.TreeMap;

/** One issued copy of an instruction (a loop issues the same line many times).
 *  Cycles are 0 until they happen. Owner: shared (Person 2 keeps it). */
public class TimingRow {
    public Instruction instruction;
    public int iteration;
    public int issue;
    public int execStart;
    public int execEnd;
    public int write;
    public boolean flushed;
    /** Regular pipeline only: the stage in each cycle (IF, ID, EX, A1, M3, MEM, WB, or "s" for a
     *  stall), for the Tutorial 2 style timing table. Empty in Tomasulo mode. */
    public final TreeMap<Integer, String> stages = new TreeMap<>();

    public TimingRow copy() {
        TimingRow c = new TimingRow();
        c.instruction = instruction;
        c.iteration = iteration;
        c.issue = issue;
        c.execStart = execStart;
        c.execEnd = execEnd;
        c.write = write;
        c.flushed = flushed;
        c.stages.putAll(stages);
        return c;
    }
}
