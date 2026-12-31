package com.shmira.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Set;

public class GuardService extends Service implements Net.Listener {
    private boolean[] stop = new boolean[]{false};
    private Thread heartbeatThread;
    private Thread fsThread;
    private static volatile boolean running = false;
    private static volatile GuardService instance;
    private boolean warnedStale = false;

    public static void start(Context c) {
        Intent i = new Intent(c, GuardService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    public static void stop(Context c) {
        c.stopService(new Intent(c, GuardService.class));
    }

    public static boolean isRunning() { return running; }

    public IBinder onBind(Intent intent) { return null; }

    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(1, buildNotification());
        restartStreams();
        running = true;
        instance = this;
        startFirestorePolling();
        if (Store.ROLE_PROTECTED.equals(Store.role(this))) {
            announce(this);
            sendStatus(this);
            sendPing(this, Store.code(this));
        } else {
            Store.migrateDevices(this);
            JSONArray devs = Store.devices(this);
            for (int i = 0; i < devs.length(); i++) {
                String code = devs.optJSONObject(i).optString("code");
                Net.publishTo(this, code, Net.base(this, "sync_request"));
                sendPing(this, code);
            }
        }
        startHeartbeat();
        startTamperWatchdog();
        return START_STICKY;
    }

    public void onDestroy() {
        stop[0] = true;
        running = false;
        if (instance == this) instance = null;
        super.onDestroy();
    }

    // ---------- Firestore polling (no FCM) ----------
    /** Immediate poll, e.g. on app open / pull-to-refresh. */
    public static void pollFirestoreNow() {
        GuardService s = instance;
        if (s != null) s.pollFirestore(null);
    }

    /** Poll from anywhere (e.g. BlockActivity): starts the service if it
     *  was killed, then polls; after runs on a background thread when the
     *  Firestore round finishes (or immediately if no service yet). */
    public static void pollFirestoreNow(final Context c, final Runnable after) {
        GuardService s = instance;
        if (s != null) { s.pollFirestore(after); return; }
        try { start(c); } catch (Exception ignored) {
            android.util.Log.w("Shmira", "ignored", ignored);
        }
        new Thread(new Runnable() { public void run() {
            for (int i = 0; i < 20 && instance == null; i++) {
                try { Thread.sleep(250); } catch (InterruptedException e) { return; }
            }
            GuardService s2 = instance;
            if (s2 != null) s2.pollFirestore(after);
            else if (after != null) after.run();
        }}).start();
    }

    private void startFirestorePolling() {
        if (fsThread != null && fsThread.isAlive()) return;
        fsThread = new Thread(new Runnable() {
            public void run() {
                // Field lookup each round: restartStreams() swaps the stop
                // array, and this loop must follow the current one.
                while (!stop[0]) {
                    pollFirestore(null);
                    try { Thread.sleep(60000L); }
                    catch (InterruptedException e) { return; }
                }
            }
        });
        fsThread.setDaemon(true);
        fsThread.start();
    }

    /** Fast local watchdog (15s): the accessibility/admin screens are
     *  not blocked, so detection + supervisor alert must be quick.
     *  Firestore polling stays at 60s; this only reads local state. */
    private Thread watchdogThread;
    private void startTamperWatchdog() {
        if (watchdogThread != null && watchdogThread.isAlive()) return;
        if (!Store.ROLE_PROTECTED.equals(Store.role(this))) return;
        watchdogThread = new Thread(new Runnable() {
            public void run() {
                while (!stop[0]) {
                    checkProtectionTransitions();
                    try { Thread.sleep(15000L); }
                    catch (InterruptedException e) { return; }
                }
            }
        });
        watchdogThread.setDaemon(true);
        watchdogThread.start();
    }

    /** Protected: alert the supervisor when protection, accessibility
     *  or removal-protection (device admin) turns off, and confirm
     *  when it comes back. Transition only; state survives restarts;
     *  first sighting only records, never alerts. A supervisor's own
     *  protection-off / authorized admin removal never alerts. */
    private void checkProtectionTransitions() {
        try {
            android.content.SharedPreferences p =
                getSharedPreferences("shmira_guard_state", MODE_PRIVATE);
            boolean prot = Store.protectionOn(this);
            boolean acc = Store.accessibilityOn(this);
            boolean admin = Store.deviceAdminOn(this);
            if (p.contains("prot")) {
                if (p.getBoolean("prot", true) && !prot)
                    sendTamperEvent(this, "protection_off",
                        "ההגנה כובתה במכשיר");
                if (prot && p.getBoolean("acc", true) && !acc)
                    sendTamperEvent(this, "accessibility_off",
                        "הנגישות של שמירה כובתה במכשיר");
                if (prot && p.contains("admin")
                        && p.getBoolean("admin", true) && !admin
                        && !Store.adminRemovalAuthorized(this))
                    sendTamperEvent(this, "admin_off",
                        "הגנת ההסרה כובתה — עכשיו אפשר להסיר את שמירה");
                if (prot && acc && admin
                        && (!p.getBoolean("acc", true)
                            || (p.contains("admin")
                                && !p.getBoolean("admin", true))))
                    sendTamperEvent(this, "protection_restored",
                        "ההגנה חזרה לפעול במלואה");
            }
            p.edit().putBoolean("prot", prot).putBoolean("acc", acc)
                .putBoolean("admin", admin).apply();
        } catch (Exception ignored) {
            android.util.Log.w("Shmira", "ignored", ignored);
        }
    }

    /** Record admin state without alerting (enable/disable callbacks
     *  alert themselves, with authorization context). */
    public static void noteAdminState(Context c, boolean on) {
        c.getSharedPreferences("shmira_guard_state", MODE_PRIVATE)
            .edit().putBoolean("admin", on).apply();
    }

    /** Immediate supervisor alert for a tamper attempt. Deduped per
     *  type for 2 minutes so repeated screen visits cannot flood the
     *  supervisor, but the first attempt always goes out at once. */
    public static void sendTamperEvent(Context c, String type, String label) {
        try {
            if (!Store.ROLE_PROTECTED.equals(Store.role(c))) return;
            android.content.SharedPreferences p =
                c.getSharedPreferences("shmira_guard_state", MODE_PRIVATE);
            long now = System.currentTimeMillis();
            String key = "tamper_" + type;
            if (now - p.getLong(key, 0) < 120000L) return;
            p.edit().putLong(key, now).apply();
            JSONObject o = Net.base(c, type);
            o.put("device", Store.deviceName(c));
            o.put("owner", Store.myName(c));
            o.put("label", label);
            o.put("protection", Store.protectionOn(c));
            o.put("accessibility", Store.accessibilityOn(c));
            o.put("device_admin", Store.deviceAdminOn(c));
            Net.publish(c, o);
            Store.log(c, "⚠ " + label + " — נשלחה התראה למפקח");
            sendStatus(c);
        } catch (Exception ignored) {
            android.util.Log.w("Shmira", "ignored", ignored);
        }
    }

    /** Automatic restore: whenever Shmira runs again (app open, boot,
     *  accessibility reconnect, admin enable, supervisor protection-on)
     *  and protection is supposed to be on, restart the guard service
     *  and re-report status. Android does not let an app re-enable
     *  accessibility or device admin by itself — those two switches
     *  still need the user's tap in Settings, guided by the setup UI;
     *  everything else (service, blocking state, sync) restores alone. */
    public static void restoreProtection(Context c, String reason) {
        try {
            if (!Store.ROLE_PROTECTED.equals(Store.role(c))) return;
            if (!Store.protectionOn(c)) return;
            try { start(c); } catch (Exception ignored) {
                android.util.Log.w("Shmira", "ignored", ignored);
            }
            boolean full = Store.accessibilityOn(c) && Store.deviceAdminOn(c);
            if (full) {
                android.content.SharedPreferences p =
                    c.getSharedPreferences("shmira_guard_state", MODE_PRIVATE);
                boolean wasBroken = p.contains("acc")
                    && (!p.getBoolean("acc", true)
                        || (p.contains("admin")
                            && !p.getBoolean("admin", true)));
                p.edit().putBoolean("prot", true).putBoolean("acc", true)
                    .putBoolean("admin", true).apply();
                if (wasBroken)
                    sendTamperEvent(c, "protection_restored",
                        "ההגנה חזרה לפעול במלואה");
            }
            sendStatus(c);
            Store.broadcast(c);
        } catch (Exception ignored) {
            android.util.Log.w("Shmira", "ignored", ignored);
        }
    }

    /** Guardian: pending requests + events per shared device.
     *  Protected: commands addressed to my email + session check.
     *  Results go through the same onMessage, so id-dedupe makes any
     *  double delivery harmless. */
    private void pollFirestore(final Runnable after) {
        Net.fetchFirestoreGlobalConfig(this);
        try {
            if (Store.ROLE_GUARDIAN.equals(Store.role(this))) {
                if (Invite.MAIN_EMAIL.equalsIgnoreCase(Fb.email(this))) {
                    Invite.syncSupervisorDocs(this);
                    pollFirestoreDevices(after);
                    pollGuardianInbox();
                } else {
                    Invite.fetchSupervisorDevices(this, new Invite.Callback() {
                        public void done(boolean ok, JSONObject invite, String message) {
                            pollFirestoreDevices(after);
                            pollGuardianInbox();
                        }
                    });
                }
            } else if (Store.ROLE_PROTECTED.equals(Store.role(this))) {
                Invite.checkSession(this);
                checkProtectionTransitions();
                final String myDevCode = Store.code(this);
                if (myDevCode.length() > 0) {
                    Fs.getDoc(this, "devices", myDevCode,
                        new Fs.DocCallback() {
                            public void done(JSONObject doc) {
                                Invite.adoptServerSubscription(
                                    GuardService.this, doc);
                            }
                        });
                }
                final String email = Fb.email(this);
                final String myCode = Store.normalizeCode(Store.code(this));
                if (email.length() == 0 || myCode.length() == 0) {
                    if (after != null) after.run();
                    return;
                }
                Fs.queryEquals(this, "commands", "email", email,
                    new Fs.DocsCallback() {
                        public void done(java.util.List<JSONObject> docs) {
                            try {
                                android.content.SharedPreferences p =
                                    getSharedPreferences("shmira_fs", MODE_PRIVATE);
                                long cursor = p.getLong("cmd_cursor", 0);
                                if (cursor == 0)
                                    cursor = System.currentTimeMillis() - 15 * 60000L;
                                long newest = cursor;
                                java.util.Collections.sort(docs,
                                    new java.util.Comparator<JSONObject>() {
                                        public int compare(JSONObject a, JSONObject b) {
                                            long d = a.optLong("ts", 0) - b.optLong("ts", 0);
                                            return d < 0 ? -1 : (d > 0 ? 1 : 0);
                                        }
                                    });
                                for (JSONObject doc : docs) {
                                    long ts = doc.optLong("ts", 0);
                                    if (ts > newest) newest = ts;
                                    if (ts <= cursor) continue;
                                    String type = doc.optString("type");
                                    if ("ping".equals(type) || "pong".equals(type)) continue;
                                    String dc = doc.optString("device_code");
                                    if (dc.length() > 0 && !myCode.equals(
                                            Store.normalizeCode(dc))) continue;
                                    if (doc.optString("id").length() == 0)
                                        doc.put("id", doc.optString("_doc_id"));
                                    doc.put("_fs", true);
                                    onMessage(doc, Store.code(GuardService.this));
                                }
                                if (newest > cursor)
                                    p.edit().putLong("cmd_cursor", newest).apply();
                            } catch (Exception ignored) {
                                android.util.Log.w("Shmira", "ignored", ignored);
                            }
                            if (after != null) after.run();
                        }
                    });
            }
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    /** Requests + events for each device I supervise. Per-device queries
     *  (device_code == code) are what the rules can prove for a
     *  sub-supervisor; a global status query would be rejected. */
    private void pollGuardianInbox() {
        JSONArray devs = Store.devices(this);
        for (int i = 0; i < devs.length(); i++) {
            JSONObject d = devs.optJSONObject(i);
            if (d == null) continue;
            final String code = d.optString("code");
            if (code.length() == 0) continue;
            Fs.queryEquals(this, "requests", "device_code", code,
                new Fs.DocsCallback() {
                    public void done(java.util.List<JSONObject> docs) {
                        long cutoff = System.currentTimeMillis()
                            - 7L * 24 * 3600000L;
                        for (JSONObject doc : docs) {
                            try {
                                if (!"request".equals(doc.optString("type"))) continue;
                                if (!"pending".equals(doc.optString("status"))) continue;
                                if (doc.optLong("ts", 0) < cutoff) continue;
                                if (doc.optString("entered_code").length() == 0
                                        && doc.optString("code_entered").length() > 0)
                                    doc.put("entered_code", doc.optString("code_entered"));
                                if (doc.optString("id").length() == 0)
                                    doc.put("id", doc.optString("_doc_id"));
                                doc.put("_fs", true);
                                onMessage(doc, code);
                            } catch (Exception ignored) {
                                android.util.Log.w("Shmira", "ignored", ignored);
                            }
                        }
                    }
                });
            Fs.queryEquals(this, "events", "device_code", code,
                new Fs.DocsCallback() {
                    public void done(java.util.List<JSONObject> docs) {
                        try {
                            android.content.SharedPreferences p =
                                getSharedPreferences("shmira_fs", MODE_PRIVATE);
                            String key = "event_cursor_" + code;
                            long cursor = p.getLong(key, 0);
                            if (cursor == 0)
                                cursor = System.currentTimeMillis() - 24 * 3600000L;
                            long newest = cursor;
                            java.util.Collections.sort(docs,
                                new java.util.Comparator<JSONObject>() {
                                    public int compare(JSONObject a, JSONObject b) {
                                        long dd = a.optLong("ts", 0) - b.optLong("ts", 0);
                                        return dd < 0 ? -1 : (dd > 0 ? 1 : 0);
                                    }
                                });
                            for (JSONObject doc : docs) {
                                long ts = doc.optLong("ts", 0);
                                if (ts > newest) newest = ts;
                                if (ts <= cursor) continue;
                                if (doc.optString("id").length() == 0)
                                    doc.put("id", doc.optString("_doc_id"));
                                doc.put("_fs", true);
                                onMessage(doc, code);
                            }
                            if (newest > cursor)
                                p.edit().putLong(key, newest).apply();
                        } catch (Exception ignored) {
                            android.util.Log.w("Shmira", "ignored", ignored);
                        }
                    }
                });
        }
    }

    /** Guardian reads protected status + app list from Firestore devices
     *  docs. Main: query main == my email. Sub-supervisor: read each
     *  shared device doc directly. Only newer snapshots are applied. */
    private void pollFirestoreDevices(final Runnable after) {
        final String email = Fb.email(this);
        if (email.length() == 0) { if (after != null) after.run(); return; }
        if (!Invite.MAIN_EMAIL.equalsIgnoreCase(email)) {
            JSONArray devs = Store.devices(this);
            if (devs.length() == 0) { if (after != null) after.run(); return; }
            for (int i = 0; i < devs.length(); i++) {
                JSONObject d = devs.optJSONObject(i);
                if (d == null) continue;
                final String code = d.optString("code");
                if (code.length() == 0) continue;
                Fs.getDoc(this, "devices", Store.normalizeCode(code),
                    new Fs.DocCallback() {
                        public void done(JSONObject doc) {
                            if (doc != null) {
                                try {
                                    if (doc.optString("code").length() == 0)
                                        doc.put("code", code);
                                    applyDeviceDoc(doc);
                                } catch (Exception ignored) {
                                    android.util.Log.w("Shmira", "ignored", ignored);
                                }
                            }
                        }
                    });
            }
            if (after != null) after.run();
            return;
        }
        Fs.queryEquals(this, "devices", "main", email, new Fs.DocsCallback() {
            public void done(java.util.List<JSONObject> docs) {
                for (JSONObject doc : docs) applyDeviceDoc(doc);
                if (after != null) after.run();
            }
        });
    }

    private void applyDeviceDoc(JSONObject doc) {
        try {
            android.content.SharedPreferences p =
                getSharedPreferences("shmira_fs", MODE_PRIVATE);
            String code = doc.optString("code");
            if (code.length() == 0) return;
            // Bare stale doc (no email/device_id) for a device that already
            // has a full record under another code: ignore it, otherwise it
            // re-creates a duplicate entry on every poll.
            if (doc.optString("email").length() == 0
                    && doc.optString("device_id").length() == 0
                    && Store.hasFullDeviceNamed(this, doc.optString("name"), code))
                return;
            // Keep local identity fresh (email needed to address commands).
            Store.addDevice(this, code, doc.optString("name"),
                doc.optString("phone"));
            Store.updateDeviceUsername(this, code, doc.optString("email"));
            Store.updateDeviceId(this, code, doc.optString("device_id"));
            Store.updateDeviceReqHash(this, code,
                doc.optString("req_code_hash"));
            long statusTs = doc.optLong("status_ts", 0);
            if (statusTs > p.getLong("dev_status_" + code, 0)) {
                p.edit().putLong("dev_status_" + code, statusTs).apply();
                JSONObject m = new JSONObject();
                m.put("type", "status");
                m.put("id", "fs-status-" + code + "-" + statusTs);
                m.put("ts", statusTs);
                m.put("_fs", true);
                m.put("from", "protected");
                m.put("device", doc.optString("model"));
                m.put("owner", doc.optString("name"));
                m.put("phone", doc.optString("phone"));
                m.put("username", doc.optString("email"));
                m.put("device_id", doc.optString("device_id"));
                m.put("protection", doc.optBoolean("protection"));
                m.put("accessibility", doc.optBoolean("accessibility"));
                m.put("device_admin", doc.optBoolean("device_admin"));
                m.put("app_version", doc.optString("app_version"));
                onMessage(m, code);
            }
            long appsTs = doc.optLong("apps_ts", 0);
            String appsJson = doc.optString("apps_json");
            if (appsTs > p.getLong("dev_apps_" + code, 0)
                    && appsJson.length() > 0) {
                p.edit().putLong("dev_apps_" + code, appsTs).apply();
                JSONObject m = new JSONObject();
                m.put("type", "apps");
                m.put("id", "fs-apps-" + code + "-" + appsTs);
                m.put("ts", appsTs);
                m.put("_fs", true);
                m.put("from", "protected");
                m.put("reset", true);
                m.put("apps", new JSONArray(appsJson));
                onMessage(m, code);
            }
        } catch (Exception ignored) {
            android.util.Log.w("Shmira", "ignored", ignored);
        }
    }

    /** One stream per paired device (guardian may supervise several). */
    private void restartStreams() {
        stop[0] = true;
        final boolean[] myStop = new boolean[]{false};
        stop = myStop;
        java.util.List<String> codes = new java.util.ArrayList<String>();
        if (Store.ROLE_GUARDIAN.equals(Store.role(this))) {
            Store.migrateDevices(this);
            JSONArray devs = Store.devices(this);
            for (int i = 0; i < devs.length(); i++) {
                codes.add(devs.optJSONObject(i).optString("code"));
            }
        } else if (Store.code(this).length() > 0) {
            codes.add(Store.code(this));
        }
        for (final String code : codes) {
            Thread t = new Thread(new Runnable() {
                public void run() { Net.stream(GuardService.this, code, GuardService.this, myStop); }
            });
            t.setDaemon(true);
            t.start();
        }
    }

    public static void sendPing(Context c, String code) {
        try {
            JSONObject o = Net.base(c, "ping");
            o.put("device", Store.deviceName(c));
            o.put("owner", Store.myName(c));
            o.put("phone", Store.myPhone(c));
            o.put("username", Fb.email(c));
            Net.publishTo(c, code, o);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    /** Every hour verify the other side is really there. */
    private void startHeartbeat() {
        if (heartbeatThread != null && heartbeatThread.isAlive()) return;
        heartbeatThread = new Thread(new Runnable() {
            public void run() {
                while (!stop[0]) {
                    try { Thread.sleep(60 * 60000L); } catch (InterruptedException e) { return; }
                    if (stop[0]) return;
                    if (Store.ROLE_PROTECTED.equals(Store.role(GuardService.this))) {
                        sendPing(GuardService.this, Store.code(GuardService.this));
                        sendStatus(GuardService.this);
                        if (Invite.expired(GuardService.this)) {
                            notifyUser("נגמר זמן ההגנה",
                                "הזן קוד חדש מהמפקח הראשי כדי לחדש את ההגנה", 7);
                        }
                        long last = Store.lastGuardianSeen(GuardService.this);
                        boolean stale = last > 0
                            && System.currentTimeMillis() - last > 70 * 60000L;
                        if (stale && !warnedStale) {
                            warnedStale = true;
                            Store.log(GuardService.this,
                                "אזהרה: לא התקבלה תשובה מהמפקח כבר זמן רב");
                            notifyUser("שמירה — בעיית חיבור",
                                "המפקח לא ענה לבדיקות החיבור האחרונות", 5);
                        } else if (!stale) {
                            warnedStale = false;
                        }
                    } else {
                        JSONArray devs = Store.devices(GuardService.this);
                        for (int i = 0; i < devs.length(); i++) {
                            sendPing(GuardService.this,
                                devs.optJSONObject(i).optString("code"));
                        }
                    }
                    Store.broadcast(GuardService.this);
                }
            }
        });
        heartbeatThread.setDaemon(true);
        heartbeatThread.start();
    }

    public void onConnection(boolean up) {
        Store.broadcast(this);
    }

    // ---------- outgoing from protected ----------
    /** Announce presence right after registration / app open, protection or not. */
    public static void announce(Context c) {
        try {
            JSONObject o = Net.base(c, "announce");
            o.put("device", Store.deviceName(c));
            o.put("owner", Store.myName(c));
            o.put("phone", Store.myPhone(c));
            o.put("username", Fb.email(c));
            o.put("protection", Store.protectionOn(c));
            o.put("accessibility", Store.accessibilityOn(c));
            o.put("device_admin", Store.deviceAdminOn(c));
            o.put("device_admin", Store.deviceAdminOn(c));
            try { o.put("device_id", android.provider.Settings.Secure.getString(
                        c.getContentResolver(), android.provider.Settings.Secure.ANDROID_ID)); } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            try { o.put("app_version", c.getPackageManager()
                .getPackageInfo(c.getPackageName(), 0).versionName); }
            catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            Net.publish(c, o);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    public static void sendStatus(Context c) {
        try {
            JSONObject o = Net.base(c, "status");
            o.put("device", Store.deviceName(c));
            o.put("owner", Store.myName(c));
            o.put("phone", Store.myPhone(c));
            o.put("username", Fb.email(c));
            o.put("protection", Store.protectionOn(c));
            o.put("accessibility", Store.accessibilityOn(c));
            try { o.put("device_id", android.provider.Settings.Secure.getString(
                        c.getContentResolver(), android.provider.Settings.Secure.ANDROID_ID)); } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            try { o.put("app_version", c.getPackageManager()
                .getPackageInfo(c.getPackageName(), 0).versionName); }
            catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            o.put("temp_all_until", Store.tempAllUntil(c));
            Net.publish(c, o);
            // Stage 2: mirror status to Firestore devices doc (parallel).
            try {
                String email = Fb.email(c);
                if (email.length() > 0 && Store.code(c).length() > 0) {
                    JSONObject d = new JSONObject();
                    d.put("email", email);
                    d.put("protection", Store.protectionOn(c));
                    d.put("accessibility", Store.accessibilityOn(c));
                    d.put("device_admin", Store.deviceAdminOn(c));
                    d.put("app_version", o.optString("app_version"));
                    d.put("temp_all_until", Store.tempAllUntil(c));
                    d.put("status_ts", System.currentTimeMillis());
                    Fs.updateDoc(c, "devices", Store.code(c), d);
                }
            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    public static void sendApps(Context c) {
        try {
            List<Store.AppItem> apps = Store.launchableApps(c);
            Set<String> allowed = Store.allowed(c);
            int chunkSize = 15;
            for (int start = 0; start < apps.size(); start += chunkSize) {
                JSONObject o = Net.base(c, "apps");
                o.put("reset", start == 0);
                JSONArray arr = new JSONArray();
                for (int i = start; i < Math.min(start + chunkSize, apps.size()); i++) {
                    Store.AppItem a = apps.get(i);
                    JSONObject item = new JSONObject();
                    item.put("p", a.pkg);
                    item.put("l", a.label);
                    item.put("a", allowed.contains(a.pkg) || Store.alwaysAllowed(c, a.pkg)
                        || (Store.basicAllowed(c, a.pkg) && !Store.guardianBlocked(c, a.pkg)));
                    item.put("b", Store.basicAllowed(a.pkg));
                    arr.put(item);
                }
                o.put("apps", arr);
                Net.publish(c, o);
                Thread.sleep(120);
            }
            // Stage 2: mirror full app list to Firestore devices doc.
            try {
                String email = Fb.email(c);
                if (email.length() > 0 && Store.code(c).length() > 0) {
                    JSONArray all = new JSONArray();
                    for (Store.AppItem a : apps) {
                        JSONObject item = new JSONObject();
                        item.put("p", a.pkg);
                        item.put("l", a.label);
                        item.put("a", allowed.contains(a.pkg) || Store.alwaysAllowed(c, a.pkg)
                            || (Store.basicAllowed(c, a.pkg) && !Store.guardianBlocked(c, a.pkg)));
                        item.put("b", Store.basicAllowed(a.pkg));
                        all.put(item);
                    }
                    JSONObject d = new JSONObject();
                    d.put("email", email);
                    d.put("apps_json", all.toString());
                    d.put("apps_ts", System.currentTimeMillis());
                    Fs.updateDoc(c, "devices", Store.code(c), d);
                }
            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            sendStatus(c);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    public static void sendRequest(Context c, String pkg, String label) {
        sendRequest(c, pkg, label, "");
    }
    /** Client-side rate limit (no Blaze/Functions): at most 10 approval
     *  requests per hour and one per 15s for the same package. Server
     *  rules additionally require the device doc to belong to the sender,
     *  so forged requests for other devices are rejected there. */
    private static boolean requestRateOk(Context c, String pkg) {
        try {
            android.content.SharedPreferences p =
                c.getSharedPreferences("shmira_rate", Context.MODE_PRIVATE);
            long now = System.currentTimeMillis();
            String hist = p.getString("req_hist", "");
            java.util.List<Long> times = new java.util.ArrayList<Long>();
            for (String t : hist.split(",")) {
                if (t.length() == 0) continue;
                long v = Long.parseLong(t);
                if (now - v < 3600000L) times.add(v);
            }
            long lastSame = p.getLong("req_last_" + pkg, 0);
            if (times.size() >= 10 || now - lastSame < 15000L) {
                Store.log(c, "בקשה לא נשלחה — יותר מדי בקשות, נסה שוב מאוחר יותר");
                return false;
            }
            times.add(now);
            StringBuilder sb = new StringBuilder();
            for (Long v : times) sb.append(v).append(",");
            p.edit().putString("req_hist", sb.toString())
                .putLong("req_last_" + pkg, now).apply();
            return true;
        } catch (Exception e) { return true; }
    }

    public static void sendRequest(Context c, String pkg, String label, String enteredCode) {
        if (!requestRateOk(c, pkg)) return;
        try {
            JSONObject o = Net.base(c, "request");
            o.put("req_id", o.optString("id"));
            o.put("pkg", pkg);
            o.put("label", label);
            o.put("device", Store.deviceName(c));
            o.put("owner", Store.myName(c));
            o.put("phone", Store.myPhone(c));
            o.put("username", Fb.email(c));
            o.put("entered_code", enteredCode);
            Net.publish(c, o);
            try { JSONObject r = new JSONObject(o.toString());
                r.put("status", "pending"); r.put("email", Fb.email(c));
                r.put("device_code", Store.code(c));
                Fs.writeDoc(c, "requests", o.optString("id"), r);
            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            Store.addMyRequest(c, o.optString("id"), label);
            Store.log(c, "נשלחה בקשת אישור: " + label);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    public static void sendCustomRequest(Context c, String text) {
        sendCustomRequest(c, text, "");
    }
    public static void sendCustomRequest(Context c, String text, String enteredCode) {
        if (!requestRateOk(c, "custom")) return;
        try {
            JSONObject o = Net.base(c, "request");
            o.put("req_id", o.optString("id"));
            o.put("pkg", "");
            o.put("label", text);
            o.put("device", Store.deviceName(c));
            o.put("owner", Store.myName(c));
            o.put("phone", Store.myPhone(c));
            o.put("username", Fb.email(c));
            o.put("entered_code", enteredCode);
            Net.publish(c, o);
            try { JSONObject r = new JSONObject(o.toString());
                r.put("status", "pending"); r.put("email", Fb.email(c));
                r.put("device_code", Store.code(c));
                Fs.writeDoc(c, "requests", o.optString("id"), r);
            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            Store.addMyRequest(c, o.optString("id"), text);
            Store.log(c, "נשלחה בקשה למפקח: " + text);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    public static void sendBlocked(Context c, String pkg, String label) {
        try {
            JSONObject o = Net.base(c, "blocked");
            o.put("pkg", pkg);
            o.put("label", label);
            Net.publish(c, o);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    private void ack(String cmdId, boolean ok, String text) {
        try {
            JSONObject o = Net.base(this, "ack");
            o.put("cmd_id", cmdId);
            o.put("ok", ok);
            o.put("text", text);
            Net.publish(this, o);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    // ---------- incoming ----------
    public void onMessage(JSONObject msg, String code) {
        String type = msg.optString("type");
        // Replay protection: reject old commands and duplicates.
        // Firestore-delivered messages (_fs) are exempt from the age check so
        // a command sent while the phone was offline still lands; the id
        // dedupe below still blocks any second execution.
        long ts = msg.optLong("ts", 0);
        if (ts > 0 && System.currentTimeMillis() - ts > 10 * 60 * 1000
                && !msg.optBoolean("_fs")
                && !"config".equals(type) && !"config_global".equals(type)) return;
        String mid = msg.optString("id");
        if (mid.length() > 0 && !"ping".equals(type) && !"status".equals(type)) {
            java.util.Set<String> seen = new java.util.HashSet<String>(
                getSharedPreferences("shmira_seen", MODE_PRIVATE)
                    .getStringSet("ids", new java.util.HashSet<String>()));
            if (seen.contains(mid)) return;
            seen.add(mid);
            if (seen.size() > 1000) {
                // Trim oldest half instead of wiping: a full wipe would
                // reopen the replay window for every recent command.
                java.util.List<String> keep =
                    new java.util.ArrayList<String>(seen);
                seen = new java.util.HashSet<String>(
                    keep.subList(keep.size() / 2, keep.size()));
            }
            getSharedPreferences("shmira_seen", MODE_PRIVATE).edit()
                .putStringSet("ids", seen).apply();
        }
        boolean guardian = Store.ROLE_GUARDIAN.equals(Store.role(this));
        try {
            if (guardian) handleGuardian(msg, type, code);
            else handleProtected(msg, type);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        Store.broadcast(this);
    }

    private void handleGuardian(JSONObject msg, String type, String code) throws Exception {
        if ("ping".equals(type)) {
            Store.updateDevice(this, code, msg.optString("device"), null);
            Store.updateDeviceIdentity(this, code, msg.optString("owner"), msg.optString("phone"));
        Store.updateDeviceUsername(this, code, msg.optString("username"));
                    Store.updateDeviceId(this, code, msg.optString("device_id"));
        Store.updateDeviceIdentity(this, code, msg.optString("owner"), msg.optString("phone"));
        Store.updateDeviceUsername(this, code, msg.optString("username"));
                    Store.updateDeviceId(this, code, msg.optString("device_id"));
            Net.publishTo(this, code, Net.base(this, "pong"));
            return;
        }
        if ("pong".equals(type)) {
            Store.updateDevice(this, code, msg.optString("device"), null);
            Store.updateDeviceIdentity(this, code, msg.optString("owner"), msg.optString("phone"));
        Store.updateDeviceUsername(this, code, msg.optString("username"));
                    Store.updateDeviceId(this, code, msg.optString("device_id"));
            return;
        }
        Store.updateDevice(this, code, msg.optString("device"), null);
        if ("status".equals(type)) {
            String s = msg.optString("device") + " • הגנה " + (msg.optBoolean("protection") ? "פעילה" : "כבויה")
                + " • נגישות " + (msg.optBoolean("accessibility") ? "פעילה" : "כבויה!")
                + " • הגנה מהסרה " + (msg.optBoolean("device_admin") ? "פעילה" : "כבויה!")
                + (msg.optString("app_version").length() > 0
                    ? " • גרסה " + msg.optString("app_version") : "");
            String prevStatus = "";
            org.json.JSONArray devs = Store.devices(this);
            for (int i = 0; i < devs.length(); i++) {
                org.json.JSONObject d = devs.optJSONObject(i);
                if (d != null && Store.normalizeCode(code).equals(d.optString("code")))
                    prevStatus = d.optString("status");
            }
            Store.setGuardianStatus(this, s);
            Store.updateDevice(this, code, msg.optString("device"), s);
            if (!s.equals(prevStatus))
                Store.log(this, "עדכון מהמכשיר המוגן: " + s);
            Store.broadcast(this);
        } else if ("apps".equals(type)) {
            Store.mergeKnownApps(this, code, msg.optJSONArray("apps"), msg.optBoolean("reset"));
        } else if ("request".equals(type)) {
            JSONObject req = new JSONObject();
            req.put("id", msg.optString("req_id", msg.optString("id")));
            req.put("pkg", msg.optString("pkg"));
            req.put("label", msg.optString("label"));
            req.put("device", msg.optString("device"));
            req.put("code", code);
            req.put("entered_code", msg.optString("entered_code"));
            req.put("reason", msg.optString("reason"));
            // Never trust a code_ok flag from the protected phone: verify
            // the entered code against the hash in the device doc.
            String reqHash = Store.deviceReqHash(this, code);
            req.put("code_verified", reqHash.length() > 0);
            req.put("code_ok", Store.verifyEnteredCode(code,
                msg.optString("entered_code"), reqHash));
            req.put("ts", System.currentTimeMillis());
            Store.addRequest(this, req);
            Store.log(this, "בקשת אישור: " + req.optString("label"));
            notifyRequest(req.optString("device") + " מבקש לפתוח: "
                + req.optString("label"), req.optString("id"));
        } else if ("blocked".equals(type)) {
            // Blocked attempt without an approval request: log only,
            // no notification (Eyal, 30.12.2026). Real requests alert.
            Store.log(this, "נחסם ניסיון פתיחה: " + msg.optString("label"));
        } else if ("installing".equals(type)) {
            Store.log(this, "מתקין מהחנות הכשרה: " + msg.optString("label"));
            Store.addNotification(this, "install", "התקנה מהחנות הכשרה",
                msg.optString("device") + " מתקין: " + msg.optString("label"));
        } else if ("installed_ok".equals(type)) {
            Store.log(this, "הותקנה במכשיר המוגן: " + msg.optString("label"));
            Store.addNotification(this, "install", "הותקנה אפליקציה",
                msg.optString("device") + " התקין: " + msg.optString("label"));
        } else if ("installed_blocked".equals(type)) {
            Store.log(this, "⚠ הותקנה אפליקציה מחוץ לחנות הכשרה והיא חסומה: " + msg.optString("label"));
            notifyUser("התקנה מחוץ לחנות הכשרה",
                msg.optString("device") + " התקין: " + msg.optString("label") + " — האפליקציה חסומה", 4);
        } else if ("play_closed".equals(type)) {
            Store.log(this, "יצא מעמוד ההתקנה ב־Google Play — החנות נסגרה וננעלה אוטומטית");
            notifyUser("יציאה מ־Google Play",
                msg.optString("device") + " יצא מעמוד ההתקנה של "
                    + msg.optString("label") + " — החנות נסגרה וננעלה", 9);
        } else if ("protection_off".equals(type)
                || "accessibility_off".equals(type)
                || "admin_disable_requested".equals(type)
                || "admin_off".equals(type)
                || "admin_on".equals(type)
                || "protection_restored".equals(type)) {
            String what = "protection_off".equals(type) ? "ההגנה כובתה"
                : "accessibility_off".equals(type) ? "הנגישות כובתה"
                : "admin_disable_requested".equals(type)
                    ? "ניסיון לכבות את הגנת ההסרה"
                : "admin_off".equals(type) ? "הגנת ההסרה כובתה"
                : "admin_on".equals(type) ? "הגנת ההסרה הופעלה"
                : "ההגנה חזרה לפעול במלואה";
            Store.log(this, "⚠ " + what + " במכשיר: " + msg.optString("device"));
            Store.addNotification(this, "alert", "⚠ " + what,
                msg.optString("device") + " — " + msg.optString("label"));
            notifyUser("⚠ " + what,
                msg.optString("device") + " — " + msg.optString("label"), 8);
        } else if ("ack".equals(type)) {
            Store.log(this, (msg.optBoolean("ok") ? "✓ " : "✗ ") + msg.optString("text"));
            notifyUser("שמירה", (msg.optBoolean("ok") ? "✓ " : "✗ ") + msg.optString("text"), 5);
            Store.broadcast(this);
        }
    }

    /** Command structure validation: allow-listed types, bounded fields,
     *  fresh timestamp. A compromised supervisor account or a malformed
     *  doc cannot smuggle arbitrary values into the protected phone. */
    private static boolean validCommand(JSONObject msg, String type) {
        String[] types = {"ping", "pong", "sync_request", "set_expiry",
            "set_app", "temp_app", "temp_all", "protection", "set_pin",
            "lock", "config", "message", "deny", "admin_removal"};
        boolean known = false;
        for (String t : types) if (t.equals(type)) known = true;
        if (!known) return false;
        long ts = msg.optLong("ts", 0);
        long now = System.currentTimeMillis();
        // Commands may wait offline, but not forever, and never from
        // the future (clock-skew tolerance 1h).
        if (ts <= 0 || ts > now + 3600000L || now - ts > 7L * 24 * 3600000L)
            return false;
        if (msg.optString("pkg").length() > 200) return false;
        int minutes = msg.optInt("minutes", 0);
        if (minutes < 0 || minutes > 7 * 24 * 60) return false;
        if (msg.optString("pin").length() > 32) return false;
        if (msg.optString("title").length() > 200
                || msg.optString("body").length() > 2000) return false;
        if (msg.optString("label").length() > 500) return false;
        long exp = msg.optLong("expires", 0);
        if (exp < 0 || exp > now / 1000 + 366L * 24 * 3600) return false;
        return true;
    }

    private void handleProtected(JSONObject msg, String type) throws Exception {
        if (!validCommand(msg, type)) {
            Store.log(this, "פקודה נדחתה (מבנה לא תקין): " + type);
            return;
        }
        String cmdId = msg.optString("id");
        Store.noteGuardianSeen(this);
        if ("ping".equals(type)) {
            JSONObject o = Net.base(this, "pong");
            o.put("device", Store.deviceName(this));
            o.put("owner", Store.myName(this));
            o.put("phone", Store.myPhone(this));
            o.put("username", Fb.email(this));
            Net.publish(this, o);
            return;
        }
        if ("pong".equals(type)) return;
        if ("sync_request".equals(type)) {
            new Thread(new Runnable() {
                public void run() { GuardService.sendApps(GuardService.this); }
            }).start();
        } else if ("set_expiry".equals(type)) {
            long newExp = msg.optLong("expires", 0);
            getSharedPreferences("shmira_invite", MODE_PRIVATE).edit()
                .putLong("expires", newExp).apply();
            // Server doc is written by the supervisor; we only adopt.
            notifyUser("המנוי עודכן", newExp > 0
                ? "המנוי בתוקף עד " + new java.text.SimpleDateFormat("dd/MM/yyyy")
                    .format(new java.util.Date(newExp * 1000))
                : "המנוי ללא הגבלת זמן", 3);
            Store.broadcast(this);
        } else if ("set_app".equals(type)) {
            String pkg = msg.optString("pkg");
            boolean allow = msg.optBoolean("allow");
            Store.setAppAllowed(this, pkg, allow);
            Store.setGuardianBlocked(this, pkg, !allow);
            Store.updateMyRequest(this, "", Store.appLabel(this, pkg),
                allow ? "approved" : "denied");
            Store.log(this, "המפקח " + (allow ? "אישר" : "חסם") + ": " + Store.appLabel(this, pkg));
            ack(cmdId, true, (allow ? "אושר: " : "נחסם: ") + Store.appLabel(this, pkg));
            Store.broadcast(this);
            sendStatus(this);
            sendAppsAsync();
        } else if ("temp_app".equals(type)) {
            String pkg = msg.optString("pkg");
            int minutes = msg.optInt("minutes", 15);
            Store.setTempApp(this, pkg, minutes);
            Store.updateMyRequest(this, "", Store.appLabel(this, pkg), "approved");
            Store.log(this, "המפקח פתח ל־" + minutes + " דקות: " + Store.appLabel(this, pkg));
            notifyUser("אושר זמנית", Store.appLabel(this, pkg) + " פתוח ל־" + minutes + " דקות", 3);
            ack(cmdId, true, "נפתח ל־" + minutes + " דקות: " + Store.appLabel(this, pkg));
        } else if ("temp_all".equals(type)) {
            int minutes = msg.optInt("minutes", 15);
            Store.setTempAll(this, minutes);
            Store.log(this, minutes > 0 ? "המפקח פתח הכול ל־" + minutes + " דקות" : "הפתיחה הזמנית בוטלה");
            notifyUser("שמירה", minutes > 0 ? "הכול פתוח ל־" + minutes + " דקות" : "ההגנה חזרה לפעול", 3);
            ack(cmdId, true, minutes > 0 ? "הכול פתוח ל־" + minutes + " דקות" : "הפתיחה בוטלה");
            sendStatus(this);
        } else if ("protection".equals(type)) {
            boolean on = msg.optBoolean("on");
            Store.setProtectionOn(this, on);
            // Supervisor-initiated change: record state so the transition
            // watcher does not alert the supervisor about their own action.
            getSharedPreferences("shmira_guard_state", MODE_PRIVATE)
                .edit().putBoolean("prot", on).apply();
            Store.log(this, "המפקח " + (on ? "הפעיל" : "כיבה") + " את ההגנה");
            notifyUser("שמירה", on ? "ההגנה הופעלה על ידי המפקח" : "ההגנה כובתה על ידי המפקח", 3);
            ack(cmdId, true, on ? "ההגנה הופעלה" : "ההגנה כובתה");
            if (on) restoreProtection(this, "supervisor_on");
            else sendStatus(this);
        } else if ("admin_removal".equals(type)) {
            // Supervisor-authorized removal of removal-protection:
            // one-time, so the tamper alert stays silent for this
            // action only. Without this command or the supervisor
            // PIN, disabling admin alerts the supervisor at once.
            Store.authorizeAdminRemoval(this, 10);
            DevicePolicyManager dpm = (DevicePolicyManager)
                getSystemService(DEVICE_POLICY_SERVICE);
            ComponentName admin = new ComponentName(this, AdminReceiver.class);
            if (dpm != null && dpm.isAdminActive(admin)) {
                dpm.removeActiveAdmin(admin);
                Store.log(this, "המפקח אישר כיבוי הגנה מהסרה");
                ack(cmdId, true, "הגנת ההסרה כובתה באישור מפקח");
            } else {
                Store.clearAdminRemovalAuthorization(this);
                ack(cmdId, true, "הגנת ההסרה כבר כבויה במכשיר");
            }
            sendStatus(this);
        } else if ("set_pin".equals(type)) {
            Store.setPin(this, msg.optString("pin"));
            Store.log(this, "המפקח קבע קוד ניהול");
            ack(cmdId, true, "קוד הניהול נקבע במכשיר המוגן");
        } else if ("lock".equals(type)) {
            DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
            ComponentName admin = new ComponentName(this, AdminReceiver.class);
            if (dpm != null && dpm.isAdminActive(admin)) {
                ack(cmdId, true, "המכשיר ננעל");
                Store.log(this, "המפקח נעל את המכשיר");
                dpm.lockNow();
            } else {
                ack(cmdId, false, "אי אפשר לנעול: הגנת ההסרה (מנהל מכשיר) לא הופעלה במכשיר המוגן");
            }
        } else if ("config".equals(type)) {
            Store.saveConfig(this, msg.optJSONObject("config") == null
                ? "{}" : msg.optJSONObject("config").toString());
            Store.log(this, "המפקח עדכן את עיצוב והגדרות האפליקציה מהמחשב");
            ack(cmdId, true, "העיצוב וההגדרות עודכנו במכשיר");
        } else if ("message".equals(type)) {
            String title = msg.optString("title", "הודעה מהמפקח");
            String body = msg.optString("body");
            Store.addInboxMessage(this, title, body);
            notifyUser(title, body, 6);
            ack(cmdId, true, "ההודעה התקבלה במכשיר");
        } else if ("deny".equals(type)) {
            boolean approved = msg.optBoolean("approved");
            Store.updateMyRequest(this, msg.optString("req_id"),
                msg.optString("label"), approved ? "approved" : "denied");
            Store.log(this, "המפקח " + (approved ? "אישר" : "דחה") + " בקשה: " + msg.optString("label"));
            notifyUser(approved ? "הבקשה אושרה ✓" : "הבקשה נדחתה", msg.optString("label"), 3);
        }
    }

    private void sendAppsAsync() {
        new Thread(new Runnable() {
            public void run() { GuardService.sendApps(GuardService.this); }
        }).start();
    }

    // ---------- notifications ----------
    // Android requires a notification while the foreground service runs;
    // it cannot be removed without stopping the service (and with it
    // request polling). Keep it as quiet/minimal as the platform allows:
    // IMPORTANCE_MIN channel (collapsed in the shade, no status-bar icon),
    // no sound/vibration/badge, no explanatory text.
    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            NotificationChannel ch = new NotificationChannel(
                "shmira_service", "שמירה — פעיל ברקע",
                NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.enableLights(false);
            nm.createNotificationChannel(ch);
            // Legacy channel of the old always-visible notification.
            // Its importance could not be lowered in place, hence the
            // new channel above; delete the old one so it does not
            // linger in system settings.
            nm.deleteNotificationChannel("shmira");
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0,
            new Intent(this, MainActivity.class),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, "shmira_service")
            .setContentTitle("שמירה")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(pi)
            .setOngoing(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_SECRET);
        return b.build();
    }

    public static void notifyUpdate(Context c, String version) {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager)
                c.getSystemService(Context.NOTIFICATION_SERVICE);
            // Real alerts (incl. updates) use the high-importance alerts
            // channel; the legacy "shmira" channel is deleted above.
            nm.createNotificationChannel(new android.app.NotificationChannel(
                "shmira_alerts", "שמירה — התראות",
                android.app.NotificationManager.IMPORTANCE_HIGH));
            android.app.PendingIntent pi = android.app.PendingIntent.getActivity(c, 7,
                new Intent(c, MainActivity.class),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT
                    | android.app.PendingIntent.FLAG_IMMUTABLE);
            android.app.Notification n = new android.app.Notification.Builder(c, "shmira_alerts")
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("⬆️ עדכון זמין לשמירה: " + version)
                .setContentText("פתח את האפליקציה ולחץ עדכן עכשיו")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
            nm.notify(7, n);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    private void notifyUser(String title, String text, int id) {
        String kind = title.contains("בקשת") ? "request"
            : title.contains("חיבור") ? "connection"
            : title.contains("התקנה") ? "install" : "alert";
        Store.addNotification(this, kind, title, text);
        postNotification(title, text, id, null);
    }

    // Approval-request notification: tapping opens that exact request.
    // Unique id + unique intent data per request, so requests never
    // overwrite each other or open the wrong one.
    private void notifyRequest(String text, String reqId) {
        Store.addNotification(this, "request", "בקשת אישור חדשה", text);
        int id = 10000 + ((reqId == null ? 0 : reqId.hashCode()) & 0x3fffffff);
        Intent open = new Intent(this, MainActivity.class);
        open.setData(android.net.Uri.parse("shmira://request/"
            + android.net.Uri.encode(reqId == null ? "" : reqId)));
        open.putExtra("open_request_id", reqId == null ? "" : reqId);
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        postNotification("בקשת אישור חדשה", text, id, open);
    }

    private void postNotification(String title, String text, int id, Intent open) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(
                    "shmira_alerts", "שמירה — התראות", NotificationManager.IMPORTANCE_HIGH);
                nm.createNotificationChannel(ch);
            }
            if (open == null) open = new Intent(this, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(this, id, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, "shmira_alerts")
                : new Notification.Builder(this);
            nm.notify(id, b.setContentTitle(title).setContentText(text)
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentIntent(pi).setAutoCancel(true).build());
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
}
