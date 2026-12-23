package com.poolapp.service;

import com.poolapp.model.Customer;
import com.poolapp.model.VisitRecord;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.awt.Color;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** Printable report of one or more saved visits for a single customer. */
public final class VisitReportPdf {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("MM/dd/yyyy hh:mm a")
            .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd")
            .withZone(ZoneId.systemDefault());

    private VisitReportPdf() { }

    public static String filename(Customer customer, List<Instant> visitTimes) {
        Instant first = visitTimes.stream().min(Instant::compareTo).orElseThrow();
        Instant last = visitTimes.stream().max(Instant::compareTo).orElseThrow();
        String from = FILE_DATE.format(first), to = FILE_DATE.format(last);
        return (customer.getLastName() + "_" + customer.getFirstName()).replaceAll("[<>:\"/\\\\|?*\\p{Cntrl}]", "_")
                + "_VISIT_REPORT_" + from + (from.equals(to) ? "" : "_to_" + to) + ".pdf";
    }

    /** Visits are consumed one at a time, so callers can load each visit's photos lazily. */
    public static void export(Path target, Customer customer, Iterable<VisitRecord> visits, Map<String, String> settings)
            throws IOException {
        try (PDDocument document = new PDDocument(IOUtils.createTempFileOnlyStreamCache())) {
            Layout layout = new Layout(document, settings);
            try {
                layout.header(customer);
                int count = 0;
                for (VisitRecord visit : visits) { layout.visit(visit); count++; }
                if (count == 0) throw new IllegalArgumentException("Select at least one visit.");
                layout.close();
                int pages = document.getNumberOfPages();
                for (int i = 0; i < pages; i++) {
                    try (PDPageContentStream cs = new PDPageContentStream(document, document.getPage(i),
                            PDPageContentStream.AppendMode.APPEND, true, true)) {
                        String label = "Page " + (i + 1) + " of " + pages;
                        layout.text(cs, layout.regular, 9, Layout.GREY, layout.fit(customer.getFullName(), 400), Layout.LEFT, 26);
                        layout.text(cs, layout.regular, 9, Layout.GREY, label,
                                Layout.RIGHT - layout.width(layout.regular, 9, label), 26);
                    }
                }
                document.save(target.toFile());
            } finally { layout.close(); }
        }
    }

    private static final class Layout {
        private static final Color GREY = new Color(90, 90, 90);
        private static final Color BLUE = new Color(35, 94, 153);
        private static final Color LINE = new Color(200, 200, 200);
        private static final float LEFT = 36, RIGHT = 576, TOP = 750, BOTTOM = 48;
        private final PDDocument document;
        private final Map<String, String> settings;
        private final PDFont regular;
        private final PDFont bold;
        private PDPageContentStream cs;
        private float y;

        Layout(PDDocument document, Map<String, String> settings) throws IOException {
            this.document = document;
            this.settings = settings;
            regular = font("arial.ttf", Standard14Fonts.FontName.HELVETICA);
            bold = font("arialbd.ttf", Standard14Fonts.FontName.HELVETICA_BOLD);
        }

        private PDFont font(String file, Standard14Fonts.FontName fallback) throws IOException {
            Path path = Path.of(System.getenv().getOrDefault("WINDIR", "C:\\Windows"), "Fonts", file);
            return Files.isRegularFile(path) ? PDType0Font.load(document, path.toFile()) : new PDType1Font(fallback);
        }

        void newPage() throws IOException {
            close();
            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            cs = new PDPageContentStream(document, page);
            y = TOP;
        }

        void ensure(float height) throws IOException { if (y - height < BOTTOM) newPage(); }

