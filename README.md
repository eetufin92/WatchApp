# WatchWebhooks

A lightweight, standalone **Wear OS** app and **Tile** for triggering Home Assistant webhooks quickly over Bluetooth — without companion-app pairing, expiring sessions, or background battery drain.

## Features
- **Instant Webhook Execution:** `POST` (with optional JSON body) and `GET` requests via OkHttp with short timeouts, visual status, and haptic feedback.
- **2-Level Circular Tile (Optimized for 432×432 Round Displays):**
  - Root level displays ungrouped shortcuts and folders in a 2-3-2 AMOLED circular cluster.
  - Folders open in-place on the Tile in either **Honeycomb (2-3-2)** or **Single Row (up to 3)** layout.
- **16 Icons & 8 AMOLED Color Themes:** Includes smart-home, PC, media, light, and arrow/stop icons (`up`, `down`, `stop`, `blinds`, etc.).
- **Self-Signed HTTPS Support:** Optional per-webhook `allowInsecureTls` toggle for local HTTPS endpoints.
- **Battery-Friendly Web Config UI:** Embedded HTTP server (`:8080`) and temporary Wi-Fi request run **only** while the **Web Config** screen is open, and shut down automatically when you exit.

## Setup
1. **Install APK** (via `adb` over Wi-Fi or from GitHub Releases):
   ```bash
   adb install -r WatchApp-release.apk
   ```
2. **Add the Tile:** Long-press your watch face → **Add tile** → select **Webhooks**.
3. **Configure Webhooks:**
   - Open the **Webhooks** app on the watch and tap **Web Config**.
   - Open `http://<watch-ip>:8080` in your phone or PC browser to add, edit, reorder, test, or import/export webhooks and configure folder icons/colors/layouts.

## Home Assistant Tip
Instead of creating one automation per button, use a single parameterized webhook automation in Home Assistant and pass the target in the JSON body (e.g., `{"scene":"scene.room_bright"}`):

```yaml
alias: Watch Scene Webhook
mode: parallel
trigger:
  - platform: webhook
    webhook_id: watch_scene
    allowed_methods:
      - POST
    local_only: true
action:
  - service: scene.turn_on
    target:
      entity_id: "{{ trigger.json.scene }}"
```

## Build & CI
Run unit tests and build locally:
```bash
./gradlew testDebugUnitTest assembleRelease
```

GitHub Actions ([android.yml](.github/workflows/android.yml)) runs tests, builds `assembleRelease`, signs the APK using the `Release` environment secrets (`KEYSTORE`, `KEY_ALIAS`, `KEYSTORE_PASSWORD`, `KEY_PASSWORD`), and publishes a GitHub Release on pushes to `main`.
