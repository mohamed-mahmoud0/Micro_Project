package gui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.border.TitledBorder;
import memory.CacheLine;
import model.Config;
import model.CycleSnapshot;
import model.Instruction;
import model.LoadStoreBuffer;
import model.OpType;
import model.Register;
import model.ReservationStation;
import model.StationType;
import model.TimingRow;

/**
 * One table per structure, plus Previous / Next / Run to end / Reset. Owner: Person 5.
 *
 * The window keeps a list of snapshots (history). Next asks the engine for one more cycle and
 * adds it to the list; Previous only moves back in the list. The window only reads snapshots,
 * it never changes the engine.
 */
public class MainWindow extends JFrame {

    /** Run to end stops here, in case a program never finishes. */
    private static final int MAX_CYCLES = 2000;

    private List<Instruction> program;
    private Config config;
    private final String programName;
    private final Runnable backToSettings;

    private SnapshotSource source;
    private boolean demo;
    private boolean broken;                      // the engine threw an error
    private final List<CycleSnapshot> history = new ArrayList<>();
    private int current;

    // ---- tables ----
    private final GridTable timing = new GridTable(
            "#", "Instruction", "Iter", "Issue", "Exec start", "Exec end", "Write", "Status");
    private final CycleChart chart = new CycleChart();
    private final GridTable queue = new GridTable("#", "Instruction");
    private final JTextArea log = new JTextArea();
    private final GridTable fpAdd = stationTable();
    private final GridTable fpMul = stationTable();
    private final GridTable integer = stationTable();
    private final GridTable loads = new GridTable(
            "Tag", "Busy", "Op", "Address", "Phase", "Cache", "Time left", "Note");
    private final GridTable stores = new GridTable(
            "Tag", "Busy", "Op", "Address", "V", "Q", "Phase", "Cache", "Time left", "Note");
    private final GridTable fpRegs = new GridTable("Reg", "Value", "Qi");
    private final GridTable intRegs = new GridTable("Reg", "Value", "Qi");
    private final GridTable cache = new GridTable("Line", "Valid", "Block", "Bytes", "Last used", "Data (hex)");
    private final GridTable memory = new GridTable("Bytes", "Type", "Value", "Stored bytes (hex)");
    private final GridTable predictor = new GridTable("Entry", "Bits", "State", "Predicts");

    // ---- regular pipeline (step 8): its own timing table and a "pipeline this cycle" panel ----
    private final GridTable pipeTiming = new GridTable(
            "#", "Instruction", "Iter", "IF", "ID", "Execute", "MEM", "WB", "Now");
    private final GridTable pipeStages = new GridTable("Stage", "Instruction");
    private final CardLayout timingCards = new CardLayout();
    private final JPanel timingPanel = new JPanel(timingCards);
    private final CardLayout rightCards = new CardLayout();
    private final JPanel rightPanel = new JPanel(rightCards);
    private JTabbedPane timingTabs;

    // ---- labels and buttons ----
    private final JLabel cycleLabel = new JLabel();
    private final JLabel statusLabel = new JLabel();
    private final JLabel cdbLabel = new JLabel();
    private final JButton prevButton = new JButton("< Previous");
    private final JButton nextButton = new JButton("Next >");
    private final JButton runButton = new JButton("Run to end >>");
    private final JButton resetButton = new JButton("Reset");
    private final JButton settingsButton = new JButton("Settings...");
    private final JComboBox<String> modeBox = new JComboBox<>(new String[]{"Tomasulo", "Regular pipeline"});
    private TitledBorder cacheBorder;
    private TitledBorder memoryBorder;
    private TitledBorder predictorBorder;

    /** Opens the simulator for a parsed program and checked settings. */
    public MainWindow(List<Instruction> program, Config config, String programName, Runnable backToSettings) {
        super("Tomasulo simulator");
        this.program = program;
        this.config = config;
        this.programName = programName;
        this.backToSettings = backToSettings;
        buildLayout();
        modeBox.setSelectedIndex(config.inOrder ? 1 : 0);
        reset();
    }

    /** Opens the window on the hand-made demo snapshots. */
    public static MainWindow demo(Runnable backToSettings) {
        MainWindow w = new MainWindow(FakeSnapshots.program(), FakeSnapshots.config(),
                "spec_loop.txt", backToSettings);
        w.useDemo();
        return w;
    }

    // =====================================================================================
    // Navigation
    // =====================================================================================

