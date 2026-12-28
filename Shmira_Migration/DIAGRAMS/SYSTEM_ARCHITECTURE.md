# System Architecture (text diagram)
Protected phone (com.shmira.app, protected role)
  |  Accessibility blocking, kosher store, requests, OTA check
  v
Transport: Firestore (devices/requests/commands) + public MQTT (commands)  <-- debt
  ^
Supervisor phone (same APK, supervisor role)  +  Web panel (shmira-936c9.web.app)
Firebase: Auth (Google) | Firestore | Hosting (panel, ota.json, config.json, policy.json)
Google Play: opened only for chosen app install session, then locked again.
