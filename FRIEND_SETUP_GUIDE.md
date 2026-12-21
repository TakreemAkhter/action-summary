# Action Summary — 2-Minute Setup Guide (for Friends)

Send these steps along with `app-release.apk`:

1. **Install the APK**
   - Download and tap `app-release.apk`.
   - If Android asks, enable **"Install unknown apps"** for WhatsApp / Files / Chrome.

2. **Complete the 4-step checklist inside the app**
   - **Step 1 — Notification Access:** Tap *Open Settings* → turn ON **Action Summary**.
     - *Android 13+ tip:* If it says **"Restricted setting"**, tap **Open App Info → ⋮ (top-right corner) → Allow restricted settings**, then go back and enable Notification Access.
   - **Step 2 — Morning Digest Alerts:** Tap *Allow* so you get the 6:00 AM summary notification.
   - **Step 3 — Unrestricted Battery:** Tap *Disable Limit* (important on Samsung, Xiaomi, OnePlus, Oppo, Vivo so the phone doesn't pause the listener overnight).
   - **Step 4 — Google AI Studio API Key:**
     - Visit https://aistudio.google.com/apikey in your browser and sign in with Google.
     - Tap **Create API key** and copy it.
     - Paste it into **Action Summary**, leave the model as `gemini-3.5-flash-lite` (cheapest / free tier), and tap **Test Key**.

3. **Pick which WhatsApp groups to track**
   - Open the **Groups** tab.
   - **Nothing is tracked by default.** As messages arrive, group names show up as *Discovered (OFF)*—toggle ON **only** the groups you want summarized (e.g. job/internship groups).

4. **Test it anytime**
   - Wait for a few messages in a tracked group, then tap **Run Digest Now** on the **Digest** tab.
   - After that, Action Summary will automatically summarize every morning at **6:00 AM** (changeable in **Settings**).

> **Note:** Muted WhatsApp chats with notifications completely turned off won't appear because Android only exposes active notifications.
