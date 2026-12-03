package memory;

import java.util.List;
import model.Config;
import model.Instruction;
import model.LoadStoreBuffer;
import model.OpType;
import model.RegisterFile;
import model.TimingRow;

/** Load and store buffers. Owner: Person 3.
 *  Signatures are a proposal: Persons 2 and 3 agree on them on Day 1.
 *
 *  DISCUSS (in-order mode, see Open questions in docs/PROJECT_PLAN.md)
 *  - Persons 2, 3, 6: when does a load or store count as started?
 *    Suggestion: when its address calculation starts.
 *  - Persons 2, 3: how do the buffers follow the in-order start rule? executeCycle has no way
 *    to know whether earlier instructions in the other stations have started.
 */
public class LoadStoreUnit {
    public LoadStoreUnit(Config config, ByteMemory memory, Cache cache) {
        // TODO Person 3
    }

    /** Is there a free buffer for this instruction? */
    public boolean hasFree(OpType op, int cycle) {
        throw new UnsupportedOperationException("TODO Person 3");
    }

    /** Puts a load or store into a buffer and returns its tag. */
    public String issue(Instruction instruction, RegisterFile registers, TimingRow row, boolean blocked, int cycle) {
        throw new UnsupportedOperationException("TODO Person 3");
    }

    /** Address calculation, clash check and cache access, for all buffers. */
    public void executeCycle(int cycle) {
        throw new UnsupportedOperationException("TODO Person 3");
    }

    /** Loads that finished and want the CDB. */
    public List<LoadStoreBuffer> loadsReadyForCdb(int cycle) {
        throw new UnsupportedOperationException("TODO Person 3");
    }

    /** Grabs base registers and store values being broadcast. */
    public void onCdb(String tag, double value, int cycle) {
        throw new UnsupportedOperationException("TODO Person 3");
    }

    /** Finished stores write memory and free their buffer (no CDB). */
    public void writeFinishedStores(int cycle) {
        throw new UnsupportedOperationException("TODO Person 3");
    }

    /** Frees a load buffer after it wrote. */
    public void free(String tag, int cycle) {
        throw new UnsupportedOperationException("TODO Person 3");
    }

    /** Right guess: clears every blocked flag. */
    public void unblockAll() {
        throw new UnsupportedOperationException("TODO Person 3");
    }

    /** Wrong guess: frees every blocked buffer. */
    public void flushBlocked() {
        throw new UnsupportedOperationException("TODO Person 3");
    }

    /** Copies, for the snapshot. */
    public List<LoadStoreBuffer> copyBuffers() {
        throw new UnsupportedOperationException("TODO Person 3");
    }
}
