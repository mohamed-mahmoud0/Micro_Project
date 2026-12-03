package model;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Everything the user sets. Owner: Person 1 fills the defaults, Person 2 keeps the class. */
public class Config {
    public final Map<OpType, Integer> latency = new EnumMap<>(OpType.class);
    public final Map<StationType, Integer> stationSize = new EnumMap<>(StationType.class);

    public int cacheSize;
    public int blockSize;
    public int hitLatency;
    public int missPenalty;
    public int memorySize;

    /** True = regular pipeline (no out-of-order execution). */
    public boolean inOrder;

    public final Map<String, Double> startRegisters = new LinkedHashMap<>();
    public final Map<Integer, Double> startMemory = new LinkedHashMap<>();

    /** The default settings listed under Person 1 in the plan. */
    public static Config defaults() {
       Config c = new Config();

        for (OpType op : OpType.values()) {
            int lat = switch (op) {
                case ADD_D, SUB_D, ADD_S, SUB_S -> 2;
                case MUL_D, MUL_S -> 10;
                // ... your lines here ...
                case DIV_D, DIV_S -> 40;
                case LW, LD, L_S, L_D, SW, SD, S_S, S_D -> 2;
                case ADDI, SUBI, BNE, BEQ -> 1;
            };
            c.latency.put(op, lat);
        }

        c.stationSize.put(StationType.FP_ADD, 3);
        // ... your lines here ...
        c.stationSize.put(StationType.FP_MUL, 2);
        c.stationSize.put(StationType.INT, 2);
        c.stationSize.put(StationType.LOAD, 3);
        c.stationSize.put(StationType.STORE, 3);

        c.cacheSize = 256;
        // ... your lines here ...
        c.blockSize = 16;
        c.hitLatency = 1;
        c.missPenalty = 10;
        c.memorySize = 65536;

        return c;
    }
}
