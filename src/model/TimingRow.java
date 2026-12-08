package model;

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

    public TimingRow copy() {
        TimingRow c = new TimingRow();
        c.instruction = instruction;
        c.iteration = iteration;
        c.issue = issue;
        c.execStart = execStart;
        c.execEnd = execEnd;
        c.write = write;
        c.flushed = flushed;
        return c;
    }
}
