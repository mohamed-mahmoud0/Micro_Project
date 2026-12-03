
import branch.BranchPredictor;
import java.util.Arrays;

public class BranchPredictorTest {
    public static void main(String[] args) {

        // Basic test
        BranchPredictor predictor = new BranchPredictor();

        System.out.println("Initial table:");
        System.out.println(Arrays.toString(predictor.table()));

        System.out.println("Prediction:");
        System.out.println(predictor.predict(28));

        predictor.update(28, true);

        System.out.println("Updated table:");
        System.out.println(Arrays.toString(predictor.table()));


        // Test 1: Upper saturation
        System.out.println("\nTest 1: Upper saturation");

        for (int i = 0; i < 5; i++) {
            predictor.update(28, true);
        }

        System.out.println(Arrays.toString(predictor.table()));


        // Test 2: Lower saturation
        System.out.println("\nTest 2: Lower saturation");

        for (int i = 0; i < 5; i++) {
            predictor.update(28, false);
        }

        System.out.println(Arrays.toString(predictor.table()));
        System.out.println(predictor.predict(28));


        // Test 3: Loop prediction
        System.out.println("\nTest 3: Loop prediction");

        BranchPredictor loopPredictor = new BranchPredictor();

        boolean[] outcomes = {true, true, true, false};

        int correct = 0;
        int incorrect = 0;

        for (int i = 0; i < outcomes.length; i++) {
            boolean prediction = loopPredictor.predict(28);
            boolean actual = outcomes[i];

            if (prediction == actual) {
                correct++;
            } else {
                incorrect++;
            }

            loopPredictor.update(28, actual);

            System.out.println("Iteration: " + (i + 1));
            System.out.println("Prediction: " + prediction);
            System.out.println("Actual: " + actual);
            System.out.println("Counter: " + loopPredictor.table()[7]);
        }

        System.out.println("Correct: " + correct);
        System.out.println("Incorrect: " + incorrect);


        // Test 4: Aliasing
        System.out.println("\nTest 4: Aliasing");

        BranchPredictor aliasPredictor = new BranchPredictor();

        aliasPredictor.update(0, false);

        System.out.println(aliasPredictor.predict(0));
        System.out.println(aliasPredictor.predict(32));
        System.out.println(aliasPredictor.predict(64));

        System.out.println(Arrays.toString(aliasPredictor.table()));


        // Test 5: Defensive copying
        System.out.println("\nTest 5: Defensive copying");

        BranchPredictor copyPredictor = new BranchPredictor();

        int[] copy = copyPredictor.table();

        copy[0] = 0;

        System.out.println("Modified copy:");
        System.out.println(Arrays.toString(copy));

        System.out.println("Original table:");
        System.out.println(Arrays.toString(copyPredictor.table()));
    }
}
