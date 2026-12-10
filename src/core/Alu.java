package core;

import model.OpType;

/** The arithmetic for FP, integer and branch instructions. Loads and stores are Person 3's. Owner: Person 2. */
public final class Alu {
    private Alu() { }

    /**
     * The result of op on vj and vk (or vj and the immediate a).
     * Branches give 1 (taken) or 0 (not taken). Division by zero follows IEEE (Infinity or NaN).
     */
    public static double compute(OpType op, double vj, double vk, int a) {
        return switch (op) {
            case ADD_D -> vj + vk;
            case SUB_D -> vj - vk;
            case MUL_D -> vj * vk;
            case DIV_D -> vj / vk;

            // single precision: work in 32-bit float, so the result is rounded like real .S hardware
            case ADD_S -> (float) vj + (float) vk;
            case SUB_S -> (float) vj - (float) vk;
            case MUL_S -> (float) vj * (float) vk;
            case DIV_S -> (float) vj / (float) vk;

            // integer registers hold whole numbers stored as doubles
            case ADDI -> (int) vj + a;
            case SUBI -> (int) vj - a;

            case BEQ -> vj == vk ? 1 : 0;
            case BNE -> vj != vk ? 1 : 0;

            case LW, LD, L_S, L_D, SW, SD, S_S, S_D ->
                throw new IllegalArgumentException(op + " runs in the load/store buffers, not the ALU");
        };
    }
}
