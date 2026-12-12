// Run with the existing monthly-pdf-fixture-server.mjs and an integrated Playwright page.
// Import this file's source into the browser tool, then call runHolidayLetterBrowserTests(page).
async function runHolidayLetterBrowserTests(page) {
  function check(condition, message) { if (!condition) throw new Error(message); }
  await page.evaluate(() => {
    localStorage.clear();
    localStorage.setItem("cm.token", "boss");
    localStorage.setItem("cm.account", JSON.stringify({ role: "COMPANY", username: "boss", companyId: 1, companyName: "Synthetic Pools" }));
  });
  await page.reload();
  await page.getByRole("button", { name: "Holiday Letter", exact: true }).click();
  await page.getByLabel("Letter title", { exact: true }).waitFor();
  await page.getByRole("button", { name: "Preview letter", exact: true }).click();
  await page.getByText("Please enter closed from or remove its placeholder.", { exact: true }).waitFor();
  await page.getByLabel("Holiday", { exact: true }).fill("Thanksgiving");
  await page.getByLabel("Office closed from").fill("November 26, 2026");
  await page.getByLabel("Service resumes on").fill("November 30, 2026");
  await page.getByRole("button", { name: "Save draft", exact: true }).click();
  await page.getByText("Holiday letter draft saved for this company.", { exact: true }).waitFor();
  await page.getByRole("button", { name: "Customers", exact: true }).click();
  await page.getByRole("button", { name: "Holiday Letter", exact: true }).click();
  await page.getByLabel("Holiday", { exact: true }).waitFor();
  check(await page.getByLabel("Holiday", { exact: true }).inputValue() === "Thanksgiving", "Saved draft did not reload");
  await page.getByRole("button", { name: "Preview letter", exact: true }).click();
  await page.getByRole("link", { name: "Download preview PDF" }).waitFor();
  check((await page.locator("#hl_preview_area").innerText()).includes("Dear Alice Example,"), "Preview must personalize the customer name");
  check((await page.locator("#hl_preview_area").innerText()).includes("Thanksgiving"), "Preview must use the edited holiday");
  await page.evaluate(() => {
    globalThis.holidayFiles = [];
    window.showDirectoryPicker = async () => ({
      name: "Chosen test folder",
      getDirectoryHandle: async name => ({
        name, getFileHandle: async filename => ({
          createWritable: async () => ({
            write: async blob => globalThis.holidayFiles.push({ folder: name, filename, bytes: blob.size,
              signature: new TextDecoder().decode(new Uint8Array(await blob.arrayBuffer()).slice(0, 5)) }),
            close: async () => {}, abort: async () => {}
          })
        })
      })
    });
  });
  await page.getByRole("button", { name: "Generate letters for all active customers", exact: true }).click();
  await page.getByText(/^Saved 2 of 2 letters in Chosen test folder/).waitFor();
  const files = await page.evaluate(() => globalThis.holidayFiles);
  check(files.length === 2, "Generate must exclude the inactive customer");
  check(files.every(file => file.signature === "%PDF-" && file.bytes > 1000), "Generated files must be actual PDFs");
  check(files.some(file => file.filename.includes("Alice")) && files.some(file => file.filename.includes("Bob")), "Each active customer needs their own named PDF");
  check(files.every(file => file.folder.startsWith("Holiday_Letters_")), "Files must be placed in a new holiday batch folder");
  const log = await page.evaluate(() => fetch("/__log").then(response => response.json()));
  check(!log.some(line => /statements\/monthly|POST .*customers/.test(line)), "Holiday letters must not bill or mutate customers");
  await page.evaluate(() => { window.showDirectoryPicker = undefined; go("holiday"); });
  await page.getByRole("button", { name: "Generate letters for all active customers", exact: true }).waitFor();
  check(await page.getByRole("button", { name: "Choose folder", exact: true }).isDisabled(), "Unsupported folder APIs need an explicit fallback");
  await page.getByRole("button", { name: "Generate letters for all active customers", exact: true }).click();
  await page.getByText(/^Generated 2 of 2 letters and requested separate downloads/).waitFor();
  check(await page.locator("#hl_files a").count() === 2, "Fallback must retain a separate download link per active customer");
  await page.evaluate(() => {
    localStorage.setItem("cm.account", JSON.stringify({ role: "EMPLOYEE", username: "employee", companyId: 1, permissions: { canViewCustomers: true } }));
  });
  await page.reload();
  check(await page.getByRole("button", { name: "Holiday Letter", exact: true }).count() === 0, "Employee must not see the manager-only screen");
  await page.evaluate(() => go("holiday"));
  await page.getByText("Holiday Letter is available to company managers only.", { exact: true }).waitFor();
  return { passed: ["validation", "draft persistence", "personalized preview", "active-only folder batch", "download fallback", "no billing", "manager-only access"], files };
}
