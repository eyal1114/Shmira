# Shmira — README for Google Antigravity (v3 docs, 28 Dec 2026)

You are continuing an existing product, not starting a new one. Read this file,
then DOCUMENTATION/RULES.md, ARCHITECTURE.md, PROJECT_STATUS.md and KNOWN_ISSUES.md,
then scan SOURCE_CODE/Android_App (the real app source) before changing anything.

## What Shmira is
Phone-protection system for religious users who want a protected phone.
One Android APK (package com.shmira.app, version 3.75 at export) with two roles:
protected/supervised user and supervisor. Plus a web admin panel.
Owner goal: eventually sell by monthly/yearly subscription. Not yet commercial.

## Non-negotiable owner rules
1. Every feature must be synced across ALL surfaces in the same change:
   protected app, supervisor app, web dashboard/panel, server data, activity log.
   No dummy buttons, placeholders or TODOs. A feature in one place only is not done.
2. Do not publish/release an update until the owner explicitly says to publish.
   When he says "not yet / just record it", only record — do not change code.
3. Before an update: faithful preview with correct Hebrew (RTL) + explanation.
4. Report done and not-done separately and plainly. Never claim a fix works
   until the other device/surface confirms it; owner tests on real phones.
5. Hebrew RTL UI, light/dark, clear status indicators, loading + success/error
   feedback for every action. No screen-refresh jumps.
6. Security first. Commercial order set by owner: server security, then
   privacy/legal, then support channel.
7. Do NOT choose a payment provider or start website filtering before presenting
   options/limits (Israel / Google Play / Android / privacy) to the owner.
8. Do not change production data or Firebase settings without explicit approval.
9. One account = one device. Device identity = Google email + device ID, never name.
   Moving to a new device only via request + supervisor approval.
10. Adding a device must verify it exists and answers. No "add anyway" bypass.

## First session checklist
1. Unzip; work in SOURCE_CODE/Android_App (contains AndroidManifest.xml, res/,
   assets/, libs/, src/, admin.html, dashboard.html, editor.html, hosting/).
2. Verify a clean build BEFORE any change (see SETUP_GUIDE.md). Manual build,
   no Gradle: javac + d8 + aapt2 via build.sh.
3. Signing: release.keystore is NOT in this package (deliberately).
   Without the same keystore, a new APK will NOT install as an update over
   the app already on phones. Ask the owner to transfer it separately/securely,
   or accept a clean reinstall with a new key + new SHA-1 in Firebase.
   The signing password in build.sh was replaced with a placeholder.
4. Firebase project shmira-936c9 (Spark/free). You need your own login as the
   owner; Cloud Functions requires Blaze + credit card — do not enable without approval.
5. Present a work plan before making changes. End every task with:
   what changed and in which files / QA and edge cases / action needed from owner.

## Known traps (owner has caught these before)
- Duplicate devices for one account; commands sent to the stale card.
- Requests re-sent after already answered.
- Device shown "connected" when it was not; approved app not showing as opened.
- Device Google emails/IDs missing on some surfaces.
- Panel lagging behind app features (parity is a standing requirement).
- Public MQTT (HiveMQ, no auth) still carries commands — NOT ready for paying
  customers until fully moved to Firestore + FCM.
