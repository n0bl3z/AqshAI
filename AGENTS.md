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

## Module ownership — round 2 (redesign + in-app camera + AI chat)
| Owner | Files |
|---|---|
| camera + AI-chat worker (Codex) | `ui/camera/**` (implement CameraActivity), `ai/**`, `data/**` (may ADD queries), `app/src/test/**`, `res/layout/activity_camera.xml`, `res/values/strings_camera.xml`, `res/drawable/camera_*.xml` |
| design/UI worker (Gemini) | `ui/**` except `ui/camera/**`, `input/**`, all other `res/**` (layouts, drawables, font, menu, values, themes), `<activity>` entries in the manifest except CameraActivity |
| coordinator | `core/**`, gradle files, permissions/uses-feature in the manifest, this file |

Data invariants that must survive any UI rewrite: `DraftStore` (draft saved in ReceiptActivity.onPause, restore prompt on app start, cleared on save/Back), `ReceiptFiles.deleteOwned` on receipt delete and abandoned drafts, `configChanges` on activities that run OCR or edit a receipt, `ParsedReceipt.warning` shown to the user, duplicate warning, `ACTION_SEND` handling, `Analyzers.learn` on category change.
DB is version 2 with a real migration: never bump the version without a `Migration`, never use destructive fallback (users have data).

Contracts are the public signatures in `core/Core.kt` (ParsedReceipt, Prefs), `data/Data.kt` (entities, ReceiptDao, AppDatabase, Repo), `ai/Analyzers.kt` (incl. `chat`, `chatSuggestions`), `input/TextExtractor.kt`, `ui/camera/Camera.kt` (`ScanReceipt` result contract).
Never change an existing contract signature silently: announce it to the other worker first.
Money is always `long` minor units. Contract funs are `suspend` and switch to `Dispatchers.IO` themselves; UI calls them from `lifecycleScope`. No Compose (too heavy for weak phones).
