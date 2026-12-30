# 1337 Budget

A local-first, open-source personal budgeting, paycheck planning, net worth, and debt payoff app for Android built with Jetpack Compose and Material 3.

## Key Features

- **Calendar, Paycheck Planner & Insights**
  - Monthly calendar view and paycheck-by-paycheck allocation planner.
  - Flexible recurring schedules: one-time items (with optional payback installments), weekly/bi-weekly, monthly (day of month or Nth weekday patterns), and yearly.
  - Auto-split bills across 1–4 paychecks, one-tap delay to a future paycheck, configurable paycheck allocation cap and breathing-room buffer (50%–100%), and surplus allocation ordering (Savings Goals First or Priority Debts First).
- **Accounts, Net Worth & Savings Goals**
  - Track Checking, Cash / Wallet, Savings, Money Market, CD, HSA / FSA, Investment (with holdings), and Retirement accounts.
  - Net worth summary, account-to-account transfers, SQLite WAL-indexed transaction ledger with cleanup/pruning controls for old unmatched synced items, and target-dated savings goals with per-paycheck contribution guidance.
- **Credit Cards, Loans & 0% Special Financing Promos**
  - Accurate interest modeling by category: credit cards (daily compounding), loans and lines of credit (daily simple interest), and mortgages (monthly APR/12).
  - Dedicated 0% promotional financing tracker with expiration countdowns, required monthly and per-paycheck payments, deferred interest estimates, multi-debt payoff strategy calculator, and prioritized debt payoff planning.
- **Optional Direct Bank Sync (SimpleFIN Bridge)**
  - Connect directly from your device to your own SimpleFIN Bridge Setup Token or HTTPS Access URL with no developer servers in between.
  - Credentials are encrypted at rest using Android Keystore AES-256-GCM in a dedicated preferences file excluded from cloud backup and device-to-device transfer.
  - Optional daily background balance refresh and optional posted-transaction auto-matching (pending charges are ignored; both toggles are off by default).
- **Reports, Spreadsheets & Portable Backups**
  - Export 6-tab Excel / Google Sheets (`.xlsx`) workbooks with live formulas, flat `.csv` files, and printable landscape PDF calendar reports.
  - Import from `.xlsx`, Google Sheets, or `.csv`/`.tsv` with row-by-row review before saving.
  - Export and restore `.bak` JSON backups with merge-review or full-replace options.
- **Security, Local Reminders & OLED UI**
  - Local-only WorkManager reminders for upcoming unpaid bills and expiring 0% financing promos.
  - Optional Device App Lock using your existing Android PIN, pattern, or biometric (`KeyguardManager`).
  - Material 3 Jetpack Compose UI with OLED True Black (`#000000`), Light, and System themes (requires Android 10 / API 29+).
- **59-Language Localization & Language Picker**
  - Full 59-language localization across all screens, dialogs, notifications, and spreadsheet/PDF exports, including RTL layout support (Arabic, Hebrew, Persian, Urdu).
  - Searchable in-app Language picker with Android 13+ per-app locale support (`LocaleManager`), backwards-compatible Android 10–12 locale switching, and System Default mode.

## Installation & Automatic Updates (Obtainium)

You can install and keep **1337 Budget** automatically updated using [Obtainium](https://github.com/ImranR98/Obtainium):

- **One-tap Obtainium link:** [Add 1337 Budget to Obtainium](obtainium://add/https://github.com/jorceshaman/1337-budget)
- **Manual Obtainium URL:** `https://github.com/jorceshaman/1337-budget`
- **Direct APK downloads:** [GitHub Releases](https://github.com/jorceshaman/1337-budget/releases)

## Privacy & Offline Architecture

**1337 Budget** is local-first. All budget schedules, accounts, goals, debts, promos, and transaction history are stored on-device in a Room SQLite database. There are no analytics, telemetry, ads, accounts, or developer backend servers.

- **`INTERNET` permission** is used exclusively if you opt in to connect directly to your own SimpleFIN Bridge HTTPS endpoint. Your SimpleFIN Access URL is encrypted via Android Keystore AES-256-GCM and excluded from Android cloud backup and device transfer.
- **`POST_NOTIFICATIONS` permission** is requested only if you enable local bill or 0% promo reminders.

## Building from Source

Requires Android SDK (API 37) and JDK 21+ (Gradle toolchain configured in the project).

```bash
git clone https://github.com/jorceshaman/1337-budget.git
cd 1337-budget
```

- **Linux / macOS:**
  ```bash
  ./gradlew assembleDebug
  ```
- **Windows (PowerShell / CMD):**
  ```powershell
  .\gradlew.bat assembleDebug
  ```

Clean clones build unsigned release APKs out of the box (`./gradlew assembleRelease`). To sign release builds locally, set `KEYSTORE_PROPERTIES_FILE` in your git-ignored `local.properties` (pointing to a properties file containing `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`), or provide `KEYSTORE_PROPERTIES_FILE` / `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` via environment variables.

## License

Copyright © 2026 jorceshaman. Licensed under the GNU General Public License v3.0 (GPL-3.0). See [LICENSE](LICENSE) for the full license text.
