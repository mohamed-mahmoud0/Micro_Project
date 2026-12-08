package core;

import input.ProgramParser;
import input.StartingValuesLoader;
import java.nio.file.Path;
import java.util.List;
import model.Config;
import model.Instruction;

/** Runs a program in the terminal, printing every cycle. Owner: Person 2.
 *
 *  java -cp out core.CoreDemo <program.txt> [values.txt] [max cycles]
 *  e.g. java -cp out core.CoreDemo samples/lecture_example.txt samples/lecture_example_values.txt 3
 */
public class CoreDemo {
    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            System.out.println("usage: java -cp out core.CoreDemo <program.txt> [values.txt] [max cycles]");
            return;
        }
        List<Instruction> program = new ProgramParser().parse(Path.of(args[0]));
        Config config = Config.defaults();
        if (args.length > 1) new StartingValuesLoader().load(Path.of(args[1]), config);
        int maxCycles = args.length > 2 ? Integer.parseInt(args[2]) : 500;

        Simulator simulator = new Simulator(program, config);
        ConsolePrinter printer = new ConsolePrinter();
        for (int i = 0; i < maxCycles && !simulator.isFinished(); i++) {
            printer.print(simulator.step());
        }
    }
}
