package gui;

import javax.swing.JFrame;
import model.CycleSnapshot;

/** One table per structure, plus Next / Previous / Run to end / Reset. Owner: Person 5. */
public class MainWindow extends JFrame {
    /** Refills every table. Only reads the snapshot, never changes it. */
    public void show(CycleSnapshot snapshot) {
        throw new UnsupportedOperationException("TODO Person 5");
    }
}
