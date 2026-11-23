# Notedown

<img src="docs/assets/note-down-icon.svg" alt="Notedown logo" width="96" height="96">

**Speak instead of typing on Android.**

Notedown turns your voice into text. Tap a floating microphone while typing in another app, speak, then stop—the transcription is inserted into the text field you're using.

You can also record inside Notedown and copy the result later. No Notedown account or subscription is required.

## Download

**[Download the latest APK](https://github.com/fadilf/notedown/releases/latest)** from the release's **Assets** section. On your phone, open the APK and allow installation from your browser or file manager when Android asks.

APKs appear here after the first automated release. If no release is available yet, you can [build the app yourself](#development).

## Screenshots

Record in another app, choose a cleanup profile, and insert the formatted result into your text field. These screenshots were captured on an Android 15 emulator with a sample note and simulated transcription.

<table>
  <tr>
    <th>Speak</th>
    <th>Choose a format</th>
    <th>Keep writing</th>
  </tr>
  <tr>
    <td><img src="docs/assets/screenshots/floating-recording.png" alt="Floating recording pill with Cancel, timer, hamburger menu, and red check mark above the keyboard" width="250"></td>
    <td><img src="docs/assets/screenshots/cleanup-shortcuts.png" alt="Expanded floating menu with General cleanup, List, Checklist, and More beneath the recording pill" width="250"></td>
    <td><img src="docs/assets/screenshots/inserted-checklist.png" alt="Four Markdown checklist items inserted into the sample note above the keyboard" width="250"></td>
  </tr>
</table>

<details>
<summary>Recordings, Scratchpad, and cleanup settings</summary>

<table>
  <tr>
    <th>Revisit recordings</th>
    <th>Draft in Scratchpad</th>
    <th>Customize cleanup profiles</th>
  </tr>
  <tr>
    <td valign="top"><img src="docs/assets/screenshots/recording-history.png" alt="Recordings showing the saved checklist, playback controls, model names, and original transcript option" width="250"></td>
    <td valign="top"><img src="docs/assets/screenshots/scratchpad.png" alt="Scratchpad with a sample draft, undo and redo controls, Ask AI, and a red microphone button" width="250"></td>
    <td valign="top"><img src="docs/assets/screenshots/cleanup-profiles.png" alt="Cleanup profile settings with profile icons, reorder handles, shortcut switches, and Add profile" width="250"></td>
  </tr>
</table>

</details>

## What it does

- Dictate into text fields in other apps.
- Keep recordings and transcripts so you can listen, copy, or transcribe again.
- Switch between Recordings, Scratchpad, and Settings. The interface uses neutral backgrounds, white cards, red recording controls, and blue selections in either Android appearance mode.
- Write or dictate in Scratchpad, review or re-say a take, and copy the full draft. Ask AI can revise a draft through OpenRouter and lets you accept or reject changes inline.
- Choose a transcription model through OpenRouter.
- Finish floating dictation with a named cleanup profile: General cleanup, List, Checklist, or your own custom formatting instructions and model.
- Optionally skip long silences locally before transcription, keeping the original recording.
- View API-reported spending in the usage screen.

## What you need

- Android 10 or newer.
- An [OpenRouter](https://openrouter.ai/) API key with credits. Transcription and optional cleanup use your OpenRouter balance.
- Microphone permission. Dictating into other apps also requires enabling Notedown's accessibility service.

## Get started

1. Install and open Notedown.
2. In **Settings**, enter your OpenRouter API key and validate/save it.
3. Refresh the model list and choose a transcription model.
4. Allow microphone access.
5. To dictate into other apps, enable **Notedown dictation** in Android's accessibility settings.

Notification permission is optional; it makes recording controls easier to access.

## Use it

1. Open a text field in another app so the keyboard appears.
2. Tap the floating microphone and speak.
3. Tap the **check mark** to save and transcribe without cleanup. To apply formatting, tap the **menu** between the timer and the check mark, then tap a **cleanup profile** to stop and apply it. The result is inserted into the currently focused text field, replacing any selected text.

Drag the microphone to reposition it. While recording, the dark control bar has **Cancel** on the left, a white elapsed-time pill, a **menu** for cleanup profiles, and a red **check mark** on the right. Drag the time pill to move the controls. Tap **Cancel** to discard a recording without sending it for transcription.

Manage **Cleanup profiles** in Settings. General cleanup, List, and Checklist are provided to start; each has an editable name, prompt, cleanup model, and icon. Choose a model before using a profile. Add as many profiles as you need, reorder them, and enable **Show below recording controls** for shortcuts in the expanded menu. Each recording starts with profiles hidden behind the menu button in the recording bar. Tap it to expand the panel or close it again. Other saved profiles appear under **More…**; opening either menu keeps recording until you choose a profile. Long shortcut lists scroll above the keyboard. On upgrade, General cleanup retains your existing cleanup model, custom prompt, and enabled preference.

New profiles use a simple cleanup/sparkles icon by default. In the profile editor, choose **Profile icon** to select Cleanup, List, Checklist, Note, Email, Chat, Code, or Translate. The selected icon appears beside the profile in the floating menu and on its Scratchpad tile. Existing profiles without an icon also use the cleanup icon.

The starter Checklist profile requests Markdown task items (`- [ ] Task`), one per line. Updates correct its original bare-checkbox prompt automatically if those instructions have not been customized.

In the profile list, drag the handle on the left up or down to change the order; the list scrolls when you drag near the screen edges. Drop to save the new order. Tap the profile name or icon to open its editor. Accessibility actions on the drag handle also support moving a profile up or down.

Cleanup is chosen per recording. Notification Stop, the ten-minute limit, No cleanup in Scratchpad, and history retranscription produce transcription without cleanup. Cleanup failure leaves the raw transcript usable, and queued work retains the chosen profile's model and prompt even if you edit or delete that profile later.

You can dictate in **Scratchpad** without enabling accessibility. Tap its mic, speak, then tap **Keep** to transcribe into the draft at the cursor or replace its selection. **Re-say** replaces the highlighted take. If the app closes before transcription finishes, you can find the result in Recordings. Open **Recordings** to play audio, copy a transcript, try another model, switch versions, or delete recordings. Scratchpad dictation and history retranscriptions never write into another app.

Use **Ask AI** in Scratchpad to type or dictate an instruction, choose a text model, and review the proposed changes. Drafts are saved on this device and are sent to OpenRouter when you submit a rewrite.

If automatic insertion is unavailable, use **Copy**. Notedown only writes to the clipboard when you explicitly ask it to.

## Privacy and costs

Recordings and transcripts are stored privately on your phone. Audio is sent directly to OpenRouter and the selected provider for transcription. If you enable cleanup, the transcript is sent separately for that step. Provider retention policies apply.

Your API key is encrypted on the device using Android Keystore, and backups are disabled. Uninstalling Notedown deletes local history.

Requests may cost money. The usage section in Settings shows exact API-reported costs and marks missing costs as unavailable. Deleting history does not delete the usage ledger.

## Limits and retries

- Recordings stop automatically after ten minutes. Uploads are limited to 25 MB.
- Supported audio formats and languages depend on the selected model. WAV compatibility mode is available in Settings.
- Automatic insertion requires a focused, enabled text field; password fields are excluded.
- Offline recordings wait for connectivity. Failed API requests require an explicit retry from history: even a timed-out request may already have cost money.
- Each transcription or retry creates a new version. Queued requests keep the settings they were created with. If cleanup fails, the raw transcript remains usable.
- **Skip silence before transcription** is off by default in Settings. It uses bundled, on-device Silero speech detection to shorten an upload copy, retaining about half a second around detected speech, then compresses it to 64 kbps AAC/M4A. This can be faster on slow connections and slightly cheaper, depending on provider billing. Original recordings and playback remain unchanged. If no speech is detected or nothing can be removed, the original upload path is used to avoid discarding quiet speech and unnecessary recompression. Detection or compression errors stop before the API request; retry explicitly or disable the option. Queued work keeps its saved silence-removal preference. Shortened uploads use M4A even when WAV compatibility mode is enabled; turn off Skip silence for WAV-only providers.
- Android force-stop pauses background work until you reopen the app. Interrupted audio is recovered when possible, but unfinished recordings may be unplayable.

For compressed recordings with silence removal enabled, decoding and speech detection run concurrently during upload preparation, using a bounded chunk queue and a short speech-padding buffer. This preserves the same speech decisions and padding as the WAV path.

## Development

Notedown is a native Kotlin app using Jetpack Compose Material 3, Hilt, Room, DataStore, Retrofit/OkHttp, Media3, and WorkManager. It has no backend. Production code is under `app/src/main/java/com/notedown/`.

Open the project in Android Studio. Use **JDK 21** and install **Android SDK 37**. Set `sdk.dir` in an untracked `local.properties` if needed. Application bytecode targets Java 17; minimum Android API is 29 and target API is 36.

```sh
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`. Local release builds are optimized and unsigned unless you configure signing.

### Automated releases

A major/minor version increase on `main`, such as `1.0.2 → 1.1.0`, runs unit tests and lint, builds a signed APK, and publishes it to GitHub Releases. Ordinary pushes and patch-only bumps skip the Android build.

See **[Release setup](docs/RELEASING.md)** for the required signing secrets and versioning instructions.

### Testing

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug
./gradlew :app:connectedDebugAndroidTest
python3 -B -m unittest discover -s .github/scripts -p 'test_*.py'
```

Device tests require a running emulator or device; audio tests use its microphone. Automated API tests use fakes and do not spend OpenRouter credits. The release workflow runs JVM tests and lint; device and live API checks are separate.

See **[Device verification](docs/TESTING.md)** for keyboard compatibility, physical-device checks, and live API testing.

Interface fonts are bundled under the SIL Open Font License. See [Inter](app/src/main/assets/licenses/inter.txt) and [JetBrains Mono](app/src/main/assets/licenses/jetbrains_mono.txt).
