package gui;

import java.math.BigDecimal;
import java.math.RoundingMode;
import memory.ByteMemory;
import model.OpType;

/** Small helpers that turn values into the text shown in the tables. Owner: Person 5. */
final class Fmt {
    private Fmt() {
    }

    /** "ADD_D" -> "ADD.D". */
    static String op(OpType op) {
        return op == null ? "" : op.name().replace('_', '.');
    }

    /** A cycle number, or empty while it has not happened yet (0). */
    static String cycle(int c) {
        return c > 0 ? String.valueOf(c) : "";
    }

    /** A tag, or empty when there is none. */
    static String tag(String t) {
        return t == null ? "" : t;
    }

    /** A number. FP values keep one decimal (2.0), integer values have none (32). */
    static String num(double v, boolean fp) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return String.valueOf(v);
        }
        if (v == Math.rint(v) && Math.abs(v) < 1e15) {
            long whole = (long) v;
            return fp ? whole + ".0" : String.valueOf(whole);
        }
        return BigDecimal.valueOf(v).setScale(4, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString();
    }

    /** True for FP registers (F0..F31). */
    static boolean isFpName(String register) {
        return register != null && register.startsWith("F");
    }

    /** Is this op working on FP values? Loads/stores into F registers count as FP. */
    static boolean isFp(OpType op) {
        if (op == null) {
            return false;
        }
        return switch (op) {
            case ADDI, SUBI, BNE, BEQ, LW, LD, SW, SD -> false;
            default -> true;
        };
    }

    /** Bytes [start, start+length) as hex, lowest address first: "00 00 00 00 00 00 10 40". */
    static String hex(byte[] bytes, int start, int length) {
        if (bytes == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < start + length && i < bytes.length; i++) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(String.format("%02X", bytes[i]));
        }
        return sb.toString();
    }

    /** What kind of value a store leaves in memory. */
    static String valueType(OpType store) {
        return switch (store) {
            case S_D -> "double";
            case SD -> "long";
            case SW -> "int";
            case S_S -> "float";
            default -> op(store);
        };
    }

    /** The value at an address, read the way the store that wrote it stored it. */
    static String valueAt(byte[] bytes, int address, OpType store) {
        return switch (store) {
            case S_D -> num(Double.longBitsToDouble(ByteMemory.bitsAt(bytes, address, 8)), true);
            case SD -> String.valueOf(ByteMemory.bitsAt(bytes, address, 8));
            case SW -> String.valueOf(ByteMemory.bitsAt(bytes, address, 4));
            case S_S -> num(Float.intBitsToFloat((int) ByteMemory.bitsAt(bytes, address, 4)), true);
            default -> "";
        };
    }
}
