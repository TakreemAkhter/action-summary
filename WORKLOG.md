# Action Summary — Engineering Worklog

A running log of all actions taken, architectural decisions made, and alternatives rejected while building **Action Summary** (`com.actionsummary.app`).

---

## Project Metadata
- **App Name:** Action Summary
- **Package / Application ID:** `com.actionsummary.app`
- **Target Platform:** Android (`minSdk 26`, `targetSdk 35`, `compileSdk 35`)
- **Distribution:** Signed APK shared directly with friends (no Google Play Store submission)
- **LLM Backend:** User-supplied Google AI Studio (Gemini API) key, default model `gemini-3.5-flash-lite` (editable in Settings)
- **Privacy Default:** Opt-in allowlist (**zero chats/groups tracked by default**; message text is discarded until the user enables a discovered chat)

---

## Decision & Rejection Log

### D1. Frontend Stack: Native Kotlin + Jetpack Compose
- **Decision:** Build natively with Kotlin + Jetpack Compose (Material 3).
- **Alternatives rejected:**
  - *Go (`gomobile` / Fyne / Gio):* Poor mobile UI ecosystem and weak ergonomic access to Android background APIs (`NotificationListenerService`, `AlarmManager`, `WorkManager`).
  - *Flutter / React Native:* Would still require writing the core notification listener, background SQLite writes, and alarm scheduling in Kotlin anyway. Also, iOS prohibits reading other apps' notifications, so cross-platform offers no benefit here.

### D2. Backend Architecture: Zero Backend (On-Device Direct API Call)
- **Decision:** Call the Gemini REST API directly from the Android app using each user's own Google AI Studio API key.
- **Alternatives rejected:**
  - *Custom Go backend server:* Recommended earlier if sharing a single developer API key, but rejected because the user explicitly wants each friend to supply their own Google AI Studio key. Eliminating the server cuts hosting cost and maintenance to zero.
  - *On-device LLM (Gemma/LiteRT/MediaPipe):* Rejected for v1 due to large APK/model downloads, heavy battery/RAM usage, and lower accuracy on messy long WhatsApp messages compared to cloud Flash-Lite.

### D3. Default Model: `gemini-3.5-flash-lite` (Configurable)
- **Decision:** Default to `gemini-3.5-flash-lite` via `v1beta/models/{model}:generateContent`, with an editable model name field in Settings and quick presets (`gemini-3.5-flash-lite`, `gemini-3.1-flash-lite`).
- **Alternatives rejected:**
  - *Hardcoded model ID:* Rejected because Gemini model IDs deprecate or evolve over time; making it editable lets friends switch models without installing a new APK.
  - *Flagship/Pro models:* Rejected for v1 to keep cost minimal (free tier / pennies per month on Flash-Lite is more than enough for structured extraction).

### D4. Dependency Versions: AGP 8.7.3 + Gradle 8.9 + JDK 17 + Kotlin 2.1.0 + Room 2.6.1
- **Decision:** Pin proven JDK-17-compatible versions (`agp = 8.7.3`, `gradle = 8.9`, `kotlin = 2.1.0`, `ksp = 2.1.0-1.0.29`, `room = 2.6.1`).
- **Alternatives rejected:**
  - *AGP 9.x / Room 3.0:* Rejected because the local machine has **JDK 17** installed (AGP 9.x requires newer JDK / introduces built-in Kotlin plugin changes, and Room 3.0 changed package namespaces to `androidx.room3`). AGP 8.7.3 + Room 2.6.1 is rock-solid on both JDK 17 locally and GitHub Actions.
  - *Hilt / Dagger:* Rejected in favor of a simple manual `AppContainer` on `ActionSummaryApp` to avoid unnecessary annotation-processing overhead and complexity for a small-scale app.
  - *Google AI Android SDK:* Rejected in favor of a lightweight `OkHttp` + `kotlinx.serialization` client against the raw `v1beta` REST endpoint so we have full control over `responseJsonSchema`, dynamic model names, timeouts, and clear user-facing error messages.

### D5. Secret Storage: Android Keystore (AES-GCM) + Jetpack DataStore
- **Decision:** Encrypt the user's Gemini API key using a hardware-backed (where available) AES-256-GCM key stored in Android Keystore and persist only the base64 IV+ciphertext in DataStore Preferences.
- **Alternatives rejected:**
  - *Plaintext SharedPreferences / DataStore:* Rejected to avoid leaving API keys readable in plaintext backups or rooted inspection.
  - *`EncryptedSharedPreferences` (`androidx.security:security-crypto`):* Rejected because it is deprecated and adds unnecessary legacy dependencies.

