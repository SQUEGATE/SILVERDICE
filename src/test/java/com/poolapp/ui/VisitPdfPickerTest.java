package com.poolapp.ui;

import com.poolapp.db.DatabaseManager;
import com.poolapp.model.Customer;
import com.poolapp.model.VisitRecord;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class VisitPdfPickerTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder(new java.io.File("."));

    private static VisitRecord draft(int n) {
        return new VisitRecord(0, "c1", Instant.parse("2026-10-01T12:00:00Z"), "7.4", "3-6", "50", null, null, "Visit" + n + ".");
    }

    private static JButton button(Container root, String text) {
        for (Component child : root.getComponents()) {
            if (child instanceof JButton button && text.equals(button.getText())) return button;
            if (child instanceof Container container) {
                JButton found = button(container, text);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Test public void preselectsViewedVisitAndSupportsAllOrNone() throws Exception {
        List<VisitRecord> visits = new ArrayList<>();
        for (int i = 1; i <= 3; i++) visits.add(new VisitRecord(i, "c1", Instant.now(), "7.4", "3-6", "50", null, null, "n"));
        SwingUtilities.invokeAndWait(() -> {
            VisitPdfPicker picker = new VisitPdfPicker(visits, 2, Instant::toString);
            assertEquals(List.of(visits.get(1)), picker.selected());
            button(picker, "Select All").doClick();
            assertEquals(visits, picker.selected());
            button(picker, "Clear").doClick();
            assertTrue(picker.selected().isEmpty());
        });
    }

    @Test public void buttonIsTopRightAndReportCoversVisitsBeyondFirstPage() throws Exception {
        DatabaseManager database = new DatabaseManager(folder.getRoot().toPath().resolve("visits.db"));
        Customer customer = new Customer("c1", "Avery", "Example", "", "", "", "Monday", BigDecimal.ZERO, "");
        database.addCustomer(customer);
        for (int i = 1; i <= 120; i++) database.saveVisit(draft(i));
        VisitsPanel[] holder = new VisitsPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            VisitsPanel panel = holder[0] = new VisitsPanel(database, c -> true);
            JButton pdf = button(panel, "Visit PDF");
            assertFalse("Needs an open customer", pdf.isEnabled());
            panel.setSize(900, 700);
            layout(panel);
            Point corner = SwingUtilities.convertPoint(pdf, pdf.getWidth(), 0, panel);
            assertTrue("Right edge " + corner, corner.x > 870 && corner.y < 50);
        });
        var load = VisitsPanel.class.getDeclaredMethod("allVisitSummaries", String.class);
        load.setAccessible(true);
        @SuppressWarnings("unchecked") List<VisitRecord> all = (List<VisitRecord>) load.invoke(holder[0], "c1");
        assertEquals(120, all.size());
        var write = VisitsPanel.class.getDeclaredMethod("writeVisitPdf", Path.class, Customer.class, List.class);
        write.setAccessible(true);
        Path file = folder.getRoot().toPath().resolve("report.pdf");
        assertEquals(true, write.invoke(holder[0], file, customer, all));
        try (var pdf = Loader.loadPDF(file.toFile())) {
            String text = new PDFTextStripper().getText(pdf);
            for (int i = 1; i <= 120; i++) assertTrue("Missing visit " + i, text.contains("Visit" + i + "."));
        }
    }

    private static void layout(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) if (child instanceof Container c) layout(c);
    }
}
