# NOVA FLOW AI

NOVA FLOW AI is a modern, Android 16 (`targetSdk 36`) personal AI assistant built in **Kotlin** and **Jetpack Compose** with MVVM architecture, Room + DataStore persistence, natural Hindi & English voice interaction, modular AI providers (built-in keyless Firebase AI Logic Gemini + OpenAI + Claude + Backend Proxy), live web search, phone control, and an optional movable **3D Glowing Plasma Orb** overlay.

## Key Modules (`app/src/main/java/com/example/`)

- `core/` — `AppCheckHelper` (synchronous debug/release App Check setup), `NetworkMonitor`, `AppContainer`
- `domain/` — Domain models (`AiProvider`, `LanguageMode`, `ThemeMode`, `OrbState`, `AppSettings`, etc.)
- `data/local/` — Room database (`NovaDatabase`, `NovaDao`, `ChatSessionEntity`, `ChatMessageEntity`, `SmartMemoryEntity`)
- `data/datastore/` — `SettingsDataStore` for preferences, orb coordinates, voice settings, and optional user-entered API keys
- `data/cloud/` — Auth-gated `CloudSyncRepository` & `FirestoreErrorHandler` using custom `firestore_database_id`
- `ai/` — `AiBrainRouter` (Gemini via Firebase AI Logic with `ThinkingLevel.LOW` + `gemini-3.5-flash-lite` failover, OpenAI SSE streaming, Claude Messages API, Backend Proxy, and optional custom Gemini key)
- `voice/` — `VoiceInputManager` (Hindi `hi-IN` & English `en-IN` `SpeechRecognizer` + RMS amplitude) & `VoiceOutputManager` (`TextToSpeech` with natural HD voice selection and sentence-level Pause/Resume)
- `avatar/` — `NovaOrb3D` volumetric 3D glowing glass & plasma orb (`IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `SUCCESS`, `ERROR`)
- `floating/` — `FloatingOrbService` (`specialUse` foreground service + `TYPE_APPLICATION_OVERLAY` movable orb with expand/minimize controls)
- `phonecontrol/` — `PhoneControlManager` (installed app discovery via `<queries>`, WhatsApp/Instagram/YouTube/Games shortcuts, System Settings, Contacts search, confirmed Dial & SMS)
- `network/` — `WebSearchService` (keyless DuckDuckGo + Wikipedia search + optional Serper API)
- `permissions/` — `PermissionManager` for Android 16 & Realme RMX5056 runtime/special permissions
- `auth/` — `GoogleAuthHelper` using Jetpack `CredentialManager` (`GetSignInWithGoogleOption`)
- `ui/` — `ChatScreen`, `HistoryScreen`, `MemoryScreen`, `ToolsScreen`, `SettingsScreen`, `MarkdownMessageText`, and `Theme` (`Cosmic Dark` & `Aurora Light`)

## Building the APK

### Debug APK
```bash
./gradlew :app:assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

### Release APK
Set signing environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) and run:
```bash
./gradlew :app:assembleRelease
```
Output APK: `app/build/outputs/apk/release/app-release.apk`

## API Configuration

- **Gemini (Default):** Powered by **Firebase AI Logic** (`Firebase.ai`) and App Check. Works immediately with **no Gemini API key** required.
- **OpenAI / Claude / Custom Gemini Key / Backend Proxy / Serper Search:** Configure directly inside the app under **Settings → API Keys & Backend Proxy**. For production deployments, prefer routing third-party APIs through your own Backend Proxy URL so private keys are not stored on the client device.

## Android 16 & Realme RMX5056 Permissions Guide

1. **Microphone (`RECORD_AUDIO`):** Requested at runtime when tapping the Mic button for Hindi/English voice input.
2. **Display Over Other Apps (`SYSTEM_ALERT_WINDOW`):** Optional; required only if you enable the Floating 3D Orb overlay in Settings.
3. **Notifications (`POST_NOTIFICATIONS`):** Requested on Android 13+ when enabling the Background Foreground Service.
4. **Contacts (`READ_CONTACTS`):** Requested only when searching contacts for Call/SMS preparation. Calling and SMS always show an explicit confirmation dialog and open the system Dialer/SMS app safely.
5. **Battery Optimization:** Tap *Allow Unrestricted Background* in Settings so Realme UI / Android 16 keeps the optional background service reliable.
6. **Photo Attachments:** Uses the zero-permission Android Photo Picker (`PickVisualMedia`).

## Testing

- **Firestore Rules Unit Tests:** `FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js`
- **Local JVM & Robolectric Tests:** `./gradlew :app:testDebugUnitTest`
- **Device Testing Required:** Real `SpeechRecognizer`, `TextToSpeech` voices, `SYSTEM_ALERT_WINDOW` overlay dragging, and installed app launching (`WhatsApp`, `Instagram`, `YouTube`) require a physical Android device such as Realme RMX5056.
