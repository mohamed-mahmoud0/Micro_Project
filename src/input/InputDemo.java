package input;

import java.nio.file.Path;
import java.util.List;
import model.Config;
import model.Instruction;
import model.OpType;

/** Console test for Person 1's input package. Run it to check everything still works. */
public class InputDemo {

    public static void main(String[] args) throws Exception {

        // 1. Default settings
        Config c = Config.defaults();
        System.out.println("===== Default settings =====");
        System.out.println("Latencies: " + c.latency);
        System.out.println("Sizes:     " + c.stationSize);
        System.out.println("Cache " + c.cacheSize + " B, block " + c.blockSize
                + " B, hit " + c.hitLatency + ", penalty " + c.missPenalty
                + ", memory " + c.memorySize + " B");

        // 2. Parse every sample program
        String[] names = {"spec_loop", "lecture_example", "l13_loop", "address_clash", "forward_branch", "test_alu"};
        for (int n = 0; n < names.length; n++) {
            System.out.println();
            System.out.println("===== " + names[n] + " =====");
            List<Instruction> program = new ProgramParser().parse(Path.of("samples/" + names[n] + ".txt"));
            for (int i = 0; i < program.size(); i++) {
                Instruction ins = program.get(i);
                System.out.println(ins.index + "  " + ins.op
                        + "  dest=" + ins.dest + "  src1=" + ins.src1 + "  src2=" + ins.src2
                        + "  imm=" + ins.imm + "  target=" + ins.targetIndex);
            }
        }

        // 3. The error file: should stop with a clear message, not crash
        System.out.println();
        System.out.println("===== errors =====");
        try {
            new ProgramParser().parse(Path.of("samples/errors.txt"));
            System.out.println("PROBLEM: no error was found!");
        } catch (ParseException e) {
            System.out.println("Error found correctly: " + e.getMessage());
        }

        // 4. Settings check
        System.out.println();
        System.out.println("===== settings check =====");
        ConfigValidator validator = new ConfigValidator();
        System.out.println("Defaults: " + validator.check(c));
        Config bad = Config.defaults();
        bad.blockSize = 12;
        bad.cacheSize = 100;
        bad.latency.put(OpType.MUL_D, 0);
        System.out.println("Bad settings: " + validator.check(bad));

        // 5. Starting values
        System.out.println();
        System.out.println("===== starting values =====");
        Config v = Config.defaults();
        new StartingValuesLoader().load(Path.of("samples/spec_loop_values.txt"), v);
        System.out.println("Registers: " + v.startRegisters);
        System.out.println("Memory:    " + v.startMemory);
    }
}