package gui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.JTable;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

/**
 * A read-only table whose rows can be coloured: blocked, flushed, CDB winner, and single cells
 * that changed since the previous cycle. Every table in the main window is one of these.
 * Owner: Person 5.
 */
class GridTable extends JTable {

    /** How a whole row is drawn. */
    enum Style { NORMAL, BLOCKED, FLUSHED, CDB, HEAD }

    // The colours, also used by the legend in the main window.
    static final Color BLOCKED_BG = new Color(0xFFE0B2);   // orange: waiting behind a branch
    static final Color FLUSHED_BG = new Color(0xECEFF1);   // grey: removed after a wrong guess
    static final Color FLUSHED_FG = new Color(0x90A4AE);
    static final Color CDB_BG = new Color(0xC8E6C9);       // green: wrote on the CDB this cycle
    static final Color CHANGED_BG = new Color(0xFFF59D);   // yellow: value changed this cycle
    static final Color HEAD_BG = new Color(0xE3F2FD);      // blue: head of the queue

    private final Model model;

    GridTable(String... columns) {
        model = new Model(columns);
        setModel(model);
        setDefaultRenderer(Object.class, new Renderer());
        setFillsViewportHeight(true);
        setRowSelectionAllowed(true);
        getTableHeader().setReorderingAllowed(false);
        setAutoCreateRowSorter(false);
    }

    /** Replaces every row. styles may be null (all NORMAL). */
    void setRows(List<Object[]> rows, List<Style> styles, Set<Long> changedCells) {
        model.rows = rows;
        model.styles = styles == null ? new ArrayList<>() : styles;
        model.changed = changedCells == null ? new HashSet<>() : changedCells;
        model.fireTableDataChanged();
    }

    /** Key for one changed cell, used in setRows. */
    static long cell(int row, int col) {
        return ((long) row << 16) | col;
    }

    /** Asks for enough height to show `rows` rows without scrolling. */
    void fitRows(int rows, int width) {
        setPreferredScrollableViewportSize(new Dimension(width, Math.max(1, rows) * getRowHeight()));
    }

    void setColumnWidths(int... widths) {
        for (int i = 0; i < widths.length && i < getColumnCount(); i++) {
            getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
    }

    private static final class Model extends AbstractTableModel {
        final String[] columns;
        List<Object[]> rows = new ArrayList<>();
        List<Style> styles = new ArrayList<>();
        Set<Long> changed = new HashSet<>();

        Model(String[] columns) {
            this.columns = columns;
        }

        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int c) { return columns[c]; }
        @Override public boolean isCellEditable(int r, int c) { return false; }

        @Override
        public Object getValueAt(int r, int c) {
            Object[] row = rows.get(r);
            return c < row.length ? row[c] : "";
        }

        Style style(int r) {
            return r < styles.size() && styles.get(r) != null ? styles.get(r) : Style.NORMAL;
        }
    }

    private final class Renderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focus, int row, int col) {
            super.getTableCellRendererComponent(table, value, selected, focus, row, col);
            Style style = model.style(row);
            setFont(table.getFont().deriveFont(style == Style.HEAD ? Font.BOLD : Font.PLAIN));
            if (selected) {
                return this;
            }
            Color bg = switch (style) {
                case BLOCKED -> BLOCKED_BG;
                case FLUSHED -> FLUSHED_BG;
                case CDB -> CDB_BG;
                case HEAD -> HEAD_BG;
                default -> table.getBackground();
            };
            if (style != Style.CDB && model.changed.contains(cell(row, col))) {
                bg = CHANGED_BG;
            }
            setBackground(bg);
            setForeground(style == Style.FLUSHED ? FLUSHED_FG : table.getForeground());
            return this;
        }
    }
}
