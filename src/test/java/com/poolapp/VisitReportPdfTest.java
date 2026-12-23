package com.poolapp;

import com.poolapp.model.Customer;
import com.poolapp.model.VisitRecord;
import com.poolapp.service.VisitReportPdf;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class VisitReportPdfTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private static final Map<String, String> SETTINGS = Map.of("companyName", "SYNTHETIC POOLS",
            "companyAddress", "1 TEST ST|SAMPLE CITY", "companyPhone", "555-0100",
            "logoPath", Path.of("src", "main", "resources", "logo.jpg").toString());

    private static Customer customer() {
        return new Customer("c1", "José", "Example", "123 SYNTHETIC ST", "MIAMI", "FL", "33165",
                "555-0101", "", "Monday", BigDecimal.ZERO, "");
    }

    private static Instant time(int day) {
        return LocalDateTime.of(2026, 10, day, 9, 5).atZone(ZoneId.systemDefault()).toInstant();
    }

    private static VisitRecord visit(int day, String notes, List<String> photos) {
        return new VisitRecord(day, "c1", time(day), "7.4", "3-6", "50", 80, null, notes, photos, 3080);
    }

    private static String photo(int width, int height) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", bytes);
        return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    private static int images(PDDocument pdf) {
        int count = 0;
        for (var page : pdf.getPages()) for (var name : page.getResources().getXObjectNames()) count++;
        return count;
    }

    @Test public void singleVisitIncludesHeaderReadingsNotesAndPhotos() throws Exception {
        Path file = folder.getRoot().toPath().resolve("one.pdf");
        VisitReportPdf.export(file, customer(),
                List.of(visit(5, "Cleaned filter 😀", List.of(photo(400, 300), photo(300, 400), photo(200, 200)))), SETTINGS);
        try (var pdf = Loader.loadPDF(file.toFile())) {
            assertEquals(1, pdf.getNumberOfPages());
            assertEquals("Logo and three photos", 4, images(pdf));
            String text = new PDFTextStripper().getText(pdf);
            for (String expected : List.of("SYNTHETIC POOLS", "SAMPLE CITY", "VISIT REPORT", "José Example",
                    "MIAMI, FL 33165", "10/05/2026 09:05 AM", "7.4", "3-6", "3080", "Cleaned filter", "Page 1 of 1"))
                assertTrue("Missing " + expected, text.contains(expected));
        }
    }

    @Test public void manyVisitsAndLongNotesPaginateWithoutLoss() throws Exception {
        List<VisitRecord> visits = new ArrayList<>();
        for (int day = 28; day >= 1; day--)
            visits.add(visit(day, day == 20 ? "BEGIN " + "long note ".repeat(1500) + "END" : "NOTE" + day + ".",
                    day % 5 == 0 ? List.of(photo(300, 400)) : List.of()));
        Path file = folder.getRoot().toPath().resolve("many.pdf");
        VisitReportPdf.export(file, customer(), visits, Map.of());
        try (var pdf = Loader.loadPDF(file.toFile())) {
            String text = new PDFTextStripper().getText(pdf);
            assertEquals(28, text.split("Visit: ", -1).length - 1);
            for (int day = 1; day <= 28; day++) if (day != 20) assertTrue(text.contains("NOTE" + day + "."));
            assertTrue(text.contains("BEGIN") && text.contains("END"));
            assertEquals(5, images(pdf));
            assertTrue(text.contains("Page " + pdf.getNumberOfPages() + " of " + pdf.getNumberOfPages()));
        }
    }

    @Test public void unreadablePhotoIsReportedAndFailuresLeaveExistingFileAlone() throws Exception {
        Path file = folder.getRoot().toPath().resolve("existing.pdf");
        VisitReportPdf.export(file, customer(), List.of(visit(1, "", List.of("data:image/png;base64,AAAA"))), Map.of());
        try (var pdf = Loader.loadPDF(file.toFile())) {
            assertTrue(new PDFTextStripper().getText(pdf).contains("Photo 1 unavailable"));
        }
        byte[] before = Files.readAllBytes(file);
        assertThrows(IllegalArgumentException.class, () -> VisitReportPdf.export(file, customer(), List.of(), Map.of()));
        assertThrows(IllegalStateException.class, () -> VisitReportPdf.export(file, customer(),
                () -> { throw new IllegalStateException("offline"); }, Map.of()));
        assertArrayEquals(before, Files.readAllBytes(file));
    }

    @Test public void filenameShowsDateOrRange() {
        assertEquals("Example_José_VISIT_REPORT_2026-10-05.pdf", VisitReportPdf.filename(customer(), List.of(time(5))));
        assertEquals("Example_José_VISIT_REPORT_2026-10-02_to_2026-10-09.pdf",
                VisitReportPdf.filename(customer(), List.of(time(9), time(2))));
    }
}
