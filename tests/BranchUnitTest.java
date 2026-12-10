import branch.BranchUnit;
import model.Instruction;
import model.OpType;
import model.RegisterFile;
import model.ReservationStation;
import java.util.Set;

public class BranchUnitTest {

    private static int passed = 0;
    private static int failed = 0;

    // All tests use Person 2's actual RegisterFile implementation.

    // Prints the result of each test.
    private static void check(String name, boolean condition) {
        if (condition) {
            System.out.println("PASS: " + name);
            passed++;
        } else {
            System.out.println("FAIL: " + name);
            failed++;
        }
    }

    // Creates a sample branch at index 7, address 28.
    // Its target is instruction index 2.
    private static Instruction createBranch(OpType op) {
        return new Instruction(
                7,
                op,
                null,
                "R1",
                "R2",
                0,
                "LOOP",
                2,
                op + " R1, R2, LOOP"
        );
    }

    // Creates a station containing two ready operands.
    private static ReservationStation createStation(
            OpType op, double vj, double vk) {

        ReservationStation station = new ReservationStation();

        station.tag = "I2";
        station.busy = true;
        station.op = op;
        station.vj = vj;
        station.vk = vk;
        station.qj = null;
        station.qk = null;
        station.blocked = false;

        return station;
    }

    public static void main(String[] args) {

        // Test 1: Initial state
        System.out.println("\nTest 1: Initial state");

        BranchUnit unit = new BranchUnit();
        RegisterFile registers = new RegisterFile();

        check("No unresolved branch",
                !unit.hasUnresolved());

        check("Instructions are not blocked",
                !unit.issueIsBlocked());

        check("No needed tags",
                unit.neededTags().isEmpty());

        boolean initialized = true;

        for (int i = 0; i < unit.table().length; i++) {
            if (unit.table()[i] != 3) {   // 11, per the project clarification
                initialized = false;
            }
        }

        check("Eight counters initialized correctly",
                initialized && unit.table().length == 8);


        // Test 2: Branch issue
        System.out.println("\nTest 2: Branch issue");

        Instruction branch = createBranch(OpType.BNE);

        ReservationStation station =
                createStation(OpType.BNE, 8, 32);

        int nextIndex = unit.onIssue(
                branch, station, registers);

        check("Predicted target index is 2",
                nextIndex == 2);

        check("Branch is unresolved",
                unit.hasUnresolved());

        check("Younger instructions are blocked",
                unit.issueIsBlocked());

        check("Branch itself is not blocked",
                !station.blocked);


        // Test 3: Second unresolved branch
        System.out.println("\nTest 3: Second branch");

        boolean rejected = false;

        try {
            unit.onIssue(branch, station, registers);
        } catch (IllegalStateException e) {
            rejected = true;
        }

        check("Second unresolved branch rejected",
                rejected);


        // Test 4: Needed tags
        System.out.println("\nTest 4: Needed tags");

        station.qj = "I1";
        station.qk = "L1";

        Set<String> tags = unit.neededTags();

        check("Both dependencies returned",
                tags.contains("I1")
                && tags.contains("L1")
                && tags.size() == 2);

        station.qk = "I1";

        tags = unit.neededTags();

        check("Duplicate tags removed",
                tags.size() == 1
                && tags.contains("I1"));

        station.qj = null;
        station.qk = null;

        check("No tags when operands are ready",
                unit.neededTags().isEmpty());


        // Test 5: Correct taken prediction
        System.out.println("\nTest 5: Correct prediction");

        registers.integer[3].qi = "I3";

        int result = unit.resolve(station, registers);

        check("Correct prediction returns -1",
                result == -1);

        check("Live register tags preserved",
                "I3".equals(registers.integer[3].qi));

        check("Predictor increased to 3",
                unit.table()[7] == 3);

        check("Branch state cleared",
                !unit.hasUnresolved());

        check("New instructions no longer blocked",
                !unit.issueIsBlocked());


        // Test 6: Wrong taken prediction
        System.out.println("\nTest 6: Wrong taken prediction");

        unit = new BranchUnit();
        registers = new RegisterFile();

        registers.integer[5].value = 20;
        registers.integer[5].qi = null;

        branch = createBranch(OpType.BNE);
        station = createStation(OpType.BNE, 32, 32);

        unit.onIssue(branch, station, registers);

        // Simulate a younger blocked instruction renaming R5.
        registers.integer[5].qi = "I3";

        result = unit.resolve(station, registers);

        check("Redirected to sequential index 8",
                result == 8);

        check("Wrong-path Qi removed",
                registers.integer[5].qi == null);

        check("Original value restored",
                registers.integer[5].value == 20);

        check("Predictor decreased to 2",
                unit.table()[7] == 2);


        // Test 7: Wrong not-taken prediction
        System.out.println("\nTest 7: Wrong not-taken prediction");

        // Train entry 7 down to state 1 with one more not-taken outcome (2 -> 1).
        station = createStation(OpType.BNE, 32, 32);
        unit.onIssue(branch, station, registers);
        unit.resolve(station, registers);

        station = createStation(OpType.BNE, 8, 32);

        nextIndex = unit.onIssue(
                branch, station, registers);

        check("Predicts not taken after training",
                nextIndex == 8);

        result = unit.resolve(station, registers);

        check("Redirected to target index 2",
                result == 2);

        check("Predictor increased back to 2",
                unit.table()[7] == 2);


        // Test 8: BEQ resolution
        System.out.println("\nTest 8: BEQ resolution");

        unit = new BranchUnit();
        registers = new RegisterFile();

        branch = createBranch(OpType.BEQ);
        station = createStation(OpType.BEQ, 10, 10);

        unit.onIssue(branch, station, registers);

        result = unit.resolve(station, registers);

        check("Equal BEQ operands mean taken",
                result == -1);

        check("Predictor increased to 3",
                unit.table()[7] == 3);


        // Test 9: Integer checkpoint updated by CDB
        System.out.println("\nTest 9: Integer CDB recovery");

        unit = new BranchUnit();
        registers = new RegisterFile();

        registers.integer[1].value = 8;
        registers.integer[1].qi = "I1";

        branch = createBranch(OpType.BNE);
        station = createStation(OpType.BNE, 32, 32);

        unit.onIssue(branch, station, registers);

        // Younger blocked instruction overwrites R1's Qi.
        registers.integer[1].qi = "I3";

        // Older instruction broadcasts its legitimate result.
        unit.onCdb("I1", 16);

        check("Checkpoint update does not change live Qi",
                "I3".equals(registers.integer[1].qi));

        check("Checkpoint update does not change live value",
                registers.integer[1].value == 8);

        result = unit.resolve(station, registers);

        check("Misprediction detected",
                result == 8);

        check("Older broadcast value preserved",
                registers.integer[1].value == 16);

        check("Completed producer tag cleared",
                registers.integer[1].qi == null);


        // Test 10: Floating-point checkpoint updated by CDB
        System.out.println("\nTest 10: FP CDB recovery");

        unit = new BranchUnit();
        registers = new RegisterFile();

        registers.fp[0].value = 5;
        registers.fp[0].qi = "M1";

        branch = createBranch(OpType.BNE);
        station = createStation(OpType.BNE, 32, 32);

        unit.onIssue(branch, station, registers);

        registers.fp[0].qi = "L2";

        unit.onCdb("M1", 25.5);

        result = unit.resolve(station, registers);

        check("FP broadcast value preserved",
                registers.fp[0].value == 25.5);

        check("FP dependency tag cleared",
                registers.fp[0].qi == null);


        // Test 11: Correct not-taken prediction
        System.out.println("\nTest 11: Correct not-taken prediction");

        // Previous misprediction left the counter at 2; one more not-taken brings it to 1.
        station = createStation(OpType.BNE, 32, 32);
        unit.onIssue(branch, station, registers);
        unit.resolve(station, registers);

        station = createStation(OpType.BNE, 32, 32);

        nextIndex = unit.onIssue(
                branch, station, registers);

        check("Predicted sequential index",
                nextIndex == 8);

        result = unit.resolve(station, registers);

        check("Correct not-taken returns -1",
                result == -1);

        check("Predictor decreased to 0",
                unit.table()[7] == 0);


        // Test 12: Final state
        System.out.println("\nTest 12: Final state");

        check("No unresolved branch",
                !unit.hasUnresolved());

        check("No blocked issue state",
                !unit.issueIsBlocked());

        check("No remaining dependency tags",
                unit.neededTags().isEmpty());

        // A broadcast with no active checkpoint must be safe.
        unit.onCdb("I1", 100);

        check("CDB call without unresolved branch is safe",
                !unit.hasUnresolved());


       
// Test 13: Branch evaluation without prediction
System.out.println("\nTest 13: Branch evaluation without prediction");

unit = new BranchUnit();

// BEQ with equal operands.
station = createStation(OpType.BEQ, 5, 5);

check("BEQ equal operands means taken",
        unit.isTaken(station));

// BEQ with different operands.
station = createStation(OpType.BEQ, 5, 10);

check("BEQ different operands means not taken",
        !unit.isTaken(station));

// BNE with different operands.
station = createStation(OpType.BNE, 5, 10);

check("BNE different operands means taken",
        unit.isTaken(station));

// BNE with equal operands.
station = createStation(OpType.BNE, 5, 5);

check("BNE equal operands means not taken",
        !unit.isTaken(station));

// Branch evaluation must not create an unresolved branch.
check("No unresolved branch created",
        !unit.hasUnresolved());

// Branch evaluation must not block instructions.
check("Instructions remain unblocked",
        !unit.issueIsBlocked());

// Branch evaluation must not modify the predictor.
boolean unchanged = true;

for (int i = 0; i < unit.table().length; i++) {
    if (unit.table()[i] != 3) {
        unchanged = false;
    }
}

check("Predictor counters remain unchanged",
        unchanged);

// Branch operands must be ready before evaluation.
station.qj = "L1";

boolean notReadyRejected = false;

try {
    unit.isTaken(station);
} catch (IllegalStateException e) {
    notReadyRejected = true;
}

check("Unready branch operands rejected",
        notReadyRejected);

// Non-branch operations must be rejected.
station = createStation(OpType.ADDI, 5, 5);

boolean invalidOpRejected = false;

try {
    unit.isTaken(station);
} catch (IllegalStateException e) {
    invalidOpRejected = true;
}

check("Invalid branch operation rejected",
        invalidOpRejected);

        // Final test summary
        System.out.println("\n-------------------------");
        System.out.println("Passed: " + passed);
        System.out.println("Failed: " + failed);
        System.out.println("-------------------------");

        if (failed == 0) {
            System.out.println("ALL TESTS PASSED");
        } else {
            System.out.println("SOME TESTS FAILED");
        }
    }
}
