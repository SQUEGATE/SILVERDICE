package com.poolapp.ui;

import com.poolapp.model.VisitRecord;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Checklist of a customer's saved visits, used to choose what goes in the visit PDF. */
final class VisitPdfPicker extends JPanel {
    private final List<VisitRecord> visits;
    private final DefaultTableModel model;
    private final JLabel count = new JLabel();

    VisitPdfPicker(List<VisitRecord> visits, long preselectedId, Function<Instant, String> formatTime) {
        super(new BorderLayout(8, 8));
        this.visits = List.copyOf(visits);
        model = new DefaultTableModel(new Object[]{"Include", "Date / Time", "PH", "CHLO", "Notes"}, 0) {
            @Override public Class<?> getColumnClass(int column) { return column == 0 ? Boolean.class : String.class; }
            @Override public boolean isCellEditable(int row, int column) { return column == 0; }
        };
        for (VisitRecord visit : this.visits) {
            model.addRow(new Object[]{visit.id() == preselectedId, formatTime.apply(visit.visitedAt()),
                    visit.ph(), visit.chlo(), visit.notes().replaceAll("\\s+", " ")});
        }
        JTable table = new JTable(model);
        table.setRowHeight(24);
        table.getTableHeader().setReorderingAllowed(false);
        int[] widths = {60, 170, 50, 70, 250};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setPreferredSize(new Dimension(600, 300));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JButton all = new JButton("Select All");
        JButton none = new JButton("Clear");
        all.addActionListener(e -> setAll(true));
        none.addActionListener(e -> setAll(false));
        top.add(all);
        top.add(none);
        top.add(count);
        add(top, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        add(new JLabel("The PDF uses saved visits. Save any changes on the form first to include them."), BorderLayout.SOUTH);
        model.addTableModelListener(e -> updateCount());
        updateCount();
    }

    private void setAll(boolean included) {
        for (int row = 0; row < model.getRowCount(); row++) model.setValueAt(included, row, 0);
    }

    private void updateCount() { count.setText(selected().size() + " of " + visits.size() + " selected"); }

    List<VisitRecord> selected() {
        List<VisitRecord> chosen = new ArrayList<>();
        for (int row = 0; row < model.getRowCount(); row++) {
            if (Boolean.TRUE.equals(model.getValueAt(row, 0))) chosen.add(visits.get(row));
        }
        return chosen;
    }
}