### D6. Opt-In Group Tracking (None Tracked by Default)
- **Decision:** When a WhatsApp notification arrives from an unknown chat/group, store **only** the chat identifier/title, `isGroup` flag, and `lastSeenAt` timestamp with `isTracked = false`. **Do not save or persist message text** until the user toggles that chat ON in the Groups screen.
- **Alternatives rejected:**
  - *Track all groups by default:* Rejected per user requirement for stronger privacy when sharing with friends.

### D7. Long-Message Strategy
- **Decision:**
  - **Capture:** Extract messages in priority order: `NotificationCompat.MessagingStyle` individual message list → `EXTRA_BIG_TEXT` → `EXTRA_TEXT_LINES` → `EXTRA_TEXT`. Normalize and hash `(chatKey, sender, text, timeBucket)` for deduplication; if a new notification has the same prefix and longer text, **upgrade** the stored row instead of discarding it. Flag rows ending in `…` or exceeding typical OS truncation length with `isPossiblyTruncated = true`.
  - **LLM cost control:** Pre-filter trivial filler locally (`ok`, `thanks`, `cfbr`, emojis, media stubs) while keeping long messages or any message containing URLs, emails, phone numbers, or hiring keywords. Chunk by character budget (`~60,000` chars per API call). Return `sourceMessageIds` in structured JSON so the model doesn't waste output tokens repeating entire long posts—and the app links straight back to the full local message in Room.
- **Alternatives rejected:**
  - *Requiring the model to echo original message text in JSON output:* Rejected because output tokens cost 5x–8x more than input tokens and increase hallucination risk for links/phone numbers.
  - *Sending every message immediately on arrival:* Rejected because it burns API calls, drains battery, and breaks batching/deduplication.

### D8. Build & Delivery: Local Android Studio + GitHub Actions CI
- **Decision:** Include both standard Gradle config (for Android Studio local debugging/USB testing) AND `.github/workflows/build-apk.yml` (so GitHub Actions compiles debug/release APKs in the cloud without requiring a local 5–10 GB SDK install).
- **Security Note:** Never paste a GitHub Personal Access Token (PAT) into AI chat. The user should create/push the repo and add optional signing secrets directly inside GitHub repo settings.

### D9. Structured Output Schema Property Name
- **Decision:** Use `responseJsonSchema` (with uppercase type enums `OBJECT`, `ARRAY`, `STRING`, `INTEGER`, `BOOLEAN`) and `responseMimeType: "application/json"` in Gemini `generationConfig`, with a defensive parser that strips accidental markdown code fences if a custom/older model ignores strict mode.
- **Alternatives rejected:**
  - *Free-form markdown parsing:* Rejected because regex-parsing bullet points from an LLM is fragile and drops links/numbers.

---

## Actions Log

### 2026-12-22 — Planning & Environment Check
- Checked workspace `e:\antigravity_project1` (empty).
- Verified toolchain: **Java 17.0.12** installed at `C:\Program Files\Java\jdk-17`; Android Studio, Android SDK, and Gradle are not installed locally.
- Verified current Gemini pricing/model tiers (`gemini-3.5-flash-lite` as cheapest current Flash-Lite tier) and `v1beta` REST structured output format.
- Verified Android dependency compatibility (`AGP 8.7.3`, `Gradle 8.9`, `Kotlin 2.1.0`, `KSP 2.1.0-1.0.29`, `Room 2.6.1`).
- Created v1 plan artifact (`implementation_plan.md`) and received user confirmation with requirements:
  1. Keep this worklog updated.
  2. Support both local Android Studio testing and GitHub Actions APK builds.
  3. Start with **zero chats tracked** by default.
  4. Name the app **Action Summary** (`com.actionsummary.app`).

