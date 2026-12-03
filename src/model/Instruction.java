package model;

/** One line of the program, as parsed. Never changes. Owner: shared (Person 2 keeps it). */
public class Instruction {
    public final int index;
    public final int address;        // index * 4
    public final OpType op;
    public final String dest;        // null if none
    public final String src1;        // base register for loads and stores
    public final String src2;        // value register for stores
    public final int imm;            // immediate or offset
    public final String targetLabel; // branches only
    public final int targetIndex;    // branches only, otherwise -1
    public final String text;        // original line

    public Instruction(int index, OpType op, String dest, String src1, String src2,
                       int imm, String targetLabel, int targetIndex, String text) {
        this.index = index;
        this.address = index * 4;
        this.op = op;
        this.dest = dest;
        this.src1 = src1;
        this.src2 = src2;
        this.imm = imm;
        this.targetLabel = targetLabel;
        this.targetIndex = targetIndex;
        this.text = text;
    }
}
