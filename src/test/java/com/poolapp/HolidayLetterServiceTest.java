package com.poolapp;

import com.poolapp.model.Customer;
import com.poolapp.model.HolidayLetterDraft;
import com.poolapp.service.HolidayLetterService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.Assert.*;

public class HolidayLetterServiceTest {
    private static Customer customer(String id, String first, String last, String status) {
        Customer customer = new Customer(id, first, last, "", "", "", "Monday", BigDecimal.ZERO, "");
        customer.setStatus(status);
        return customer;
    }

    private static HolidayLetterDraft draft() {
        return new HolidayLetterDraft("Winter Service Notice for {holiday}", "Winterfest", "December 24",
                "January 3", "Custom Pool Co.", "Closed {closed_from}; back {resume_date}. Contact {company_name}.");
    }

    @Test
    public void permitsIncompleteDraftsButRequiresOutputFieldsAndConditionalDates() {
        HolidayLetterDraft incomplete = new HolidayLetterDraft("", "", "", "", "", "Body");
        HolidayLetterService.validateForSave(incomplete);
        try {
            HolidayLetterService.validateForOutput(incomplete);
            fail("Output validation should require title and holiday.");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("title"));
            assertTrue(expected.getMessage().contains("holiday"));
            assertTrue(expected.getMessage().contains("company_name"));
        }

