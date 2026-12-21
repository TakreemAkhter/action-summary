# Action Summary

Android app (`com.actionsummary.app`) that captures notifications from **opt-in WhatsApp groups/chats**, keeps long messages intact, analyzes them once a day using each user's own **Google AI Studio (Gemini)** API key, and delivers a morning digest with clickable links, phone numbers, emails, and links back to the original message.

See [WORKLOG.md](WORKLOG.md) for all engineering decisions and rejected alternatives, and [FRIEND_SETUP_GUIDE.md](FRIEND_SETUP_GUIDE.md) for the short setup guide to send to friends with the APK.

## Key Features (V1)
- **Zero backend / \$0 hosting**: runs fully on-device, calling Gemini directly with the user's own API key (encrypted with Android Keystore AES-256-GCM).
- **Opt-in privacy by default**: **zero chats are tracked** until you toggle a discovered chat ON in the **Groups** tab. Message text is discarded for disabled chats.
- **Built for long WhatsApp messages**: extracts `MessagingStyle` + `EXTRA_BIG_TEXT` + `EXTRA_TEXT_LINES`, upgrades truncated previews when longer text arrives, flags possible OS truncation, filters casual filler locally, chunks large days (~60k chars per request), and returns `sourceMessageIds` so you can view the full original post.
- **Configurable model & prompt**: defaults to `gemini-3.5-flash-lite` (editable in Settings with preset chips), plus editable search criteria.
- **Reliable 6:00 AM digest**: `AlarmManager` + `WorkManager` + `BootReceiver`, plus **"Run Digest Now"** for instant testing.

---

## Safe Testing Before Sharing

1. **Automated unit tests** (run in GitHub Actions or Android Studio): tests noise filtering, URL/email/phone extraction, truncation detection, hashing, multi-chunk splitting, and Gemini JSON parsing.
2. **Test on your own phone first with the Debug APK** (`com.actionsummary.app.debug` — can sit side-by-side with release builds):
   - Create a private **2-person WhatsApp test group** (e.g., `"AS Test"`) so you don't expose real friend chats while testing.
   - Open **Action Summary** → finish the checklist → paste your Google AI Studio key → tap **Test Key**.
   - Send a short message in `"AS Test"` so the group appears in **Groups** (it will start **OFF**). Confirm nothing appears in **Messages** yet!
   - Toggle `"AS Test"` **ON**.
   - Send:
     - 3–4 noise messages (`ok`, `thanks`, `cfbr`, emoji)
     - 1 **long** fake job post with a URL, email, and phone number
   - Open **Messages** → verify the long message was captured cleanly (and check if WhatsApp truncated it).
   - Go to **Digest** → tap **Run Digest Now** → verify the card shows exact links/phone/email, **"View original"** opens the full post, and noise messages were ignored.
   - Optionally set **Daily Digest Time** to 2 minutes from now to verify the background notification fires cleanly with the app closed.
3. **Only after that passes**, build the signed **Release APK** and share it with friends.

---

## Building the APK

### Option A: GitHub Actions (no Android Studio needed!)
1. Create a **private** GitHub repo and push this folder (`git init`, `git add .`, `git commit`, `git remote add origin ...`, `git push -u origin main`).
2. **Never share your GitHub PAT in chat.** Authenticate normally via GitHub Desktop or `git` credential manager.
3. Go to **Actions → Build Action Summary APK** — it runs unit tests and produces `action-summary-debug-apk` automatically!
4. To build a **signed Release APK** for friends:
   - Generate a keystore once on your PC (keep it backed up forever!):
     ```powershell
     keytool -genkey -v -keystore action-summary-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias actionsummary
     ```
   - Base64-encode it on PowerShell:
     ```powershell
     [Convert]::ToBase64String([IO.File]::ReadAllBytes("action-summary-release.jks")) | Set-Clipboard
     ```
   - In GitHub repo → **Settings → Secrets and variables → Actions**, add:
     - `KEYSTORE_BASE64` (pasted base64 string)
     - `KEYSTORE_PASSWORD`
     - `KEY_ALIAS` (`actionsummary`)
     - `KEY_PASSWORD`
   - Re-run the workflow and download `action-summary-release-apk` → `app-release.apk`.

### Option B: Local Android Studio
1. Install **Android Studio** (includes Android SDK + emulator + USB debugging).
2. Open `e:\antigravity_project1\action summary` in Android Studio and let Gradle sync.
3. Connect your Android phone with USB Debugging (or start an emulator) and press **Run**.
4. To build a signed release APK locally: **Build → Generate Signed App Bundle / APK → APK**.