    /** Starts again from cycle 0 with the same program and settings. */
    private void reset() {
        history.clear();
        broken = false;
        if (demo) {
            source = new SnapshotSource.Demo();
        } else {
            try {
                source = new SnapshotSource.Engine(program, config);
            } catch (RuntimeException e) {
                fail(e, 0);
            }
        }
        history.add(InitialSnapshot.build(program, config));
        current = 0;
        fitStationTables();
        // Regular pipeline: the Tutorial 2 chart is the main view, and there are no stations to show
        String card = pipelineMode() ? "pipeline" : "tomasulo";
        timingCards.show(timingPanel, card);
        rightCards.show(rightPanel, card);
        timingTabs.setSelectedIndex(pipelineMode() ? 1 : 0);
        showCurrent();
    }

    /** True when the classic 5-stage pipeline runs (not Tomasulo, not the demo data). */
    private boolean pipelineMode() {
        return config.inOrder && !demo;
    }

    /** Makes each station/buffer table tall enough for the configured number of stations. */
    private void fitStationTables() {
        fpAdd.fitRows(size(StationType.FP_ADD), 600);
        fpMul.fitRows(size(StationType.FP_MUL), 600);
        integer.fitRows(size(StationType.INT), 600);
        loads.fitRows(size(StationType.LOAD), 600);
        stores.fitRows(size(StationType.STORE), 600);
        revalidate();
    }

    private int size(StationType type) {
        return config.stationSize.getOrDefault(type, 1);
    }

    private void useDemo() {
        demo = true;
        program = FakeSnapshots.program();
        config = FakeSnapshots.config();
        modeBox.setSelectedIndex(0);
        modeBox.setEnabled(false);
        modeBox.setToolTipText("The demo snapshots are Tomasulo only");
        reset();
    }

    private void previous() {
        if (current > 0) {
            current--;
            showCurrent();
        }
    }

    private void next() {
        if (current < history.size() - 1) {
            current++;                            // already computed: just show it
        } else if (canRunMore()) {
            CycleSnapshot s = stepSafely();
            if (s != null) {
                history.add(s);
            }
            current = history.size() - 1;
        }
        showCurrent();
    }

    private void runToEnd() {
        int steps = 0;
        while (canRunMore() && steps < MAX_CYCLES) {
            CycleSnapshot s = stepSafely();
            if (s == null) {
                break;
            }
            history.add(s);
            steps++;
        }
        current = history.size() - 1;
        showCurrent();
        if (steps >= MAX_CYCLES && canRunMore()) {
            JOptionPane.showMessageDialog(this,
                    "Stopped after " + MAX_CYCLES + " more cycles: the program may never finish.\n"
                            + "Press Run to end again to keep going.",
                    "Run to end", JOptionPane.WARNING_MESSAGE);
        }
    }

    private boolean canRunMore() {
        return source != null && !broken && !source.finished();
    }

    /** Asks the source for one more cycle. Never lets an engine error crash the window. */
    private CycleSnapshot stepSafely() {
        int cycle = history.get(history.size() - 1).cycle + 1;
        try {
            return source.next();
        } catch (UnsupportedOperationException e) {
            if (!demo && history.size() == 1 && String.valueOf(e.getMessage()).contains("TODO")) {
                JOptionPane.showMessageDialog(this,
                        "The engine is not finished yet (" + e.getMessage() + ").\n\n"
                                + "The window will now show the hand-made demo snapshots\n"
                                + "(cycles 1-4 of samples/spec_loop.txt with the default settings).",
                        "Engine not ready", JOptionPane.INFORMATION_MESSAGE);
                useDemo();
                return source.next();
            }
            fail(e, cycle);
        } catch (RuntimeException | StackOverflowError e) {
            fail(e, cycle);
        }
        return null;
    }

    private void fail(Throwable e, int cycle) {
        broken = true;
        e.printStackTrace();
        JOptionPane.showMessageDialog(this,
                "The simulator stopped with an error in cycle " + cycle + ":\n" + e
                        + "\n\nThe cycles before it can still be viewed with Previous.",
                "Simulator error", JOptionPane.ERROR_MESSAGE);
    }

    private void changeMode() {
        boolean inOrder = modeBox.getSelectedIndex() == 1;
        if (demo || inOrder == config.inOrder) {
            return;
        }
        config.inOrder = inOrder;                 // only one architecture runs at a time
        reset();
    }

    // =====================================================================================
    // Showing one snapshot
    // =====================================================================================

