package com.shmira.app;

import android.content.Context;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Transport: Firestore only (public broker removed 31.12.2026).
 * Protected -> guardian: requests/ + events/ docs, status/apps mirrored
 * into the devices doc. Guardian -> protected: commands/ docs polled by
 * GuardService. Security rules bind every doc to its owner/supervisor.
 */
public final class Net {
    public interface Listener {
        void onMessage(JSONObject msg, String code);
        void onConnection(boolean up);
    }

    public static JSONObject base(Context c, String type) {
        JSONObject o = new JSONObject();
        try {
            o.put("v", 1);
            o.put("id", UUID.randomUUID().toString());
            o.put("from", Store.role(c));
            o.put("type", type);
            o.put("ts", System.currentTimeMillis());
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        return o;
    }

    /** Handled requests are marked handled in Firestore; nothing retained. */
    public static void clearRetainedRequest(final Context c, final String code) {
    }
    public static void publish(Context c, JSONObject msg) {
        String target = Store.ROLE_GUARDIAN.equals(Store.role(c))
            ? Store.activeCode(c) : Store.code(c);
        publishTo(c, target, msg);
    }

    public static void publishTo(final Context c, final String code, final JSONObject msg) {
        if (code == null || code.length() == 0) return;
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                boolean fromProtected = Store.ROLE_PROTECTED.equals(msg.optString("from"));
                String type = msg.optString("type");
                // Protected -> guardian events (blocked attempt, installs,
                // Play exit, ack) go to Firestore events; guardian polls
                // per device_code. Requests already go to requests/.
                if (fromProtected && ("blocked".equals(type)
                        || "installing".equals(type)
                        || "installed_ok".equals(type)
                        || "installed_blocked".equals(type)
                        || "play_closed".equals(type)
                        || "protection_off".equals(type)
                        || "accessibility_off".equals(type)
                        || "admin_disable_requested".equals(type)
                        || "admin_off".equals(type)
                        || "admin_on".equals(type)
                        || "protection_restored".equals(type)
                        || "ack".equals(type))) {
                    try {
                        JSONObject ev = new JSONObject(msg.toString());
                        ev.put("device_code", code);
                        ev.put("email", Fb.email(app));
                        ev.put("status", "new");
                        if (ev.optString("device").length() == 0)
                            ev.put("device", Store.deviceName(app));
                        if (ev.optString("owner").length() == 0)
                            ev.put("owner", Store.myName(app));
                        String docId = msg.optString("id");
                        if (docId.length() == 0)
                            docId = code + "-" + System.currentTimeMillis();
                        Fs.writeDoc(app, "events", docId, ev);
                    } catch (Exception ignored) {
                        android.util.Log.w("Shmira", "ignored", ignored);
                    }
                }
                // Guardian commands go to Firestore; the protected side
                // polls them. Ephemeral ping/pong are not stored. The doc
                // carries the protected
                // device's email because the security rules only let a user
                // read command docs whose email matches their own.
                if (!fromProtected && !"ping".equals(type) && !"pong".equals(type)) {
                    try {
                        JSONObject cmd = new JSONObject(msg.toString());
                        cmd.put("device_code", code);
                        cmd.put("status", "sent");
                        cmd.put("from_email", Fb.email(app));
                        String devEmail = "";
                        org.json.JSONArray devs = Store.devices(app);
                        for (int i = 0; i < devs.length(); i++) {
                            JSONObject d = devs.optJSONObject(i);
                            if (d != null && Store.normalizeCode(code)
                                    .equals(Store.normalizeCode(d.optString("code")))) {
                                devEmail = d.optString("username");
                                break;
                            }
                        }
                        if (devEmail.contains("@")) cmd.put("email", devEmail);
                        String docId = msg.optString("id");
                        if (docId.length() == 0)
                            docId = code + "-" + System.currentTimeMillis();
                        Fs.writeDoc(app, "commands", docId, cmd);
                    } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                }
            }
        }).start();
    }

    /** Verify a device exists: read its Firestore devices doc (main
     *  supervisor can read all; sub-supervisors cannot — see rules). */
    public static List<JSONObject> poll(Context c, String code, long sinceSec) {
        final List<JSONObject> out = new ArrayList<JSONObject>();
        final java.util.concurrent.CountDownLatch latch =
            new java.util.concurrent.CountDownLatch(1);
        Fs.getDoc(c, "devices", Store.normalizeCode(code), new Fs.DocCallback() {
            public void done(JSONObject doc) {
                try {
                    if (doc != null && doc.optString("code").length() > 0) {
                        JSONObject m = new JSONObject();
                        m.put("type", "status");
                        m.put("from", "protected");
                        long ts = doc.optLong("status_ts", 0);
                        if (ts == 0) ts = doc.optLong("ts", 0) * 1000L;
                        m.put("ts", ts);
                        m.put("device", doc.optString("model"));
                        m.put("owner", doc.optString("name"));
                        m.put("phone", doc.optString("phone"));
                        m.put("username", doc.optString("email"));
                        m.put("device_id", doc.optString("device_id"));
                        m.put("protection", doc.optBoolean("protection"));
                        m.put("accessibility", doc.optBoolean("accessibility"));
                        m.put("device_admin", doc.optBoolean("device_admin"));
                        m.put("app_version", doc.optString("app_version"));
                        out.add(m);
                    }
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                latch.countDown();
            }
        });
        try { latch.await(15, java.util.concurrent.TimeUnit.SECONDS); }
        catch (InterruptedException ignored) {}
        return out;
    }

    /** Global config (whitelist/blacklist/allowed sites/catalog) via
     *  Firestore config/global — replaces the old public channel.
     *  Only the main supervisor can write (rules); any signed-in user reads. */
    public static void publishGlobalConfig(Context c, JSONObject cfg) {
        try {
            JSONObject doc = new JSONObject();
            doc.put("config_json", cfg.toString());
            doc.put("ts", System.currentTimeMillis());
            Fs.writeDoc(c, "config", "global", doc);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    public static void fetchFirestoreGlobalConfig(final Context c) {
        final Context app = c.getApplicationContext();
        Fs.getDoc(app, "config", "global", new Fs.DocCallback() {
            public void done(JSONObject doc) {
                try {
                    if (doc == null) return;
                    long ts = doc.optLong("ts", 0);
                    JSONObject cur = Store.globalConfig(app);
                    if (ts <= cur.optLong("global_ts", 0)) return;
                    JSONObject incoming = new JSONObject(doc.optString("config_json", "{}"));
                    java.util.Iterator<String> keys = incoming.keys();
                    while (keys.hasNext()) {
                        String k = keys.next();
                        if (k.startsWith("ota_")) continue; // OTA only from hosting
                        cur.put(k, incoming.get(k));
                    }
                    cur.put("global_ts", ts);
                    Store.saveGlobalConfig(app, cur.toString());
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            }
        });
    }

    /** Fetch the retained global config now (update check on app open). */
    public interface ConfigCallback { void done(String otaVersion); }

    public static void fetchGlobalConfig(final Context c) {
        fetchGlobalConfig(c, null);
    }

    public static void fetchGlobalConfig(final Context c, final ConfigCallback cb) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                fetchFirestoreGlobalConfig(app);
                // OTA published by Muse via hosting ota.json (no manual panel step)
                try {
                    java.net.HttpURLConnection conn = (java.net.HttpURLConnection)
                        new java.net.URL(Registry.HOSTING_BASE + "/ota.json").openConnection();
                    conn.setConnectTimeout(6000); conn.setReadTimeout(6000);
                    java.io.BufferedReader br = new java.io.BufferedReader(
                        new java.io.InputStreamReader(conn.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder(); String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    JSONObject ota = new JSONObject(sb.toString());
                    try {
                        java.net.HttpURLConnection pc = (java.net.HttpURLConnection)
                            new java.net.URL(Registry.HOSTING_BASE + "/policy.json").openConnection();
                        pc.setConnectTimeout(6000); pc.setReadTimeout(6000);
                        java.io.BufferedReader br3 = new java.io.BufferedReader(
                            new java.io.InputStreamReader(pc.getInputStream(), "UTF-8"));
                        StringBuilder sb3 = new StringBuilder(); String l3;
                        while ((l3 = br3.readLine()) != null) sb3.append(l3);
                        JSONObject policy = new JSONObject(sb3.toString());
                        String myId = android.provider.Settings.Secure.getString(
                            app.getContentResolver(), android.provider.Settings.Secure.ANDROID_ID);
                        JSONObject devs = policy.optJSONObject("devices");
                        JSONObject mine = devs != null ? devs.optJSONObject(myId) : null;
                        if (mine == null) mine = policy.optJSONObject("default");
                        if (mine != null) {
                            JSONObject cfg1 = Store.config(app);
                            java.util.Iterator<String> pk = mine.keys();
                            while (pk.hasNext()) { String k = pk.next(); cfg1.put("policy_" + k, mine.get(k)); }
                            Store.saveGlobalConfig(app, cfg1.toString());
                        }
                    } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                    // Remote config: texts/settings from server, no app update needed
                    try {
                        java.net.HttpURLConnection cc = (java.net.HttpURLConnection)
                            new java.net.URL(Registry.HOSTING_BASE + "/config.json").openConnection();
                        cc.setConnectTimeout(6000); cc.setReadTimeout(6000);
                        java.io.BufferedReader br2 = new java.io.BufferedReader(
                            new java.io.InputStreamReader(cc.getInputStream(), "UTF-8"));
                        StringBuilder sb2 = new StringBuilder(); String l2;
                        while ((l2 = br2.readLine()) != null) sb2.append(l2);
                        JSONObject remote = new JSONObject(sb2.toString());
                        JSONObject cfg0 = Store.config(app);
                        java.util.Iterator<String> keys = remote.keys();
                        while (keys.hasNext()) { String k = keys.next(); cfg0.put(k, remote.get(k)); }
                        Store.saveGlobalConfig(app, cfg0.toString());
                    } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                    JSONObject cfg = Store.config(app);
                    cfg.put("ota_version", ota.optString("version"));
                    cfg.put("ota_url", ota.optString("url"));
                    cfg.put("ota_notes", ota.optString("notes"));
                    cfg.put("ota_sha256", ota.optString("sha256").toLowerCase());
                    Store.saveGlobalConfig(app, cfg.toString());
                    String cur = "";
                    try { cur = app.getPackageManager()
                        .getPackageInfo(app.getPackageName(), 0).versionName;
                    } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                    if (MainActivity.isNewer(ota.optString("version"), cur)) {
                        GuardService.notifyUpdate(app, ota.optString("version"));
                    }
                    Store.broadcast(app);
                    if (cb != null) { cb.done(ota.optString("version")); return; }
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                fetchFirestoreGlobalConfig(app);
                if (cb != null) cb.done("");
            }
        }).start();
    }

    /** Firestore polling in GuardService is the transport. This loop only
     *  waits until stopped so existing stream threads stay harmless. */
    public static void stream(final Context c, final String code,
                              final Listener listener, final boolean[] stop) {
        listener.onConnection(true);
        while (!stop[0]) {
            try { Thread.sleep(5000); } catch (InterruptedException e) { return; }
        }
    }
}
