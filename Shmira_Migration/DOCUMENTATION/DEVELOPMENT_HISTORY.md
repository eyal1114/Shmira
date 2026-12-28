# Development History (summary, 26-27 Dec 2026)

Built in two intensive days, versions 0.1 -> 3.75, owner testing on real phones
(Samsung A17 protected) and correcting from screenshots.
- 0.1-0.9: kosher store as protected home screen, blocking, supervisor device list,
  role choice before signup, pairing codes with device verification (no "add anyway").
- 0.9.7: transport moved ntfy.sh (429) -> public HiveMQ MQTT; owner confirmed working.
- 0.9.8-0.9.9: basic apps/banks/health/services auto-open policy.
- 1.0-1.7: visual editor, custom pages, web admin panel, in-app updates, request code.
- 2.0: package renamed com.shmira.app; Firebase email/password, then Google sign-in
  fought missing AndroidX/Kotlin libs in manual build; 3.0 Google sign-in works.
- 3.1-3.10: sole main supervisor, invite/user codes, timed subscriptions, panel online,
  ~140 basic apps, approve-for-everyone, blacklist.
- 3.12-3.39: dark mode, custom open durations, Gemini code review (request-code leak
  closed 3.20), Firestore devices/requests, dynamic catalog, OTA from panel site,
  install wizard, keyboards always open, Play only for chosen app, duplicate handling.
- 3.40-3.64: 27 catalog package names fixed vs Google Play, app-list sync phone<->panel,
  answered-request deletion, "opened for everyone" category, supervisor navigation
  redesign (home dashboard / devices categories / lists tab), unique phone, email/ID display.
- 3.65-3.75: move-to-new-device request, stable device identity (email+ID), server
  config.json/policy.json, session-token kick, replay protection + OTA hash.
- Export: v1 package missing build files; v2 (27 Dec evening) fixed source completeness;
  v3 (28 Dec) expands documentation (v2 docs were one-line stubs). Keystore never included.
Full version-by-version notes were kept by the owner/Muse; ask owner if needed.
