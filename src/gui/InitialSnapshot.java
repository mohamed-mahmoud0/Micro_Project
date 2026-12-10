package gui;

import java.util.List;
import java.util.Map;
import memory.ByteMemory;
import memory.CacheLine;
import model.Config;
import model.CycleSnapshot;
import model.Instruction;
import model.LoadStoreBuffer;
import model.RegisterFile;
import model.ReservationStation;
import model.StationType;

/**
 * Builds "cycle 0": the machine before the first cycle, straight from the settings.
 * Empty stations and buffers, the starting register and memory values, an empty cache and the
 * whole program in the queue. It lets Previous go back to the very start. Owner: Person 5.
 */
final class InitialSnapshot {
    private InitialSnapshot() {
    }

    /** How many instructions the queue shows. */
    static final int QUEUE_SHOWN = 12;

    static CycleSnapshot build(List<Instruction> program, Config config) {
        CycleSnapshot s = new CycleSnapshot();
        s.cycle = 0;

        if (!config.inOrder) {                  // the regular pipeline has no stations or buffers
            addStations(s, StationType.FP_ADD, "A", config);
            addStations(s, StationType.FP_MUL, "M", config);
            addStations(s, StationType.INT, "I", config);
            addBuffers(s, StationType.LOAD, "L", config);
            addBuffers(s, StationType.STORE, "S", config);
        }

        s.registers = new RegisterFile();
        for (Map.Entry<String, Double> e : config.startRegisters.entrySet()) {
            s.registers.get(e.getKey()).value = e.getValue();
        }

        if (config.blockSize > 0) {
            for (int i = 0; i < config.cacheSize / config.blockSize; i++) {
                s.cache.add(new CacheLine(config.blockSize));
            }
        }

        ByteMemory memory = new ByteMemory(config.memorySize);
        memory.loadStartValues(config.startMemory);
        s.memory = memory.readBytes(0, config.memorySize);
        s.memoryValues = memory.valueLocations();

        s.queue.addAll(program.subList(0, Math.min(QUEUE_SHOWN, program.size())));
        s.predictor = config.inOrder ? null      // the regular pipeline does not predict
                : new int[]{3};                  // TA notes (Dec 6): one counter, starting at 11
        s.events.add(program.size() + " instructions loaded, "
                + (config.inOrder ? "regular pipeline (IF ID EX MEM WB, forwarding)" : "Tomasulo (out of order)")
                + ". Press Next to run cycle 1.");
        return s;
    }

    private static void addStations(CycleSnapshot s, StationType type, String prefix, Config config) {
        int n = config.stationSize.getOrDefault(type, 0);
        for (int i = 1; i <= n; i++) {
            ReservationStation rs = new ReservationStation();
            rs.tag = prefix + i;
            rs.type = type;
            s.stations.add(rs);
        }
    }

    private static void addBuffers(CycleSnapshot s, StationType type, String prefix, Config config) {
        int n = config.stationSize.getOrDefault(type, 0);
        for (int i = 1; i <= n; i++) {
            s.buffers.add(new LoadStoreBuffer(prefix + i, type));
        }
    }
}
