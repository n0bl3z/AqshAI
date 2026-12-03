# AqshAI (package app.receiptai) — Android (Kotlin) receipt scanner with AI budgeting

Package `app.receiptai`, minSdk 28 (Android 9), compileSdk 37.2, AGP 9.5 with built-in Kotlin 2.4, Gradle 9.9, JDK 17. UI: Jetpack Compose + Material 3 (XML screens are being retired).
Build: `./gradlew :app:assembleDebug`, unit tests: `./gradlew :app:testDebugUnitTest`.

## Product
1. Add a receipt 3 ways: **camera photo**, **pick/paste image** (gallery + "Share to" from any app), **PDF / text / HTML documents** (e-receipts).
2. Offline OCR: Tesseract (`assets/tessdata/rus+eng`, fast models). QR on fiscal receipts decoded with ML Kit barcode scanning (`QR:` lines; RU FNS / KZ OFD `t=YYYYMMDDTHHMM&s=123.45`).
3. AI: **local** (rule parser + keyword dictionary + naive Bayes that learns from user corrections, zero model download, works on any phone)
   or **API** (any OpenAI-compatible endpoint: OpenAI, OpenRouter, Ollama on a home PC; optional vision = send the photo). API failure -> local.
4. AI auto-creates categories, assigns every item; user can fix, the local model learns.
5. Income entries, monthly report per category, budgets per category, AI income split plan and insights. Duplicate receipt warning.

## Module ownership — round 3 (Compose + modern libraries, minSdk 28)
| Owner | Files |
|---|---|
| scan + platform-libs worker (Codex) | `ui/camera/**` (Compose camera, `rememberReceiptScanner`), `input/**` (ML Kit barcode instead of ZXing), `ai/**` (OkHttp + kotlinx.serialization instead of HttpURLConnection/org.json), `data/**`, `app/src/test/**`, camera resources; may delete the ZXing line from `app/build.gradle` |
| Compose UI worker (Gemini) | `ui/**` except `ui/camera/**`, all non-camera `res/**`, `<activity>` entries; may delete the legacy UI lines from `app/build.gradle` (appcompat, material, recyclerview, viewBinding) once nothing uses them |
| coordinator | `core/**`, other gradle changes, permissions, this file |

## Round 4 (month picker, all receipts, quick expense, center "+")
| Owner | Files |
|---|---|
| Codex | `ui/MonthPicker.kt` (`MonthPickerSheet`), `ui/ReceiptsScreen.kt` (`ReceiptsScreen`), tests for any pure logic they add |
| Gemini | every other `ui/**` file and non-camera `res/**`: wiring routes/calls of the two Codex composables, quick expense sheet, centered "+" with Material shape morph |
| coordinator | `core/**`, `data/**`, gradle, manifest, this file |
Contracts: the signatures in `ui/MonthPicker.kt` and `ui/ReceiptsScreen.kt`. A manual expense is a normal receipt: `Repo.saveReceipt(c, ParsedReceipt(merchant, dateMillis, totalCents, currency, rawText = "", items = mutableListOf(Item(name, 1.0, totalCents, category))), Source.MANUAL, null)`; a blank category lets the local categorizer choose.

## Round 5 (smart categories, recurring payments, goals, budgets, reminders, export/backup)
| Owner | Files |
|---|---|
| Codex | `ai/**` (`Analyzers.categorize`, broad category taxonomy, API prompts), `data/Backup.kt`, `work/**` (`Reminders`, daily worker, notifications), `res/drawable/ic_notification.xml`, `app/src/test/**` |
| Gemini | `ui/**` (incl. MonthPicker/ReceiptsScreen only if needed for wiring) and non-camera `res/**` |
| coordinator | `core/**`, `data/Data.kt`, gradle, manifest, this file |
Contracts: `Analyzers.categorize(c, text, isIncome): String`, `Backup.exportCsv/exportJson/importJson`, `Reminders.schedule(c)` / `Reminders.bookDue(c)`, entities `Recurring`, `Goal`, `Income.category`, DAO queries in `data/Data.kt`, Prefs `REMIND_DAILY`, `REMIND_HOUR`, `BUDGET_ALERTS`.

## Round 6 (accounts, bank receipts -> account, AqshAI brand, expressive redesign)
| Owner | Files |
|---|---|
| Codex | `ai/**` (bank + card detection -> `ParsedReceipt.bank/cardLast4`), `data/Backup.kt` (accounts, transfers), `work/**` (recurring on its account), `app/src/test/**` |
| Gemini | `ui/**` and non-camera `res/**` except the launcher icon files |
| coordinator | `core/**`, `data/Data.kt`, gradle, manifest, launcher icon (`mipmap-anydpi/ic_launcher.xml`, `drawable/ic_launcher_*.xml`, `values*/colors_icon.xml`), this file |
Contracts: `ParsedReceipt.bank`, `cardLast4`, `accountId` (0 = default "Общий счёт"); entities `Account`, `Transfer`, `accountId` on `Receipt`/`Income`/`Recurring`; `Repo.accounts`, `Repo.findAccount`, `Repo.deleteAccount`; DB v4 (AutoMigration 3->4). App name AqshAI (applicationId stays `app.receiptai` so installed data survives).

## Material Design skill (mandatory for every agent touching UI)
Before any UI, theme, typography, layout or design-review work read `.agents/skills/material-design-3/SKILL.md` (Claude: skill `material-design-3`, Codex: `$material-design-3`) and the references it routes to — for this app at least `references/android.md`, `references/expressive.md`, `references/design-foundations.md`, `references/component-specs.md`, `references/implementation-compose.md`, `references/components-and-loaders.md`, `references/adaptive-accessibility.md`, `references/anti-patterns.md`. Follow its workflow (Inspect -> Choose -> Implement -> Verify) and its handoff: report resolved libraries, opt-ins, checks run and what stayed unverified. Where an owner brief conflicts with the skill, the owner's brief wins; say so in the report.

Modern-library rule: prefer a maintained library or platform API over hand-written code (java.time, Coil, Vico, OkHttp, kotlinx.serialization, ML Kit, Navigation Compose, ViewModel + StateFlow). Hand-write only glue.

Data invariants that must survive any UI rewrite: `DraftStore` (draft saved in ReceiptActivity.onPause, restore prompt on app start, cleared on save/Back), `ReceiptFiles.deleteOwned` on receipt delete and abandoned drafts, `configChanges` on activities that run OCR or edit a receipt, `ParsedReceipt.warning` shown to the user, duplicate warning, `ACTION_SEND` handling, `Analyzers.learn` on category change.
DB is version 4 (1->2 manual `Migration`, 2->3 and 3->4 Room `AutoMigration` from `app/schemas`): never bump the version without a migration, never use destructive fallback (users have data).

Contracts are the public signatures in `core/Core.kt` (ParsedReceipt, Prefs), `data/Data.kt` (entities, ReceiptDao, AppDatabase, Repo), `ai/Analyzers.kt` (incl. `chat`, `chatSuggestions`), `input/TextExtractor.kt`, `ui/camera/Camera.kt` (`ScanReceipt` result contract).
Never change an existing contract signature silently: announce it to the other worker first.
Money is always `long` minor units. Contract funs are `suspend` and switch to `Dispatchers.IO` themselves; UI calls them from `lifecycleScope`.
