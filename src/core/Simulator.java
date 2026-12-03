package core;

import java.util.List;
import model.Config;
import model.CycleSnapshot;
import model.Instruction;

/** The Tomasulo engine. It never touches the GUI. Owner: Person 2.
 *
 *  TODO
 *  - build stations A1.., M1.., I1.., the registers, a LoadStoreUnit and a BranchUnit
 *  - issue of a load/store: call loadStoreUnit.canIssue(instruction, registers, cycle) first.
 *    null = issue it with loadStoreUnit.issue(...); otherwise (no free buffer, base register
 *    not ready, or an address clash) stall issue: nothing behind it issues this cycle (FIFO).
 *    Show the returned reason in the event log.
 *  - CDB choice: tags a waiting branch needs first, then the oldest instruction
 *  - right guess: unblock; wrong guess: flush, restore registers, set pc
 *  - config.inOrder (regular pipeline): an instruction may not start until every earlier one has
 *    started, and issue stops at a branch until it resolves (no prediction, no flush)
 *
 *  DISCUSS (in-order mode, see Open questions in docs/PROJECT_PLAN.md)
 *  - Persons 2, 3, 6: can two instructions start in the same cycle? In the lecture example MUL.D and
 *    SUB.D both get their operand at 5: SUB.D starts at 6 if yes, at 7 if no.
 *  - Persons 2, 3: how do load/store buffers follow the in-order start rule? (Decided by
 *    Person 3: a load/store counts as started when its execution, i.e. its latency, starts.)
 *  - Persons 2, 4: how does a branch resolve with no prediction?
 */
public class Simulator {
    private final List<Instruction> program;
    private final Config config;

    public Simulator(List<Instruction> program, Config config) {
        this.program = program;
        this.config = config;
    }

    /** Advances exactly one cycle: write result, execute, issue. Returns a full copy of every table. */
    public CycleSnapshot step() {
        throw new UnsupportedOperationException("TODO Person 2");
    }

    public boolean isFinished() {
        throw new UnsupportedOperationException("TODO Person 2");
    }
}
