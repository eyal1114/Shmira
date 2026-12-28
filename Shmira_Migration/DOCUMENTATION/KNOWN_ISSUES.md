# Known Issues (28 Dec 2026)

## Security (highest priority)
- Public HiveMQ MQTT without authentication still carries commands/requests.
  Anyone who knows/guesses topics could inject or read. Move fully to
  Firestore + FCM before paying customers.
- Account.java: legacy local email/password accounts — remove.
- Commands lack full execution-status lifecycle and offline queue.
- Activity log stored in panel localStorage, not central.
- Catalog duplicated between Android and Web (drift risk).
- OTA hash is published; in-app verification was still pending at 3.75.

## Functional bugs open at export (unconfirmed fixes)
- Protection off for a specific device did nothing (ack added 3.34, unconfirmed).
- Duplicate device cards; commands sent to stale card (identity fix 3.66-3.73 unconfirmed).
- Answered requests re-sent as new alerts (fix started, not reported complete).
- Device Google emails not shown to supervisor (3.50-3.51, still missing for owner).
- Panel parity incomplete vs app (categories, dashboard, lists, dedupe, phone/email/version).
- Scroll jumps / flicker on refresh (3.36-3.37 mitigations; root cause open).

## Missing for commercial version
FCM, sub-supervisor revocation, Gradle/R8, website filtering, schedules/Shabbat
mode, Device Owner, payments, panel 2FA/roles/graphs/scheduled messages.
