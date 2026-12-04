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
        return switch (this) {
            case ADD_D, SUB_D, ADD_S, SUB_S -> StationType.FP_ADD;
            case MUL_D, DIV_D, MUL_S, DIV_S -> StationType.FP_MUL;
            case ADDI, SUBI, BNE, BEQ -> StationType.INT;
            case LW, LD, L_S, L_D -> StationType.LOAD;
            case SW, SD, S_S, S_D -> StationType.STORE;
        };
    }

    public boolean isLoad() {
        return stationType() == StationType.LOAD;
    }

    public boolean isStore() {
        return stationType() == StationType.STORE;
    }

    public boolean isBranch() {
        return this == BNE || this == BEQ;
    }

    /** Bytes a load or store accesses: 4 or 8. */
    public int accessBytes() {
        return switch (this) {
            case LW, L_S, SW, S_S -> 4;
            case LD, L_D, SD, S_D -> 8;
            default -> throw new IllegalStateException(this + " does not access memory");
        };
    }
}
