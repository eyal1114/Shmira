# Project Status (28 Dec 2026)

## Working / shipped up to 3.75
Google-only entry with code-before-connect, sole main supervisor, timed user codes
with expiry display and renewal prompt, pairing with device verification (no
"add anyway"), accessibility blocking, basic-apps auto-open policy, kosher store
with dynamic catalog and verified Play links, approval requests with personal code,
approve-for-everyone whitelist, enforced blacklist, in-app OTA via ota.json,
web panel online with Google login, per-device phone uniqueness, version/email/
device-ID display, supervisor navigation (home dashboard / devices / lists / settings),
server config.json + policy.json, replay protection + OTA hash (3.75),
privacy policy / terms page + WhatsApp support button (3.53).

## Partial / unconfirmed on real phones
Most 3.40-3.75 fixes were NOT yet confirmed working by the owner at export.
Open test items: turning protection off for a specific device; duplicate devices
(panel duplicates fixed and owner confirmed panel OK, but stable identity +
auto-kick unconfirmed); requests re-sent after being answered; device emails not
appearing for supervisor; full panel parity with app updates; scroll-jump/flicker
on refresh (root fix for screen rebuild still missing).

## Not done (do not start without owner decision)
Payments/subscription billing (present Israel/Google Play options first),
website filtering (present Android/Play/privacy limits first), Device Owner mode,
Cloud Functions (Blaze + credit card, needs explicit approval), FCM push,
sub-supervisor revocation list, Gradle/R8 migration, schedules/Shabbat mode,
2FA and separate supervisor roles in panel, historical graphs, scheduled messages.

## Commercial readiness blockers (owner's order)
1. Server security: public unauthenticated MQTT still carries commands;
   legacy Account.java with local passwords; commands without full execution
   status / offline queue; activity log in localStorage; duplicated Android/Web catalog.
   No paying customers until commands move fully to Firestore + FCM (needs 2-phone test).
2. Privacy/legal. 3. Support channel.
