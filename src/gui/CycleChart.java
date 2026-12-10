package gui;

import java.awt.Color;
import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import java.awt.Dimension;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableColumnModel;
import model.TimingRow;

/**
 * The timing sequence table in the style of Tutorial 2 (Practice Assignment 2, Ex. 1 and 2): one
 * row per instruction, one column per cycle, and the stage it is in during that cycle.
 *  - Regular pipeline: the engine's real stages, IF ID EX/A1../M1../DIV1.. MEM WB, s = stall.
 *  - Tomasulo: IS = issue, EX = execute, WB = write result, worked out from the timing rows.
 * Owner: Person 5.
 */
class CycleChart extends JTable {

    private static final Color IS_BG = new Color(0xBBDEFB);
    private static final Color EX_BG = new Color(0xFFE082);
    private static final Color WB_BG = new Color(0xA5D6A7);
    private static final Color MEM_BG = new Color(0xE1BEE7);
    static final Color STALL_BG = new Color(0xFFCDD2);

    private final ChartModel model = new ChartModel();
    private final JTable names = new JTable();        // the instruction column, pinned on the left

    CycleChart() {
        setModel(model);
        setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        setDefaultRenderer(Object.class, new Renderer());
        getTableHeader().setReorderingAllowed(false);
        setFillsViewportHeight(true);
        names.setModel(model);
        names.setDefaultRenderer(Object.class, new Renderer());
        names.getTableHeader().setReorderingAllowed(false);
        names.setFocusable(false);
    }

    /** The chart in a scroll pane, with the instruction names fixed on the left. */
    JScrollPane scrollPane() {
        JScrollPane sp = new JScrollPane(this);
        sp.setRowHeaderView(names);
        sp.setCorner(JScrollPane.UPPER_LEFT_CORNER, names.getTableHeader());
        return sp;
    }

    /** Redraws the chart for the timing rows as they are at `cycle`. */
    void show(List<TimingRow> rows, int cycle) {
        model.rows = rows == null ? new ArrayList<>() : rows;
        model.cycles = Math.max(cycle, 1);
        model.fireTableStructureChanged();
        // column 0 (the instruction) is shown only in the pinned table, the cycles only in this one
        TableColumnModel cycles = getColumnModel();
        cycles.removeColumn(cycles.getColumn(0));
        TableColumnModel fixed = names.getColumnModel();
        while (fixed.getColumnCount() > 1) fixed.removeColumn(fixed.getColumn(1));
        fixed.getColumn(0).setPreferredWidth(200);
        names.setPreferredScrollableViewportSize(new Dimension(200, 1));
        boolean wide = model.rows.stream().anyMatch(r -> r.stages.values().stream().anyMatch(s -> s.startsWith("DIV")));
        for (int i = 0; i < getColumnCount(); i++) {
            getColumnModel().getColumn(i).setPreferredWidth(wide ? 42 : 36);
        }
        // keep the current cycle in view
        javax.swing.SwingUtilities.invokeLater(() -> {
            if (getRowCount() > 0) scrollRectToVisible(getCellRect(getRowCount() - 1, getColumnCount() - 1, true));
        });
    }

    /** The stage label of a timing row in one cycle, or "" if it is waiting or not there. */
    static String stage(TimingRow r, int cycle, int now) {
        if (!r.stages.isEmpty()) {
            return r.stages.getOrDefault(cycle, "");     // regular pipeline: the engine's own labels
        }
        if (cycle == r.issue) {
            return "IS";
        }
        if (r.execStart > 0 && cycle >= r.execStart) {
            int end = r.execEnd > 0 ? r.execEnd : now;
            if (cycle <= end) {
                return "EX";
            }
        }
        if (r.write > 0 && cycle == r.write) {
            return "WB";
        }
        return "";
    }

    private static final class ChartModel extends AbstractTableModel {
        List<TimingRow> rows = new ArrayList<>();
        int cycles = 1;

        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return cycles + 1; }
        @Override public boolean isCellEditable(int r, int c) { return false; }

        @Override
        public String getColumnName(int c) {
            return c == 0 ? "Instruction (iteration)" : String.valueOf(c);
        }

        @Override
        public Object getValueAt(int r, int c) {
            TimingRow row = rows.get(r);
            if (c == 0) {
                String text = row.instruction == null ? "?" : row.instruction.text;
                return text + "  (" + row.iteration + ")" + (row.flushed ? "  flushed" : "");
            }
            return stage(row, c, cycles);
        }
    }

    private final class Renderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focus, int row, int col) {
            super.getTableCellRendererComponent(table, value, selected, focus, row, col);
            col = table.convertColumnIndexToModel(col);   // 0 = the instruction name
            setHorizontalAlignment(col == 0 ? SwingConstants.LEFT : SwingConstants.CENTER);
            boolean flushed = model.rows.get(row).flushed;
            setForeground(flushed ? GridTable.FLUSHED_FG : table.getForeground());
            if (selected) {
                return this;
            }
            Color bg = flushed ? GridTable.FLUSHED_BG : table.getBackground();
            String label = String.valueOf(value);
            if (!flushed && col > 0 && !label.isEmpty()) {
                if (label.equals("IS") || label.equals("IF") || label.equals("ID")) {
                    bg = IS_BG;
                } else if (label.equals("WB")) {
                    bg = WB_BG;
                } else if (label.equals("MEM")) {
                    bg = MEM_BG;
                } else if (label.equals("s")) {
                    bg = STALL_BG;
                } else {
                    bg = EX_BG;                     // EX, A1.., M1.., DIV1..
                }
            }
            setBackground(bg);
            return this;
        }
    }
}
