const BLUE = "#235e99", GREY = "#5a5a5a";
const PHOTO = /^data:image\/(png|jpeg);base64,[A-Za-z0-9+/=]+$/;

const pad = value => String(value).padStart(2, "0");
const stamp = iso => {
  const date = new Date(iso);
  return pad(date.getMonth() + 1) + "/" + pad(date.getDate()) + "/" + date.getFullYear() + " " +
    pad(date.getHours() % 12 || 12) + ":" + pad(date.getMinutes()) + (date.getHours() < 12 ? " AM" : " PM");
};
const readings = visit => [["PH", visit.ph, ""], ["CHLO", visit.chlo, ""], ["STB", visit.stb, "Rec. 50-100"],
  ["SALT", visit.salt ?? "-", ""], ["ALK", visit.alk ?? "-", "Rec. 70-120"], ["CAL", visit.cal ?? "-", "Rec. 250-500"]];
const photosOf = visit => (Array.isArray(visit.photos) ? visit.photos : [visit.photo_data]).filter(photo => PHOTO.test(photo || ""));
const fullName = customer => [customer.first_name, customer.last_name].filter(Boolean).join(" ").trim() || "Customer";

function companyLines(settings) {
  return [...String(settings.companyAddress || "").split(/\||\r?\n/), settings.companyPhone]
    .map(line => String(line || "").trim()).filter(Boolean);
}
function customerLines(customer) {
  const region = [customer.state, customer.zip].filter(Boolean).join(" ");
  return [customer.address, [customer.city, region].filter(Boolean).join(", "),
    customer.phone && "Phone: " + customer.phone, customer.service_day && "Service day: " + customer.service_day].filter(Boolean);
}
function logoOf(settings) {
  return String(settings.showLogo) !== "false" && PHOTO.test(settings.logoData || "") ? settings.logoData : "";
}

