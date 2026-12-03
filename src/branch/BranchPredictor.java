package branch;

public class BranchPredictor {
    private static final int tableSize = 8;
    private static final int initialState= 2;

    private final int[] counters = new int[tableSize];

    public BranchPredictor() {
        for (int i = 0; i < tableSize; i++) {
            counters[i] = initialState;
        }
    }

    private int getIndex(int branchAddress) {
    return (branchAddress / 4) % tableSize;
    }

    public boolean predict(int branchAddress) {
        int index = getIndex(branchAddress);
        int counter = counters[index];

        if (counter >= 2) {
            return true;
        } else {
            return false;
        }
    }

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

    public int[] table() {
        return counters.clone();
    }
}