### 2026-12-22 — Phase 1–6: Complete V1 Implementation
- Initialized `WORKLOG.md`.
- Scaffolded Gradle config (`settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `.gitignore`), `AndroidManifest.xml` (with `allowBackup="false"` and backup exclusion XMLs), and adaptive launcher icons.
- Configured **debug suffix** (`.debug`) so testing builds install side-by-side with release APKs, and dual signing config (`keystore.properties` or CI env vars).
- Implemented Room DB (`ChatFilterEntity`, `RawMessageEntity`, `DigestRunEntity`, `DigestItemEntity`), DAOs, Android Keystore AES-256-GCM helper (`KeystoreCrypto`), and `SettingsStore` (DataStore).
- Implemented `WaNotificationListener` with:
  - Priority extraction (`MessagingStyle` → `EXTRA_BIG_TEXT` → `EXTRA_TEXT_LINES` → `EXTRA_TEXT`).
  - Strict opt-in privacy: unknown chats register metadata only (`isTracked = false`) and message text is NOT saved until enabled.
  - Content + prefix hashing to deduplicate WhatsApp re-posts and **upgrade** stored rows when a longer version arrives.
  - API 26–safe guard around `EXTRA_IS_GROUP_CONVERSATION` (API 28+).
- Implemented `MessageUtils`, `MessagePreprocessor` (local noise filter + 60k-char chunking), `GeminiModels`, and `GeminiClient` (`x-goog-api-key` header instead of URL query param, `responseJsonSchema`, fence-stripping parser, friendly HTTP errors).
- Implemented `DigestRepository` with URL/email/phone grounding against source message text + regex safety net so actionable contact details aren't dropped or hallucinated.
- Implemented `NotificationHelper`, `DigestScheduler` (`AlarmManager` with exact/inexact fallback + `WorkManager` retry), `DigestWorker`, `DigestAlarmReceiver`, `BootReceiver`, `PermissionUtils`, and manual `AppContainer` (`ActionSummaryApp`).
- Built all Material 3 Compose screens: `OnboardingScreen` (with Android 13+ restricted-settings hint), `DigestScreen` (Run Digest Now, filters, clickable links/dialer/email, bookmark/done, original message sheet, truncation warning), `GroupsScreen` (opt-in allowlist), `MessagesScreen` (raw message inspector + token estimate + expand/collapse), and `SettingsScreen` (encrypted API key, editable model & presets, editable criteria, time picker, retention, run error log).
- Removed unused import in `MainActivity.kt`.
- Added unit tests (`MessageUtilsTest`, `MessagePreprocessorTest`, `GeminiClientParseTest`).
- Added `.github/workflows/build-apk.yml` (runs unit tests, builds debug APK, optionally signs release APK when repo secrets are set), `README.md` (with safe testing guide), and `FRIEND_SETUP_GUIDE.md`.

### Known Verification Limit on This Machine
- Because Android SDK / Gradle / Android Studio are not installed locally on this Windows machine, local builds aren't run here; CI via GitHub Actions is the verification gate.

### 2026-12-22 — First Green CI Build & Unit Tests
- GitHub Actions run succeeded after the `setup-android@v4` fix (`platform-tools platforms;android-35 build-tools;35.0.0`): unit tests (`testDebugUnitTest`) passed and `action-summary-debug-apk` was uploaded.
- Next step: install `app-debug.apk` on a personal Android phone and run the safe test checklist (private test group, opt-in privacy check, long-message capture check, `Run Digest Now`, and timed background alarm test).

### 2026-12-22 — Security Vulnerability Scan & Remediation
- **Dependencies patched:**
  - `okhttp`: `4.12.0` → **`4.12.1`** (fixes **CVE-2026-129482** certificate-pinning bypass via trailing-dot hostname and adds compromised intermediate CA mitigation).
  - `gradle`: `8.9` → **`8.14.9`** in both `gradle/wrapper/gradle-wrapper.properties` and `.github/workflows/build-apk.yml` (fixes High/Critical Gradle 8.x advisories including `GHSA-4mf6-7pm2-6wm8` SFTP host key verification bypass and `GHSA-882j-w269-vr32` repository content filter regex flaw).
  - `agp`: `8.7.3` → **`8.13.2`** (latest JDK-17-compatible 8.x patch aligned with Gradle 8.14.9).
  - Added `.github/dependabot.yml` (weekly Gradle & GitHub Actions update checks so future CVEs don't go unnoticed).
- **Known deferred advisories (documented — NOT blindly upgraded to avoid breaking AGP 8.13 / JDK 17 compilation):**
  - `kotlin` **CVE-2026-53914** (unsafe deserialization in KAPT build cache, fixed in Kotlin `2.4.20`): **not exploitable here** because this project uses **KSP** (no KAPT) and no shared/remote build cache. Upgrading to Kotlin `2.4.20` requires R8 `9.1.29` / AGP 9.x.
  - `kotlinx-serialization-json` **CVE-2026-135271** (Low, CVSS 3.7, DoS via deeply nested recursive JSON, fixed in `1.12.0`): requires Kotlin `2.4.x` (would break compiler compatibility on Kotlin `2.1.0`). Mitigated defensively in `GeminiClient.kt` via a 2 MB response size cap, HTTPS-only official Gemini endpoint, and strict `responseJsonSchema`.
  - Transitive `okio` (`3.6.0` via OkHttp `4.12.1`): already past **CVE-2023-3635** (fixed in `3.4.0`).
- **Application & CI code hardening applied:**
  - `AndroidManifest.xml`: added `android:usesCleartextTraffic="false"` (blocks unencrypted HTTP on Android 8.0 / `minSdk 26`).
  - `DigestRepository.kt`: closed a **prompt-injection grounding bypass** — previously, if Gemini returned empty/unmatched `sourceMessageIds`, `actionLinks`/`contacts` passed through unverified; now ungrounded links/contacts return `emptyList()`.
  - `GeminiClient.kt`: validated editable `modelName` against `^[a-zA-Z0-9._-]+$` (prevents URL path/query injection with `x-goog-api-key`), rejected CR/LF in API keys, and capped HTTP response reads at 2 MB.
  - `DigestScreen.kt`: enforced explicit `http`/`https` scheme validation and `Intent.CATEGORY_BROWSABLE` before launching external URLs.
  - `NotificationHelper.kt`: added `NotificationCompat.VISIBILITY_PRIVATE`.
  - `.github/workflows/build-apk.yml`: added explicit minimal `permissions: contents: read` and `persist-credentials: false` on `actions/checkout@v7` (mitigates **CVE-2026-40313** / ArtiPACKED token persistence).

### 2026-12-22 — Single-Host Outbound Network Lock & Banking/UPI Audit
- Audited all Kotlin/XML files under `app/src/main/` for network calls, sockets, WebViews, intents, permissions, and sensitive APIs (`AccessibilityService`, SMS, overlay, device admin, package query): none present.
- Added `app/src/main/res/xml/network_security_config.xml` (referenced from `AndroidManifest.xml`) enforcing HTTPS-only (`cleartextTrafficPermitted="false"`) and trusting **system CAs only**.
- Hardened `GeminiClient.defaultClient()` with `followRedirects(false)`, `followSslRedirects(false)`, and a strict OkHttp interceptor blocking any request where `!url.isHttps || url.host != "generativelanguage.googleapis.com" || url.port != 443`.
- Verified `WaNotificationListener` drops every package except `com.whatsapp` and `com.whatsapp.w4b` immediately before reading notification contents.

### 2026-12-22 — UX & Usability Polish Pass
- Reviewed all screens for real-world usability friction and kept changes minimal and maintainable:
  - `MainActivity.kt`: added subtle 180ms `Crossfade` tab transitions and live bottom-nav `BadgedBox` counters (to-do items on **Digest**, queued messages on **Messages**).
  - `DigestScreen.kt`: added 1-tap contextual setup banners (Notification Access off → Checklist, missing API key → Settings, 0 groups enabled → Groups), filter chip counts (`All (N)`, `To-Do (N)`, `Saved (N)`), friendly 12-hour time display (`6:00 AM`), live tracked group count, and centered empty states.
  - `GroupsScreen.kt`: added search clear (`X`) button, 12-hour timestamps, and *"Tracking ON — waiting for the next new message."* hint for newly enabled groups with 0 saved messages.
  - `SettingsScreen.kt`: added *"Unsaved changes"* indicators for both API/Model and Prompt drafts, 1-tap copy link for `aistudio.google.com/apikey`, 12-hour timestamps, and a confirmed **Clear History** button for digest cards/run logs.

### 2026-12-22 — Moved Project Into GitHub Desktop Repo Folder
- Discovered the newly initialized GitHub Desktop repository at `e:\antigravity_project1\action summary\` (branch `main`, no remote configured yet, containing `.git/` and `.gitattributes`).
- Moved all project files (`.github`, `app`, `gradle`, `.gitignore`, `build.gradle.kts`, `FRIEND_SETUP_GUIDE.md`, `gradle.properties`, `README.md`, `settings.gradle.kts`, `WORKLOG.md`) into `e:\antigravity_project1\action summary\` instead of moving `.git` up, so GitHub Desktop's tracked repository path stays intact.
- Updated `README.md` local Android Studio path accordingly.

### 2026-12-22 — Upgraded GitHub Actions to Node.js 24 Compatible Versions
- Upgraded `.github/workflows/build-apk.yml` actions to eliminate Node.js 20 / `setup-java@v4` deprecation warnings (`actions/checkout@v7`, `actions/setup-java@v6`, `android-actions/setup-android@v4`, `gradle/actions/setup-gradle@v6`, `actions/upload-artifact@v7`).
- Fixed CI failure `Warning: Failed to find package 'tools'` from `android-actions/setup-android@v3` by upgrading to `@v4` and explicitly pinning `packages: "platform-tools platforms;android-35 build-tools;35.0.0"` (Google removed the legacy `tools` package).
- Rejected staying on `@v3`/`@v4` since GitHub Actions runners force Node.js 24 and emit deprecation annotations.
