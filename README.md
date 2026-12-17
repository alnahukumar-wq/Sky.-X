# SkyX Android App (Ready-to-Build Project)

This folder contains the complete Android Kotlin project for **SkyX** — a live screen-vision & voice-controlled assistant backed by Gemini and your SkyX Workbench.

## Option 1: Build APK in the Cloud (Zero Local Install)
1. Upload this folder to a new GitHub repository.
2. Open the **Actions** tab on GitHub and run **Build SkyX Debug APK** (included at `.github/workflows/build-apk.yml`).
3. Download the generated **skyx-debug-apk** artifact directly to your Android phone and install `app-debug.apk`.

## Option 2: Build Directly in Android Studio
1. Open this folder in **Android Studio**.
2. Let Gradle sync (compileSdk 35, minSdk 26).
3. Connect your Android phone with **USB Debugging** enabled and click **Run**.

## Phone Setup After Installing SkyX
1. Open **SkyX** on your phone.
2. Choose your WebSocket URL:
   - **Cloud Workbench:** `wss://localhost:3000/ws/skyx?role=phone`
   - **Local PC Wi-Fi Server:** `ws://192.168.1.42:8765`
3. Grant the 4 required permissions in the app checklist:
   - **Accessibility Service** (Settings -> Accessibility -> SkyX Gesture Service)
   - **Display over other apps** (Layer A highlight ring + Layer B floating pill)
   - **Microphone** (Voice commands)
   - **Screen Capture** (Live 720x1280 frames to Gemini)
4. Tap **Start SkyX** and speak or type commands from anywhere on your phone!
