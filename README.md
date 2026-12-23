# Action Summary

A zero-backend, privacy-first Android app (`com.actionsummary.app`, **v2.2.0**) that turns noisy WhatsApp chats, groups, and channels into one clean **6:00 AM digest** using your own **Google AI Studio (Gemini)** API key.

> Important asks, tasks, deadlines, links, and announcement flyers often get buried under hundreds of casual replies. **Action Summary** captures them locally, filters noise before spending tokens, grounds every link/contact against the original message, and surfaces actionable cards each morning.

---

## Key Features (v2.2.0)

- **Chats, Groups & WhatsApp Channels:** Captures native WhatsApp and WhatsApp Business notifications (preserving full Channel post headlines like `"Hiring: ..."` via a non-destructive Room v2 migration).
- **Opt-In Privacy or "Track All":** Fresh installs track **zero** chats by default (metadata only until enabled). Toggle individual chats/groups/channels or flip **Track all WhatsApp notifications** ON and exclude private chats.
- **Prompt-Compiled Smart Filtering:** Define plain-English criteria under **What to look for**. Saving a prompt runs one small Gemini call to generate local filter keywords and anti-pattern guardrails—dropping greetings, emojis, and filler on-device before calling the LLM.
- **Strict Grounding & Cut-Off Safety Net:** Gemini returns structured JSON referencing `sourceMessageIds` across generic categories (`request`, `task`, `opportunity`, `deadline`, `info`, `other`). Every URL, email, and phone number is verified against the raw message text to block hallucinations and prompt-injected links. Truncated posts still surface as **`POSSIBLE • CUT OFF`** cards with an **Open WhatsApp** shortcut.
- **Offline Image Poster OCR:** Reads text from announcement flyers locally using bundled **Google ML Kit** (`16.0.1`) via folder-scoped **SAF** access (no broad `READ_MEDIA_IMAGES` permission), timestamp-correlated to tracked photo alerts (`[-10s, +5m]`). **No image leaves the phone**, and ML Kit telemetry uploaders are stripped.
- **iPhone / SIM-less Tablet Support:** Works with **official WhatsApp Companion Mode** (recommended) **and** opt-in **WhatsApp Web browser push** (Chrome, Edge, Samsung Internet, Brave, Firefox) with strict `https://web.whatsapp.com` origin verification and a redacted 2-minute live **Web Diagnostics** screen.
- **Everyday Polish:** `Run Digest Now`, bookmark & mark done, per-card **delete** + **`Clear Done`**, **View original** sheet, in-app **API key setup guide** with official docs links, and collapsible **Limitations & Companion Mode** guides.

---

## Privacy & Security

- **Zero backend / \$0 hosting:** Runs entirely on-device using each user's own API key (default `gemini-3.5-flash-lite`, editable in Settings).
- **Encrypted at rest:** API key encrypted with **Android Keystore (AES-256-GCM)** in DataStore; Android cloud backups disabled (`allowBackup="false"`).
- **Single-host network lock:** Hard OkHttp interceptor allows only `https://generativelanguage.googleapis.com:443` with redirects disabled, backed by `network_security_config.xml` (no cleartext, system CAs only).
- **Zero trackers or risky permissions:** No `AccessibilityService`, no SMS permissions, no `WebView`, no `READ_MEDIA_IMAGES`, no `QUERY_ALL_PACKAGES`, no analytics SDKs. ML Kit `datatransport` telemetry is removed in the manifest.
- **Banking/UPI friendly isolation:** Native listener immediately drops notifications from every app except WhatsApp / WhatsApp Business; browser capture (off by default) rejects every origin except `https://web.whatsapp.com`.

---

## Tech Stack

- **Kotlin** + **Jetpack Compose** (Material 3, light & dark themes)
- **Room (SQLite)** with explicit non-destructive migrations (`MIGRATION_1_2`)
- **WorkManager** + **AlarmManager** + **BootReceiver** (daily 6:00 AM digest + offline retry)
- **OkHttp 4.12.1** + **kotlinx.serialization** (strict `responseJsonSchema`)
- **Google ML Kit Text Recognition** (bundled, offline) + **AndroidX DocumentFile (SAF)**
- **DataStore Preferences** + **Android Keystore (AES-GCM)**
- **GitHub Actions** (Node 24, JDK 17, Gradle 8.14.9, AGP 8.13.2) + **Dependabot**

---

## How to Use

### 1. Download & Install the APK
1. Open the repository's **Actions** tab → click the latest green **Build Action Summary APK** run.
   *(Or grab the APK from the **Releases** page if published.)*
