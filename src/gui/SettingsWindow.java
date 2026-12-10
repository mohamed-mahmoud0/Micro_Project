package gui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableModel;
import javax.swing.text.DefaultFormatter;
import input.ConfigValidator;
import input.ParseException;
import input.ProgramParser;
import input.StartingValuesLoader;
import model.Config;
import model.Instruction;
import model.OpType;
import model.StationType;

/**
 * Builds a Config: latencies, station sizes, cache, starting values, the code file and the
 * mode. Errors from the parser or the settings checks are shown in a message box, never a
 * crash. Owner: Person 5.
 */
public class SettingsWindow extends JFrame {

    /** The latencies the user types. The .S versions copy their .D latency (TA notes: .S not needed). */
    private static final OpType[] SHOWN_OPS = {
            OpType.ADD_D, OpType.SUB_D, OpType.MUL_D, OpType.DIV_D,
            OpType.ADDI, OpType.SUBI, OpType.BNE, OpType.BEQ};

    private final JTextField codeFile = new JTextField(32);
    private final JTextArea codePreview = new JTextArea(9, 32);
    private final JRadioButton tomasulo = new JRadioButton("Tomasulo (out of order)", true);
    private final JRadioButton regular = new JRadioButton("Regular pipeline (IF ID EX MEM WB, with forwarding)");

    private final Map<OpType, JSpinner> latency = new EnumMap<>(OpType.class);
    private final Map<StationType, JSpinner> sizes = new EnumMap<>(StationType.class);
    private final JSpinner cacheSize = spinner(256, 8, 1 << 20, 8);
    private final JSpinner blockSize = spinner(16, 1, 1 << 16, 1);
    private final JSpinner hitLatency = spinner(1, 0, 1000, 1);
    private final JSpinner missPenalty = spinner(10, 0, 1000, 1);
    private final JSpinner memorySize = spinner(65536, 64, 1 << 20, 64);
    private final JLabel cacheLines = new JLabel();

    private final DefaultTableModel values = new DefaultTableModel(new Object[]{"Register or M[address]", "Value"}, 0);
    private final JTable valuesTable = new JTable(values);
    private final JCheckBox randomMemory = new JCheckBox(
            "Fill the rest of memory with random whole numbers 1-10 (TA rule)", true);
    private final JLabel valuesNote = new JLabel(" ");
    private boolean valuesFromFile;          // the table holds a values file nobody edited
    private boolean filling;                 // the table is being filled by code, not the user

    public SettingsWindow() {
        super("Tomasulo simulator - settings");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        for (OpType op : SHOWN_OPS) {
            latency.put(op, spinner(1, 1, 1000, 1));
        }
        for (StationType type : StationType.values()) {
            sizes.put(type, spinner(1, 1, 64, 1));
        }

        JPanel left = new JPanel(new GridBagLayout());
        addSection(left, 0, buildProgramPanel(), 0.4);
        addSection(left, 1, buildModePanel(), 0);
        addSection(left, 2, buildValuesPanel(), 0.6);

        JPanel right = new JPanel(new GridBagLayout());
        addSection(right, 0, buildLatencyPanel(), 0);
        addSection(right, 1, buildSizesPanel(), 0);
        addSection(right, 2, buildCachePanel(), 0);
        addSection(right, 3, new JPanel(), 1);

        JPanel columns = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.BOTH;
        c.weighty = 1;
        c.weightx = 0.6;
        columns.add(left, c);
        c.gridx = 1;
        c.weightx = 0.4;
        columns.add(right, c);

        JButton defaults = new JButton("Restore defaults");
        JButton demo = new JButton("Show demo data");
        JButton start = new JButton("Start simulation");
        start.setFont(start.getFont().deriveFont(Font.BOLD));
        defaults.addActionListener(e -> loadSettings(Config.defaults()));
        demo.addActionListener(e -> openDemo());
        demo.setToolTipText("Hand-made snapshots of the spec loop, for when the engine is not ready");
        start.addActionListener(e -> start());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(defaults);
        buttons.add(demo);
        buttons.add(start);
        getRootPane().setDefaultButton(start);

        setLayout(new BorderLayout());
        add(new JScrollPane(columns), BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);

        loadSettings(Config.defaults());
        Path sample = Path.of("samples", "spec_loop.txt");
        if (Files.exists(sample)) {
            chooseCodeFile(sample);
        }
        setSize(1200, 800);
        setLocationRelativeTo(null);
    }

    // =====================================================================================
    // Panels
    // =====================================================================================

