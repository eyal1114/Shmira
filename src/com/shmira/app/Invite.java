package com.shmira.app;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.security.MessageDigest;
import java.util.List;

/** Invite/activation codes issued by the main supervisor.
 *  kind=supervisor -> additional supervisor under main; kind=user -> new protected user. */
public class Invite {
    public static final String MAIN_EMAIL = "eyalyagen123@gmail.com";

    public interface Callback { void done(boolean ok, JSONObject invite, String message); }

    static String topic(String code) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest(("invite:" + code.toUpperCase().replace("-", "").trim())
                    .getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return "shmira1/inv-" + sb.substring(0, 36);
        } catch (Exception e) { return "shmira1/inv-x"; }
    }

    public static String newCode() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        java.security.SecureRandom r = new java.security.SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) sb.append(chars.charAt(r.nextInt(chars.length())));
        return sb.toString();
    }

    public static void publish(final Context c, final String kind, final String code,
                               final Callback cb) {
        publish(c, kind, code, 0, cb);
    }

    public static void publish(final Context c, final String kind, final String code,
                               final int days, final Callback cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    JSONObject o = new JSONObject();
                    o.put("kind", kind);
                    o.put("main", Fb.email(c));
                    o.put("ts", System.currentTimeMillis() / 1000);
                    o.put("days", days);
                    if ("supervisor".equals(kind)) {
                        JSONArray devs = Store.devices(c);
                        JSONArray codes = new JSONArray();
                        for (int i = 0; i < devs.length(); i++) {
                            JSONObject d = devs.optJSONObject(i);
                            if (d != null) codes.put(d.optString("code"));
                        }
                        o.put("devices", codes);
                    }
                    boolean ok = Mqtt.publish(topic(code), o.toString(), true);
                    if (cb != null) cb.done(ok, o, ok ? "הקוד פורסם" : "פרסום הקוד נכשל — בדוק אינטרנט");
                } catch (Exception e) {
                    if (cb != null) cb.done(false, null, "שגיאה: " + e.getMessage());
                }
            }
        }).start();
    }

    public static void verify(final String code, final Callback cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    List<String[]> msgs = Mqtt.collect(new String[]{topic(code)}, 7000);
                    for (String[] m : msgs) {
                        try {
                            JSONObject o = new JSONObject(m[1]);
                            if ("used".equals(o.optString("kind"))) {
                                cb.done(false, null, "הקוד כבר נוצל או בוטל — בקש קוד חדש מהמפקח הראשי");
                                return;
                            }
                            if (o.has("kind")) {
                                long ts = o.optLong("ts", 0);
                                if (ts > 0 && System.currentTimeMillis() / 1000 - ts > 7L * 24 * 3600) {
                                    cb.done(false, null, "תוקף הקוד פג (7 ימים) — בקש קוד חדש");
                                    return;
                                }
                                cb.done(true, o, ""); return;
                            }
                        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                    }
                    cb.done(false, null, "קוד לא נמצא — בדוק את הקוד ונסה שוב");
                } catch (Exception e) {
                    cb.done(false, null, "שגיאת חיבור: " + e.getMessage());
                }
            }
        }).start();
    }

    public static boolean isActivated(Context c) {
        return c.getSharedPreferences("shmira_invite", Context.MODE_PRIVATE)
                .getBoolean("activated", false);
    }

    public static void setActivated(Context c, String kind, String mainEmail) {
        c.getSharedPreferences("shmira_invite", Context.MODE_PRIVATE).edit()
                .putBoolean("activated", true).putString("kind", kind)
                .putString("main", mainEmail).apply();
    }

    /** Burn a code after use / revoke it: overwrite retained invite. */
    public static void consume(final String code) {
        if (code == null || code.length() == 0) return;
        new Thread(new Runnable() {
            public void run() {
                Mqtt.publish(topic(code), "{\"kind\":\"used\"}", true);
            }
        }).start();
    }

    static String hash(String v) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest(v.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.substring(0, 24);
        } catch (Exception e) { return "x"; }
    }

    /** Protected device registers itself under its main supervisor. */
    public static void publishRegistration(final Context c) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    String main = c.getSharedPreferences("shmira_invite", Context.MODE_PRIVATE)
                            .getString("main", MAIN_EMAIL);
                    String code = Store.code(c);
                    if (code.length() == 0) return;
                    JSONObject o = new JSONObject();
                    o.put("code", code);
                    o.put("name", Store.myName(c));
                    o.put("phone", Store.myPhone(c));
                    o.put("email", Fb.email(c));
                    o.put("model", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL);
                    o.put("device_id", android.provider.Settings.Secure.getString(
                        c.getContentResolver(), android.provider.Settings.Secure.ANDROID_ID));
                    o.put("ts", System.currentTimeMillis() / 1000);
                    long exp = expiry(c);
                    if (exp > 0) o.put("expires", exp);
                    o.put("registered", registeredAt(c));
                    // Session token: newest device wins, old device auto-logs out
                    String email = Fb.email(c);
                    if (email.length() > 0) {
                        String myId = android.provider.Settings.Secure.getString(
                            c.getContentResolver(), android.provider.Settings.Secure.ANDROID_ID);
                        java.util.List<String[]> sess = Mqtt.collect(new String[]{
                            "shmira1/session-" + hash(email.toLowerCase())}, 4000);
                        for (String[] m : sess) {
                            try {
                                JSONObject so = new JSONObject(m[1]);
                                if (!myId.equals(so.optString("device_id"))
                                        && so.optLong("ts", 0) > c.getSharedPreferences(
                                            "shmira_session", Context.MODE_PRIVATE).getLong("ts", 0)) {
                                    c.getSharedPreferences("shmira_session", Context.MODE_PRIVATE)
                                        .edit().putBoolean("kicked", true).apply();
                                }
                            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                        }
                        if (!c.getSharedPreferences("shmira_session", Context.MODE_PRIVATE)
                                .getBoolean("kicked", false)) {
                            JSONObject so = new JSONObject();
                            so.put("device_id", myId);
                            so.put("ts", System.currentTimeMillis());
                            Mqtt.publish("shmira1/session-" + hash(email.toLowerCase()),
                                so.toString(), true);
                            c.getSharedPreferences("shmira_session", Context.MODE_PRIVATE)
                                .edit().putLong("ts", so.optLong("ts")).apply();
                        }
                    }
                    Mqtt.publish("shmira1/reg-" + hash(main.toLowerCase()) + "/" + hash(code),
                            o.toString(), true);
                    o.put("main", main);
                    o.put("protection", Store.protectionOn(c));
                    Fs.writeDevice(c, code, o);
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            }
        }).start();
    }

    /** Guardian fetches protected devices registered under this account. */
    public static void checkPhoneTaken(final Context c, final String phone, final Callback cb) {
        new Thread(new Runnable() {
            public void run() {
                boolean taken = false;
                try {
                    List<String[]> msgs = Mqtt.collect(new String[]{
                        "shmira1/reg-" + hash(MAIN_EMAIL) + "/+"}, 6000);
                    for (String[] m : msgs) {
                        try {
                            JSONObject o = new JSONObject(m[1]);
                            if (phone.equals(o.optString("phone"))
                                    && !Store.code(c).equals(o.optString("code"))) {
                                taken = true;
                            }
                        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                    }
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                cb.done(taken, null, "");
            }
        }).start();
    }
    public static void fetchRegistrations(final Context c, final Callback cb) {
        new Thread(new Runnable() {
            public void run() {
                int added = 0;
                try {
                    String me = Fb.email(c);
                    if (me.length() == 0) me = Account.user(c);
                    List<String[]> msgs = Mqtt.collect(
                            new String[]{"shmira1/reg-" + hash(me.toLowerCase()) + "/+"}, 6000);
                    // Keep only newest registration per user name
                    java.util.Map<String, JSONObject> newest =
                        new java.util.HashMap<String, JSONObject>();
                    for (String[] m : msgs) {
                        try {
                            JSONObject o = new JSONObject(m[1]);
                            String key = o.optString("email") + "|" + o.optString("device_id", o.optString("name"));
                            JSONObject prev = newest.get(key);
                            if (prev == null || o.optLong("ts", 0) > prev.optLong("ts", 0)) {
                                newest.put(key, o);
                            }
                        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                    }
                    for (JSONObject o : newest.values()) {
                        String[] m = new String[]{"", o.toString()};
                        try {
                            String code = o.optString("code");
                            if (code.length() == 0) continue;
                            // Dedupe: same user re-registering replaces old entry
                            org.json.JSONArray devs = Store.devices(c);
                            for (int i = 0; i < devs.length(); i++) {
                                org.json.JSONObject d = devs.optJSONObject(i);
                                if (d == null) continue;
                                String dc = d.optString("code");
                                if (!dc.equals(code)
                                        && ((o.optString("device_id").length() > 0
                                                && d.optString("device_id").equals(o.optString("device_id")))
                                            || (o.optString("email").length() > 0
                                                && d.optString("username").equals(o.optString("email"))))) {
                                    Store.removeDevice(c, dc);
                                }
                            }
                            int before = Store.devices(c).length();
                            Store.addDevice(c, code, o.optString("name"), o.optString("phone"));
                            Store.updateDeviceUsername(c, code, o.optString("email"));
                            Store.updateDeviceId(c, code, o.optString("device_id"));
                            Store.setDeviceSubscription(c, code,
                                    o.optLong("registered", o.optLong("ts", 0)),
                                    o.optLong("expires", 0));
                            if (Store.devices(c).length() > before) {
                                added++;
                                android.content.SharedPreferences sp =
                                    c.getSharedPreferences("shmira_seen_reg", Context.MODE_PRIVATE);
                                java.util.Set<String> seen = new java.util.HashSet<String>(
                                    sp.getStringSet("seen", new java.util.HashSet<String>()));
                                String regKey = o.optString("email") + "|" + o.optString("device_id");
                                if (!seen.contains(regKey)) {
                                    seen.add(regKey);
                                    sp.edit().putStringSet("seen", seen).apply();
                                    Store.addNotification(c, "registration",
                                        "משתמש חדש נרשם ✓",
                                        o.optString("name") + " • " + o.optString("email"));
                                }
                            }
                        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                    }
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                if (cb != null) cb.done(true, null, String.valueOf(added));
            }
        }).start();
    }

    public static void setSubscription(Context c, int days) {
        long now = System.currentTimeMillis() / 1000;
        long exp = days <= 0 ? 0 : now + days * 86400L;
        c.getSharedPreferences("shmira_invite", Context.MODE_PRIVATE).edit()
                .putLong("expires", exp).putLong("registered", now)
                .putInt("days", days).apply();
    }
    public static long expiry(Context c) {
        return c.getSharedPreferences("shmira_invite", Context.MODE_PRIVATE)
                .getLong("expires", 0);
    }
    public static long registeredAt(Context c) {
        return c.getSharedPreferences("shmira_invite", Context.MODE_PRIVATE)
                .getLong("registered", 0);
    }
    public static boolean expired(Context c) {
        long exp = expiry(c);
        return exp > 0 && System.currentTimeMillis() / 1000 > exp;
    }

    public static String kind(Context c) {
        return c.getSharedPreferences("shmira_invite", Context.MODE_PRIVATE)
                .getString("kind", "");
    }
}