        void header(Customer customer) throws IOException {
            newPage();
            float logoBottom = drawLogo();
            for (String line : wrap(bold, 16, settings.getOrDefault("companyName", ""), 400)) {
                if (!line.isBlank()) { text(cs, bold, 16, GREY, line, LEFT, y - 12); y -= 20; }
            }
            String contact = settings.getOrDefault("companyAddress", "").replace("|", "\n") + "\n"
                    + settings.getOrDefault("companyPhone", "");
            for (String line : wrap(regular, 10, contact, 400)) {
                if (!line.isBlank()) { text(cs, regular, 10, GREY, line.strip(), LEFT, y - 10); y -= 14; }
            }
            y = Math.min(y, logoBottom) - 26;
            String title = "VISIT REPORT";
            text(cs, bold, 18, BLUE, title, (LEFT + RIGHT - width(bold, 18, title)) / 2, y);
            y -= 18;
            List<String> details = new ArrayList<>(List.of(customer.getFullName()));
            String region = (value(customer.getState()) + " " + value(customer.getZip())).strip();
            String city = value(customer.getCity());
            details.add(value(customer.getAddress()));
            details.add(city + (city.isEmpty() || region.isEmpty() ? "" : ", ") + region);
            if (!value(customer.getPhone()).isEmpty()) details.add("Phone: " + customer.getPhone());
            if (!value(customer.getServiceDay()).isEmpty()) details.add("Service day: " + customer.getServiceDay());
            boolean name = true;
            for (String detail : details) {
                for (String line : wrap(name ? bold : regular, name ? 12 : 10, detail, RIGHT - LEFT)) {
                    if (!line.isBlank()) { text(cs, name ? bold : regular, name ? 12 : 10, Color.BLACK, line, LEFT, y - 10); y -= 15; }
                }
                name = false;
            }
            y -= 12;
        }

        private float drawLogo() {
            if ("false".equals(settings.get("showLogo"))) return y;
            try {
                PDImageXObject image = null;
                String data = settings.getOrDefault("logoData", "");
                String path = settings.getOrDefault("logoPath", "");
                if (!data.isBlank()) image = image(data);
                else if (!path.isBlank() && Files.isRegularFile(Path.of(path))) image = PDImageXObject.createFromFile(path, document);
                if (image == null) return y;
                float scale = Math.min(110f / image.getWidth(), 75f / image.getHeight());
                float width = image.getWidth() * scale, height = image.getHeight() * scale;
                cs.drawImage(image, RIGHT - width, y - height, width, height);
                return y - height;
            } catch (RuntimeException | IOException ignored) {
                return y; // An unavailable optional logo must not prevent the report.
            }
        }

        private PDImageXObject image(String data) throws IOException {
            return PDImageXObject.createFromByteArray(document,
                    Base64.getDecoder().decode(data.substring(data.indexOf(',') + 1)), "image");
        }

        void visit(VisitRecord visit) throws IOException {
            // Keep the date, readings and the start of whatever follows on one page.
            ensure(24 + 50 + (visit.photos().isEmpty() ? 40 : 60));
            cs.setNonStrokingColor(new Color(226, 236, 246));
            cs.addRect(LEFT, y - 20, RIGHT - LEFT, 20);
            cs.fill();
            text(cs, bold, 11, BLUE, "Visit: " + STAMP.format(visit.visitedAt()), LEFT + 6, y - 14);
            y -= 24;
            String[][] readings = {{"PH", visit.ph(), ""}, {"CHLO", visit.chlo(), ""},
                    {"STB", visit.stb(), "Rec. 50-100"}, {"SALT", optional(visit.salt()), ""},
                    {"ALK", optional(visit.alk()), "Rec. 70-120"}, {"CAL", optional(visit.cal()), "Rec. 250-500"}};
            float cell = (RIGHT - LEFT) / readings.length;
            cs.setStrokingColor(LINE);
            cs.setLineWidth(0.6f);
            for (int i = 0; i < readings.length; i++) {
                float x = LEFT + i * cell;
                cs.addRect(x, y - 46, cell, 46);
                cs.stroke();
                text(cs, bold, 9, GREY, readings[i][0], x + 6, y - 12);
                text(cs, bold, 12, Color.BLACK, readings[i][1], x + 6, y - 27);
                text(cs, regular, 8, GREY, readings[i][2], x + 6, y - 40);
            }
            y -= 52;
            if (!visit.notes().isBlank()) {
                ensure(30);
                text(cs, bold, 10, GREY, "Notes:", LEFT, y - 10);
                y -= 15;
                for (String line : wrap(regular, 10, visit.notes().strip(), RIGHT - LEFT)) {
                    ensure(14);
                    text(cs, regular, 10, Color.BLACK, line, LEFT, y - 10);
                    y -= 14;
                }
                y -= 4;
            }
            if (!visit.photos().isEmpty()) photos(visit.photos());
            y -= 16;
        }

