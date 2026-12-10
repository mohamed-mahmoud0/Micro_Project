package model;

import java.util.ArrayList;
import java.util.List;
import memory.CacheLine;

/** What the GUI shows for one cycle. Holds copies only, never engine objects.
 *  Owner: shared (Person 2 keeps it). */
public class CycleSnapshot {
    public int cycle;
    public boolean finished;
    public List<TimingRow> timing = new ArrayList<>();
    public List<ReservationStation> stations = new ArrayList<>();
    public List<LoadStoreBuffer> buffers = new ArrayList<>();  // loads and stores
    public RegisterFile registers;
    public List<CacheLine> cache = new ArrayList<>();
    public int hits, misses;
    public List<Instruction> queue = new ArrayList<>();
    public int[] predictor = new int[8];                       // counters 0..3
    public List<String> events = new ArrayList<>();
    public String cdbTag;                                      // null = nothing on the CDB
    public double cdbValue;
    public byte[] memory;                                      // copy of the data memory, for the GUI's
                                                               // Memory panel (null = not sent).
                                                               // Added by Person 5, Dec 7: TA notes say
                                                               // the output must show memory.
    public java.util.Map<Integer, OpType> memoryValues;        // where values are: start address -> store
                                                               // type (S.D, SD, SW, S.S); null = not sent
}
