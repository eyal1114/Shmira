package com.shmira.app;

import android.content.Context;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Prototype transport: MQTT over a public broker (HiveMQ).
 * Topics are derived from the secret pairing code (SHA-256):
 *   shmira1/<hash>/up    protected -> guardian (announce/status retained)
 *   shmira1/<hash>/down  guardian -> protected
 * For a paid product this must move to our own server with accounts.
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

    private static String baseTopic(String code) {
        return "shmira1/" + Store.sha256("shmira:" + Store.normalizeCode(code)).substring(0, 36);
    }

    /** Publish to the active device (guardian) or own topic (protected). */
    public static void clearRetainedRequest(final Context c, final String code) {
        new Thread(new Runnable() { public void run() {
            Mqtt.publish(baseTopic(code) + "/req", "", true);
        }}).start();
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
                String topic = baseTopic(code) + (fromProtected ? "/up" : "/down");
                String type = msg.optString("type");
                boolean retained = fromProtected
                    && ("announce".equals(type) || "status".equals(type));
                if (fromProtected && "request".equals(type)) {
                    topic = baseTopic(code) + "/req";
                    retained = true;
                }
                boolean ok = Mqtt.publish(topic, msg.toString(), retained);
                if (!fromProtected && !"ping".equals(type)) {
                    try {
                        JSONObject cmd = new JSONObject(msg.toString());
                        cmd.put("device_code", code);
                        cmd.put("status", "sent");
                        cmd.put("ts", System.currentTimeMillis());
                        Fs.writeDoc(app, "commands",
                            code + "-" + System.currentTimeMillis(), cmd);
                    } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                }
                if (!ok) Store.log(app, "שגיאת שליחה לשרת ההודעות");
            }
        }).start();
    }

    /** Collect retained/live messages for a device (verify before adding). */
    public static List<JSONObject> poll(Context c, String code, long sinceSec) {
        List<JSONObject> out = new ArrayList<JSONObject>();
        String base = baseTopic(code);
        for (String[] pair : Mqtt.collect(new String[]{base + "/up", base + "/down"}, 4000)) {
            try {
                out.add(new JSONObject(pair[1]));
            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        }
        return out;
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
                // OTA published by Muse via hosting ota.json (no manual panel step)
                try {
                    java.net.HttpURLConnection conn = (java.net.HttpURLConnection)
                        new java.net.URL("https://shmira-936c9.web.app/ota.json").openConnection();
                    conn.setConnectTimeout(6000); conn.setReadTimeout(6000);
                    java.io.BufferedReader br = new java.io.BufferedReader(
                        new java.io.InputStreamReader(conn.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder(); String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    JSONObject ota = new JSONObject(sb.toString());
                    try {
                        java.net.HttpURLConnection pc = (java.net.HttpURLConnection)
                            new java.net.URL("https://shmira-936c9.web.app/policy.json").openConnection();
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
                            new java.net.URL("https://shmira-936c9.web.app/config.json").openConnection();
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
                for (String[] pair : Mqtt.collect(
                        new String[]{"shmira1/global-config"}, 5000)) {
                    try {
                        JSONObject msg = new JSONObject(pair[1]);
                        if ("config_global".equals(msg.optString("type"))
                                && msg.optJSONObject("config") != null) {
                            Store.saveGlobalConfig(app,
                                msg.optJSONObject("config").toString());
                            String ota = msg.optJSONObject("config").optString("ota_version");
                            String cur = "";
                            try { cur = app.getPackageManager()
                                .getPackageInfo(app.getPackageName(), 0).versionName;
                            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                            if (MainActivity.isNewer(ota, cur)) {
                                GuardService.notifyUpdate(app, ota);
                            }
                            Store.log(app, "בדיקת עדכון: גרסה מפורסמת " + ota);
                            Store.broadcast(app);
                            if (cb != null) cb.done(ota);
                            return;
                        }
                    } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                }
                if (cb != null) cb.done("");
            }
        }).start();
    }

    /** Blocking stream loop; call from a background thread. Returns when stop flag flips. */
    public static void stream(final Context c, final String code,
                              final Listener listener, final boolean[] stop) {
        final Context app = c.getApplicationContext();
        String base = baseTopic(code);
        while (!stop[0]) {
            try {
                listener.onConnection(true);
                Mqtt.listen(new String[]{base + "/up", base + "/down", base + "/req", "shmira1/global-config"},
                    new Mqtt.Handler() {
                        public void onMessage(String topic, String payload) {
                            try {
                                JSONObject msg = new JSONObject(payload);
                                String id = msg.optString("id", "");
                                if (id.length() > 0
                                        && !"config_global".equals(msg.optString("type"))) {
                                    if (Store.seenMessage(app, id)) return;
                                    Store.markSeen(app, id);
                                }
                                if ("config_global".equals(msg.optString("type"))) {
                                    if (msg.optJSONObject("config") != null) {
                                        Store.saveGlobalConfig(app,
                                            msg.optJSONObject("config").toString());
                                        String ota = msg.optJSONObject("config")
                                            .optString("ota_version");
                                        String cur = "";
                                        try { cur = app.getPackageManager()
                                            .getPackageInfo(app.getPackageName(), 0).versionName;
                                        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                                        if (MainActivity.isNewer(ota, cur)) {
                                            GuardService.notifyUpdate(app, ota);
                                        }
                                    }
                            Store.broadcast(app);
                                    return;
                                }
                                if (Store.role(app).equals(msg.optString("from"))) return;
                                listener.onMessage(msg, code);
                            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                        }
                    }, stop);
            } catch (Exception e) {
                listener.onConnection(false);
            }
            if (!stop[0]) {
                try { Thread.sleep(5000); } catch (InterruptedException ignored) {}
            }
        }
    }
}