    private void showCurrent() {
        CycleSnapshot s = history.get(current);
        CycleSnapshot before = current > 0 ? history.get(current - 1) : null;

        setTitle("Tomasulo simulator - " + programName + " - "
                + (config.inOrder ? "regular pipeline" : "Tomasulo")
                + (demo ? " - DEMO DATA (engine not connected)" : ""));
        cycleLabel.setText("Cycle " + s.cycle);
        statusLabel.setText(status(s));
        cdbLabel.setText(pipelineMode() ? "No CDB in the regular pipeline"
                : s.cdbTag == null ? "CDB: free"
                : "CDB: " + s.cdbTag + " = " + Fmt.num(s.cdbValue, !s.cdbTag.startsWith("I")));

        if (pipelineMode()) {
            showPipelineTiming(s, before);
            showPipelineStages(s);
        }
        showTiming(s, before);
        chart.show(s.timing, s.cycle);
        showQueue(s);
        showLog();
        showStations(s, before, StationType.FP_ADD, fpAdd);
        showStations(s, before, StationType.FP_MUL, fpMul);
        showStations(s, before, StationType.INT, integer);
        showBuffers(s, before, true, loads);
        showBuffers(s, before, false, stores);
        show(fpRegs, registerRows(s, true), before == null ? null : registerRows(before, true), null);
        show(intRegs, registerRows(s, false), before == null ? null : registerRows(before, false), null);
        showCache(s, before);
        showMemory(s, before);
        showPredictor(s, before);

        boolean last = current == history.size() - 1;
        prevButton.setEnabled(current > 0);
        nextButton.setEnabled(!last || canRunMore());
        runButton.setEnabled(canRunMore() || !last);
    }

    private String status(CycleSnapshot s) {
        boolean last = current == history.size() - 1;
        if (!last) {
            return "Viewing an earlier cycle (" + (history.size() - 1) + " run so far)";
        }
        if (broken) {
            return "Stopped by an error";
        }
        if (source != null && source.finished()) {
            return demo ? "End of the demo snapshots" : "Program finished";
        }
        return s.cycle == 0 ? "Ready: press Next" : "Running";
    }

    /** Fills a table and marks the cells that differ from the previous cycle. */
    private static void show(GridTable table, List<Object[]> rows, List<Object[]> before,
                             List<GridTable.Style> styles) {
        table.setRows(rows, styles, changedCells(rows, before));
    }

    private static Set<Long> changedCells(List<Object[]> now, List<Object[]> before) {
        Set<Long> changed = new HashSet<>();
        if (before == null) {
            return changed;
        }
        for (int r = 0; r < now.size() && r < before.size(); r++) {
            Object[] a = now.get(r);
            Object[] b = before.get(r);
            for (int c = 0; c < a.length; c++) {
                Object old = c < b.length ? b[c] : null;
                if (!Objects.equals(String.valueOf(a[c]), String.valueOf(old))) {
                    changed.add(GridTable.cell(r, c));
                }
            }
        }
        return changed;
    }

    // ---- timing table ----

    private void showTiming(CycleSnapshot s, CycleSnapshot before) {
        Set<String> blocked = blockedRows(s);
        List<Object[]> rows = timingRows(s, blocked);
        List<GridTable.Style> styles = new ArrayList<>();
        for (TimingRow r : nz(s.timing)) {
            if (r.flushed) {
                styles.add(GridTable.Style.FLUSHED);
            } else if (r.write == s.cycle && s.cycle > 0 && !isStore(r)) {
                styles.add(GridTable.Style.CDB);
            } else if (blocked.contains(key(r))) {
                styles.add(GridTable.Style.BLOCKED);
            } else {
                styles.add(GridTable.Style.NORMAL);
            }
        }
        List<Object[]> old = before == null ? null : timingRows(before, blockedRows(before));
        show(timing, rows, old, styles);
    }

    private static List<Object[]> timingRows(CycleSnapshot s, Set<String> blocked) {
        List<Object[]> rows = new ArrayList<>();
        int n = 1;
        for (TimingRow r : nz(s.timing)) {
            rows.add(new Object[]{
                    n++,
                    r.instruction == null ? "?" : r.instruction.text,
                    r.iteration,
                    Fmt.cycle(r.issue),
                    Fmt.cycle(r.execStart),
                    Fmt.cycle(r.execEnd),
                    Fmt.cycle(r.write),
                    rowStatus(r, blocked.contains(key(r)), s.cycle)});
        }
        return rows;
    }

