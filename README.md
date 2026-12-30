# DinkCam Android (`com.dinkcam.app`)

Native Android application (Kotlin + Jetpack Compose + CameraX + Media3 ExoPlayer + Room + WorkManager) built with full feature parity for **`picklecam-website`** (*DinkCam — Pickleball Court Recording & Automated Highlight Splicer*).

---

## Key Features

1. **Multi-User Authentication & Subscription Gate**
   - Sign in with **Username or Email** + Password (`Keep me signed in` persistent session cookie jar + automatic Laravel CSRF token synchronization).
   - Self-service **Request Subscription / Register** flow (`POST /register`).
   - Enforces the backend **Allow Login (`can_login`)** switch and **Subscription Expiry** gate, presenting a dedicated **Subscription Status & Renewal Notice** screen when inactive or expired.
   - Configurable **Backend Server Base URL** right from the Sign-In screen and Settings tab (works seamlessly with local XAMPP/Artisan over court Wi-Fi and production **Laravel Cloud** deployments without modifying `picklecam-website`).

2. **Multi-Court Match Recording Engine (Phone CameraX + Server RTSP)**
   - **Phone Camera Courts (`camera_type = local`)**:
     - Hardware-encoded H.264 `.mp4` capture via **AndroidX CameraX** capped at **~2.0 Mbps** (~15 MB/min, matching the v3.0 60-camera cloud capacity & Google Drive quota specification).
     - Front/Rear camera lens switcher, live microphone mute/unmute toggle, and automatic wake-lock (`FLAG_KEEP_SCREEN_ON`) during active match recordings.
     - Real-time **Audio Visualizer Bar** and **Smart Pickleball Paddle-Smash Rally Detector** (`High` / `Medium` / `Low` sensitivity thresholds with 15s warm-up guard and 25s cooldown) plus one-tap **`⚡ Clip`** manual highlight bookmarking.
   - **Network IP / RTSP CCTV Courts (`camera_type = network | rtsp`)**:
     - Live low-latency HLS stream viewfinder via **AndroidX Media3 ExoPlayer** (`/api/courts/{id}/stream/hls/index.m3u8` with authenticated session cookies and 20s stream heartbeats) plus automatic HTTP Snapshot fallback.
     - Triggers and hydrates server-side crash-safe FFmpeg RTSP recordings (`/api/recordings/rtsp/start`, `/stop`, `/active`), allowing simultaneous multi-court recording across court switches.
   - **Match Duration Presets & 30s Buffers**:
     - `Continuous` (manual stop enabled)
     - `1 Min Match` (2:00 total with 30s Warm-Up & 30s Cooldown buffers — **Locked / Non-stoppable** until completion)
     - `2 Min Match` (3:00 total — **Locked / Non-stoppable**)
     - `15 Min Match` (16:00 total — **Locked / Non-stoppable**)
   - **Per-Court Recipient Email Delivery**:
     - Pre-recording prompt if blank (`Save & Start` / `Without Email` / `Cancel`) and automatic branded email delivery of match & spliced highlight download links upon completion.

3. **Cloud-Scale Chunked / Presigned Upload + Offline Queue**
   - Implements the 3-step cloud-scale upload pipeline (`/api/recordings/upload/init` → **Cloudflare R2 / S3 Presigned PUT** or **8 MB Streaming Chunked Upload** `/upload/chunk` with `<64 KB` RAM buffer → `/upload/complete`) to bypass Cloudflare's 100 MB POST limit.
   - **Room + WorkManager Offline Queue**: Every finished phone CameraX match is persisted immediately to Room DB before upload; if court Wi-Fi/LTE drops, the match and its highlight timestamps remain playable locally in **Library** and auto-sync in the background as soon as connectivity returns.

4. **Courts & On-Device Wi-Fi ONVIF / RTSP CCTV Scanner**
   - Add, edit, test (`Test Link`), and delete courts per account (enforcing `max_courts` subscription quotas).
   - Built-in **Android Wi-Fi LAN Scanner** (`LanCameraScanner.kt`): acquires `WifiManager.MulticastLock` to run **ONVIF WS-Discovery** (`239.255.255.250:3702`) + parallel TCP port `554`/`8554` RTSP `OPTIONS` banner probing directly on the court's Wi-Fi subnet, merged with server-side `/api/courts/discover-cameras`.

5. **Account-Isolated Library & Native Video Playback**
   - Filter by **All**, **Highlights Only**, or **Matches Only** with automatic background polling while server jobs (`ProcessMatchRecordingJob`) are in `processing` status.
   - Native **Media3 ExoPlayer** modal with highlight time-window looping, embedded **Google Drive Preview**, **Share All Videos Portal** (`/recordings/{id}/downloads`), **Send Email Links**, **Save to Google Drive**, **Download to Device**, and **Delete**.

6. **Role-Based Settings & Super Admin Panel**
   - **Standard Subscribers**: Strictly edit their custom **Email `From Display Name`** (with live inbox preview & test email) and account password — all SMTP, Google Drive, and GCS secrets remain hidden.
   - **Super Admins**: Full **Global System Settings** (Google Drive OAuth, Auto-Delete Video Retention in minutes/hours/days + quick presets + `Purge Expired Now`, GCS, Highlight Detection Engine, Brevo/SMTP) AND a dedicated **Admin** tab for **User & Subscription Management** (6 KPI cards, instant `Allow Login` session-revoking switch, `+7d / +30d / +1yr` quick extend, custom PHP billing history modal, and Create/Edit/Delete user accounts).

---

## Building & Running

### 1. Start the `picklecam-website` Backend
From `C:\xampp\htdocs\picklecam-website`:
```powershell
php artisan serve --host=0.0.0.0 --port=8000
```

### 2. Build or Open in Android Studio
- **Android Studio**: Open `c:\xampp\htdocs\dink-cam`, let Gradle sync, and click **Run** on an Android device or emulator (API 26–35).
- **Command Line** (requires JDK 17+ and `ANDROID_HOME` set):
  ```powershell
  .\gradlew.bat assembleDebug
  ```
  The debug APK is output to `app/build/outputs/apk/debug/app-debug.apk`.

### 3. Backend Server URL Quick Reference
Tap the **Server URL** pill on the Sign-In screen (or in **Settings**) and enter:
- **Android Emulator**: `http://10.0.2.2:8000` (default)
- **Physical Android Phone on Same Wi-Fi (Artisan)**: `http://<YOUR_PC_LAN_IP>:8000`
- **Physical Android Phone on Same Wi-Fi (XAMPP Apache)**: `http://<YOUR_PC_LAN_IP>/picklecam-website/public`
- **Production Cloud**: `https://<your-domain>.laravel.cloud`
