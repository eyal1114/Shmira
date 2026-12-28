# Data Flow
Request: protected taps blocked app -> enters personal request code ->
request written to Firestore + MQTT retained -> supervisor/panel sees pending ->
approve (once / timed / for everyone) or deny -> command to protected ->
protected applies + acks -> answered request deleted from server (no re-alert).
Command: supervisor/panel -> Firestore command doc (ID+timestamp) + MQTT ->
protected checks replay window (10 min) + not-already-executed -> applies -> ack.
OTA: app polls hosting/ota.json -> newer version -> download -> installer window
15 min on protected -> install -> version shown to supervisor.
