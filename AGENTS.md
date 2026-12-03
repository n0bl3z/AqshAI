# ReceiptAI — Android (Kotlin) receipt scanner with AI budgeting

Package `app.receiptai`, minSdk 21 (must run on very weak/old phones), Kotlin 2.0.21 + XML views + ViewBinding + coroutines, Room via KSP, AGP 8.5.2, Gradle 8.7, JDK 17.
Build: `./gradlew :app:assembleDebug`, unit tests: `./gradlew :app:testDebugUnitTest`.

## Product
1. Add a receipt 3 ways: **camera photo**, **pick/paste image** (gallery + "Share to" from any app), **PDF / text / HTML documents** (e-receipts).
2. Offline OCR: Tesseract (`assets/tessdata/rus+eng`, fast models). QR on fiscal receipts decoded with ZXing (`QR:` lines; RU FNS / KZ OFD `t=YYYYMMDDTHHMM&s=123.45`).
3. AI: **local** (rule parser + keyword dictionary + naive Bayes that learns from user corrections, zero model download, works on any phone)
   or **API** (any OpenAI-compatible endpoint: OpenAI, OpenRouter, Ollama on a home PC; optional vision = send the photo). API failure -> local.
4. AI auto-creates categories, assigns every item; user can fix, the local model learns.
5. Income entries, monthly report per category, budgets per category, AI income split plan and insights. Duplicate receipt warning.

## Module ownership (do not edit the other owner's files)
| Owner | Files |
|---|---|
| data/ai worker (Codex) | `data/**` (implement `Repo`, may ADD entities/queries, bump DB version), `ai/**`, `app/src/test/**` |
| input/UI worker (Gemini) | `input/**`, `ui/**`, `res/layout/**`, `res/menu/**`, `res/drawable/**`, `res/values/strings.xml`, `AndroidManifest.xml` (activities only) |
| coordinator | `core/**`, gradle files, this file |

Contracts are the public signatures in `core/Core.kt` (ParsedReceipt, Prefs), `data/Data.kt` (entities, ReceiptDao, AppDatabase, Repo), `ai/Analyzers.kt`, `input/TextExtractor.kt`.
Never change an existing contract signature silently: announce it to the other worker first.
Money is always `long` minor units. Contract funs are `suspend` and switch to `Dispatchers.IO` themselves; UI calls them from `lifecycleScope`. No Compose (too heavy for weak phones).
