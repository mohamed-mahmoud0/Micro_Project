package gui;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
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

    /** Reads the 8-byte double at offset i of a byte array, in the memory's byte order. */
    static double doubleAt(byte[] bytes, int i) {
        return ByteBuffer.wrap(bytes, i, 8).order(ByteMemory.BYTE_ORDER).getDouble();
    }

    /** Shows a cache block as the doubles it holds: [1.0, 2.0]. */
    static String blockAsDoubles(byte[] data) {
        if (data == null || data.length == 0) {
            return "";
        }
        if (data.length % 8 != 0) {
            StringBuilder hex = new StringBuilder();
            for (byte b : data) {
                hex.append(String.format("%02X ", b));
            }
            return hex.toString().trim();
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < data.length; i += 8) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(num(doubleAt(data, i), true));
        }
        return sb.append(']').toString();
    }
}
