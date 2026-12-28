# Setup Guide — Windows (28 Dec 2026)

## Prerequisites
JDK 17+, Android SDK 35 (platform + build-tools with aapt2/d8/apksigner),
Node.js (for Firebase CLI), a phone with USB debugging for real-device tests.
No Gradle in this project: build is manual (javac/d8/aapt2) via build.sh —
on Windows run it under Git Bash or WSL, or port the steps to a .bat/PowerShell
script with the same tool order. Verify the unmodified source builds first.

## Build
1. cd SOURCE_CODE/Android_App
2. Put release.keystore in place ONLY if the owner transferred it securely
   (not included in this package). Replace the placeholder signing password
   in build.sh locally — never commit/share it.
3. bash build.sh  -> signed APK (BUILD/APK/Shmira.apk in this package is 3.75).
4. Install on BOTH test phones (same version on both). Without the original
   keystore the APK will not install over the existing app: uninstall first
   (clean install) and expect re-registration.

## Firebase / panel
- Project: shmira-936c9 (Spark). Panel: https://shmira-936c9.web.app
- Deploy panel: firebase deploy --only hosting --project shmira-936c9
  (from the folder containing firebase.json + hosting/).
- google-services.json is included (public client config, not a secret).
  If you create a new signing key, register its SHA-1 in Firebase Console
  (Project settings > Android app com.shmira.app) or Google sign-in will fail.
- Firestore rules are in firestore.rules. Do not loosen them to "fix" a bug.
- Cloud Functions: NOT enabled; requires Blaze + credit card + owner approval.

## Test checklist after any change (owner tests on real phones)
Protected + supervisor + panel all show the same state; request -> approve/deny ->
protected ack, with no re-send after answer; device list has no duplicates and shows
email/ID/version; connection check answers clearly connected/not-answered;
blocking on/off per device actually takes effect; OTA update installs.
Report what was verified on a real device vs only compiled.
