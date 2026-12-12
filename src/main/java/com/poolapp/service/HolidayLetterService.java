package com.poolapp.service;

import com.poolapp.model.Customer;
import com.poolapp.model.HolidayLetterDraft;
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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class HolidayLetterService {
    private static final Set<String> TOKENS = Set.of(
            "holiday", "closed_from", "resume_date", "company_name", "customer_name");
    private static final Pattern TOKEN_PATTERN = Pattern.compile("\\{([^{}]*)}");
    private static final DateTimeFormatter BATCH_TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final Color GREY = new Color(105, 105, 105);

    private HolidayLetterService() { }

    public static void validateForSave(HolidayLetterDraft draft) {
        validateLengthsAndTokens(draft);
    }

    public static void validateForOutput(HolidayLetterDraft draft) {
        validateLengthsAndTokens(draft);
        List<String> missing = new ArrayList<>();
        if (draft.getTitle().isBlank()) missing.add("title");
        if (draft.getHoliday().isBlank()) missing.add("holiday");
        if (draft.getCompanyName().isBlank()) missing.add("company_name");
        if (draft.getBody().isBlank()) missing.add("body");
        if (missing.contains("title") || missing.contains("body")) {
            throw new IllegalArgumentException("Required fields: " + String.join(", ", missing) + ".");
        }

        String template = draft.getTitle() + "\n" + draft.getBody();
        if (template.contains("{closed_from}") && draft.getClosedFrom().isBlank()) {
            missing.add("closed_from");
        }
        if (template.contains("{resume_date}") && draft.getResumeDate().isBlank()) {
            missing.add("resume_date");
        }
        if (missing.size() > 0) throw new IllegalArgumentException("Required fields: " + String.join(", ", missing) + ".");

    }

    private static void validateLengthsAndTokens(HolidayLetterDraft draft) {
        requireLimit("title", draft.getTitle(), 200);
        requireLimit("holiday", draft.getHoliday(), 100);
        requireLimit("closed_from", draft.getClosedFrom(), 100);
        requireLimit("resume_date", draft.getResumeDate(), 100);
        requireLimit("company_name", draft.getCompanyName(), 200);
        requireLimit("body", draft.getBody(), 16000);

        List<String> unknown = new ArrayList<>();
        for (String value : List.of(draft.getTitle(), draft.getBody())) {
            Matcher matcher = TOKEN_PATTERN.matcher(value);
            StringBuffer remainder = new StringBuffer();
            while (matcher.find()) {
                String token = matcher.group(1);
                if (!TOKENS.contains(token)) unknown.add("{" + token + "}");
                matcher.appendReplacement(remainder, "");
            }
            matcher.appendTail(remainder);
            if (remainder.indexOf("{") >= 0 || remainder.indexOf("}") >= 0) unknown.add("malformed brace token");
        }
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException("Unsupported or malformed holiday letter token(s): "
                    + String.join(", ", unknown) + ". Supported tokens: {holiday}, {closed_from}, "
                    + "{resume_date}, {company_name}, {customer_name}.");
        }
    }

    private static void requireLimit(String name, String value, int limit) {
        if (value.length() > limit) throw new IllegalArgumentException(name + " must be " + limit + " characters or fewer.");
    }

    public static String personalizedGreeting(Customer customer) {
        String name = customer == null ? "" : customer.getFullName();
        if (name == null || name.isBlank()) name = "Customer";
        return "Dear " + name.trim() + ",";
    }

    public static String renderTitle(HolidayLetterDraft draft, Customer customer) {
        return replaceTokens(draft.getTitle(), draft, customer);
    }

    public static String renderBody(HolidayLetterDraft draft, Customer customer) {
        return replaceTokens(draft.getBody(), draft, customer);
    }

    public static String renderPreview(HolidayLetterDraft draft, Customer customer) {
        validateForOutput(draft);
        return renderTitle(draft, customer) + "\n\n" + personalizedGreeting(customer)
                + "\n\n" + renderBody(draft, customer);
    }

    private static String replaceTokens(String template, HolidayLetterDraft draft, Customer customer) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("holiday", draft.getHoliday());
        values.put("closed_from", draft.getClosedFrom());
        values.put("resume_date", draft.getResumeDate());
        values.put("company_name", draft.getCompanyName());
        String name = customer == null ? "" : customer.getFullName();
        values.put("customer_name", name == null || name.isBlank() ? "Customer" : name.trim());

        Matcher matcher = TOKEN_PATTERN.matcher(template);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String replacement = values.get(matcher.group(1));
            if (replacement != null) matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    public static List<Customer> activeCustomers(List<Customer> customers) {
        return customers.stream().filter(Customer::isActive).toList();
    }

    public static String filename(Customer customer, Set<String> usedNames) {
        String name = customer.getFullName();
        String safeName = safeFilenamePart(name.isBlank() ? "Customer" : name);
        String safeId = safeFilenamePart(customer.getId());
        if (safeId.length() > 24) safeId = safeId.substring(0, 24);
        String base = safeName + "_" + (safeId.isBlank() ? "customer" : safeId) + "_HOLIDAY_LETTER";
        if (base.length() > 110) base = base.substring(0, 110);
        String candidate = base + ".pdf";
        int suffix = 2;
        while (!usedNames.add(candidate.toLowerCase(java.util.Locale.ROOT))) {
            String tail = "_" + suffix++ + ".pdf";
            candidate = base.substring(0, Math.min(base.length(), 120 - tail.length())) + tail;
        }
        return candidate;
    }

    private static String safeFilenamePart(String value) {
        return (value == null ? "" : value).trim()
                .replaceAll("[<>:\"/\\\\|?*\\p{Cntrl}]", "_")
                .replaceAll("[. ]+$", "")
                .replaceAll("^\\.+", "")
                .replaceAll("\\s+", "_")
                .replaceAll("_+", "_");
    }

    public static Path createBatchDirectory(Path parent) throws IOException {
        Path absoluteParent = parent.toAbsolutePath().normalize();
        String suffix = UUID.randomUUID().toString();
        Path directory = absoluteParent.resolve("Holiday_Letters_"
                + BATCH_TIMESTAMP.format(LocalDateTime.now()) + "_" + suffix);
        return Files.createDirectory(directory);
    }

    public static BatchResult generateBatch(Path parent, HolidayLetterDraft draft, List<Customer> customers,
                                            Map<String, String> pdfSettings) throws IOException {
        validateForOutput(draft);
        List<Customer> active = activeCustomers(customers);
        Path directory = createBatchDirectory(parent);
        Set<String> names = new HashSet<>();
        int saved = 0;
        List<String> errors = new ArrayList<>();
        for (Customer customer : active) {
            String filename = filename(customer, names);
            Path output = directory.resolve(filename);
            try {
                Files.createFile(output);
                exportPdf(output, draft, customer, pdfSettings);
                saved++;
            } catch (IOException | RuntimeException e) {
                errors.add(customer.getFullName() + " (" + customer.getId() + "): "
                        + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
            }
        }
        return new BatchResult(directory, saved, active.size(), errors);
    }

    public static void exportPdf(Path target, HolidayLetterDraft draft, Customer customer,
                                 Map<String, String> pdfSettings) throws IOException {
        validateForOutput(draft);
        String title = renderTitle(draft, customer);
        String greeting = personalizedGreeting(customer);
        String body = renderBody(draft, customer);
        try (PDDocument document = new PDDocument()) {
            LetterLayout layout = new LetterLayout(document, pdfSettings == null ? Map.of() : pdfSettings);
            try {
                layout.firstPage(title);
                layout.paragraph(greeting);
                layout.paragraph(body);
            } finally {
                layout.close();
            }
            document.save(target.toFile());
        }
    }

    public static final class BatchResult {
        private final Path directory;
        private final int saved;
        private final int total;
        private final List<String> errors;

        BatchResult(Path directory, int saved, int total, List<String> errors) {
            this.directory = directory;
            this.saved = saved;
            this.total = total;
            this.errors = List.copyOf(errors);
        }

        public Path getDirectory() { return directory; }
        public int getSaved() { return saved; }
        public int getTotal() { return total; }
        public List<String> getErrors() { return errors; }
    }

    private static final class LetterLayout {
        private final PDDocument document;
        private final Map<String, String> settings;
        private final PDFont regular;
        private final PDFont bold;
        private PDPageContentStream stream;
        private float y;

        LetterLayout(PDDocument document, Map<String, String> settings) throws IOException {
            this.document = document;
            this.settings = settings;
            Path fonts = Path.of(System.getenv().getOrDefault("WINDIR", "C:\\Windows"), "Fonts");
            Path regularPath = fonts.resolve("arial.ttf");
            Path boldPath = fonts.resolve("arialbd.ttf");
            regular = Files.isRegularFile(regularPath) ? PDType0Font.load(document, regularPath.toFile())
                    : new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            bold = Files.isRegularFile(boldPath) ? PDType0Font.load(document, boldPath.toFile())
                    : new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        }

        void firstPage(String title) throws IOException {
            newPage(true);
            drawLogo();
            float titleSize = 17;
            List<String> titleLines = wrap(bold, titleSize, clean(bold, title), 380);
            float baseline = 720;
            for (String line : titleLines) {
                float titleWidth = width(bold, titleSize, line);
                float titleX = (PDRectangle.LETTER.getWidth() - titleWidth) / 2;
                text(bold, titleSize, line, titleX, baseline);
                stream.setStrokingColor(GREY);
                stream.setLineWidth(0.7f);
                stream.moveTo(titleX, baseline - 3);
                stream.lineTo(titleX + titleWidth, baseline - 3);
                stream.stroke();
                baseline -= 21;
            }
            y = baseline - 24;
        }

        void newPage(boolean first) throws IOException {
            close();
            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            stream = new PDPageContentStream(document, page);
            y = first ? 665 : 750;
        }

        void paragraph(String text) throws IOException {
            for (String paragraph : (text == null ? "" : text).replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
                List<String> lines = wrap(regular, 14, paragraph, 532);
                for (String line : lines) {
                    if (y - 19 < 48) newPage(false);
                    text(regular, 14, line, 40, y);
                    y -= 19;
                }
                y -= paragraph.isEmpty() ? 9 : 6;
            }
        }

        void drawLogo() throws IOException {
            PDImageXObject image = null;
            try {
                String data = settings.getOrDefault("logoData", "");
                if (!data.isBlank()) {
                    int comma = data.indexOf(',');
                    byte[] bytes = Base64.getDecoder().decode(comma >= 0 ? data.substring(comma + 1) : data);
                    image = PDImageXObject.createFromByteArray(document, bytes, "company-logo");
                } else {
                    String logoPath = settings.getOrDefault("logoPath", "");
                    if (!logoPath.isBlank() && Files.isRegularFile(Path.of(logoPath))) {
                        image = PDImageXObject.createFromFile(logoPath, document);
                    }
                }
            } catch (IOException | RuntimeException ignored) {
                // A missing or unreadable optional company logo does not block letter generation.
            }
            if (image != null) {
                float scale = Math.min(70f / image.getWidth(), 50f / image.getHeight());
                stream.drawImage(image, 40, PDRectangle.LETTER.getHeight() - 12 - image.getHeight() * scale,
                        image.getWidth() * scale, image.getHeight() * scale);
            }
        }

        List<String> wrap(PDFont font, float size, String value, float maxWidth) throws IOException {
            List<String> lines = new ArrayList<>();
            StringBuilder current = new StringBuilder();
            for (int offset = 0; offset < value.length();) {
                int codePoint = value.codePointAt(offset);
                String next = new String(Character.toChars(codePoint));
                offset += Character.charCount(codePoint);
                if (current.length() > 0 && width(font, size, clean(font, current + next)) > maxWidth) {
                    int space = current.lastIndexOf(" ");
                    if (space > 0) {
                        lines.add(current.substring(0, space));
                        current.delete(0, space + 1);
                    } else {
                        lines.add(current.toString());
                        current.setLength(0);
                    }
                }
                current.append(next);
            }
            lines.add(current.toString());
            return lines;
        }

        String clean(PDFont font, String value) {
            StringBuilder result = new StringBuilder();
            Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFC).codePoints().forEach(codePoint -> {
                if (codePoint == '\t') {
                    result.append("    ");
                    return;
                }
                if (codePoint == '\n' || codePoint == '\r') return;
                String character = new String(Character.toChars(codePoint));
                try {
                    font.encode(character);
                    result.append(character);
                } catch (IOException | IllegalArgumentException e) {
                    result.append('?');
                }
            });
            return result.toString();
        }

        float width(PDFont font, float size, String value) throws IOException {
            return font.getStringWidth(value) * size / 1000;
        }

        void text(PDFont font, float size, String value, float x, float baseline) throws IOException {
            stream.beginText();
            stream.setFont(font, size);
            stream.setNonStrokingColor(GREY);
            stream.newLineAtOffset(x, baseline);
            stream.showText(clean(font, value));
            stream.endText();
        }

        void close() throws IOException {
            if (stream != null) {
                stream.close();
                stream = null;
            }
        }
    }
}