        HolidayLetterDraft missingDate = new HolidayLetterDraft("Holiday", "Winter", " ", " ",
                "Pool Co.", "Closed {closed_from}.");
        try {
            HolidayLetterService.validateForOutput(missingDate);
            fail("A date referenced by a template should be required.");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("closed_from"));
        }
        HolidayLetterService.validateForOutput(new HolidayLetterDraft("Holiday", "Winter", "", "",
                "Pool Co.", "We will be away for the holiday."));
    }

    @Test
    public void validatesTokenNamesAndFieldLimits() {
        HolidayLetterDraft unknown = new HolidayLetterDraft("Hello {client}", "Winter", "", "",
                "Pool Co.", "Body");
        try {
            HolidayLetterService.validateForSave(unknown);
            fail("Unknown tokens should be rejected even when saving a draft.");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("{client}"));
            assertTrue(expected.getMessage().contains("Supported tokens"));
        }
        HolidayLetterDraft tooLong = new HolidayLetterDraft("T".repeat(201), "Winter", "", "",
                "Pool Co.", "Body");
        try {
            HolidayLetterService.validateForSave(tooLong);
            fail("Field limits should apply to drafts.");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("200 characters"));
        }
    }

    @Test
    public void rendersPersonalizedTokensOnceAndPersistsOnlyStringFields() {
        Customer customer = customer("C-42", "Jordan", "Lee", "Active");
        HolidayLetterDraft singlePass = new HolidayLetterDraft("{holiday}", "{company_name}", "", "",
                "Silver Dice", "Hello {customer_name}, {holiday} from {company_name}.");
        String rendered = HolidayLetterService.renderPreview(singlePass, customer);
        assertTrue(rendered.contains("Dear Jordan Lee,"));
        assertTrue(rendered.startsWith("{company_name}\n\nDear Jordan Lee,"));
        assertTrue(rendered.contains("Hello Jordan Lee, {company_name} from Silver Dice."));
        assertEquals(Set.of("title", "holiday", "closed_from", "resume_date", "company_name", "body"),
                singlePass.toJson().keySet());
        for (String key : singlePass.toJson().keySet()) assertTrue(singlePass.toJson().get(key) instanceof String);

        HolidayLetterDraft defaults = HolidayLetterDraft.fromJson("", "Context Company");
        assertEquals(HolidayLetterDraft.DEFAULT_TITLE, defaults.getTitle());
        assertEquals("Christmas", defaults.getHoliday());
        assertEquals("Context Company", defaults.getCompanyName());
        assertEquals(HolidayLetterDraft.DEFAULT_BODY, defaults.getBody());
        assertTrue(HolidayLetterDraft.fromJson(defaults.toJson().toString(), "Other").getBody().contains("\n\n"));
    }

    @Test
    public void generatesCustomizedPersonalizedPdfWithoutSampleContent() throws Exception {
        Path directory = Files.createDirectory(Path.of("gradle-build-holiday-pdf-" + UUID.randomUUID()));
        Path file = directory.resolve("letter.pdf");
        try {
            HolidayLetterDraft customized = new HolidayLetterDraft("Company Holiday {holiday}", "Spring Break",
                    "March 8, 2031", "March 15, 2031", "Custom Company",
                    "Hello {customer_name},\n\nOur office is closed {closed_from} and resumes {resume_date}.\n\n"
                            + "Warm regards,\n{company_name}");
            HolidayLetterService.exportPdf(file, customized, customer("ID-7", "Jordan", "Lee", "Active"), Map.of());
            try (var pdf = Loader.loadPDF(file.toFile())) {
                String text = new PDFTextStripper().getText(pdf);
                for (String expected : List.of("Company Holiday Spring Break", "Dear Jordan Lee,", "March 8, 2031",
                        "March 15, 2031", "Custom Company"))
                    assertTrue("Missing " + expected, text.contains(expected));
                assertFalse(text.contains("RAMIRO"));
                assertFalse(text.contains("12/24/2025"));
            }
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void paginatesLongBodyAndRetainsItsEnding() throws Exception {
        Path directory = Files.createDirectory(Path.of("gradle-build-holiday-pages-" + UUID.randomUUID()));
        Path file = directory.resolve("long-letter.pdf");
        try {
            String body = "BODY-START " + "Pool maintenance and holiday service information. ".repeat(280)
                    + " BODY-END";
            HolidayLetterDraft longDraft = new HolidayLetterDraft("Holiday Update", "Holiday", "", "",
                    "Pool Co.", body);
            HolidayLetterService.exportPdf(file, longDraft, customer("C9", "Taylor", "Morgan", "Active"), Map.of());
            try (var pdf = Loader.loadPDF(file.toFile())) {
                assertTrue("Long text should flow to multiple pages", pdf.getNumberOfPages() > 1);
                String text = new PDFTextStripper().getText(pdf);
                assertTrue(text.contains("BODY-START"));
                assertTrue(text.contains("BODY-END"));
            }
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void batchFiltersInactiveCustomersAndCreatesUniqueSafeNames() throws Exception {
        Path parent = Files.createDirectory(Path.of("gradle-build-holiday-batch-" + UUID.randomUUID()));
        try {
            Customer first = customer("../unsafe-id", "Same", "Name", "Active");
            Customer duplicate = customer("../unsafe-id", "Same", "Name", "Active");
            Customer inactive = customer("ID-3", "Inactive", "Customer", "Inactive");
            List<Customer> all = new ArrayList<>(List.of(first, duplicate, inactive));
            assertEquals(List.of(first, duplicate), HolidayLetterService.activeCustomers(all));

            HolidayLetterService.BatchResult result = HolidayLetterService.generateBatch(parent, draft(), all, Map.of());
            assertEquals(2, result.getSaved());
            assertEquals(2, result.getTotal());
            assertTrue(result.getErrors().isEmpty());
            List<Path> files;
            try (var stream = Files.list(result.getDirectory())) {
                files = stream.toList();
            }
            assertEquals(2, files.size());
            assertEquals(2, files.stream().map(path -> path.getFileName().toString()).distinct().count());
            assertTrue(files.stream().allMatch(path -> !path.getFileName().toString().contains("..")));
            assertTrue(files.stream().allMatch(path -> path.getFileName().toString().length() <= 124));
        } finally {
            try (var walk = Files.walk(parent)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                    try { Files.deleteIfExists(path); } catch (Exception ignored) { }
                });
            }
        }
    }
}
