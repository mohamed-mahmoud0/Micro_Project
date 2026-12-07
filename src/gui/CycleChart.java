package gui;

import java.awt.Color;
import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableColumn;
import model.TimingRow;

/**
 * The timing sequence table in the style of Tutorial 2: one row per issued instruction, one
 * column per cycle, and the stage each instruction is in during that cycle
 * (IS = issue, EX = execute, WB = write result). Built only from the timing rows, so it works
 * the same for Tomasulo and the regular pipeline. Owner: Person 5.
 */
class CycleChart extends JTable {

    private static final Color IS_BG = new Color(0xBBDEFB);
    private static final Color EX_BG = new Color(0xFFE082);
    private static final Color WB_BG = new Color(0xA5D6A7);

    private final ChartModel model = new ChartModel();

    CycleChart() {
        setModel(model);
        setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        setDefaultRenderer(Object.class, new Renderer());
        getTableHeader().setReorderingAllowed(false);
        setFillsViewportHeight(true);
    }

    /** Redraws the chart for the timing rows as they are at `cycle`. */
    void show(List<TimingRow> rows, int cycle) {
        model.rows = rows == null ? new ArrayList<>() : rows;
        model.cycles = Math.max(cycle, 1);
        model.fireTableStructureChanged();
        TableColumn first = getColumnModel().getColumn(0);
        first.setPreferredWidth(190);
        for (int i = 1; i < getColumnCount(); i++) {
            getColumnModel().getColumn(i).setPreferredWidth(34);
        }
    }

    /** The stage label of a timing row in one cycle, or "" if it is waiting or not there. */
    static String stage(TimingRow r, int cycle, int now) {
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
            setHorizontalAlignment(col == 0 ? SwingConstants.LEFT : SwingConstants.CENTER);
            boolean flushed = model.rows.get(row).flushed;
            setForeground(flushed ? GridTable.FLUSHED_FG : table.getForeground());
            if (selected) {
                return this;
            }
            Color bg = flushed ? GridTable.FLUSHED_BG : table.getBackground();
            if (!flushed) {
                switch (String.valueOf(value)) {
                    case "IS" -> bg = IS_BG;
                    case "EX" -> bg = EX_BG;
                    case "WB" -> bg = WB_BG;
                    default -> { }
                }
            }
            setBackground(bg);
            return this;
        }
    }
}
