package branch;

import java.util.Set;
import model.Instruction;
import model.RegisterFile;
import model.ReservationStation;

/** Prediction, blocking, and saving/restoring the registers. Owner: Person 4.
 *  Signatures are a proposal: Persons 2 and 4 agree on them on Day 1.
 *
 *  DISCUSS (in-order mode, see Open questions in docs/PROJECT_PLAN.md)
 *  - Persons 2, 4: how does a branch resolve with no prediction? onIssue always predicts, and
 *    resolve only returns a next index after a wrong guess.
 */
public class BranchUnit {
    /** Is a branch still waiting? */
    public boolean hasUnresolved() {
        throw new UnsupportedOperationException("TODO Person 4");
    }

    /** Predicts, saves every Qi tag and value, and returns the next index to fetch. */
    public int onIssue(Instruction branch, ReservationStation station, RegisterFile registers) {
        throw new UnsupportedOperationException("TODO Person 4");
    }

    /** True while a branch waits: new instructions are marked blocked. */
    public boolean issueIsBlocked() {
        throw new UnsupportedOperationException("TODO Person 4");
    }

    /** Keeps the saved copy current: clears the matching tag and stores the value. */
    public void onCdb(String tag, double value) {
        throw new UnsupportedOperationException("TODO Person 4");
    }

    /** Tags the waiting branch needs (CDB priority). */
    public Set<String> neededTags() {
        throw new UnsupportedOperationException("TODO Person 4");
    }

    /** Updates the counter. Returns -1 if the guess was right, otherwise the correct index.
     *  TODO agree with Person 2: which of you calls registers.restore on a wrong guess? */
    public int resolve(ReservationStation station, RegisterFile registers) {
        throw new UnsupportedOperationException("TODO Person 4");
    }

    /** Predictor counters for the GUI. */
    public int[] table() {
        throw new UnsupportedOperationException("TODO Person 4");
    }
}