    private JPanel buildProgramPanel() {
        JButton browse = new JButton("Browse...");
        browse.addActionListener(e -> browseCodeFile());
        codeFile.addActionListener(e -> chooseCodeFile(Path.of(codeFile.getText().trim())));
        codePreview.setEditable(false);
        codePreview.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));

        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.add(new JLabel("Code file (.txt):"), BorderLayout.WEST);
        row.add(codeFile, BorderLayout.CENTER);
        row.add(browse, BorderLayout.EAST);

        JPanel panel = titledPanel("1. Program");
        panel.setLayout(new BorderLayout(0, 6));
        panel.add(row, BorderLayout.NORTH);
        panel.add(new JScrollPane(codePreview), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildModePanel() {
        ButtonGroup group = new ButtonGroup();
        group.add(tomasulo);
        group.add(regular);
        JPanel panel = titledPanel("2. Mode (only one runs at a time; it can also be switched in the main window)");
        panel.setLayout(new FlowLayout(FlowLayout.LEFT));
        panel.add(tomasulo);
        panel.add(regular);
        return panel;
    }

    private JPanel buildValuesPanel() {
        valuesTable.setFillsViewportHeight(true);
        valuesTable.setPreferredScrollableViewportSize(new Dimension(300, 140));
        values.addTableModelListener(e -> {
            if (!filling) {
                valuesFromFile = false;
            }
        });

        JButton add = new JButton("Add row");
        JButton remove = new JButton("Remove row");
        JButton clear = new JButton("Clear");
        JButton load = new JButton("Load file...");
        add.addActionListener(e -> {
            values.addRow(new Object[]{"", ""});
            int last = values.getRowCount() - 1;
            valuesTable.changeSelection(last, 0, false, false);
            valuesTable.editCellAt(last, 0);
        });
        remove.addActionListener(e -> {
            stopEditing();
            int[] rows = valuesTable.getSelectedRows();
            for (int i = rows.length - 1; i >= 0; i--) {
                values.removeRow(rows[i]);
            }
        });
        clear.addActionListener(e -> {
            stopEditing();
            values.setRowCount(0);
            valuesNote.setText(" ");
        });
        load.addActionListener(e -> browseValuesFile());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        buttons.add(add);
        buttons.add(remove);
        buttons.add(clear);
        buttons.add(load);

        JLabel help = new JLabel("<html><div style='width:520px'>One value per row, for example"
                + " <b>F4</b> = 2.5, <b>R2</b> = 32, <b>M[0]</b> = 1.5 (a double at a byte address that is"
                + " a multiple of 8). R0 is always 0.</div></html>");

        JPanel south = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        south.add(buttons, c);
        south.add(randomMemory, c);
        south.add(valuesNote, c);

        JPanel panel = titledPanel("3. Starting values (registers and memory)");
        panel.setLayout(new BorderLayout(0, 4));
        panel.add(help, BorderLayout.NORTH);
        panel.add(new JScrollPane(valuesTable), BorderLayout.CENTER);
        panel.add(south, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildLatencyPanel() {
        List<String> labels = new ArrayList<>();
        List<JComponent> fields = new ArrayList<>();
        for (OpType op : SHOWN_OPS) {
            labels.add(Fmt.op(op));
            fields.add(latency.get(op));
        }
        JPanel panel = titledPanel("4. Latency (cycles)");
        grid(panel, labels, fields, 2);
        addNote(panel, "Loads and stores take the cache time instead: hit latency, plus the miss"
                + " penalty on a miss. Single precision (.S) uses the same latency as .D.");
        return panel;
    }

    private JPanel buildSizesPanel() {
        List<String> labels = List.of("FP add/sub stations", "FP mul/div stations", "Integer stations",
                "Load buffers", "Store buffers");
        List<JComponent> fields = List.of(sizes.get(StationType.FP_ADD), sizes.get(StationType.FP_MUL),
                sizes.get(StationType.INT), sizes.get(StationType.LOAD), sizes.get(StationType.STORE));
        JPanel panel = titledPanel("5. Number of stations and buffers");
        grid(panel, labels, fields, 1);
        return panel;
    }

    private JPanel buildCachePanel() {
        cacheSize.addChangeListener(e -> updateCacheLines());
        blockSize.addChangeListener(e -> updateCacheLines());
        JPanel panel = titledPanel("6. Cache and memory");
        grid(panel,
                List.of("Cache size (bytes)", "Block size (bytes)", "Hit latency (cycles)",
                        "Miss penalty (cycles)", "Memory size (bytes)"),
                List.of(cacheSize, blockSize, hitLatency, missPenalty, memorySize), 1);
        addNote(panel, "");
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridwidth = 4;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(2, 4, 2, 4);
        panel.add(cacheLines, c);
        return panel;
    }

    private void updateCacheLines() {
        int cache = (Integer) cacheSize.getValue();
        int block = (Integer) blockSize.getValue();
        if (block > 0 && cache % block == 0) {
            cacheLines.setText("Fully associative, LRU: " + (cache / block) + " lines of " + block + " bytes");
        } else {
            cacheLines.setText("The cache size must be a multiple of the block size");
        }
    }

    // =====================================================================================
    // Code file and starting values
    // =====================================================================================

    private void browseCodeFile() {
        JFileChooser chooser = new JFileChooser(startFolder());
        chooser.setFileFilter(new FileNameExtensionFilter("MIPS code (.txt)", "txt"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            chooseCodeFile(chooser.getSelectedFile().toPath());
        }
    }

    /** Shows the file and, if a matching name_values.txt sits next to it, loads those values. */
    private void chooseCodeFile(Path file) {
        codeFile.setText(file.toString());
        try {
            codePreview.setText(Files.readString(file));
            codePreview.setCaretPosition(0);
        } catch (IOException e) {
            codePreview.setText("(could not read the file: " + e.getMessage() + ")");
            return;
        }
        String name = file.getFileName().toString();
        if (!name.endsWith(".txt")) {
            return;
        }
        Path valuesFile = file.resolveSibling(name.substring(0, name.length() - 4) + "_values.txt");
        if (!Files.exists(valuesFile)) {
            return;
        }
        if (values.getRowCount() == 0 || valuesFromFile) {
            loadValuesFile(valuesFile);
        } else {
            valuesNote.setText("Found " + valuesFile.getFileName() + ": use Load file... to use it.");
        }
    }

    private void browseValuesFile() {
        JFileChooser chooser = new JFileChooser(startFolder());
        chooser.setFileFilter(new FileNameExtensionFilter("Starting values (.txt)", "txt"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            loadValuesFile(chooser.getSelectedFile().toPath());
        }
    }

    /** Checks a values file with Person 1's loader and puts its values in the table. */
    private void loadValuesFile(Path file) {
        stopEditing();
        Config check = Config.defaults();
        check.memorySize = (Integer) memorySize.getValue();
        try {
            new StartingValuesLoader().load(file, check);
        } catch (ParseException e) {
            error("Problem in " + file.getFileName() + ":\n" + e.getMessage());
            return;
        } catch (IOException e) {
            error("Could not read " + file + ":\n" + e.getMessage());
            return;
        }
        filling = true;
        values.setRowCount(0);
        for (Map.Entry<String, Double> e : check.startRegisters.entrySet()) {
            values.addRow(new Object[]{e.getKey(), Fmt.num(e.getValue(), Fmt.isFpName(e.getKey()))});
        }
        for (Map.Entry<Integer, Double> e : check.startMemory.entrySet()) {
            values.addRow(new Object[]{"M[" + e.getKey() + "]", Fmt.num(e.getValue(), true)});
        }
        filling = false;
        valuesFromFile = true;
        valuesNote.setText("Loaded " + file.getFileName());
    }

    private File startFolder() {
        File samples = new File("samples");
        return samples.isDirectory() ? samples : new File(".");
    }

    // =====================================================================================
    // Settings <-> Config
    // =====================================================================================

    /** Puts the values of a Config into the boxes. */
    private void loadSettings(Config c) {
        for (OpType op : SHOWN_OPS) {
            latency.get(op).setValue(c.latency.getOrDefault(op, 1));
        }
        for (StationType type : StationType.values()) {
            sizes.get(type).setValue(c.stationSize.getOrDefault(type, 1));
        }
        cacheSize.setValue(c.cacheSize);
        blockSize.setValue(c.blockSize);
        hitLatency.setValue(c.hitLatency);
        missPenalty.setValue(c.missPenalty);
        memorySize.setValue(c.memorySize);
        (c.inOrder ? regular : tomasulo).setSelected(true);
        updateCacheLines();
    }

    /** Builds a Config from the boxes (starting values are added later). */
    private Config buildConfig() {
        Config c = Config.defaults();
        for (OpType op : SHOWN_OPS) {
            c.latency.put(op, (Integer) latency.get(op).getValue());
        }
        c.latency.put(OpType.ADD_S, c.latency.get(OpType.ADD_D));
        c.latency.put(OpType.SUB_S, c.latency.get(OpType.SUB_D));
        c.latency.put(OpType.MUL_S, c.latency.get(OpType.MUL_D));
        c.latency.put(OpType.DIV_S, c.latency.get(OpType.DIV_D));
        for (StationType type : StationType.values()) {
            c.stationSize.put(type, (Integer) sizes.get(type).getValue());
        }
        c.cacheSize = (Integer) cacheSize.getValue();
        c.blockSize = (Integer) blockSize.getValue();
        c.hitLatency = (Integer) hitLatency.getValue();
        c.missPenalty = (Integer) missPenalty.getValue();
        c.memorySize = (Integer) memorySize.getValue();
        c.inOrder = regular.isSelected();
        return c;
    }

    /** Checks everything; on success hides this window and opens the main window. */
    private void start() {
        stopEditing();
        String fileText = codeFile.getText().trim();
        if (fileText.isEmpty()) {
            error("Choose a code file first.");
            return;
        }
        Path file = Path.of(fileText);
        try {
            Config config = buildConfig();
            List<String> problems = new ConfigValidator().check(config);
            if (!problems.isEmpty()) {
                error("Please fix these settings:\n - " + String.join("\n - ", problems));
                return;
            }

            List<Instruction> program;
            try {
                program = new ProgramParser().parse(file);
            } catch (ParseException e) {
                error("Problem in the code file " + file.getFileName() + ":\n" + e.getMessage());
                return;
            } catch (IOException e) {
                error("Could not read the code file:\n" + e.getMessage());
                return;
            }

            // Every table row becomes one line "name = value"; empty rows stay as empty lines so
            // the row numbers in error messages match the table.
            List<String> lines = new ArrayList<>();
            for (int r = 0; r < values.getRowCount(); r++) {
                String name = String.valueOf(values.getValueAt(r, 0) == null ? "" : values.getValueAt(r, 0)).trim();
                String value = String.valueOf(values.getValueAt(r, 1) == null ? "" : values.getValueAt(r, 1)).trim();
                lines.add(name.isEmpty() && value.isEmpty() ? "" : name + " = " + value);
            }
            try {
                new StartingValuesLoader().loadLines(lines, config);
            } catch (ParseException e) {
                error("Problem in the starting values:\n" + e.getMessage().replaceFirst("^Line", "Row"));
                return;
            }
            if (randomMemory.isSelected()) {
                fillRandomMemory(config);
            }

            setVisible(false);
            new MainWindow(program, config, file.getFileName().toString(), () -> setVisible(true))
                    .setVisible(true);
        } catch (RuntimeException e) {
            e.printStackTrace();
            error("Could not start the simulation:\n" + e);
            setVisible(true);
        }
    }

    /** TA notes (Dec 6): memory starts with random values 1-10. Typed values are kept. */
    private static void fillRandomMemory(Config config) {
        Random random = new Random();
        for (int address = 0; address + 8 <= config.memorySize; address += 8) {
            config.startMemory.putIfAbsent(address, (double) (1 + random.nextInt(10)));
        }
    }

    private void openDemo() {
        setVisible(false);
        MainWindow.demo(() -> setVisible(true)).setVisible(true);
    }

    // =====================================================================================
    // Small helpers
    // =====================================================================================

    private void stopEditing() {
        if (valuesTable.isEditing()) {
            valuesTable.getCellEditor().stopCellEditing();
        }
    }

    private void error(String message) {
        JOptionPane.showMessageDialog(this, message, "Cannot start", JOptionPane.ERROR_MESSAGE);
    }

    private static JSpinner spinner(int value, int min, int max, int step) {
        JSpinner s = new JSpinner(new SpinnerNumberModel(value, min, max, step));
        JSpinner.DefaultEditor editor = (JSpinner.DefaultEditor) s.getEditor();
        editor.getTextField().setColumns(6);
        ((DefaultFormatter) editor.getTextField().getFormatter()).setCommitsOnValidEdit(true);
        return s;
    }

    private static JPanel titledPanel(String title) {
        JPanel p = new JPanel();
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder(title), BorderFactory.createEmptyBorder(4, 6, 6, 6)));
        return p;
    }

    /** Lays out label / box pairs, `perRow` pairs on each row. */
    private static void grid(JPanel panel, List<String> labels, List<JComponent> fields, int perRow) {
        panel.setLayout(new GridBagLayout());
        for (int i = 0; i < labels.size(); i++) {
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = (i % perRow) * 2;
            c.gridy = i / perRow;
            c.anchor = GridBagConstraints.WEST;
            c.insets = new Insets(2, 4, 2, 4);
            panel.add(new JLabel(labels.get(i)), c);
            c.gridx++;
            c.weightx = 1;
            panel.add(fields.get(i), c);
        }
    }

    private static void addNote(JPanel panel, String text) {
        String html = text;
        if (html.isEmpty()) {
            return;
        }
        JLabel note = new JLabel("<html><div style='width:330px'>" + html + "</div></html>");
        note.setFont(note.getFont().deriveFont(Font.ITALIC));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridwidth = 4;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(4, 4, 2, 4);
        panel.add(note, c);
    }

    private static void addSection(JPanel column, int row, JComponent section, double weightY) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row;
        c.weightx = 1;
        c.weighty = weightY;
        c.fill = GridBagConstraints.BOTH;
        c.insets = new Insets(4, 6, 4, 6);
        column.add(section, c);
    }
}
