# Security Overview
Google-only auth; sole main supervisor; invite/user codes (one-time, expiring,
subscription-timed); personal request code (correct code never sent over network);
Firestore security rules (production mode); device identity email+device ID;
session token kicks old device; replay protection (10-min window, no double
execution); OTA hash published on server; privacy/terms pages live.
Main gap: public unauthenticated MQTT command channel — see KNOWN_SECURITY_ISSUES.md.
