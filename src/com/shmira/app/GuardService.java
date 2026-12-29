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
    private static volatile boolean running = false;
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
        startForeground(1, buildNotification(
            Store.ROLE_GUARDIAN.equals(Store.role(this))
                ? "מחובר למכשיר המוגן — בקשות אישור יגיעו לכאן"
                : "ההגנה פעילה — המפקח יכול לפתוח ולנהל מרחוק"));
        restartStreams();
        running = true;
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
        return START_STICKY;
    }

    public void onDestroy() {
        stop[0] = true;
        running = false;
        super.onDestroy();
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
            o.put("username", Fb.email(c).length() > 0 ? Fb.email(c) : Account.user(c));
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
            o.put("username", Fb.email(c).length() > 0 ? Fb.email(c) : Account.user(c));
            o.put("protection", Store.protectionOn(c));
            o.put("accessibility", Store.accessibilityOn(c));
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
            o.put("username", Fb.email(c).length() > 0 ? Fb.email(c) : Account.user(c));
            o.put("protection", Store.protectionOn(c));
            o.put("accessibility", Store.accessibilityOn(c));
            try { o.put("device_id", android.provider.Settings.Secure.getString(
                        c.getContentResolver(), android.provider.Settings.Secure.ANDROID_ID)); } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            try { o.put("app_version", c.getPackageManager()
                .getPackageInfo(c.getPackageName(), 0).versionName); }
            catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            o.put("temp_all_until", Store.tempAllUntil(c));
            Net.publish(c, o);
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
            sendStatus(c);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    public static void sendRequest(Context c, String pkg, String label) {
        sendRequest(c, pkg, label, "");
    }
    public static void sendRequest(Context c, String pkg, String label, String enteredCode) {
        try {
            JSONObject o = Net.base(c, "request");
            o.put("req_id", o.optString("id"));
            o.put("pkg", pkg);
            o.put("label", label);
            o.put("device", Store.deviceName(c));
            o.put("owner", Store.myName(c));
            o.put("phone", Store.myPhone(c));
            o.put("username", Fb.email(c).length() > 0 ? Fb.email(c) : Account.user(c));
            o.put("code_ok", enteredCode.equals(Store.requestCode(c)));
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
        try {
            JSONObject o = Net.base(c, "request");
            o.put("req_id", o.optString("id"));
            o.put("pkg", "");
            o.put("label", text);
            o.put("device", Store.deviceName(c));
            o.put("owner", Store.myName(c));
            o.put("phone", Store.myPhone(c));
            o.put("username", Fb.email(c).length() > 0 ? Fb.email(c) : Account.user(c));
            o.put("code_ok", enteredCode.equals(Store.requestCode(c)));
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
        // Replay protection: reject old commands and duplicates
        long ts = msg.optLong("ts", 0);
        if (ts > 0 && System.currentTimeMillis() - ts > 10 * 60 * 1000
                && !"config".equals(type) && !"config_global".equals(type)) return;
        String mid = msg.optString("id");
        if (mid.length() > 0 && !"ping".equals(type) && !"status".equals(type)) {
            java.util.Set<String> seen = new java.util.HashSet<String>(
                getSharedPreferences("shmira_seen", MODE_PRIVATE)
                    .getStringSet("ids", new java.util.HashSet<String>()));
            if (seen.contains(mid)) return;
            seen.add(mid);
            if (seen.size() > 500) seen.clear();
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
            req.put("code_ok", msg.optBoolean("code_ok"));
            req.put("ts", System.currentTimeMillis());
            Store.addRequest(this, req);
            Store.log(this, "בקשת אישור: " + req.optString("label"));
            notifyUser("בקשת אישור חדשה",
                req.optString("device") + " מבקש לפתוח: " + req.optString("label"), 2);
        } else if ("blocked".equals(type)) {
            Store.log(this, "נחסם ניסיון פתיחה: " + msg.optString("label"));
        } else if ("installing".equals(type)) {
            Store.log(this, "מתקין מהחנות הכשרה: " + msg.optString("label"));
        } else if ("installed_ok".equals(type)) {
            Store.log(this, "הותקנה במכשיר המוגן: " + msg.optString("label"));
        } else if ("installed_blocked".equals(type)) {
            Store.log(this, "⚠ הותקנה אפליקציה מחוץ לחנות הכשרה והיא חסומה: " + msg.optString("label"));
            notifyUser("התקנה מחוץ לחנות הכשרה",
                msg.optString("device") + " התקין: " + msg.optString("label") + " — האפליקציה חסומה", 4);
        } else if ("play_closed".equals(type)) {
            Store.log(this, "יצא מעמוד ההתקנה ב־Google Play — החנות נסגרה וננעלה אוטומטית");
        } else if ("ack".equals(type)) {
            Store.log(this, (msg.optBoolean("ok") ? "✓ " : "✗ ") + msg.optString("text"));
            notifyUser("שמירה", (msg.optBoolean("ok") ? "✓ " : "✗ ") + msg.optString("text"), 5);
            Store.broadcast(this);
        }
    }

    private void handleProtected(JSONObject msg, String type) throws Exception {
        String cmdId = msg.optString("id");
        Store.noteGuardianSeen(this);
        if ("ping".equals(type)) {
            JSONObject o = Net.base(this, "pong");
            o.put("device", Store.deviceName(this));
            o.put("owner", Store.myName(this));
            o.put("phone", Store.myPhone(this));
            o.put("username", Account.user(this));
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
            Invite.publishRegistration(this);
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
            Store.log(this, "המפקח " + (on ? "הפעיל" : "כיבה") + " את ההגנה");
            notifyUser("שמירה", on ? "ההגנה הופעלה על ידי המפקח" : "ההגנה כובתה על ידי המפקח", 3);
            ack(cmdId, true, on ? "ההגנה הופעלה" : "ההגנה כובתה");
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
    private Notification buildNotification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            NotificationChannel ch = new NotificationChannel(
                "shmira", "שמירה", NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0,
            new Intent(this, MainActivity.class),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, "shmira")
            : new Notification.Builder(this);
        return b.setContentTitle("שמירה")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(pi)
            .setOngoing(true)
            .build();
    }

    public static void notifyUpdate(Context c, String version) {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager)
                c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new android.app.NotificationChannel(
                    "shmira", "שמירה", android.app.NotificationManager.IMPORTANCE_HIGH));
            }
            android.app.PendingIntent pi = android.app.PendingIntent.getActivity(c, 7,
                new Intent(c, MainActivity.class),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT
                    | android.app.PendingIntent.FLAG_IMMUTABLE);
            android.app.Notification n = new android.app.Notification.Builder(c, "shmira")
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
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(
                    "shmira_alerts", "שמירה — התראות", NotificationManager.IMPORTANCE_HIGH);
                nm.createNotificationChannel(ch);
            }
            PendingIntent pi = PendingIntent.getActivity(this, id,
                new Intent(this, MainActivity.class),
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
