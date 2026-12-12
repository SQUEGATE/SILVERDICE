import { loadStatementExporter } from "./statement-export.mjs";

const limits = { title: 200, holiday: 100, closed_from: 100, resume_date: 100, company_name: 200, body: 16000 };
const tokens = new Set(["customer_name", "holiday", "closed_from", "resume_date", "company_name"]);

export function defaultHolidayDraft(companyName) {
  return {
    title: "Holiday Schedule Pool Maintenance Update",
    holiday: "Christmas",
    closed_from: "",
    resume_date: "",
    company_name: companyName || "",
    body: "As the {holiday} season approaches, we'd like to inform you that our office will be closed from {closed_from}. During this time, the pool will maintain proper water balance to ensure everything remains in excellent condition.\n\n" +
      "Regular service will resume on {resume_date}.\n\n" +
      "If you have any questions, special requests, or concerns, please feel free to contact us - we're always happy to assist.\n\n" +
      "Thank you for your continued support and understanding.\n\n" +
      "Wishing you and your loved ones a joyful and peaceful {holiday}!\n\n" +
      "Warm regards,\nYour Pool Service Company: {company_name}"
  };
}

export function validateHolidayDraft(value, complete = true) {
  if (!value || typeof value !== "object" || Array.isArray(value)) throw new Error("The holiday letter draft is invalid.");
  const draft = {};
  for (const [key, limit] of Object.entries(limits)) {
    if (typeof value[key] !== "string" || value[key].length > limit)
      throw new Error(key + " must be text no longer than " + limit + " characters.");
    draft[key] = value[key].replace(/\r\n?/g, "\n");
  }
  for (const match of (draft.title + "\n" + draft.body).matchAll(/\{([^{}]*)\}/g))
    if (!tokens.has(match[1])) throw new Error("Unknown letter placeholder: " + match[0]);
  if (complete) {
    for (const key of ["title", "holiday", "company_name", "body"])
      if (!draft[key].trim()) throw new Error("Please enter " + key.replace(/_/g, " ") + ".");
    for (const key of ["closed_from", "resume_date"])
      if ((draft.title + draft.body).includes("{" + key + "}") && !draft[key].trim())
        throw new Error("Please enter " + key.replace(/_/g, " ") + " or remove its placeholder.");
  }
  return draft;
}

export function personalizeHoliday(draft, customer) {
  draft = validateHolidayDraft(draft);
  const name = [customer.first_name, customer.last_name].filter(Boolean).join(" ").trim() || "Customer";
  const values = { ...draft, customer_name: name };
  const replace = text => text.replace(/\{([^{}]*)\}/g, (_, key) => values[key]);
  return { title: replace(draft.title), greeting: "Dear " + name + ",", body: replace(draft.body) };
}

export function holidayFilename(customer) {
  const safe = value => String(value || "").normalize("NFKC").replace(/[<>:"/\\|?*\x00-\x1f]/g, "_")
    .replace(/[. ]+$/g, "").trim().slice(0, 60);
  const name = [safe(customer.last_name), safe(customer.first_name)].filter(Boolean).join("_") || "Customer";
  return "Holiday_" + name + "_" + (safe(customer.customer_id) || "customer") + ".pdf";
}

export function createHolidayPdf(JsPDF, customer, draft, settings = {}) {
  const letter = personalizeHoliday(draft, customer);
  const doc = new JsPDF({ unit: "pt", format: "letter", compress: true });
  const width = 612, bottom = 736, margin = 44, textWidth = width - 2 * margin;
  doc.setProperties({ title: letter.title, author: draft.company_name });
  let y = 52;
  function page() { doc.addPage(); y = 52; }
  function paragraph(value, size, centered = false, underline = false) {
    doc.setFont("helvetica", "normal"); doc.setFontSize(size); doc.setTextColor("#666666");
    const lines = doc.splitTextToSize(value, textWidth);
    for (const line of lines) {
      if (y + size > bottom) page();
      doc.text(line, centered ? width / 2 : margin, y, { align: centered ? "center" : "left" });
      if (underline && line) {
        const lineWidth = doc.getTextWidth(line);
        doc.setDrawColor("#666666"); doc.setLineWidth(0.6);
        doc.line((width - lineWidth) / 2, y + 3, (width + lineWidth) / 2, y + 3);
      }
      y += size * 1.4;
    }
    y += 12;
  }
  if (String(settings.showLogo) !== "false" && settings.logoData) {
    if (!/^data:image\/(png|jpeg);base64,/.test(settings.logoData)) throw new Error("The company logo must be a PNG or JPEG image.");
    const image = doc.getImageProperties(settings.logoData);
    const scale = Math.min(95 / image.width, 55 / image.height);
    doc.addImage(settings.logoData, margin, 30, image.width * scale, image.height * scale);
    y = 108;
  }
  paragraph(letter.title, 17, true, true);
  paragraph(letter.greeting, 14);
  for (const part of letter.body.split(/\n\n/)) paragraph(part, 13);
  const pages = doc.getNumberOfPages();
  for (let i = 1; i <= pages; i++) {
    doc.setPage(i); doc.setFontSize(8); doc.setTextColor("#666666");
    doc.text("Page " + i + " of " + pages, width - margin, 766, { align: "right" });
  }
  return doc.output("blob");
}

export async function exportHolidayLetters({ customers, draft, settings, folder, download, progress, isCurrent = () => true }) {
  draft = validateHolidayDraft(draft);
  const active = customers.filter(customer => customer.status !== "Inactive");
  if (!active.length) throw new Error("There are no active customers to generate letters for.");
  const JsPDF = await loadStatementExporter(), failures = [], names = new Set();
  let saved = 0;
  for (const [index, customer] of active.entries()) {
    if (!isCurrent()) throw new Error("Letter generation stopped because the screen changed. Previously saved files remain in the batch folder.");
    const base = holidayFilename(customer).slice(0, -4);
    let filename = base + ".pdf", suffix = 2;
    while (names.has(filename.toLowerCase())) filename = base + "_" + suffix++ + ".pdf";
    names.add(filename.toLowerCase());
    progress(index + 1, active.length, customer);
    try {
      const blob = createHolidayPdf(JsPDF, customer, draft, settings);
      if (folder) {
        const file = await folder.getFileHandle(filename, { create: true });
        const writer = await file.createWritable();
        try { await writer.write(blob); await writer.close(); }
        catch (error) { await writer.abort(); throw error; }
      } else await download(blob, filename);
      saved++;
    } catch (error) {
      failures.push({ customer: String(customer.customer_id), filename, error: error.message });
    }
  }
  return { saved, total: active.length, failures };
}
