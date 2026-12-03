package model;

/** Every supported instruction. Owner: shared (Person 2 keeps it). */
public enum OpType {
    ADD_D, SUB_D, MUL_D, DIV_D,
    ADD_S, SUB_S, MUL_S, DIV_S,
    ADDI, SUBI,
    LW, LD, L_S, L_D,
    SW, SD, S_S, S_D,
    BNE, BEQ;

    /** Which kind of station this instruction uses. */
    public StationType stationType() {
        throw new UnsupportedOperationException("TODO Person 2");
    }

    public boolean isLoad() {
        throw new UnsupportedOperationException("TODO Person 2");
    }

    public boolean isStore() {
        throw new UnsupportedOperationException("TODO Person 2");
    }

    public boolean isBranch() {
        throw new UnsupportedOperationException("TODO Person 2");
    }

    /** Bytes a load or store accesses: 4 or 8. */
    public int accessBytes() {
        throw new UnsupportedOperationException("TODO Person 2");
    }
}
