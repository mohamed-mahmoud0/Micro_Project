package core;

import java.util.List;
import model.Config;
import model.CycleSnapshot;
import model.Instruction;

/** The Tomasulo engine. It never touches the GUI. Owner: Person 2.
 *
 *  TODO
 *  - build stations A1.., M1.., I1.., the registers, a LoadStoreUnit and a BranchUnit
 *  - CDB choice: tags a waiting branch needs first, then the oldest instruction
 *  - right guess: unblock; wrong guess: flush, restore registers, set pc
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