2. Under **Artifacts**, click **`ActionSummary-apk`** (or **`ActionSummary-release-apk`**) to download the `.zip` file.
3. Unzip it to get **`ActionSummary-v2.2.0.apk`**, transfer it to your Android phone/tablet, and tap to install.
   - Allow **"Install unknown apps"** if prompted.
   - *Samsung:* Temporarily turn OFF *Settings → Security and privacy → Auto Blocker* if sideloading is blocked.
   - *Play Protect:* Because this is a sideloaded app with Notification Access, Play Protect may block it. If no *"Install anyway"* button appears, temporarily pause *"Scan apps with Play Protect"* (Play Store → Profile → Play Protect → ⚙️), install, and **turn Play Protect (and Auto Blocker) right back ON immediately**.

### 2. Complete the 4-Step Setup Checklist
1. **Notification Access:** Toggle ON **Action Summary**.
   - *Android 13+ tip:* If it shows **"Restricted setting"**, tap **Open App Info → ⋮ (top-right) → Allow restricted settings**, then come back and enable Notification Access.
2. **Morning Digest Alerts:** Tap **Allow** so the daily 6:00 AM alert can fire.
3. **Unrestricted Battery:** Tap **Disable Limit** so Samsung/Xiaomi/OnePlus/Vivo phones don't kill capture overnight.
4. **Google AI Studio API Key:** Tap **Get API Key** inside the app (or visit [aistudio.google.com/apikey](https://aistudio.google.com/apikey)), create a free key, paste it in, and tap **Test Key**.

### 3. Pick What to Track & Customize Your Prompt
1. Open the **Groups** tab — nothing is tracked by default. Toggle ON specific chats, groups, or WhatsApp Channels (or flip **Track all WhatsApp notifications** ON and switch off any private/bank chats).
   - *Tip:* Newly followed WhatsApp Channels are often muted by default—turn ON notifications inside the Channel in WhatsApp to capture its posts.
2. Open **Settings → What to look for**, pick a starter preset (`Jobs & Internships`, `Requests & Tasks`, `Events & Deadlines`) or write your own plain-English prompt, and tap **Save Prompt**. Smart filter keywords and guardrails are generated automatically.

### 4. Read Your Digest
- Tap **Run Digest Now** on the **Digest** tab to test immediately, or wait for your scheduled morning notification (default **6:00 AM**, editable in **Settings**).
- Tap any link/phone/email chip, use **View original** to read the full captured message, mark items **Done**, **Bookmark**, or **Delete / Clear Done** to keep the list tidy.

### Optional Setup
- **Offline Image Poster OCR:** In **Settings → Scan Image Posters**, pick `Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images` and turn ON **Photo auto-download** inside WhatsApp (*Settings → Storage and data → Media auto-download → Photos*).
- **iPhone / SIM-less Android Tablet:** Install official WhatsApp on the tablet and tap **Link as companion device** (recommended), or enable **Settings → WhatsApp Web & Diagnostics** for Chrome browser push notifications.

---

## Building the APK

### Option A: GitHub Actions (recommended, no local SDK needed)
1. Fork or clone this repository and push to `main`.
2. Open **Actions → Build Action Summary APK** — runs unit tests and uploads **`ActionSummary-apk`** (`ActionSummary-v2.2.0.apk`).
3. To build a **signed release APK** for in-place updates, generate a keystore locally:
   ```powershell
   keytool -genkey -v -keystore action-summary-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias actionsummary
   ```
   Base64-encode it:
   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("action-summary-release.jks")) | Set-Clipboard
   ```
   Add these 4 repository secrets under **Settings → Secrets and variables → Actions**:
   - `KEYSTORE_BASE64`
   - `KEYSTORE_PASSWORD`
   - `KEY_ALIAS` (`actionsummary`)
   - `KEY_PASSWORD`

   Re-run the workflow to download **`ActionSummary-release-apk`**.

### Option B: Local Android Studio
1. Install **Android Studio** (with Android SDK 35 + JDK 17).
2. Open the cloned repository folder in Android Studio and let Gradle sync.
3. Run on a USB-connected Android device or emulator, or build via **Build → Generate Signed App Bundle / APK**.

---

## Friend Setup

Share [FRIEND_SETUP_GUIDE.md](FRIEND_SETUP_GUIDE.md) alongside the APK for 2-minute onboarding (Android 13+ *Allow restricted settings*, Play Protect note, free Google AI Studio key setup, and enabling WhatsApp Photo auto-download for offline OCR).

## License

MIT — see [LICENSE](LICENSE).
