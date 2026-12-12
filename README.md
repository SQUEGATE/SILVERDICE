# Pool Service Customer Manager

This is a Java desktop app for managing pool service customers.

### Desktop browsing and statement exports

Customer lists show all accessible customers by default across Customers, Statements, Visits and Sales Quote. Type a customer name and press **Enter** to search across every day, even if a day filter was previously selected. Day filters remain optional; employee access restrictions still apply. Customer-details Previous/Next navigation uses the complete accessible customer sequence.

To reorder a route, clear search and choose one service day. Route reordering uses the complete accessible day, never a truncated customer page.

Statement PDF generation, email attachments, and SMS delivery run in the background with duplicate-action protection and visible completion/errors. Save-file dialogs remain on the UI thread. Exports always use the complete statement history, independent of the displayed statement page.

Statement PDFs (desktop and web) show `Balance: $...` directly below the STATEMENT title, using the complete customer statement balance. Negative balances use parentheses, matching the existing Total formatting.

Monthly Statement can automatically generate a separate PDF for every accessible active customer after billing is confirmed. Desktop offers **Apply and save PDFs**, **Apply only**, and **Save PDFs only**; select a destination folder and files go into a new batch subfolder. Web defaults to exporting after billing and offers **Save PDFs only (no billing)** for retries. Compatible browsers use a chosen folder; other browsers request separate downloads and keep individual download links on the monthly screen (allow multiple downloads and check the device's Downloads/Files app). Export failures do not undo billing or trigger another billing request. PDFs contain the complete history and current balance, not just the new monthly charge. Filenames use the original `LAST_FIRST_POOL_STATEMENT.pdf` format without numbered prefixes or customer IDs. Only duplicate filenames within a batch receive a suffix (`_2`, `_3`, etc.) to avoid overwriting; new batch folders protect earlier exports.

Statement Reader can match complete first and last names anywhere in the same transaction record, in either order with intervening words. Ambiguous customer matches stay unselected for review. Incoming Zelle/Zel, date, amount and duplicate checks still apply.

### Expenses (desktop and web)
The Java desktop app and the web app include an Expenses screen that locally extracts text from selectable PDFs, matches saved company-wide keywords that the user has checked to lines, and displays line totals controlled by Include checkboxes without writing statement records. Keyword lists are persisted per company and shared across all devices; employees need **Access Expenses** permission.

### Holiday Letter (desktop and web)

Company managers can open **Holiday Letter**, customize the title, holiday, closure/resume dates, company signature and letter text, and preview a personalized letter. The starting text follows the supplied holiday maintenance letter; its old dates and sample customer name are not reused. Each letter automatically greets the customer by their full name. Available text placeholders are `{customer_name}`, `{holiday}`, `{closed_from}`, `{resume_date}` and `{company_name}`.

Use **Save draft** to keep the company's template across devices (desktop must use cloud mode to share with web). Incomplete drafts can be saved, but preview/generation requires any dates still referenced by placeholders. **Choose folder**, then **Generate**, creates a separate PDF for every accessible active customer across all service days, in a new `Holiday_Letters_...` batch subfolder. Names are sanitized and duplicate filenames are disambiguated; previous batches are not overwritten. Generation does not post charges or change customer records. Completion reports include any failed files, while successful files are kept.

Web folder selection requires a compatible browser (for example desktop Chrome or Edge). Other browsers request separate downloads and keep individual download links on the screen; allow multiple downloads and check the device's Downloads/Files app. Desktop always saves to a chosen folder. The Holiday Letter screen is not available to employee accounts.

## What it includes
- Add and edit customer records
- Store customer data in a local SQLite database file (`customer.db`)
- Search customers by first or last name
- Group customers by service day
- Calculate daily and total revenue by weekday group
- Generate service statements
- Open an email client or SMS app for statements when configured

## How to run
In VS Code, choose **Starter** (when DATABASE is open) or **Comp Manager (Starter)** (when its parent folder is open) in Run and Debug, then press **F5**. The pre-launch task builds the desktop runtime with the Gradle wrapper outside OneDrive; the launch uses an explicit classpath, without relying on Java project-name discovery. The source entry point is [Starter.java](src/main/java/com/poolapp/Starter.java). The launch settings use the installed JDK at `C:\Program Files\Java\jdk-17`.

The workspace sets `java.gradle.buildServer.enabled` to `"off"` to use the Buildship importer: the newer Gradle Build Server importer rejects this project's external build-output location. After changing this setting, run **Java: Clean Java Language Server Workspace** and allow the project to reimport. This does not move build files back into OneDrive.

1. Open the project folder in a terminal.
2. Use the Gradle wrapper:

```bat
gradlew.bat build
gradlew.bat run
```

3. If you do not have the wrapper, use your installed Gradle instead:

```bat
gradle build
gradle run
```

## Configuration
Edit `src/main/resources/config.properties` or create a local `config.properties` in the project root.

To send a customer statement by email with its PDF attached, configure an SMTP mailbox that is authorized to send from the company or employee email saved in the app:
```properties
email.enabled=true
mail.smtp.host=auto
mail.smtp.port=587
mail.smtp.username=your-email@example.com
mail.smtp.password=your-app-password
```

For Gmail, Outlook, Yahoo, iCloud, or Proton Mail, set `mail.smtp.host=auto` and the app detects the host from the sender email. Other domains use the configured fallback host automatically. You still need to replace the username and password with the mailbox email and an app password.

`Send SMS` prepares the statement in the computer's SMS handler. SMS cannot include a PDF attachment unless an MMS/SMS provider and a public PDF link are configured.

To enable SMS support:
```properties
sms.enabled=true
```

## Notes
- The app uses `com.poolapp.Main` as the entry point.
- Customer data is persisted in `customer.db` using SQLite.
- Gradle automatically downloads the SQLite JDBC dependency defined in `build.gradle`.

## Shared Cloud Database Setup
The Cloudflare Worker API and tenant-scoped Turso schema are in `cloudflare/worker`. The desktop app can use the API when `api.base.url` is configured; leaving it empty preserves local SQLite mode. Keep all local `.db` files as backups.

1. Install Node.js LTS, open a terminal in `cloudflare/worker`, run `npm install`, then `npx wrangler login`.
2. Create a short-lived, database-scoped read/write token with `turso db tokens create silverdice-database --expiration 1h`. From the `DATABASE` folder, run `migrate-turso.bat` and paste only the JWT at its masked prompt. The importer validates Turso access before writing, safely upserts master users, companies, employees, customers, statements, record types, and PDF settings, and leaves SQLite files unchanged. Rerunning it is safe.
3. Deploy from `cloudflare/worker` with `npx wrangler deploy`. Copy the deployed Worker URL.
4. Add **Worker secrets** (not only Cloudflare account-level secrets) using `npx wrangler secret put TURSO_AUTH_TOKEN` and `npx wrangler secret put SESSION_SIGNING_SECRET`. Wrangler prompts for each value. Use a random session-signing value with at least 32 random bytes. Never commit either secret.
5. Check `https://<worker-host>/v1/health`; it should return `{"ready":true}`. If it fails, check the Worker secret names and Turso URL/token.
6. On each desktop, create `%USERPROFILE%\.compmanager\config.properties` containing `api.base.url=https://<worker-host>`, then restart Comp Manager. The app will use cloud mode on the next login. Do not switch users until the migration and login checks are successful.

If running the Gradle task manually, enter the token through a masked prompt rather than writing it in a command or config file:
```powershell
$env:TURSO_DATABASE_URL = 'libsql://silverdice-database-squegate.aws-us-east-1.turso.io'
$secureToken = Read-Host 'Turso database token' -AsSecureString
$pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureToken)
try {
	$env:TURSO_AUTH_TOKEN = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
	.\gradlew.bat migrateTurso
} finally {
	[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)
	Remove-Item Env:TURSO_AUTH_TOKEN -ErrorAction SilentlyContinue
	Remove-Item Env:TURSO_DATABASE_URL -ErrorAction SilentlyContinue
}
```
