import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;


public class TestRunner {

    static final Path PROGRAMS = Path.of("tests/programs");
    static final Path EXPECTED = Path.of("tests/expected");
    static final Path VALUES  = Path.of("tests/values");
    static final int MAX_CYCLES = 2000;
    //sets the maximum number of cycles allowed for one test
    static int passed = 0;
    static int failed = 0;
    //how mny tests have passed and failed


    public static void main(String[] args) {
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

}
