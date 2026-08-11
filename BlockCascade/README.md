# Block Cascade

An original block-puzzle game — drag pieces onto an 8×8 grid, clear full rows/columns —
built as a real native Android app in Kotlin (no WebView, no HTML).

## Turn this into an installable APK

### Option 1 — Android Studio (if you have it)
1. Install [Android Studio](https://developer.android.com/studio) (free).
2. **File → Open** and select this folder.
3. If Android Studio says the Gradle wrapper is missing or offers to fix/upgrade it,
   accept — it downloads what it needs automatically using your internet connection.
4. **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
5. Find the APK at `app/build/outputs/apk/debug/app-debug.apk`. Copy it to your phone
   and open it to install (you'll need to allow "install unknown apps" for whichever
   app you use to open the file).

### Option 2 — No installs, build in the cloud with GitHub Actions
1. Create a free GitHub account and a new repo, then upload this whole folder
   (drag-and-drop works directly on github.com — no command line needed).
2. Open the repo's **Actions** tab. The included workflow (`.github/workflows/build-apk.yml`)
   runs automatically and builds the APK.
3. Once the run finishes, open it and download the APK from **Artifacts**.

## What's different from typical block-puzzle clones
- Combo/streak multiplier for back-to-back line clears
- Ghost preview while dragging — shows exactly where a piece will land and whether it fits
- 3 undos per game and a one-tap Hint button
- Haptic feedback on placement and clears, persistent high score

## Notes
- Versions are pinned deliberately (AGP 8.7.0, Gradle 8.9, Kotlin 2.0.21) for a
  stable, well-documented build. Android Studio may offer an upgrade — that's fine
  to accept or ignore.
- Package name is `com.blockcascade.app`. Change `applicationId` in
  `app/build.gradle.kts` if you ever want to publish this anywhere.
- `minSdk` is 26 (Android 8.0+), which covers effectively all active devices.
