package memory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Map;

import model.OpType;

/**
 * Byte-addressed memory. Unaligned addresses are an error. Owner: Person 3.
 *
 * Every address names one byte. A word (LW, SW, L.S, S.S) uses 4 bytes and a double
 * (LD, SD, L.D, S.D) uses 8. Accesses must be aligned to their size, so an access never
 * crosses a cache block boundary.
 */
public class ByteMemory {

    /**
     * Byte order: which piece of a multi-byte number goes into the lowest address.
     * Little-endian = the lowest (least significant) byte first, e.g. SW of 258 at 100
     * gives bytes 100..103 = 02 01 00 00. It does not change any timing or any value read
     * back with the same size it was written. Agreed choice; flip here if the team changes it.
     */
    public static final ByteOrder BYTE_ORDER = ByteOrder.LITTLE_ENDIAN;

    private final byte[] bytes;
    private final ByteBuffer view;

    public ByteMemory(int size) {
        if (size <= 0) throw new IllegalArgumentException("Memory size must be positive");
        bytes = new byte[size];
        view = ByteBuffer.wrap(bytes).order(BYTE_ORDER);
    }

    public int size() { return bytes.length; }

    /** Writes each starting value as an 8-byte double (plan: "M[0]=1.5"). */
    public void loadStartValues(Map<Integer, Double> values) {
        for (Map.Entry<Integer, Double> e : values.entrySet()) {
            writeDouble(e.getKey(), e.getValue());
        }
    }

    /** Throws if [address, address+size) is unaligned or outside memory. */
    public void checkAccess(int address, int size) {
        if (address < 0 || address + size > bytes.length) {
            throw new MemoryAccessException("Address " + address + " is outside memory (0.."
                    + (bytes.length - 1) + ")");
        }
        if (address % size != 0) {
            throw new MemoryAccessException("Address " + address + " is not aligned to "
                    + size + " bytes");
        }
    }

    // ---- typed reads / writes -------------------------------------------------------

    public int readInt(int address)                 { checkAccess(address, 4); return view.getInt(address); }
    public float readFloat(int address)             { checkAccess(address, 4); return view.getFloat(address); }
    public long readLong(int address)               { checkAccess(address, 8); return view.getLong(address); }
    public double readDouble(int address)           { checkAccess(address, 8); return view.getDouble(address); }

    public void writeInt(int address, int value)       { checkAccess(address, 4); view.putInt(address, value); }
    public void writeFloat(int address, float value)   { checkAccess(address, 4); view.putFloat(address, value); }
    public void writeLong(int address, long value)     { checkAccess(address, 8); view.putLong(address, value); }
    public void writeDouble(int address, double value) { checkAccess(address, 8); view.putDouble(address, value); }

    /**
     * Reads the value a load instruction gets. Registers hold doubles, so:
     * LW = 4-byte int, LD = 8-byte long, L.S = 4-byte float, L.D = 8-byte double.
     */
    public double read(int address, OpType op) {
        switch (op) {
            case LW:  return readInt(address);
            case LD:  return readLong(address);
            case L_S: return readFloat(address);
            case L_D: return readDouble(address);
            default: throw new IllegalArgumentException(op + " is not a load");
        }
    }

    /** Writes the value a store instruction stores (cast to the store's format). */
    public void write(int address, OpType op, double value) {
        switch (op) {
            case SW:  writeInt(address, (int) value); break;
            case SD:  writeLong(address, (long) value); break;
            case S_S: writeFloat(address, (float) value); break;
            case S_D: writeDouble(address, value); break;
            default: throw new IllegalArgumentException(op + " is not a store");
        }
    }

    /** Copy of `length` raw bytes starting at `start` (used to fill a cache line). */
    public byte[] readBytes(int start, int length) {
        if (start < 0 || start + length > bytes.length) {
            throw new MemoryAccessException("Block at " + start + " is outside memory");
        }
        return Arrays.copyOfRange(bytes, start, start + length);
    }

    public byte readByte(int address) { return bytes[address]; }
}
