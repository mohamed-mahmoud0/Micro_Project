package gui;

import core.Simulator;
import java.util.List;
import model.Config;
import model.CycleSnapshot;
import model.Instruction;

/**
 * Where the main window gets its snapshots from: the real engine, or the hand-made demo
 * snapshots while the engine is not finished. The GUI only reads snapshots; it never changes
 * the engine. Owner: Person 5.
 */
interface SnapshotSource {

    /** Runs one more cycle and returns its snapshot. */
    CycleSnapshot next();

    /** True once the program has finished (nothing more to run). */
    boolean finished();

    /** True for the hand-made demo data. */
    boolean isDemo();

    /** The real Tomasulo engine (Person 2's Simulator). */
    final class Engine implements SnapshotSource {
        private final Simulator simulator;
        private boolean finished;

        Engine(List<Instruction> program, Config config) {
            simulator = new Simulator(program, config);
        }

        @Override
        public CycleSnapshot next() {
            CycleSnapshot s = simulator.step();
            finished = s.finished;
            try {
                finished = finished || simulator.isFinished();
            } catch (UnsupportedOperationException notWrittenYet) {
                // the snapshot's own flag is enough
            }
            return s;
        }

        @Override public boolean finished() { return finished; }
        @Override public boolean isDemo() { return false; }
    }

    /** The 4 hand-made snapshots from FakeSnapshots. */
    final class Demo implements SnapshotSource {
        private final List<CycleSnapshot> snapshots = FakeSnapshots.create();
        private int next;

        @Override
        public CycleSnapshot next() {
            return snapshots.get(next++);
        }

        @Override public boolean finished() { return next >= snapshots.size(); }
        @Override public boolean isDemo() { return true; }
    }
}
