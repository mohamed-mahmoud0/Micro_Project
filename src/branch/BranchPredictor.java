package branch;

/** 8 two-bit counters, all starting at 10 (weakly taken). Owner: Person 4. */
public class BranchPredictor {
    /** True = predict taken. */
    public boolean predict(int branchAddress) {
        throw new UnsupportedOperationException("TODO Person 4");
    }

    public void update(int branchAddress, boolean taken) {
        throw new UnsupportedOperationException("TODO Person 4");
    }

    /** Copy of the counters (0..3), for the GUI. */
    public int[] table() {
        throw new UnsupportedOperationException("TODO Person 4");
    }
}
