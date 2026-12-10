
package branch;

public class BranchPredictor {

    private static final int tableSize = 8;
    private static final int initialState = 3;   // 11 = strongly taken (project clarification 3.3)

    private final int[] counters = new int[tableSize];

    public BranchPredictor() {
        for (int i = 0; i < tableSize; i++) {
            counters[i] = initialState;
        }
    }

    // Maps a branch address to a predictor table entry.
    private int getIndex(int branchAddress) {
        return (branchAddress / 4) % tableSize;
    }

    // States 2 and 3 predict taken.
    public boolean predict(int branchAddress) {
        int index = getIndex(branchAddress);
        int counter = counters[index];

        if (counter >= 2) {
            return true;
        } else {
            return false;
        }
    }

    // Updates the counter without exceeding its valid range.
    public void update(int branchAddress, boolean taken) {
        int index = getIndex(branchAddress);

        if (taken) {
            if (counters[index] < 3) {
                counters[index]++;
            }
        } else {
            if (counters[index] > 0) {
                counters[index]--;
            }
        }
    }

    // Returns a copy for the simulator snapshot.
    public int[] table() {
        return counters.clone();
    }

    // Returns the current counter for a branch address.
    public int getCounter(int branchAddress) {
        return counters[getIndex(branchAddress)];
    }
}