        private void photos(List<String> photos) throws IOException {
            float gap = 9, box = (RIGHT - LEFT - gap * (VisitRecord.MAX_PHOTOS - 1)) / VisitRecord.MAX_PHOTOS;
            List<PDImageXObject> images = new ArrayList<>();
            float rowHeight = 16;
            for (String photo : photos) {
                PDImageXObject image = null;
                try { image = image(photo); }
                catch (RuntimeException | IOException ignored) { /* Shown as unavailable in the report below. */ }
                images.add(image);
                if (image != null) rowHeight = Math.max(rowHeight, image.getHeight() * photoScale(image, box));
            }
            ensure(rowHeight + 6);
            for (int i = 0; i < images.size(); i++) {
                PDImageXObject image = images.get(i);
                float x = LEFT + i * (box + gap);
                if (image == null) { text(cs, regular, 9, GREY, "Photo " + (i + 1) + " unavailable", x, y - 12); continue; }
                float scale = photoScale(image, box);
                float height = image.getHeight() * scale;
                cs.drawImage(image, x, y - height, image.getWidth() * scale, height);
            }
            y -= rowHeight + 6;
        }

        private static float photoScale(PDImageXObject image, float box) {
            return Math.min(box / image.getWidth(), 220f / image.getHeight());
        }

        private static String optional(Integer value) { return value == null ? "-" : String.valueOf(value); }

        private static String value(String text) { return text == null ? "" : text.strip(); }

        String fit(String value, float maxWidth) throws IOException { return wrap(regular, 9, value, maxWidth).get(0); }

        List<String> wrap(PDFont font, float size, String value, float maxWidth) throws IOException {
            List<String> lines = new ArrayList<>();
            for (String paragraph : clean(font, value).replace("\r", "").split("\n", -1)) {
                StringBuilder current = new StringBuilder();
                for (int offset = 0; offset < paragraph.length();) {
                    String next = Character.toString(paragraph.codePointAt(offset));
                    offset += next.length();
                    if (current.length() > 0 && width(font, size, current + next) > maxWidth) {
                        int space = current.lastIndexOf(" ");
                        if (space > 0) {
                            lines.add(current.substring(0, space));
                            current.delete(0, space + 1);
                        } else { lines.add(current.toString()); current.setLength(0); }
                    }
                    current.append(next);
                }
                lines.add(current.toString());
            }
            return lines;
        }

        private static String clean(PDFont font, String value) {
            StringBuilder text = new StringBuilder();
            Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFC).codePoints().forEach(cp -> {
                if (cp == '\n' || cp == '\r') { text.append((char) cp); return; }
                if (cp == '\t') { text.append("    "); return; }
                String ch = Character.toString(cp);
                try { font.encode(ch); text.append(ch); }
                catch (IOException | IllegalArgumentException e) { text.append('?'); }
            });
            return text.toString();
        }

        float width(PDFont font, float size, String value) throws IOException {
            return font.getStringWidth(value) * size / 1000;
        }

        void text(PDPageContentStream stream, PDFont font, float size, Color color, String value, float x, float y)
                throws IOException {
            stream.beginText();
            stream.setFont(font, size);
            stream.setNonStrokingColor(color);
            stream.newLineAtOffset(x, y);
            stream.showText(clean(font, value));
            stream.endText();
        }

        void close() throws IOException { if (cs != null) { cs.close(); cs = null; } }
    }
}