export function visitReportFilename(customer, visits) {
  const days = visits.map(visit => new Date(visit.visited_at)).sort((a, b) => a - b)
    .map(date => date.getFullYear() + "-" + pad(date.getMonth() + 1) + "-" + pad(date.getDate()));
  const first = days[0], last = days[days.length - 1];
  const name = [customer.last_name, customer.first_name].filter(Boolean).join("_") || "Customer";
  return name.replace(/[<>:"/\\|?*\x00-\x1f]/g, "_") + "_VISIT_REPORT_" + first + (first === last ? "" : "_to_" + last) + ".pdf";
}

export function createVisitPdf(JsPDF, customer, visits, settings = {}, companyName = "") {
  if (!visits.length) throw new Error("Select at least one visit.");
  const doc = new JsPDF({ unit: "pt", format: "letter", compress: true });
  const left = 36, right = 576, bottom = 744;
  let y = 42;
  // The built-in PDF font covers Latin characters only.
  const clean = value => String(value ?? "").normalize("NFC").replace(/[\u2018\u2019]/g, "'").replace(/[\u201c\u201d]/g, '"')
    .replace(/[\u2013\u2014]/g, "-").replace(/\u2026/g, "...").replace(/\t/g, "    ").replace(/\r/g, "").replace(/[^\n\x20-\x7e\xa0-\xff]/gu, "?");
  const text = (value, x, baseline, size, color = "#000000", bold = false, align = "left") => {
    doc.setFont("helvetica", bold ? "bold" : "normal"); doc.setFontSize(size); doc.setTextColor(color);
    doc.text(clean(value), x, baseline, { align });
  };
  const wrap = (value, size, width, bold = false) => {
    doc.setFont("helvetica", bold ? "bold" : "normal"); doc.setFontSize(size);
    return doc.splitTextToSize(clean(value), width);
  };
  const ensure = height => { if (y + height > bottom) { doc.addPage(); y = 42; } };

  let logoBottom = y;
  const logo = logoOf(settings);
  if (logo) {
    try {
      const image = doc.getImageProperties(logo), scale = Math.min(110 / image.width, 75 / image.height);
      doc.addImage(logo, right - image.width * scale, y, image.width * scale, image.height * scale);
      logoBottom += image.height * scale;
    } catch { /* An unavailable optional logo must not prevent the report. */ }
  }
  for (const line of wrap(settings.companyName || companyName, 16, 400, true)) if (line) { text(line, left, y + 12, 16, GREY, true); y += 20; }
  for (const value of companyLines(settings)) for (const line of wrap(value, 10, 400)) { text(line, left, y + 10, 10, GREY); y += 14; }
  y = Math.max(y, logoBottom) + 26;
  text("VISIT REPORT", (left + right) / 2, y, 18, BLUE, true, "center"); y += 18;
  for (const line of wrap(fullName(customer), 12, right - left, true)) { text(line, left, y + 10, 12, "#000000", true); y += 15; }
  for (const value of customerLines(customer)) for (const line of wrap(value, 10, right - left)) { text(line, left, y + 10, 10); y += 15; }
  y += 12;

  for (const visit of visits) {
    const photos = photosOf(visit), notes = String(visit.notes || "").trim();
    ensure(74 + (photos.length ? 60 : 40));
    doc.setFillColor("#e2ecf6"); doc.rect(left, y, right - left, 20, "F");
    text("Visit: " + stamp(visit.visited_at), left + 6, y + 14, 11, BLUE, true); y += 24;
    const cells = readings(visit), cell = (right - left) / cells.length;
    doc.setDrawColor("#c8c8c8"); doc.setLineWidth(0.6);
    cells.forEach(([label, value, hint], i) => {
      const x = left + i * cell;
      doc.rect(x, y, cell, 46);
      text(label, x + 6, y + 12, 9, GREY, true); text(value, x + 6, y + 27, 12, "#000000", true); text(hint, x + 6, y + 40, 8, GREY);
    });
    y += 52;
    if (notes) {
      ensure(30); text("Notes:", left, y + 10, 10, GREY, true); y += 15;
      for (const line of wrap(notes, 10, right - left)) { ensure(14); text(line, left, y + 10, 10); y += 14; }
      y += 4;
    }
    if (photos.length) {
      const gap = 9, box = (right - left - gap * 2) / 3;
      const images = photos.map(data => {
        try {
          const image = doc.getImageProperties(data), scale = Math.min(box / image.width, 220 / image.height);
          return { data, width: image.width * scale, height: image.height * scale };
        } catch { return null; }
      });
      const height = Math.max(16, ...images.map(image => image ? image.height : 0));
      ensure(height + 6);
      images.forEach((image, i) => {
        const x = left + i * (box + gap);
        if (image) doc.addImage(image.data, x, y, image.width, image.height);
        else text("Photo " + (i + 1) + " unavailable", x, y + 12, 9, GREY);
      });
      y += height + 6;
    }
    y += 16;
  }
  const pages = doc.getNumberOfPages();
  for (let page = 1; page <= pages; page++) {
    doc.setPage(page);
    text(wrap(fullName(customer), 9, 400)[0], left, 766, 9, GREY);
    text("Page " + page + " of " + pages, right, 766, 9, GREY, false, "right");
  }
  return doc.output("blob");
}

export function visitReportHtml(customer, visits, settings = {}, companyName = "", esc) {
  if (!visits.length) throw new Error("Select at least one visit.");
  const logo = logoOf(settings);
  return '<style>@page{size:letter;margin:.5in}@media print{body{background:#fff}}#printarea{background:#fff}' +
    '#printarea .vr{font:10pt/1.4 Arial,sans-serif;color:#000;print-color-adjust:exact;-webkit-print-color-adjust:exact}' +
    '#printarea .vr-top{display:flex;justify-content:space-between;gap:20pt;color:' + GREY + '}#printarea .vr-top img{max-width:110pt;max-height:75pt;object-fit:contain}' +
    '#printarea .vr-company{font-size:16pt;font-weight:bold}#printarea .vr h1{font-size:18pt;color:' + BLUE + ';text-align:center;margin:10pt 0}' +
    '#printarea .vr-name{font-size:12pt;font-weight:bold}#printarea .vr-visit{margin-top:14pt}' +
    '#printarea .vr-main{break-inside:avoid;page-break-inside:avoid;break-after:avoid;page-break-after:avoid}' +
    '#printarea .vr h2{font-size:11pt;color:' + BLUE + ';background:#e2ecf6;margin:0 0 4pt;padding:4pt 6pt}' +
    '#printarea .vr table{width:100%;table-layout:fixed;border-collapse:collapse}#printarea .vr td{border:.6pt solid #c8c8c8;padding:4pt 6pt;vertical-align:top}' +
    '#printarea .vr td small{display:block;color:' + GREY + ';font-size:8pt;min-height:10pt}#printarea .vr td b{font-size:12pt}' +
    '#printarea .vr-notes{white-space:pre-wrap;overflow-wrap:anywhere;margin:6pt 0}' +
    '#printarea .vr-photos{display:flex;gap:9pt;margin-top:6pt;break-inside:avoid;page-break-inside:avoid}#printarea .vr-photos img{max-width:calc((100% - 18pt)/3);max-height:220pt;object-fit:contain;align-self:flex-start}' +
    '</style><section class="vr"><div class="vr-top"><div><div class="vr-company">' + esc(settings.companyName || companyName) + '</div>' +
    companyLines(settings).map(esc).join("<br>") + '</div>' + (logo ? '<img alt="Company logo" src="' + esc(logo) + '">' : "") + '</div><h1>VISIT REPORT</h1>' +
    '<div class="vr-name">' + esc(fullName(customer)) + '</div>' + customerLines(customer).map(line => '<div>' + esc(line) + '</div>').join("") +
    visits.map(visit => {
      const photos = photosOf(visit), notes = String(visit.notes || "").trim();
      return '<div class="vr-visit"><div class="vr-main"><h2>Visit: ' + esc(stamp(visit.visited_at)) + '</h2><table><tr>' +
        readings(visit).map(([label, value, hint]) => '<td><small><b style="font-size:9pt">' + esc(label) + '</b></small><b>' + esc(value) + '</b><small>' + esc(hint) + '</small></td>').join("") +
        '</tr></table></div>' + (notes ? '<div class="vr-notes"><b>Notes:</b>\n' + esc(notes) + '</div>' : "") +
        (photos.length ? '<div class="vr-photos">' + photos.map((photo, i) => '<img alt="Visit photo ' + (i + 1) + '" src="' + esc(photo) + '">').join("") + '</div>' : "") + '</div>';
    }).join("") + '</section>';
}
