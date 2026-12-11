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
// this file runs all the tests without gui and checks rseult against expected table

public class TestRunner {

    static final Path PROGRAMS = Path.of("tests/programs");
    static final Path EXPECTED = Path.of("tests/expected");
    static final Path VALUES  = Path.of("tests/values");
    //stores the loocs of the folders 





    static final int MAX_CYCLES = 2000;
    //sets the maximum number of cycles allowed for one test so that runner can stop evern if simulator is stucl 
    static int passed = 0;
    static int failed = 0;
    //how mny tests have passed and failed, static so that they can be changed throughout the file 


    public static void main(String[] args) throws Exception {
       //begins executing code inside this method
    List<Path> programs = new ArrayList<>();
    //each entry in this list is a path to a test program file
     //empty it to hold test progrm file paths
    
     try (var files = Files.list(PROGRAMS)) {
        //opens test/programs
        //try used to close directory stream when block finishes
        for (Path p : files.toList()) {
        if (p.toString().endsWith(".txt")) {
            //exluding test 12 badinput folder will be handled by readBadInputTest()
            programs.add(p);
        }
    }
    }
    programs.sort(Comparator.naturalOrder());
    //sorts programs in ascending order( since  they start with nums)


    //one path at a time from sorted list 
    for(Path program : programs) {
        String name = stem(program);
        //gets nameof each program file without extenstiom ".txt"
        runTimingTest(name,program,EXPECTED.resolve(name + ".txt"),false);
        //name of test,path for expected result, and false for tomasulo mode in this case inOrder not the regular pipeline mode
        // actually runs test for each program here
    }
        //for test 13, runs each program 1,5,6 in regular pipeline mode (inOrder = true)
        runTimingTest("13_regular_lecture_example",
                PROGRAMS.resolve("01_lecture_example.txt"),
                EXPECTED.resolve("13_regular_lecture_example.txt"), true);
        runTimingTest("13_regular_spec_loop",
                PROGRAMS.resolve("05_spec_loop.txt"),
                EXPECTED.resolve("13_regular_spec_loop.txt"), true);
        runTimingTest("13_regular_l13_loop",
                PROGRAMS.resolve("06_l13_loop.txt"),
                EXPECTED.resolve("13_regular_l13_loop.txt"), true);

        //run test 12, goes thru 10 files in tests/programs/12_bad_input
        runBadInputTest();

     System.out.println();
     System.out.println(passed + " passed, " + failed + " failed");

}

static void runTimingTest(String name, Path programFile,Path expectedFile, boolean inOrder) {
    
    //reads program and its expected table for all programs except 12
    
    try{
        List<Instruction> program = new ProgramParser().parse(programFile);
        //parses the program file  from assembly instructioons into instruction objects simulator cn understand
        List<String[]> expected = readExpected(expectedFile);
        //reads the expected timing results and stores them in expected

        Config config = Config.defaults();
        //starts with simullator's default setting 
        applySettings(programFile, config);
        //pdates the configuration using settings written inside the current test’s program file
        config.inOrder = inOrder;

        //builds the path to this tests starting values file
        Path values = VALUES.resolve(stem(programFile) + ".txt");
            if (Files.exists(values)) {
                new StartingValuesLoader().load(values, config);
                //creates a new loader, calls load method  to read starting values and put it in config 
            }
    
            Simulator sim = new Simulator(program, config);
            //creates a new simulator 
             CycleSnapshot last = null;
             //starts empty no cyele created yet

             for (int cycle = 1; cycle <= MAX_CYCLES && !sim.isFinished(); cycle++) {
                last = sim.step();
                //run one cycle store resulting state in last
            }
             compare(name, expected, last.timing);
             //check whether the simulator produced the expected instruction timings against timing table in cyclesnapshot class 
         }catch(Exception e){
            fail(name, e.getMessage());
         }


}

//review this 

static void compare(String name, List<String[]> expected, List<TimingRow> actual) {
    List<String> want = new ArrayList<>();
    //holds timing string per expected row 

    for (String[] e : expected) {
        want.add(String.join(" | ", Arrays.copyOfRange(e, 2, e.length)));
        //takes one row at a time from expected file to corresponding test 
        //skips first 2 cells in the table 
        //join the rest of the 4 cells togethr using |
        // to compare the cycles against sim
        // add to want 
    }


    actual.sort(Comparator.comparingInt(r -> r.issue));
    //actual results form sim , sorts the issue cycles ascendigly . earliest to latest
    List<String> got = new ArrayList<>();
    for (TimingRow r : actual) {
        //go thru each row at a time call current row r
        if (r.flushed) {
            got.add(r.issue + " | flushed");
        } else {
            String write = (r.write == 0) ? "-" : String.valueOf(r.write);
            //no write cycle recorderd 
            got.add(r.issue + " | " + r.execStart + " | " + r.execEnd + " | " + write);
            // joins all cycles into one line 
        }
    }

    if (want.equals(got)) {
        //checks if have same num of rows 
        pass(name);
        return;
    }
    //print only the rows that differ
    String why = "expected " + want.size() + " rows, got " + got.size();
    //message to print if the number of rows differ
   
    for (int i = 0; i < Math.min(want.size(), got.size()); i++) {
        if (!want.get(i).equals(got.get(i))) {
            why += "\n      row " + (i + 1) + " " + expected.get(i)[1]
                 + ": expected " + want.get(i) + ", actual " + got.get(i);
        }
        //checks expected timings row by row when they differ adds instruction expected timings 
    }
    fail(name, why);
}

//test 12: every file in 12_bad_input must give the error written in expected/12_bad_input.txt
static void runBadInputTest() throws Exception {
    String name = "12_bad_input";
    Path folder = PROGRAMS.resolve(name);
    //builds program path


    List<String> diffs = new ArrayList<>();
    //creates empty list to collect problems during testing 
    int checked = 0;
    //counter for how many bad input cases we check
    for (String line : Files.readAllLines(EXPECTED.resolve(name + ".txt"))) {
        //line by line in corresponding expected file
        line = line.trim();
        //remove spaces from beginning and end 

        if (line.isEmpty() || line.startsWith(";")) continue;
        // skip if comment or empty 

        String[] parts = line.split("\\|", 2);
        //split before teh | and after into 2 cells
        String file = parts[0].trim();
        //remove space and save in file 
        String wantMessage = parts[1].trim();
        //expected error msg remove surrounding spaces 
        checked++;
        try {
            new ProgramParser().parse(folder.resolve(file));
            //[arser to read this test file 
            diffs.add(file + ": no error was reported");
            //if reached this line and didnt go to ctch blk then no error 
        } catch (ParseException e) {
            if (!e.getMessage().equals(wantMessage)) {
                diffs.add(file + ": expected \"" + wantMessage + "\", got \"" + e.getMessage() + "\"");
                //reports error
            }
        } catch (Exception e) {
            diffs.add(file + ": crashed with " + e);
            //other exceptions that werent handled 
        }
    }
    if (checked == 0) fail(name, "no rows in expected/12_bad_input.txt");
    //no casese checked the fail
    else if (diffs.isEmpty()) pass(name + " (" + checked + " files)");
    //all casese gave the expected errors pass
    else fail(name, String.join("\n      ", diffs));
    //any case behaved incorrectly fail and print the problems
}

//reads an expected file: each row split at "|", lines starting with ";" are comments
static List<String[]> readExpected(Path file) throws Exception {
    List<String[]> rows = new ArrayList<>();
    for (String line : Files.readAllLines(file)) {
        //read actual file amd go thru each line  at a time 
        line = line.trim();
        if (line.isEmpty() || line.startsWith(";")) continue;
        //if empty or comment goees to nxt iteration of loop
        String[] parts = line.split("\\|");
        // becomes [1,ADD.D,f1,f2,f3] for example
    for (int i = 0; i < parts.length; i++) {
         parts[i] = parts[i].trim();
    }        

    rows.add(parts);
    }
    return rows;
}

//reads the "; @settings ..." line, for example "; @settings hit=1 penalty=7 block=64" inside the test program
//anything after "(" is a comment, "defaults" changes nothing
static void applySettings(Path programFile, Config config) throws Exception {
    //needs configurarion object to update the settings in it
    for (String line : Files.readAllLines(programFile)) {
        //one line at a time
        line = line.trim();
        //remove spaces at beginning and at end
        if (!line.replace(" ", "").startsWith(";@settings")) continue;
        //removes spaces until finds the settings line
        String settings = line.substring(line.indexOf("@settings") + "@settings".length());
        //extracts info from the settings line and removes @settinhs
        int bracket = settings.indexOf('(');
        // Remove any explanation starting with an opening bracket
        if (bracket >= 0) settings = settings.substring(0, bracket);

        for (String setting : settings.trim().split("\\s+")) {
            //goes thru each setting one at a time, removes spaces from ends  
            if (setting.isEmpty() || setting.equals("defaults")) continue;
            //skips is no text or is the default setting
            String[] kv = setting.split("=");
            String key = kv[0].trim();
            int value = Integer.parseInt(kv[1].trim());
            //split the name and numeric value into to cells in the array 
            switch (key) {
                //updates config attributes matching the setting name
                case "hit" -> config.hitLatency = value;
                case "penalty" -> config.missPenalty = value;
                case "cache" -> config.cacheSize = value;
                case "block" -> config.blockSize = value;
                case "memory" -> config.memorySize = value;
                default -> {
                    //doesnt match any then then the key is a station type , converts to the enum and saves 1 as the station type's count
                    if (isStationType(key)) config.stationSize.put(StationType.valueOf(key), value);
                    else config.latency.put(OpType.valueOf(key), value);   //e.g. MUL_D=10
                }
            }
        }
    }
}

//true for FP_ADD, FP_MUL, INT, LOAD, STORE
//does this key have a station type?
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




//this file automatically runs on the sim without the gui 
//for each timinng test (program we compare withe expected table) loads instructions, starting values , settings, etc 
//compares resulting time table with expected table
//also checks that incorrect programs ( test 12) produce expected parsesr errors 
// prints pass or fail and he totals 

//flow:
//main 
//runTimingTest ( reads one progrsm and its expected table, load def settings and applies test's settings and loads file starting values )
//creates fresh sim calls step repeatedly 
//compare checks both timing rows 

//timing test passes --> expected and actuals tables have same num of rows want.equals(got) and exact same time text in each position 
//timings compare: “Issue, execution start, execution end, and write cycle. For flushed instructionscompare issue only  word flushed
//slip first 2 cells since they contain iteration and instruction text 
//sort the actual rows according to issue so they line up with my expected rows 
//want: expected timing strings array got: sims timing stribgs in same format 
// we get the actual table from passing the cyclesnapshot last.timing 


//test 12 is eparate bec t checks parser errors and each error throws parsesception with the expected message so it has a diff pass condition than the other tests 
// i put each input mistake in a spearate file since the parses stops st the first error making sparate files allows me to check each errror indepenedntly 
// compare expected msd=g with actual if diff then the test fails 

//test 13 needs separate calls bec it runs in regular pirpleine mode so we pass true , i reuse programs 1 ,5,6  they cober usefule situauions for regular pipeline 
// 1: how pipeline handles diff depencies forwardngs stalls
//5: repeated dependeices and loop control( mul needs val fromload add needs mul store needs add erc...)
//6: first load cache and its hits ( covers how the mem aaccess affect the pipeline timing )