import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import { jsPDF } from "jspdf";
import { getDocument } from "pdfjs-dist/legacy/build/pdf.mjs";
import { createVisitPdf, visitReportFilename, visitReportHtml } from "../public/visit-report.mjs";

const PNG = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGMwWHABAAKkAaHCU3nCAAAAAElFTkSuQmCC";
const customer = { customer_id: "1", first_name: "Avery", last_name: "Example", address: "123 Synthetic St", city: "Miami", state: "FL", zip: "33165", service_day: "Monday" };
const settings = { companyName: "Synthetic Pools", companyAddress: "1 Test St|Sample City", companyPhone: "555-0100", showLogo: "false" };
const visit = (id, extra = {}) => ({ visit_id: id, visited_at: new Date(2026, 9, id, 9, 5).toISOString(), ph: "7.4", chlo: "3-6", stb: "50", salt: null, alk: 80, cal: null, notes: "Note " + id, photos: [], ...extra });
const esc = value => String(value ?? "").replace(/[&<>"']/g, c => "&#" + c.charCodeAt(0) + ";");

async function read(blob) {
  const task = getDocument({ data: new Uint8Array(await blob.arrayBuffer()), useSystemFonts: true });
  const pdf = await task.promise;
  try {
    const pages = [];
    for (let i = 1; i <= pdf.numPages; i++) {
      const page = await pdf.getPage(i);
      pages.push((await page.getTextContent()).items.map(item => item.str).join(" ").replace(/\s+/g, " "));
    }
    return { pages };
  } finally { await task.destroy(); }
}

test("one visit PDF has company, customer, readings, notes and every photo", async () => {
  // PDF.js merges repeated tiny images, so count the images as they are placed.
  const placed = [];
  class CountingPdf extends jsPDF {
    constructor(options) { super(options); const add = this.addImage; this.addImage = (...args) => { placed.push(args); return add.apply(this, args); }; }
  }
  const { pages } = await read(createVisitPdf(CountingPdf, customer, [visit(5, { photos: [PNG, PNG, PNG], salt: 3080 })], settings));
  assert.equal(pages.length, 1);
  assert.equal(placed.length, 3);
  assert.equal(new Set(placed.map(args => args[1])).size, 3, "photos do not overlap");
  for (const text of ["Synthetic Pools", "Sample City", "VISIT REPORT", "Avery Example", "Miami, FL 33165", "10/05/2026 09:05 AM", "7.4", "3-6", "3080", "80", "Note 5", "Page 1 of 1"])
    assert.ok(pages[0].includes(text), text);
});
test("many visits and long notes paginate without losing any", async () => {
  const visits = Array.from({ length: 28 }, (_, i) => visit(i + 1, i === 3 ? { notes: "BEGIN " + "long note ".repeat(1500) + "END" } : {}));
  const { pages } = await read(createVisitPdf(jsPDF, customer, visits, settings));
  const all = pages.join(" ");
  assert.ok(pages.length > 4);
  assert.equal(all.split("Visit: ").length - 1, 28);
  assert.ok(all.includes("BEGIN") && all.includes("END"));
  assert.ok(pages.at(-1).includes("Page " + pages.length + " of " + pages.length));
});
test("empty selections, missing branding, bad logos and unreadable photos are handled", async () => {
  assert.throws(() => createVisitPdf(jsPDF, customer, []), /at least one/);
  assert.throws(() => visitReportHtml(customer, [], {}, "", esc), /at least one/);
  const { pages } = await read(createVisitPdf(jsPDF, customer, [visit(1, { photos: ["data:image/png;base64,AAAA"] })], { logoData: "data:image/png;base64,AAAA" }, "Fallback Pools"));
  assert.match(pages[0], /Fallback Pools/);
  assert.match(pages[0], /Photo 1 unavailable/);
});
test("filenames cover one day or a range and stay safe", () => {
  assert.equal(visitReportFilename(customer, [visit(5)]), "Example_Avery_VISIT_REPORT_2026-10-05.pdf");
  assert.equal(visitReportFilename(customer, [visit(9), visit(2)]), "Example_Avery_VISIT_REPORT_2026-10-02_to_2026-10-09.pdf");
  assert.ok(!/[\\/]/.test(visitReportFilename({ last_name: "../x" }, [visit(1)])));
});
test("print layout includes selected visits and escapes customer text", () => {
  const html = visitReportHtml({ ...customer, last_name: "<img src=x>" }, [visit(1, { notes: "<script>bad</script>", photos: [PNG, "javascript:bad"] }), visit(2)], settings, "", esc);
  assert.equal(html.split('class="vr-visit"').length - 1, 2);
  assert.ok(!html.includes("<script>") && !html.includes("<img src=x>") && !html.includes("javascript:"));
  assert.equal(html.split('alt="Visit photo').length - 1, 1);
});
test("visit screen has the PDF button at the top right with save and print", () => {
  const page = fs.readFileSync(new URL("../public/index.html", import.meta.url), "utf8");
  assert.match(page, /class="vtop"><h2>[\s\S]{0,120}<\/h2><button class="b" type="button" id="vpdf">Visit PDF/);
  assert.match(page, /\.vtop\{display:flex;[^}]*justify-content:space-between/);
  assert.match(page, /id="v-pdf-save">Save PDF/);
  assert.match(page, /id="v-pdf-print">Print/);
});
