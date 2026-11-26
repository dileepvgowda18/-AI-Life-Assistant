# AI Life Assistant.

AI Life Assistant is an Android application with an optional Python Flask backend that provides Gemini-powered text chat and an Android-first voice experience.

## Overview

The app provides a personal assistant dashboard with text chat, microphone controls, speech output, language selection, and quick-action placeholders. The Android app sends chat messages to the Flask backend. The backend keeps the Gemini API key on the server and calls Google Gemini.

## Features

### Implemented
  working-
- Gemini-powered text chat through the Flask backend
- Android voice input
- English, Hindi, Kannada, Tamil, Telugu, and Malayalam language selection
- Android Text-to-Speech responses
- Runtime `RECORD_AUDIO` permission handling
- Google voice recognition fallback
- Assistant response and loading states
- Scrollable Compose dashboard
- Quick-action dashboard cards

### Planned

- Gmail integration
- Google Maps integration
- Calendar and reminders integration
- Document search and support
- Real Android app actions for the quick-action cards

## Technology Stack

- **Android:** Kotlin, Jetpack Compose, Android SDK
- **Backend:** Python and Flask
- **AI:** Google Gemini API
- **Networking:** Retrofit, OkHttp
- **Speech:** Android `SpeechRecognizer`, `RecognizerIntent`, and Text-to-Speech
- **Database:** SQLite is planned for future local persistence; it is not currently implemented

## Project Structure

```text
AI-Life-Assistant/
├── app/
│   ├── src/main/java/com/ailifeassistant/app/
│   │   ├── MainActivity.kt
│   │   ├── network/
│   │   └── ui/theme/
│   └── src/main/res/
├── backend/
│   ├── app.py
│   ├── README.md
│   ├── requirements.txt
│   └── .env.example
├── gradle/
├── build.gradle.kts
├── settings.gradle.kts
└── local.properties
```

`local.properties` is machine-specific and must not be committed.

## Prerequisites

### Windows

- Windows 10 or 11
- Android Studio with Android SDK 37
- Android device or emulator
- Python 3.12 recommended
- Internet access
- A Google Gemini API key

### Android tools

- JDK 11 or newer
- Android SDK Platform 37
- USB debugging for a physical device
- Google app and Google Voice Services with supported speech languages installed

## Clone the Repository

```powershell
git clone https://github.com/dileepvgowda18/-AI-Life-Assistant.git
cd -AI-Life-Assistant
```

## Open and Build in Android Studio

1. Open Android Studio.
2. Select **Open**, then choose the project root directory.
3. Allow Gradle sync to complete.
4. Select an emulator or physical device.
5. Build with **Build > Build Bundle(s)/APK(s) > Build APK(s)**.
6. Run the app with the green **Run** button.

You can also build from Windows PowerShell:

```powershell
.\gradlew.bat assembleDebug
```

The debug APK is created under:

```text
app\build\outputs\apk\debug\app-debug.apk
```

## Open and Run in VS Code

VS Code can open the project with Android/Kotlin extensions and Gradle support. Android Studio remains the simplest way to install SDK components and manage emulators.

```powershell
code .
```

Use the VS Code terminal to run:

```powershell
.\gradlew.bat assembleDebug
```

## Configure and Run the Flask Backend

From the project root:

```powershell
cd backend
py -3.12 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
```

If PowerShell blocks virtual-environment activation:

```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass
.\.venv\Scripts\Activate.ps1
```

Start the backend:

```powershell
python app.py
```

The server listens on `0.0.0.0:5000`.

Verify it:

```powershell
Invoke-RestMethod http://127.0.0.1:5000/health
```

## Configure the Gemini API Key

1. Create a Gemini API key in Google AI Studio.
2. From the project root:

   ```powershell
   Copy-Item backend\.env.example backend\.env
   ```

3. Open `backend/.env` and replace the placeholder:

   ```text
   GEMINI_API_KEY=your_gemini_api_key_here
   GEMINI_MODEL=gemini-3.8-flash
   ```

4. Restart the Flask server after changing `.env`.

The Gemini API free tier is subject to provider quotas, rate limits, model availability, and account status.

## Configure the Android Backend URL

Edit `local.properties` in the project root. Do not commit this file.

### Android Emulator

The app uses `PHYSICAL_BACKEND_URL` whenever it is set. To use the emulator default, remove or clear the value in `local.properties`:

```text
PHYSICAL_BACKEND_URL=
```

Android emulators then use `http://10.0.2.2:5000/` to reach the Flask server on the host PC.

The app may use emulator-specific network configuration through `NetworkModule.kt`. If testing an emulator, verify the emulator URL behavior in that file before changing the configuration.

### Physical Android Device

Both devices must use the same Wi-Fi network.

Find the Windows IPv4 address:

```powershell
ipconfig
```

Set `local.properties` to the PC address:

```text
PHYSICAL_BACKEND_URL=http://YOUR_WINDOWS_IPV4:5000/
```

Allow Flask through Windows Firewall for private networks if prompted.

## Install on a Physical Android Device

1. Enable **Developer options** on the Vivo or other Android device.
2. Enable **USB debugging**.
3. Connect the phone to the PC.
4. Approve the USB debugging prompt on the phone.
5. Select the phone in Android Studio or VS Code.
6. Run or install the debug APK.
7. Grant microphone permission when prompted.
8. Confirm the Flask server and phone are on the same network.
9. Send a text message in the app.
10. Tap the microphone and test voice recognition.

## Testing

Run Android unit tests:

```powershell
.\gradlew.bat testDebugUnitTest
```

Run the complete debug build:

```powershell
.\gradlew.bat assembleDebug
```

Run backend tests, if the environment is available:

```powershell
cd backend
python -m pytest -q
```

## Troubleshooting

### Cannot connect to the backend

- Confirm Flask is running.
- Test `http://127.0.0.1:5000/health` on the PC.
- Confirm the phone and PC share Wi-Fi.
- Use the current PC IPv4 address in `local.properties`.
- Check Windows Firewall.
- Do not use a public or VPN address for local testing.

### Android emulator cannot connect

- Use `10.0.2.2` for the host PC.
- Restart the emulator or Flask server if routing changed.

### Voice recognition does not work

- Grant microphone permission.
- Confirm Google Voice Services and Google app are installed.
- Check network access.
- Install the speech language on the device.
- Use Logcat and filter for `AILifeAssistantVoice`.

### Gemini authentication or quota errors

- Verify `backend/.env` contains a valid key.
- Restart Flask after changing `.env`.
- Check Gemini API permissions and account quotas.
- Retry later if the provider reports rate limiting.

### Text chat works but voice does not

- Confirm the app has `RECORD_AUDIO`.
- Test Gboard or Google voice search on the phone.
- Confirm the selected locale is available for speech recognition.

## Security

- Never put Gemini or other API keys in Android source code.
- Never put API keys in `local.properties`.
- Keep `backend/.env` private and never commit it.
- Keep `local.properties`, `.env`, APKs, signing keys, and credential files out of Git.
- Run the Flask server only on trusted networks.
- Do not expose port `5000` to the public internet.
- Gemini usage may be logged or metered by the provider according to your account and quota.

## Current Status

Completed:

- Android Jetpack Compose dashboard
- Gemini text chat
- Flask backend
- Voice recognition and recognition fallback
- Text-to-Speech
- Six language selections
- Runtime microphone permission handling
- Scrollable dashboard

Planned:

- Gmail actions
- Google Maps actions
- Calendar and reminder actions
- Document support
- SQLite local data storage
- Native navigation between feature screens
- User accounts and persistent conversation history
