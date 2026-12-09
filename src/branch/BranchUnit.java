
package branch;

import java.util.HashSet;
import java.util.Set;
import model.Instruction;
import model.OpType;
import model.Register;
import model.RegisterFile;
import model.ReservationStation;

public class BranchUnit {

    private final BranchPredictor predictor = new BranchPredictor();

    private boolean unresolved = false;

    private Instruction currentBranch = null;
    private ReservationStation branchStation = null;

    private boolean predictedTaken = false;

    private RegisterFile savedRegisters = null;

    // Checks whether a branch is currently unresolved.
    public boolean hasUnresolved() {
        return unresolved;
    }

    // Predicts the branch, saves the registers and returns
    // the predicted next instruction index.
    public int onIssue(Instruction branch,
                       ReservationStation station,
                       RegisterFile registers) {

        if (unresolved) {
            throw new IllegalStateException(
                    "Another branch is already unresolved");
        }

        currentBranch = branch;
        branchStation = station;
        predictedTaken = predictor.predict(branch.address);

        // Save a deep copy of all register values and Qi tags.
        savedRegisters = registers.save();

        unresolved = true;

        if (predictedTaken) {
            return branch.targetIndex;
        } else {
            return branch.index + 1;
        }
    }

    // Instructions issued after an unresolved branch
    // must remain blocked until the branch resolves.
    public boolean issueIsBlocked() {
        return unresolved;
    }

    // Preserves older instruction results in the checkpoint,
    // even if younger instructions have renamed live registers.
    public void onCdb(String tag, double value) {

        if (!unresolved) {
            return;
        }

        // Update saved integer registers.
        for (int i = 0; i < savedRegisters.integer.length; i++) {

            Register register = savedRegisters.integer[i];

            if (tag.equals(register.qi)) {
                register.value = value;
                register.qi = null;
            }
        }

        // Update saved floating-point registers.
        for (int i = 0; i < savedRegisters.fp.length; i++) {

            Register register = savedRegisters.fp[i];

            if (tag.equals(register.qi)) {
                register.value = value;
                register.qi = null;
            }
        }
    }

    // Returns the producer tags required by the waiting branch.
    // These tags can be used for CDB priority.
    public Set<String> neededTags() {

        Set<String> tags = new HashSet<>();

        if (!unresolved) {
            return tags;
        }

        if (branchStation.qj != null) {
            tags.add(branchStation.qj);
        }

        if (branchStation.qk != null) {
            tags.add(branchStation.qk);
        }

        return tags;
    }

    // Determines the actual branch outcome in either simulation mode.
    public boolean isTaken(ReservationStation station) {

    if (station.qj != null || station.qk != null) {
        throw new IllegalStateException(
                "Branch operands are not ready");
    }

    if (station.op == OpType.BEQ) {
        return station.vj == station.vk;

    } else if (station.op == OpType.BNE) {
        return station.vj != station.vk;

    } else {
        throw new IllegalStateException(
                "Invalid branch operation");
    }
    }



    // Determines the actual branch outcome, updates the predictor
    // and restores the checkpoint if the prediction was incorrect.
    public int resolve(ReservationStation station,
                       RegisterFile registers) {

        if (!unresolved) {
            throw new IllegalStateException("No unresolved branch");
        }

        if (station != branchStation) {
            throw new IllegalStateException("Incorrect branch station");
        }

        
        boolean actualTaken = isTaken(station);

        predictor.update(currentBranch.address, actualTaken);

        // -1 means the prediction was correct.
        int nextIndex = -1;

        if (predictedTaken != actualTaken) {

            // Restore both register values and Qi tags.
            registers.restore(savedRegisters);

            // Determine the correct instruction index.
            if (actualTaken) {
                nextIndex = currentBranch.targetIndex;
            } else {
                nextIndex = currentBranch.index + 1;
            }
        }

        // Clear the resolved branch state.
        unresolved = false;
        currentBranch = null;
        branchStation = null;
        predictedTaken = false;
        savedRegisters = null;

        // The core unblocks instructions if nextIndex is -1.
        // Otherwise, it flushes blocked instructions and
        // redirects fetching to nextIndex.
        return nextIndex;
    }

    // Returns the predictor table for the simulator snapshot.
    public int[] table() {
        return predictor.table();
    }

    // Allows the core to read a counter for event messages.
    public int getCounter(int branchAddress) {
        return predictor.getCounter(branchAddress);
    }
}
