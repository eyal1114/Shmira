package com.shmira.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Supervisor accounts (prototype).
 *
 * A supervisor account (username + password) can log in from any phone and
 * gets its supervised-device list back. The account payload is encrypted
 * with a key derived from the password (PBKDF2 + AES-GCM) and synced via
 * the relay topic derived from username+password, so only the account
 * holder can read it. The main supervisor can invite additional
 * supervisors: they register with an invite code, the main supervisor
 * approves them in-app, and they receive the shared device list.
 *
 * Commercial version must move this to our own server with real auth.
 */
public final class Account {
    public interface Callback {
        void done(boolean ok, String message);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("shmira", Context.MODE_PRIVATE);
    }

    public static String user(Context c) { return prefs(c).getString("acc_user", ""); }
    public static String pass(Context c) { return prefs(c).getString("acc_pass", ""); }
    public static boolean isMain(Context c) { return prefs(c).getBoolean("acc_main", false); }
    public static boolean pendingApproval(Context c) {
        return prefs(c).getBoolean("acc_pending", false);
    }
    public static String approvedBy(Context c) { return prefs(c).getString("acc_by", ""); }

    public static void setAccount(Context c, String user, String pass, boolean main) {
        prefs(c).edit().putString("acc_user", user.trim().toLowerCase())
            .putString("acc_pass", pass)
            .putBoolean("acc_main", main)
            .putBoolean("acc_pending", false)
            .apply();
    }
    public static void setPending(Context c, String mainUser) {
        prefs(c).edit().putBoolean("acc_pending", true)
            .putString("acc_by", mainUser.trim().toLowerCase()).apply();
    }
    public static void clearPending(Context c) {
        prefs(c).edit().putBoolean("acc_pending", false).apply();
    }
    public static void logout(Context c) {
        prefs(c).edit().remove("acc_user").remove("acc_pass")
            .remove("acc_main").remove("acc_pending").remove("acc_by").apply();
    }