    private static String rowStatus(TimingRow r, boolean blocked, int cycle) {
        OpType op = r.instruction == null ? null : r.instruction.op;
        boolean store = op != null && op.isStore();
        boolean branch = op != null && op.isBranch();
        if (r.flushed) {
            return "Flushed";
        }
        if (r.write > 0) {
            return store ? "Done (memory written)" : "Done";
        }
        if (r.execEnd > 0 && (r.execEnd < cycle || branch)) {
            return branch ? "Resolved" : store ? "Writing memory" : "Result ready, waiting for the CDB";
        }
        if (r.execStart > 0) {
            return "Executing";
        }
        if (blocked) {
            return "Blocked by a branch";
        }
        return r.issue == cycle ? "Issued" : "Waiting";
    }

    /** Timing rows held by a blocked station or buffer. */
    private static Set<String> blockedRows(CycleSnapshot s) {
        Set<String> keys = new HashSet<>();
        for (ReservationStation rs : nz(s.stations)) {
            if (rs.busy && rs.blocked && rs.row != null) {
                keys.add(key(rs.row));
            }
        }
        for (LoadStoreBuffer b : nz(s.buffers)) {
            if (b.busy && b.blocked && b.row != null) {
                keys.add(key(b.row));
            }
        }
        return keys;
    }

    private static String key(TimingRow r) {
        int index = r.instruction == null ? -1 : r.instruction.index;
        return index + ":" + r.iteration + ":" + r.issue;
    }

    private static boolean isStore(TimingRow r) {
        return r.instruction != null && r.instruction.op.isStore();
    }

    // ---- queue and events ----

    private void showQueue(CycleSnapshot s) {
        List<Object[]> rows = new ArrayList<>();
        List<GridTable.Style> styles = new ArrayList<>();
        for (Instruction ins : nz(s.queue)) {
            rows.add(new Object[]{ins.index, ins.text});
            styles.add(rows.size() == 1 ? GridTable.Style.HEAD : GridTable.Style.NORMAL);
        }
        queue.setRows(rows, styles, null);
    }

