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
        throw new UnsupportedOperationException("TODO Person 1");
    }
}
