import test from "node:test";
import assert from "node:assert/strict";
import { jsPDF } from "jspdf";
import { getDocument } from "pdfjs-dist/legacy/build/pdf.mjs";
import { defaultHolidayDraft, validateHolidayDraft, personalizeHoliday, createHolidayPdf, exportHolidayLetters, holidayFilename } from "../public/holiday-letter.mjs";

const customer = { customer_id: "1", first_name: "Avery", last_name: "Example", status: "Active" };
const draft = { ...defaultHolidayDraft("Synthetic Pools"), holiday: "Thanksgiving", closed_from: "November 26, 2026", resume_date: "November 30, 2026" };

async function pagesFrom(blob) {
  const task = getDocument({ data: new Uint8Array(await blob.arrayBuffer()), useSystemFonts: true });
  const pdf = await task.promise;
  try {
    const pages = [];
    for (let i = 1; i <= pdf.numPages; i++) {
      const page = await pdf.getPage(i);
      pages.push((await page.getTextContent()).items.map(item => item.str).join(" ").replace(/\s+/g, " "));
    }
    return pages;
  } finally { await task.destroy(); }
}

test("drafts can be saved incomplete, but generation needs current dates and known placeholders", () => {
  const initial = defaultHolidayDraft("Synthetic Pools");
  assert.equal(validateHolidayDraft(initial, false).closed_from, "");
  assert.throws(() => validateHolidayDraft(initial), /closed from/);
  assert.throws(() => validateHolidayDraft({ ...draft, resume_date: "" }), /resume date/);
  assert.throws(() => validateHolidayDraft({ ...draft, body: "{wrong_name}" }), /Unknown letter placeholder/);
  assert.throws(() => validateHolidayDraft({ ...draft, body: "a".repeat(16001) }), /16000/);
  assert.throws(() => validateHolidayDraft({ ...draft, title: "" }), /title/);
  const custom = validateHolidayDraft({ ...initial, body: "Enjoy {holiday}!" });
  assert.equal(personalizeHoliday(custom, customer).body, "Enjoy Christmas!");
  assert.equal(personalizeHoliday({ ...draft, body: "{customer_name} {company_name}" },
    { ...customer, first_name: "{holiday}" }).body, "{holiday} Example Synthetic Pools");
});

test("actual PDFs personalize each name and holiday, wrap long content and do not use sample name or old dates", async () => {
  const text = (await pagesFrom(createHolidayPdf(jsPDF, customer, draft))).join(" ");
  assert.match(text, /Dear Avery Example,/);
  assert.match(text, /Thanksgiving/);
  assert.match(text, /November 26, 2026/);
  assert.match(text, /November 30, 2026/);
  assert.match(text, /Synthetic Pools/);
  assert.ok(!text.includes("RAMIRO") && !text.includes("2025") && !text.includes("{holiday}"));
  const long = { ...draft, title: "Long title ".repeat(18), body: ("Long text must wrap. ".repeat(500)) + "\n\nLAST PARAGRAPH" };
  const pages = await pagesFrom(createHolidayPdf(jsPDF, customer, long));
  assert.ok(pages.length > 2);
  assert.match(pages.at(-1), /LAST PARAGRAPH/);
  pages.forEach((text, i) => assert.ok(text.includes("Page " + (i + 1) + " of " + pages.length)));
});

test("batch creates one real PDF per active customer without overwrites, reports failures and supports downloads", async () => {
  const oldDocument = globalThis.document, oldWindow = globalThis.window;
  globalThis.window = { jspdf: { jsPDF } };
  globalThis.document = { createElement: () => ({}), head: { appendChild: script => queueMicrotask(() => script.onload()) } };
  try {
    const customers = [customer, { ...customer, first_name: "avery", last_name: "example" },
      { ...customer, customer_id: "inactive", status: "Inactive" }, { ...customer, customer_id: "fail" }, { ...customer, customer_id: "last" }];
    const written = new Map(), progress = [];
    let aborted = 0;
    const folder = { getFileHandle: async filename => ({ createWritable: async () => ({
      write: async blob => { if (filename.includes("_fail")) throw new Error("Synthetic full disk"); written.set(filename, blob); },
      close: async () => {}, abort: async () => { aborted++; }
    }) }) };
    const result = await exportHolidayLetters({ customers, draft, folder, progress: n => progress.push(n) });
    assert.equal(result.saved, 3);
    assert.equal(result.total, 4);
    assert.equal(result.failures.length, 1);
    assert.match(result.failures[0].error, /full disk/);
    assert.equal(aborted, 1);
    assert.deepEqual(progress, [1, 2, 3, 4]);
    assert.equal(new Set([...written.keys()].map(name => name.toLowerCase())).size, 3);
    assert.ok([...written.keys()][1].endsWith("_2.pdf"));
    for (const blob of written.values()) assert.match((await pagesFrom(blob)).join(" "), /Dear [Aa]very Example,|Dear avery example,/);
    const downloads = [];
    const result2 = await exportHolidayLetters({ customers: [customer], draft, folder: null, progress: () => {},
      download: (blob, filename) => downloads.push({ blob, filename }) });
    assert.equal(result2.saved, 1);
    assert.match((await pagesFrom(downloads[0].blob)).join(" "), /Dear Avery Example,/);
    await assert.rejects(exportHolidayLetters({ customers: [customer], draft, progress: () => {}, isCurrent: () => false }), /screen changed/);
    await assert.rejects(exportHolidayLetters({ customers: [{ ...customer, status: "Inactive" }], draft }), /no active customers/);
    const filename = holidayFilename({ ...customer, first_name: "../../bad", last_name: "x".repeat(300), customer_id: "..\\bad:id" });
    assert.ok(!/[<>:"/\\|?*]/.test(filename));
    assert.ok(filename.length < 210);
  } finally { globalThis.document = oldDocument; globalThis.window = oldWindow; }
});