    private void showLog() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i <= current; i++) {
            CycleSnapshot s = history.get(i);
            if (nz(s.events).isEmpty()) {
                continue;
            }
            sb.append("Cycle ").append(s.cycle).append(":\n");
            for (String e : s.events) {
                sb.append("   ").append(e).append('\n');
            }
        }
        log.setText(sb.toString());
        log.setCaretPosition(log.getDocument().getLength());
    }

    // ---- reservation stations ----

    private static GridTable stationTable() {
        return new GridTable("Tag", "Busy", "Op", "Vj", "Vk", "Qj", "Qk", "A", "Time left");
    }

    private void showStations(CycleSnapshot s, CycleSnapshot before, StationType type, GridTable table) {
        List<GridTable.Style> styles = new ArrayList<>();
        for (ReservationStation rs : nz(s.stations)) {
            if (rs.type != type) {
                continue;
            }
            if (rs.busy && rs.blocked) {
                styles.add(GridTable.Style.BLOCKED);
            } else if (rs.tag != null && rs.tag.equals(s.cdbTag)) {
                styles.add(GridTable.Style.CDB);
            } else {
                styles.add(GridTable.Style.NORMAL);
            }
        }
        show(table, stationRows(s, type), before == null ? null : stationRows(before, type), styles);
    }

    private static List<Object[]> stationRows(CycleSnapshot s, StationType type) {
        List<Object[]> rows = new ArrayList<>();
        for (ReservationStation rs : nz(s.stations)) {
            if (rs.type != type) {
                continue;
            }
            if (!rs.busy) {
                rows.add(new Object[]{rs.tag, "no", "", "", "", "", "", "", ""});
                continue;
            }
            boolean fp = Fmt.isFp(rs.op);
            boolean immediate = rs.op == OpType.ADDI || rs.op == OpType.SUBI;
            String timeLeft = rs.done ? "done" : rs.started ? String.valueOf(rs.remaining) : "";
            rows.add(new Object[]{
                    rs.tag, "yes", Fmt.op(rs.op),
                    rs.qj == null ? Fmt.num(rs.vj, fp) : "",
                    immediate ? "" : rs.qk == null ? Fmt.num(rs.vk, fp) : "",
                    Fmt.tag(rs.qj),
                    immediate ? "" : Fmt.tag(rs.qk),
                    immediate ? String.valueOf(rs.a) : "",
                    timeLeft + (rs.blocked ? " (blocked)" : "")});
        }
        return rows;
    }

    // ---- load and store buffers ----

    private void showBuffers(CycleSnapshot s, CycleSnapshot before, boolean wantLoads, GridTable table) {
        List<GridTable.Style> styles = new ArrayList<>();
        for (LoadStoreBuffer b : nz(s.buffers)) {
            if (b.isLoad() != wantLoads) {
                continue;
            }
            if (b.busy && b.blocked) {
                styles.add(GridTable.Style.BLOCKED);
            } else if (b.tag != null && b.tag.equals(s.cdbTag)) {
                styles.add(GridTable.Style.CDB);
            } else {
                styles.add(GridTable.Style.NORMAL);
            }
        }
        show(table, bufferRows(s, wantLoads), before == null ? null : bufferRows(before, wantLoads), styles);
    }

    private static List<Object[]> bufferRows(CycleSnapshot s, boolean wantLoads) {
        List<Object[]> rows = new ArrayList<>();
        for (LoadStoreBuffer b : nz(s.buffers)) {
            if (b.isLoad() != wantLoads) {
                continue;
            }
            List<Object> row = new ArrayList<>();
            row.add(b.tag);
            row.add(b.busy ? "yes" : "no");
            row.add(b.busy ? Fmt.op(b.op) : "");
            row.add(b.busy && b.address >= 0 ? String.valueOf(b.address) : "");
            if (!wantLoads) {
                row.add(b.busy && b.storeTag == null ? Fmt.num(b.storeValue, Fmt.isFp(b.op)) : "");
                row.add(b.busy ? Fmt.tag(b.storeTag) : "");
            }
            row.add(b.busy ? phase(b) : "");
            boolean accessed = b.phase == LoadStoreBuffer.Phase.ACCESS || b.phase == LoadStoreBuffer.Phase.DONE;
            row.add(b.busy && accessed ? (b.hit ? "hit" : "miss") : "");
            row.add(b.busy && b.phase == LoadStoreBuffer.Phase.ACCESS ? String.valueOf(b.remaining) : "");
            String note = b.waitReason != null ? b.waitReason : "";
            if (b.busy && b.blocked) {
                note = note.isEmpty() ? "blocked by a branch" : note + "; blocked by a branch";
            }
            row.add(b.busy ? note : "");
            rows.add(row.toArray());
        }
        return rows;
    }

    private static String phase(LoadStoreBuffer b) {
        if (b.phase == null) {
            return "";
        }
        return switch (b.phase) {
            case FREE -> "";
            case WAITING -> "Waiting";
            case ACCESS -> "Accessing cache";
            case DONE -> b.isLoad() ? "Result ready" : "Writing memory";
        };
    }

    // ---- regular pipeline ----

    /** IF, ID, execute, MEM and WB cycles of every instruction, read from its stage labels. */
    private void showPipelineTiming(CycleSnapshot s, CycleSnapshot before) {
        show(pipeTiming, pipelineRows(s), before == null ? null : pipelineRows(before), null);
    }

    private static List<Object[]> pipelineRows(CycleSnapshot s) {
        List<Object[]> rows = new ArrayList<>();
        int n = 1;
        for (TimingRow r : nz(s.timing)) {
            rows.add(new Object[]{
                    n++, r.instruction == null ? "?" : r.instruction.text, r.iteration,
                    span(r, "IF"), span(r, "ID"), span(r, "EXEC"), span(r, "MEM"), span(r, "WB"),
                    where(r, s.cycle)});
        }
        return rows;
    }

    /** The cycles an instruction spent in one stage, like "6" or "6-18" (EXEC = any execution stage). */
    private static String span(TimingRow r, String stage) {
        int first = 0;
        int last = 0;
        for (java.util.Map.Entry<Integer, String> e : r.stages.entrySet()) {
            String label = e.getValue();
            boolean match = stage.equals("EXEC")
                    ? !label.equals("s") && !label.equals("IF") && !label.equals("ID")
                        && !label.equals("MEM") && !label.equals("WB")
                    : label.equals(stage);
            if (match) {
                if (first == 0) first = e.getKey();
                last = e.getKey();
            }
        }
        if (first == 0) return "";
        return first == last ? String.valueOf(first) : first + "-" + last;
    }

    /** Where an instruction is in this cycle, in words. */
    private static String where(TimingRow r, int cycle) {
        String label = r.stages.get(cycle);
        if (label == null) {
            return !r.stages.isEmpty() && cycle > r.stages.lastKey() ? "done" : "";
        }
        if (!label.equals("s")) return label;
        String before = "";
        for (String l : r.stages.headMap(cycle).values()) {
            if (!l.equals("s")) before = l;
        }
        if (before.equals("IF")) {
            return r.instruction != null && r.instruction.op.isBranch() ? "stall (before ID)" : "stall (in IF)";
        }
        return before.equals("ID") ? "stall (in ID)" : "stall (waits for MEM)";
    }

    /** Which instruction is in which stage right now. */
    private void showPipelineStages(CycleSnapshot s) {
        List<Object[]> rows = new ArrayList<>();
        for (TimingRow r : nz(s.timing)) {
            String w = where(r, s.cycle);
            if (!w.isEmpty() && !w.equals("done")) {
                rows.add(new Object[]{w, r.instruction.text + "   (iteration " + r.iteration + ")"});
            }
        }
        pipeStages.setRows(rows, null, null);
    }

    // ---- registers ----

    private static List<Object[]> registerRows(CycleSnapshot s, boolean fp) {
        List<Object[]> rows = new ArrayList<>();
        if (s.registers == null) {
            return rows;
        }
        for (Register r : fp ? s.registers.fp : s.registers.integer) {
            rows.add(new Object[]{r.name, Fmt.num(r.value, fp), Fmt.tag(r.qi)});
        }
        return rows;
    }

    // ---- cache ----

    private void showCache(CycleSnapshot s, CycleSnapshot before) {
        int lines = nz(s.cache).size();
        cacheBorder.setTitle("Cache (" + lines + " lines of " + config.blockSize + " B, fully associative, LRU)"
                + "   hits " + s.hits + ", misses " + s.misses);
        show(cache, cacheRows(s), before == null ? null : cacheRows(before), null);
        repaint();
    }

    private List<Object[]> cacheRows(CycleSnapshot s) {
        List<Object[]> rows = new ArrayList<>();
        int i = 0;
        for (CacheLine line : nz(s.cache)) {
            int size = line.data != null && line.data.length > 0 ? line.data.length : config.blockSize;
            if (!line.valid) {
                rows.add(new Object[]{i++, "no", "", "", "", ""});
                continue;
            }
            int start = line.blockNumber * size;
            rows.add(new Object[]{
                    i++, "yes", line.blockNumber,
                    start + "-" + (start + size - 1),
                    line.lastUsed >= 0 ? String.valueOf(line.lastUsed) : "",
                    Fmt.hex(line.data, 0, line.data.length)});
        }
        return rows;
    }

    // ---- memory ----

    private void showMemory(CycleSnapshot s, CycleSnapshot before) {
        if (s.memory == null) {
            memoryBorder.setTitle("Memory");
            memory.setRows(List.<Object[]>of(new Object[]{"", "not sent by the engine yet"}), null, null);
            return;
        }
        memoryBorder.setTitle("Memory (" + s.memory.length + " bytes; only the values stored in it)");
        show(memory, memoryRows(s), before == null ? null : memoryRows(before), null);
    }

    private static List<Object[]> memoryRows(CycleSnapshot s) {
        List<Object[]> rows = new ArrayList<>();
        if (s.memory == null || s.memoryValues == null) {
            return rows;
        }
        // Only the values that were put in memory (starting values and stores), lowest address first
        for (java.util.Map.Entry<Integer, OpType> e : s.memoryValues.entrySet()) {
            int address = e.getKey();
            OpType store = e.getValue();
            int size = store.accessBytes();
            rows.add(new Object[]{
                    address + "-" + (address + size - 1),
                    Fmt.valueType(store),
                    Fmt.valueAt(s.memory, address, store),
                    Fmt.hex(s.memory, address, size)});
        }
        return rows;
    }

    // ---- branch predictor ----

    private void showPredictor(CycleSnapshot s, CycleSnapshot before) {
        predictorBorder.setTitle(s.predictor == null ? "Branch predictor (not used: the pipeline waits for each branch)"
                : s.predictor.length == 1 ? "Branch predictor (one 2-bit counter)" : "Branch predictor (2-bit counters)");
        show(predictor, predictorRows(s), before == null ? null : predictorRows(before), null);
    }

    private static List<Object[]> predictorRows(CycleSnapshot s) {
        List<Object[]> rows = new ArrayList<>();
        if (s.predictor == null) {
            return rows;
        }
        String[] names = {"strongly not taken", "weakly not taken", "weakly taken", "strongly taken"};
        for (int i = 0; i < s.predictor.length; i++) {
            int counter = Math.max(0, Math.min(3, s.predictor[i]));
            rows.add(new Object[]{
                    s.predictor.length == 1 ? "-" : String.valueOf(i),
                    (counter >> 1) + "" + (counter & 1),
                    names[counter],
                    counter >= 2 ? "taken" : "not taken"});
        }
        return rows;
    }

    private static <T> List<T> nz(List<T> list) {
        return list == null ? List.of() : list;
    }

    // =====================================================================================
    // Layout
    // =====================================================================================

    private void buildLayout() {
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLayout(new BorderLayout());
        add(buildToolbar(), BorderLayout.NORTH);

        // left: timing table / cycle chart on top, queue and events below
        timingTabs = new JTabbedPane();
        timing.setColumnWidths(30, 170, 35, 45, 70, 65, 45, 190);
        pipeTiming.setColumnWidths(30, 170, 35, 40, 40, 70, 60, 40, 150);
        timingPanel.add(new JScrollPane(timing), "tomasulo");
        timingPanel.add(new JScrollPane(pipeTiming), "pipeline");
        timingTabs.addTab("Timing table", timingPanel);
        timingTabs.addTab("Cycle chart (Tutorial 2 style)", chart.scrollPane());

        queue.setColumnWidths(30, 200);
        queue.setPreferredScrollableViewportSize(new Dimension(240, 100));
        log.setColumns(40);
        for (GridTable t : List.of(fpAdd, fpMul, integer)) {
            t.setColumnWidths(40, 40, 55, 70, 70, 45, 45, 45, 90);
        }
        loads.setColumnWidths(40, 40, 50, 60, 110, 45, 65, 200);
        stores.setColumnWidths(40, 40, 50, 60, 60, 45, 110, 45, 65, 160);
        log.setEditable(false);
        log.setLineWrap(true);
        log.setWrapStyleWord(true);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JSplitPane queueAndLog = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                titled(queue, "Instruction queue (top = next to issue)"), titled(log, "Events"));
        queueAndLog.setResizeWeight(0.4);

        JSplitPane left = new JSplitPane(JSplitPane.VERTICAL_SPLIT, timingTabs, queueAndLog);
        left.setResizeWeight(0.65);

        // right: stations and buffers
        JScrollPane stationsScroll = new JScrollPane(buildStationsPanel());
        stationsScroll.setBorder(BorderFactory.createEmptyBorder());
        stationsScroll.getVerticalScrollBar().setUnitIncrement(16);
        pipeStages.setColumnWidths(120, 300);
        rightPanel.add(stationsScroll, "tomasulo");
        rightPanel.add(titled(pipeStages, "Pipeline this cycle (regular pipeline: no stations, buffers or CDB)"), "pipeline");
        JSplitPane upper = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, rightPanel);
        upper.setResizeWeight(0.5);

        // bottom: registers, cache, memory, predictor
        JPanel lower = new JPanel(new GridBagLayout());
        cache.setColumnWidths(35, 40, 45, 70, 65, 330);
        JScrollPane cacheScroll = titled(cache, "Cache");
        cacheBorder = (TitledBorder) cacheScroll.getBorder();
        memory.setColumnWidths(60, 50, 60, 180);
        JScrollPane memoryScroll = titled(memory, "Memory");
        memoryBorder = (TitledBorder) memoryScroll.getBorder();
        predictor.setColumnWidths(40, 35, 95, 55);
        JScrollPane predictorScroll = titled(predictor, "Branch predictor");
        predictorBorder = (TitledBorder) predictorScroll.getBorder();
        addWeighted(lower, titled(fpRegs, "FP registers"), 0, 0.12);
        addWeighted(lower, titled(intRegs, "Integer registers"), 1, 0.12);
        addWeighted(lower, cacheScroll, 2, 0.32);
        addWeighted(lower, memoryScroll, 3, 0.30);
        addWeighted(lower, predictorScroll, 4, 0.14);

        JSplitPane main = new JSplitPane(JSplitPane.VERTICAL_SPLIT, upper, lower);
        main.setResizeWeight(0.62);
        add(main, BorderLayout.CENTER);

        setSize(1500, 950);
        setLocationRelativeTo(null);
        setExtendedState(getExtendedState() | MAXIMIZED_BOTH);
    }

    private JPanel buildStationsPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        int row = 0;
        row = addStationBlock(panel, row, fpAdd, "FP add/sub stations");
        row = addStationBlock(panel, row, fpMul, "FP mul/div stations");
        row = addStationBlock(panel, row, integer, "Integer stations (ADDI, SUBI, BNE, BEQ)");
        row = addStationBlock(panel, row, loads, "Load buffers");
        row = addStationBlock(panel, row, stores, "Store buffers");
        GridBagConstraints filler = new GridBagConstraints();
        filler.gridy = row;
        filler.weighty = 1;
        panel.add(new JPanel(), filler);
        return panel;
    }

    private static int addStationBlock(JPanel panel, int row, GridTable table, String title) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        panel.add(titled(table, title), c);
        return row + 1;
    }

    private static void addWeighted(JPanel panel, Component comp, int x, double weight) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = x;
        c.weightx = weight;
        c.weighty = 1;
        c.fill = GridBagConstraints.BOTH;
        comp.setPreferredSize(new Dimension(10, 200));
        panel.add(comp, c);
    }

    private JPanel buildToolbar() {
        prevButton.setMnemonic(KeyEvent.VK_P);
        nextButton.setMnemonic(KeyEvent.VK_N);
        runButton.setMnemonic(KeyEvent.VK_R);
        prevButton.addActionListener(e -> previous());
        nextButton.addActionListener(e -> next());
        runButton.addActionListener(e -> runToEnd());
        resetButton.addActionListener(e -> reset());
        settingsButton.addActionListener(e -> {
            dispose();
            backToSettings.run();
        });
        modeBox.addActionListener(e -> changeMode());
        prevButton.setToolTipText("Show the previous cycle (left arrow)");
        nextButton.setToolTipText("Run one more cycle (right arrow)");
        modeBox.setToolTipText("Changing the mode restarts the run");

        cycleLabel.setFont(cycleLabel.getFont().deriveFont(Font.BOLD, 18f));
        cdbLabel.setFont(cdbLabel.getFont().deriveFont(Font.BOLD, 14f));
        cdbLabel.setOpaque(true);
        cdbLabel.setBackground(GridTable.CDB_BG);
        cdbLabel.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        buttons.add(prevButton);
        buttons.add(nextButton);
        buttons.add(runButton);
        buttons.add(resetButton);
        buttons.add(new JLabel("   Mode:"));
        buttons.add(modeBox);
        buttons.add(settingsButton);
        buttons.add(new JLabel("     "));
        buttons.add(cycleLabel);
        buttons.add(new JLabel("   "));
        buttons.add(cdbLabel);
        buttons.add(new JLabel("   "));
        buttons.add(statusLabel);

        JPanel legend = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        legend.add(new JLabel("Colours:"));
        legend.add(chip("Blocked behind a branch", GridTable.BLOCKED_BG, Color.BLACK));
        legend.add(chip("Flushed", GridTable.FLUSHED_BG, GridTable.FLUSHED_FG));
        legend.add(chip("Wrote on the CDB this cycle", GridTable.CDB_BG, Color.BLACK));
        legend.add(chip("Changed this cycle", GridTable.CHANGED_BG, Color.BLACK));
        legend.add(chip("Next to issue", GridTable.HEAD_BG, Color.BLACK));
        legend.add(chip("s = stall (regular pipeline)", CycleChart.STALL_BG, Color.BLACK));

        JPanel toolbar = new JPanel(new GridLayout(2, 1));
        toolbar.add(buttons);
        toolbar.add(legend);

        // Left / right arrows step through the cycles (when no table has the focus)
        JComponent root = getRootPane();
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0), "next");
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0), "previous");
        root.getActionMap().put("next", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { if (nextButton.isEnabled()) next(); }
        });
        root.getActionMap().put("previous", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { if (prevButton.isEnabled()) previous(); }
        });
        return toolbar;
    }

    private static JLabel chip(String text, Color bg, Color fg) {
        JLabel l = new JLabel(text);
        l.setOpaque(true);
        l.setBackground(bg);
        l.setForeground(fg);
        l.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(bg.darker()), BorderFactory.createEmptyBorder(1, 6, 1, 6)));
        return l;
    }

    private static JScrollPane titled(Component c, String title) {
        JScrollPane scroll = new JScrollPane(c);
        scroll.setBorder(BorderFactory.createTitledBorder(title));
        return scroll;
    }
}