    public static JSONArray invites(Context c) {
        try { return new JSONArray(prefs(c).getString("acc_invites", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }
    public static String newInvite(Context c) {
        String code = Store.newCode().substring(0, 8);
        try {
            JSONArray a = invites(c);
            a.put(code);
            prefs(c).edit().putString("acc_invites", a.toString()).apply();
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        return code;
    }
    public static boolean inviteValid(Context c, String code) {
        JSONArray a = invites(c);
        String n = Store.normalizeCode(code);
        for (int i = 0; i < a.length(); i++) {
            if (a.optString(i).equals(n)) return true;
        }
        return false;
    }
    public static void consumeInvite(Context c, String code) {
        try {
            JSONArray a = invites(c); JSONArray out = new JSONArray();
            String n = Store.normalizeCode(code);
            for (int i = 0; i < a.length(); i++) {
                if (!a.optString(i).equals(n)) out.put(a.get(i));
            }
            prefs(c).edit().putString("acc_invites", out.toString()).apply();
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    public static JSONArray supervisors(Context c) {
        try { return new JSONArray(prefs(c).getString("acc_supervisors", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }
    public static void addSupervisor(Context c, JSONObject sup) {
        try {
            JSONArray a = supervisors(c);
            for (int i = 0; i < a.length(); i++) {
                if (a.getJSONObject(i).optString("user").equals(sup.optString("user"))) return;
            }
            a.put(sup);
            prefs(c).edit().putString("acc_supervisors", a.toString()).apply();
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    // ---------- topics ----------
    private static String accountTopic(String user, String pass) {
        return "shmira-acc-" + Store.sha256("acc:" + user.trim().toLowerCase()
            + ":" + Store.sha256(pass)).substring(0, 36);
    }
    private static String inviteTopic(String mainUser) {
        return "shmira-inv-" + Store.sha256("inv:" + mainUser.trim().toLowerCase()).substring(0, 36);
    }
    private static String approvalTopic(String user) {
        return "shmira-apr-" + Store.sha256("apr:" + user.trim().toLowerCase()).substring(0, 36);
    }

    // ---------- crypto ----------
    private static SecretKeySpec key(String user, String pass) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pass.toCharArray(),
            ("shmira:" + user.trim().toLowerCase()).getBytes(StandardCharsets.UTF_8),
            60000, 256);
        byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).getEncoded();
        return new SecretKeySpec(k, "AES");
    }
    private static String encrypt(String user, String pass, String plain) throws Exception {
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key(user, pass), new GCMParameterSpec(128, iv));
        byte[] ct = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] out = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, out, 0, iv.length);
        System.arraycopy(ct, 0, out, iv.length, ct.length);
        return Base64.encodeToString(out, Base64.NO_WRAP);
    }
    private static String decrypt(String user, String pass, String data) throws Exception {
        byte[] all = Base64.decode(data, Base64.NO_WRAP);
        byte[] iv = new byte[12];
        System.arraycopy(all, 0, iv, 0, 12);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(user, pass), new GCMParameterSpec(128, iv));
        return new String(cipher.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
    }

    // ---------- relay (MQTT, retained) ----------
    private static void post(String topic, JSONObject msg) {
        Mqtt.publish("shmira1/" + topic, msg.toString(), true);
    }

    private static List<JSONObject> fetch(String topic) {
        List<JSONObject> out = new ArrayList<JSONObject>();
        for (String[] pair : Mqtt.collect(new String[]{"shmira1/" + topic}, 4000)) {
            try { out.add(new JSONObject(pair[1])); } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        }
        return out;
    }

    // ---------- account sync ----------
    /** Publish the encrypted account payload (devices, invites, identity). */
    public static void publishSync(final Context c) {
        if (user(c).length() == 0) return;
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                try {
                    JSONObject payload = new JSONObject();
                    payload.put("devices", Store.devices(app));
                    payload.put("invites", invites(app));
                    payload.put("supervisors", supervisors(app));
                    payload.put("main", isMain(app));
                    payload.put("name", Store.myName(app));
                    payload.put("phone", Store.myPhone(app));
                    payload.put("ts", System.currentTimeMillis());
                    JSONObject msg = new JSONObject();
                    msg.put("type", "account_sync");
                    msg.put("data", encrypt(user(app), pass(app), payload.toString()));
                    post(accountTopic(user(app), pass(app)), msg);
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            }
        }).start();
    }

    /** Login: fetch + decrypt the account payload. ok=false if not found/wrong password. */
    public static void login(final Context c, final String user, final String pass,
                             final Callback cb) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                JSONObject best = null;
                for (JSONObject msg : fetch(accountTopic(user, pass))) {
                    if (!"account_sync".equals(msg.optString("type"))) continue;
                    try {
                        JSONObject payload = new JSONObject(
                            decrypt(user, pass, msg.optString("data")));
                        if (best == null || payload.optLong("ts") > best.optLong("ts")) {
                            best = payload;
                        }
                    } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                }
                if (best == null) {
                    cb.done(false, "לא נמצא חשבון עם השם והסיסמה האלה");
                    return;
                }
                try {
                    JSONArray devs = best.optJSONArray("devices");
                    if (devs != null) {
                        for (int i = 0; i < devs.length(); i++) {
                            JSONObject d = devs.getJSONObject(i);
                            Store.addDevice(app, d.optString("code"), d.optString("name"));
                            Store.updateDeviceIdentity(app, d.optString("code"),
                                d.optString("owner"), d.optString("phone"));
                        }
                    }
                    prefs(app).edit()
                        .putString("acc_invites",
                            best.optJSONArray("invites") == null ? "[]"
                                : best.optJSONArray("invites").toString())
                        .putString("acc_supervisors",
                            best.optJSONArray("supervisors") == null ? "[]"
                                : best.optJSONArray("supervisors").toString())
                        .apply();
                    if (best.optString("name").length() > 0) {
                        Store.setRegistration(app, best.optString("name"),
                            best.optString("phone"));
                    }
                    setAccount(app, user, pass, best.optBoolean("main"));
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                cb.done(true, "מחובר כ־" + user);
            }
        }).start();
    }

