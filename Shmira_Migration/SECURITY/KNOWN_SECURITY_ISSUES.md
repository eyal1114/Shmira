# Known Security Issues
1. Public HiveMQ MQTT, no auth: command/request injection and eavesdropping risk.
   Blocker for paying customers; migrate to Firestore + FCM.
2. Legacy Account.java local passwords — remove.
3. No full command execution-status / offline queue (silent failure risk).
4. Activity log in localStorage (tamperable, not central).
5. Duplicated Android/Web catalog (inconsistent policy risk).
6. OTA in-app hash verification pending at 3.75.
7. Panel: no 2FA, no separate supervisor roles yet.
