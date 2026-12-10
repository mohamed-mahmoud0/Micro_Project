package memory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

import model.OpType;


public class ByteMemory {

    public static final ByteOrder BYTE_ORDER = ByteOrder.LITTLE_ENDIAN;

    private final byte[] bytes;
    private final ByteBuffer view;
    /** Where values were put (start address -> the store that wrote it), for the Memory panel. */
    private final TreeMap<Integer, OpType> values = new TreeMap<>();

    public ByteMemory(int size) {
        if (size <= 0) throw new IllegalArgumentException("Memory size must be positive");
        bytes = new byte[size];
        view = ByteBuffer.wrap(bytes).order(BYTE_ORDER);
    }

    public int size() { return bytes.length; }

    /** Writes each starting value as an 8-byte double (plan: "M[0]=1.5"). */
    public void loadStartValues(Map<Integer, Double> values) {
        for (Map.Entry<Integer, Double> e : values.entrySet()) {
            write(e.getKey(), OpType.S_D, e.getValue());
        }
    }

    /** Throws if [address, address+size) is outside memory. Any start address is fine. */
    public void checkAccess(int address, int size) {
        if (address < 0 || address + size > bytes.length) {
            throw new MemoryAccessException("Address " + address + " is outside memory (0.."
                    + (bytes.length - 1) + ")");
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
        remember(address, op);
    }

    /** Records a value at [address, address+size); values it overwrites, even partly, are dropped. */
    private void remember(int address, OpType op) {
        int end = address + op.accessBytes();
        values.entrySet().removeIf(e -> e.getKey() < end && address < e.getKey() + e.getValue().accessBytes());
        values.put(address, op);
    }

    /** Copy of where values are: start address -> the store type that wrote it, lowest address first. */
    public Map<Integer, OpType> valueLocations() {
        return new TreeMap<>(values);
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