    // ---------- protected user account ----------
    /** Publish the protected account payload (pairing code + identity). */
    public static void publishProtectedSync(final Context c) {
        if (user(c).length() == 0) return;
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                try {
                    JSONObject payload = new JSONObject();
                    payload.put("kind", "protected");
                    payload.put("code", Store.code(app));
                    payload.put("name", Store.myName(app));
                    payload.put("phone", Store.myPhone(app));
                    payload.put("ts", System.currentTimeMillis());
                    JSONObject msg = new JSONObject();
                    msg.put("type", "account_sync");
                    msg.put("data", encrypt(user(app), pass(app), payload.toString()));
                    post(accountTopic(user(app), pass(app)), msg);
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            }
        }).start();
    }

    /** Protected login: restore pairing code + identity from the account. */
    public static void loginProtected(final Context c, final String user, final String pass,
                                      final Callback cb) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                JSONObject best = null;
                for (JSONObject msg : fetch(accountTopic(user, pass))) {
                    if (!"account_sync".equals(msg.optString("type"))) continue;
                    try {
                        JSONObject payload = new JSONObject(
                            decrypt(user, pass, msg.optString("data")));
                        if (!"protected".equals(payload.optString("kind"))) continue;
                        if (best == null || payload.optLong("ts") > best.optLong("ts")) {
                            best = payload;
                        }
                    } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                }
                if (best == null) {
                    cb.done(false, "לא נמצא משתמש מפוקח עם השם והסיסמה האלה");
                    return;
                }
                if (best.optString("code").length() > 0) {
                    Store.setCode(app, best.optString("code"));
                }
                if (best.optString("name").length() > 0) {
                    Store.setRegistration(app, best.optString("name"),
                        best.optString("phone"));
                }
                setAccount(app, user, pass, false);
                cb.done(true, "מחובר כ־" + user);
            }
        }).start();
    }

    // ---------- invites / approval ----------
    public static void sendInviteRequest(final Context c, final String mainUser,
                                         final String inviteCode) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                try {
                    JSONObject msg = new JSONObject();
                    msg.put("type", "invite_request");
                    msg.put("user", user(app));
                    msg.put("name", Store.myName(app));
                    msg.put("phone", Store.myPhone(app));
                    msg.put("invite", Store.normalizeCode(inviteCode));
                    msg.put("ts", System.currentTimeMillis());
                    post(inviteTopic(mainUser), msg);
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            }
        }).start();
    }

    /** Main supervisor: fetch pending invite requests that match my invite codes. */
    public static void fetchInviteRequests(final Context c, final Callback cb) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                JSONArray pending = new JSONArray();
                java.util.HashSet<String> seen = new java.util.HashSet<String>();
                for (JSONObject msg : fetch(inviteTopic(user(app)))) {
                    if (!"invite_request".equals(msg.optString("type"))) continue;
                    if (!inviteValid(app, msg.optString("invite"))) continue;
                    String u = msg.optString("user");
                    if (seen.contains(u)) continue;
                    seen.add(u);
                    pending.put(msg);
                }
                prefs(app).edit().putString("acc_pending_reqs", pending.toString()).apply();
                cb.done(true, String.valueOf(pending.length()));
            }
        }).start();
    }

    public static JSONArray pendingRequests(Context c) {
        try { return new JSONArray(prefs(c).getString("acc_pending_reqs", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }

    /** Main supervisor approves: share current device list with the new supervisor. */
    public static void approveSupervisor(final Context c, final JSONObject req) {
        final Context app = c.getApplicationContext();
        consumeInvite(app, req.optString("invite"));
        try {
            JSONObject sup = new JSONObject();
            sup.put("user", req.optString("user"));
            sup.put("name", req.optString("name"));
            sup.put("phone", req.optString("phone"));
            addSupervisor(app, sup);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        // drop from pending list
        try {
            JSONArray pending = pendingRequests(app);
            JSONArray out = new JSONArray();
            for (int i = 0; i < pending.length(); i++) {
                if (!pending.getJSONObject(i).optString("user")
                        .equals(req.optString("user"))) out.put(pending.get(i));
            }
            prefs(app).edit().putString("acc_pending_reqs", out.toString()).apply();
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        new Thread(new Runnable() {
            public void run() {
                try {
                    JSONObject msg = new JSONObject();
                    msg.put("type", "approved");
                    msg.put("main", user(app));
                    msg.put("devices", Store.devices(app));
                    msg.put("ts", System.currentTimeMillis());
                    post(approvalTopic(req.optString("user")), msg);
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                publishSync(app);
            }
        }).start();
    }

    public static void denySupervisor(final Context c, final JSONObject req) {
        final Context app = c.getApplicationContext();
        consumeInvite(app, req.optString("invite"));
        try {
            JSONArray pending = pendingRequests(app);
            JSONArray out = new JSONArray();
            for (int i = 0; i < pending.length(); i++) {
                if (!pending.getJSONObject(i).optString("user")
                        .equals(req.optString("user"))) out.put(pending.get(i));
            }
            prefs(app).edit().putString("acc_pending_reqs", out.toString()).apply();
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        new Thread(new Runnable() {
            public void run() {
                try {
                    JSONObject msg = new JSONObject();
                    msg.put("type", "denied");
                    msg.put("main", user(app));
                    post(approvalTopic(req.optString("user")), msg);
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                publishSync(app);
            }
        }).start();
    }

    /** New supervisor: check whether the main supervisor approved me. */
    public static void checkApproval(final Context c, final Callback cb) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                JSONObject best = null;
                for (JSONObject msg : fetch(approvalTopic(user(app)))) {
                    String t = msg.optString("type");
                    if (!"approved".equals(t) && !"denied".equals(t)) continue;
                    if (best == null || msg.optLong("ts") > best.optLong("ts")) best = msg;
                }
                if (best == null) {
                    cb.done(false, "עוד לא התקבל אישור מהמפקח הראשי");
                    return;
                }
                if ("denied".equals(best.optString("type"))) {
                    cb.done(false, "הבקשה נדחתה על ידי המפקח הראשי");
                    return;
                }
                try {
                    JSONArray devs = best.optJSONArray("devices");
                    if (devs != null) {
                        for (int i = 0; i < devs.length(); i++) {
                            JSONObject d = devs.getJSONObject(i);
                            Store.addDevice(app, d.optString("code"), d.optString("name"));
                            Store.updateDeviceIdentity(app, d.optString("code"),
                                d.optString("owner"), d.optString("phone"));
                        }
                    }
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                clearPending(app);
                publishSync(app);
                cb.done(true, "אושרת על ידי המפקח הראשי");
            }
        }).start();
    }
}
