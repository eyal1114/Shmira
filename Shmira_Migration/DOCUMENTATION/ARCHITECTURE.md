# Shmira Architecture (v3.75, 28 Dec 2026)

## Components
- Android app: ONE APK, package com.shmira.app, two roles chosen before signup:
  protected (supervised) and supervisor. MainActivity.java is the bulk (~3,100 lines);
  GuardService + GuardAccessibilityService enforce blocking via Accessibility;
  Store.java/Catalog.java = kosher store; Mqtt.java, Net.java, Fb.java/Fs.java =
  transport/Firebase; Invite.java = codes; Account.java = LEGACY local accounts (remove).
- Web panel: hosting/index.html (= admin.html), dashboard.html, editor.html
  (no-code visual editor). Live at https://shmira-936c9.web.app, Google sign-in,
  main supervisor only. APK cannot be hosted on free Firebase Hosting.
- Firebase project shmira-936c9 (Spark): Auth (Google only), Firestore
  (devices, requests, commands, users, config), Hosting (panel, ota.json,
  config.json, policy.json, privacy.html).
- MQTT: public HiveMQ broker, still used for commands/requests/registration
  alongside Firestore writes. Topics: shmira1/reg-{hash(main)}/+,
  session-{hash(email)}, global-config. This is the #1 security debt.

## Roles & entry
- Google sign-in only (no email/password fields on first screen).
- Owner's Google account is the sole main supervisor. Sub-supervisors (limited)
  and protected users join only with a code the owner generates, entered before/at
  connection. User codes carry subscription time (week/month/3mo/year/unlimited);
  device list shows registration date, expiry, days left; at expiry the protected
  user gets "protection time ended" and must enter a renewal code.
  One-time codes with expiry; subscription rechecked every 5 min in background.
- First connection requires a unique phone number (a number registered to another
  device is blocked). Supervisor sees each device's software version, Google email
  and device ID; protected user sees own email + device ID in settings.
- One account = one device: session token kicks the old device when a new one
  connects; protected side can request moving protection to a new device.

## Blocking policy (owner's decision, since 0.9.8)
- Basic/normal apps open automatically without approval: WhatsApp, Settings,
  Phone, banks, health funds, services (MyGov, Waze, transport, ~140 basic apps).
  Supervisor can still block them manually. Browsers and social networks stay blocked.
- All keyboards always allowed. Google Play opens only for the chosen app's
  install session; leaving the page closes/locks Play and returns to the store;
  after install Play closes automatically. Package installer opens 15 min during OTA update.
- Whitelist: "approve for everyone" opens an app for all current AND future devices.
  Blacklist is enforced in-app, managed in panel AND supervisor app.
  Long-press an app: open for everyone / only this device / block for everyone.
- Approval requests require a personal request code set at registration
  (so children cannot request); supervisor sees whether the entered code is correct;
  the correct code itself is no longer sent over the network (fixed 3.20).

## Kosher store
- Gallery with real icons + live search; protected side cannot choose open/blocked
  apps — only the supervisor decides. Dynamic server catalog (panel additions appear
  on devices without an app update, since 3.26). On 27 Dec all catalog package names
  were checked against Google Play: 27 wrong names fixed (3.40); Dan, Ministry of
  Health and National Insurance removed (no general Play app).

## Sync & data flow
- Devices write themselves to Firestore on every open (3.23); approval requests
  written to Firestore (3.24) and deleted after answer (3.43); supervisor commands
  also written to Firestore with ID + timestamp (3.53); panel reads devices in real time.
- Server config: config.json pulled on every open (3.72); policy.json + per-device
  subscription on server (3.74). Replay protection: commands older than 10 min
  rejected, double-execution prevented, OTA hash on server (3.75).
- OTA: fixed "check software update" button in settings + update card before
  registration; app checks ota.json on the panel site so updates publish without
  the owner pasting a link (3.27). Update only to a newer version.

## Supervisor navigation (current)
Home = status dashboard only (counts of protected/supervisors, pending requests);
bottom tab Devices = two categories (protected / supervisors) each opening its list,
with working back/home; separate bottom tab Lists (add/remove/change apps; removed
app stays shown as "removed" with restore; app name vs package name clearly separated;
search by name); Settings with my account on top, software update after it, small
light/dark toggle top-left. Per-device settings show only that device's settings.
