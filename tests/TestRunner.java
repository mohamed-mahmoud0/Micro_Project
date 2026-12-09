import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import core.Simulator;
import input.ParseException;
import input.ProgramParser;
import input.StartingValuesLoader;
import model.Config;
import model.CycleSnapshot;
import model.Instruction;
import model.OpType;
import model.StationType;
import model.TimingRow;

import java.util.Comparator;


public class TestRunner {

    static final Path PROGRAMS = Path.of("tests/programs");
    static final Path EXPECTED = Path.of("tests/expected");
    static final Path VALUES  = Path.of("tests/values");
    static final int MAX_CYCLES = 2000;
    //sets the maximum number of cycles allowed for one test
    static int passed = 0;
    static int failed = 0;
    //how mny tests have passed and failed


    public static void main(String[] args) throws Exception {
       //begins executing code inside this method
     List<Path> programs = new ArrayList<>();
     //empty it to hold test progrm file paths
    try (var files = Files.list(PROGRAMS)) {
        //opens test/programs
        //try used to close directory stream when block finishes
        for (Path p : files.toList()) {
        if (p.toString().endsWith(".txt")) {
            programs.add(p);
        }
    }
    }
    programs.sort(Comparator.naturalOrder());
    for(Path program : programs) {
        String name = stem(program);
        //gets nameof each program file without extenstiom
        runTimingTest(name,program,EXPECTED.resolve(name + ".txt"),false);
        //name of test,path for expected result, and false for tomasulo mode in this case inOrder
        // actually runs test for each program here
    }
    // //for test 13, runs each program 1,5,6 inorder true to test pipelining
    //     runTimingTest("13_regular_lecture_example",
    //             PROGRAMS.resolve("01_lecture_example.txt"),
    //             EXPECTED.resolve("13_regular_lecture_example.txt"), true);
    //     runTimingTest("13_regular_spec_loop",
    //             PROGRAMS.resolve("05_spec_loop.txt"),
    //             EXPECTED.resolve("13_regular_spec_loop.txt"), true);
    //     runTimingTest("13_regular_l13_loop",
    //             PROGRAMS.resolve("06_l13_loop.txt"),
    //             EXPECTED.resolve("13_regular_l13_loop.txt"), true);

        //run test 12, goes thru 10 files in tests/programs/12_bad_input
        runBadInputTest();

     System.out.println();
     System.out.println(passed + " passed, " + failed + " failed");

}

static void runTimingTest(String name, Path programFile,Path expectedFile, boolean inOrder) {
    try{
        List<Instruction> program = new ProgramParser().parse(programFile);
        //parses the program file  from assembly instructioons into instruction objects simulator cn understand
        List<String[]> expected = readExpected(expectedFile);
        //reads the expected timing results and stores them in expected

        Config config = Config.defaults();
        //gives the test a configuration object containing the default simulator settings
        applySettings(programFile, config);
        //pdates the configuration using settings written inside the current test’s program file
        config.inOrder = inOrder;

        //builds the path to this test’s starting values file
        Path values = VALUES.resolve(stem(programFile) + ".txt");
            if (Files.exists(values)) {
                new StartingValuesLoader().load(values, config);

                //Reads the file at values and puts its starting values into config, ready for the simulator to use
            }

            Simulator sim = new Simulator(program, config);
             CycleSnapshot last = null;
             //hold latest cycle , cyclesnapshot is a class that holds mmost recent cyscle snapshot
             for (int cycle = 1; cycle <= MAX_CYCLES && !sim.isFinished(); cycle++) {
                last = sim.step();
                //run one cycle store resulting state in last
            }
             compare(name, expected, last.timing);
             //check whether the simulator produced the expected instruction timings
         }catch(Exception e){
            fail(name, e.getMessage());
         }


}

//review this 

//turns both tables into lines like "3 | 4 | 14 | 15" and checks they are equal
static void compare(String name, List<String[]> expected, List<TimingRow> actual) {
    //expected rows: keep only the cycles (everything after the instruction)
    List<String> want = new ArrayList<>();
    for (String[] e : expected) {
        want.add(String.join(" | ", Arrays.copyOfRange(e, 2, e.length)));
    }

    //actual rows, in issue order, written the same way
    actual.sort(Comparator.comparingInt(r -> r.issue));
    List<String> got = new ArrayList<>();
    for (TimingRow r : actual) {
        if (r.flushed) {
            got.add(r.issue + " | flushed");
        } else {
            String write = (r.write == 0) ? "-" : String.valueOf(r.write);
            got.add(r.issue + " | " + r.execStart + " | " + r.execEnd + " | " + write);
        }
    }

    if (want.equals(got)) {
        pass(name);
        return;
    }
    //print only the rows that differ
    String why = "expected " + want.size() + " rows, got " + got.size();
    for (int i = 0; i < Math.min(want.size(), got.size()); i++) {
        if (!want.get(i).equals(got.get(i))) {
            why += "\n      row " + (i + 1) + " " + expected.get(i)[1]
                 + ": expected " + want.get(i) + ", actual " + got.get(i);
        }
    }
    fail(name, why);
}

//test 12: every file in 12_bad_input must give the error written in expected/12_bad_input.txt
static void runBadInputTest() throws Exception {
    String name = "12_bad_input";
    Path folder = PROGRAMS.resolve(name);
    List<String> diffs = new ArrayList<>();
    int checked = 0;
    for (String line : Files.readAllLines(EXPECTED.resolve(name + ".txt"))) {
        line = line.trim();
        if (line.isEmpty() || line.startsWith(";")) continue;
        //each line is "file | expected error message"
        String[] parts = line.split("\\|", 2);
        String file = parts[0].trim();
        String wantMessage = parts[1].trim();
        checked++;
        try {
            new ProgramParser().parse(folder.resolve(file));
            diffs.add(file + ": no error was reported");
        } catch (ParseException e) {
            if (!e.getMessage().equals(wantMessage)) {
                diffs.add(file + ": expected \"" + wantMessage + "\", got \"" + e.getMessage() + "\"");
            }
        } catch (Exception e) {
            diffs.add(file + ": crashed with " + e);
        }
    }
       if (checked == 0) fail(name, "no rows in expected/12_bad_input.txt");
    else if (diffs.isEmpty()) pass(name + " (" + checked + " files)");
    else fail(name, String.join("\n      ", diffs));
}

//reads an expected file: each row split at "|", lines starting with ";" are comments
static List<String[]> readExpected(Path file) throws Exception {
    List<String[]> rows = new ArrayList<>();
    for (String line : Files.readAllLines(file)) {
        line = line.trim();
        if (line.isEmpty() || line.startsWith(";")) continue;
        String[] parts = line.split("\\|");
        for (int i = 0; i < parts.length; i++) parts[i] = parts[i].trim();
        rows.add(parts);
    }
    return rows;
}

//reads the "; @settings ..." line, for example "; @settings hit=1 penalty=7 block=64"
//anything after "(" is a comment, "defaults" changes nothing
static void applySettings(Path programFile, Config config) throws Exception {
    for (String line : Files.readAllLines(programFile)) {
        line = line.trim();
        if (!line.replace(" ", "").startsWith(";@settings")) continue;
        String settings = line.substring(line.indexOf("@settings") + "@settings".length());
        int bracket = settings.indexOf('(');
        if (bracket >= 0) settings = settings.substring(0, bracket);

        for (String token : settings.trim().split("\\s+")) {
            if (token.isEmpty() || token.equals("defaults")) continue;
            String[] kv = token.split("=");
            String key = kv[0].trim();
            int value = Integer.parseInt(kv[1].trim());
            switch (key) {
                case "hit" -> config.hitLatency = value;
                case "penalty" -> config.missPenalty = value;
                case "cache" -> config.cacheSize = value;
                case "block" -> config.blockSize = value;
                case "memory" -> config.memorySize = value;
                default -> {
                    if (isStationType(key)) config.stationSize.put(StationType.valueOf(key), value);
                    else config.latency.put(OpType.valueOf(key), value);   //e.g. MUL_D=10
                }
            }
        }
    }
}

//true for FP_ADD, FP_MUL, INT, LOAD, STORE
static boolean isStationType(String key) {
    for (StationType t : StationType.values()) if (t.name().equals(key)) return true;
    return false;
}

//file name without ".txt", for example "05_spec_loop"
static String stem(Path file) {
    String n = file.getFileName().toString();
    return n.endsWith(".txt") ? n.substring(0, n.length() - 4) : n;
}

static void pass(String name) {
    passed++;
    System.out.println("PASS  " + name);
}

static void fail(String name, String why) {
    failed++;
    System.out.println("FAIL  " + name);
    System.out.println("      " + why);
}

}