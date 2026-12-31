package com.shmira.app;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.security.MessageDigest;
import java.util.List;

/** Invite/activation codes issued by the main supervisor.
 *  kind=supervisor -> additional supervisor under main; kind=user -> new protected user. */
public class Invite {
    public static final String MAIN_EMAIL = Registry.MAIN_EMAIL;

    public interface Callback { void done(boolean ok, JSONObject invite, String message); }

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
                    o.put("status", "active");
                    if ("supervisor".equals(kind)) {
                        JSONArray devs = Store.devices(c);
                        JSONArray codes = new JSONArray();
                        for (int i = 0; i < devs.length(); i++) {
                            JSONObject d = devs.optJSONObject(i);
                            if (d != null) codes.put(d.optString("code"));
                        }
                        o.put("devices", codes);
                    }
                    boolean ok = true;
                    // Invite lives in Firestore config (write main-only,
                    // get-by-hash for signed-in users, list main-only in
                    // rules — invites cannot be enumerated).
                    try {
                        JSONObject inv = new JSONObject(o.toString());
                        // devices stays a real Firestore array (rules check
                        // membership for sub-supervisors).
                        Fs.writeDoc(c, "config", "invite-" + hash("invite:"
                            + code.toUpperCase().replace("-", "").trim()), inv);
                    } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                    if (cb != null) cb.done(ok, o, ok ? "הקוד פורסם" : "פרסום הקוד נכשל — בדוק אינטרנט");
                } catch (Exception e) {
                    if (cb != null) cb.done(false, null, "שגיאה: " + e.getMessage());
                }
            }
        }).start();
    }

    public static void verify(final Context c, final String code, final Callback cb) {
        // Firestore only; Google sign-in happens before code entry.
        Fs.getDoc(c, "config", "invite-" + hash("invite:"
                + code.toUpperCase().replace("-", "").trim()),
            new Fs.DocCallback() {
                public void done(JSONObject doc) {
                    if (doc != null && doc.has("kind")) {
                        if ("used".equals(doc.optString("kind")) || "used".equals(doc.optString("status"))) {
                            cb.done(false, null, "הקוד כבר נוצל או בוטל — בקש קוד חדש מהמפקח הראשי");
                            return;
                        }
                        long ts = doc.optLong("ts", 0);
                        if (ts > 0 && System.currentTimeMillis() / 1000 - ts > 7L * 24 * 3600) {
                            cb.done(false, null, "תוקף הקוד פג (7 ימים) — בקש קוד חדש");
                            return;
                        }
                        try {
                            String devs = doc.optString("devices");
                            if (devs.startsWith("["))
                                doc.put("devices", new JSONArray(devs));
                        } catch (Exception ignored) {}
                        cb.done(true, doc, "");
                        return;
                    }
                    cb.done(false, null,
                        "קוד לא נמצא — ודא שהתחברת קודם עם Google, בדוק את הקוד ונסה שוב");
                }
            });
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

    /** Burn a code after use / revoke it in Firestore. */
    public static void consume(final Context c, final String code) {
        try {
            JSONObject used = new JSONObject();
            // kind is preserved (supervisor/user) so rules can verify a
            // supervisor doc against the redeemed invite.
            used.put("status", "used");
            used.put("used_by", Fb.email(c).toLowerCase());
            used.put("used_ts", System.currentTimeMillis() / 1000);
            Fs.updateDoc(c, "config", "invite-" + hash("invite:"
                + code.toUpperCase().replace("-", "").trim()), used);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    /** Burn the invite, then (supervisor kind) auto-create
     *  supervisors/{email} with the shared device list. Sequential so the
     *  security rules can verify the doc against the redeemed invite. */
    public static String inviteHash(Context c) {
        return c.getSharedPreferences("shmira_invite", Context.MODE_PRIVATE)
            .getString("invite_hash", "");
    }

    public static void redeem(final Context c, final String code,
                              final JSONObject invite) {
        c.getSharedPreferences("shmira_invite", Context.MODE_PRIVATE).edit()
            .putString("invite_hash", hash("invite:"
                + code.toUpperCase().replace("-", "").trim())).apply();
        try {
            JSONObject used = new JSONObject();
            used.put("status", "used");
            used.put("used_by", Fb.email(c).toLowerCase());
            used.put("used_ts", System.currentTimeMillis() / 1000);
            final String docId = "invite-" + hash("invite:"
                + code.toUpperCase().replace("-", "").trim());
            Fs.updateDoc(c, "config", docId, used, new Fs.BoolCallback() {
                public void done(boolean ok) {
                    if (!ok || invite == null
                            || !"supervisor".equals(invite.optString("kind"))) return;
                    createSupervisorDoc(c, code, invite);
                }
            });
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    public static void createSupervisorDoc(final Context c, final String code,
                                           final JSONObject invite) {
        try {
            String email = Fb.email(c).toLowerCase();
            if (email.length() == 0) return;
            JSONArray devs = invite.optJSONArray("devices");
            if (devs == null) {
                devs = new JSONArray();
                String raw = invite.optString("devices");
                if (raw.startsWith("[")) {
                    try { devs = new JSONArray(raw); } catch (Exception ignored) {}
                }
            }
            JSONObject doc = new JSONObject();
            doc.put("email", email);
            doc.put("main", invite.optString("main", MAIN_EMAIL));
            doc.put("devices", devs);
            doc.put("invite_hash", hash("invite:"
                + code.toUpperCase().replace("-", "").trim()));
            doc.put("status", "active");
            doc.put("created_ts", System.currentTimeMillis() / 1000);
            Fs.writeDoc(c, "supervisors", email, doc);
            for (int i = 0; i < devs.length(); i++) {
                String dc = devs.optString(i);
                if (dc.length() > 0) Store.addDevice(c, dc, "");
            }
            Store.broadcast(c);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    /** Main supervisor: keep every sub-supervisor's shared list current. */
    public static void syncSupervisorDocs(final Context c) {
        final String me = Fb.email(c);
        if (!MAIN_EMAIL.equalsIgnoreCase(me)) return;
        Fs.queryEquals(c, "supervisors", "main", me, new Fs.DocsCallback() {
            public void done(java.util.List<JSONObject> docs) {
                try {
                    JSONArray codes = new JSONArray();
                    JSONArray devs = Store.devices(c);
                    for (int i = 0; i < devs.length(); i++) {
                        JSONObject d = devs.optJSONObject(i);
                        if (d != null && d.optString("code").length() > 0)
                            codes.put(d.optString("code"));
                    }
                    for (JSONObject doc : docs) {
                        String email = doc.optString("email",
                            doc.optString("_doc_id")).toLowerCase();
                        if (email.length() == 0) continue;
                        JSONArray cur = doc.optJSONArray("devices");
                        if (cur != null && cur.toString().equals(codes.toString()))
                            continue;
                        JSONObject upd = new JSONObject();
                        upd.put("devices", codes);
                        upd.put("updated_ts", System.currentTimeMillis() / 1000);
                        Fs.updateDoc(c, "supervisors", email, upd);
                    }
                } catch (Exception ignored) {
                    android.util.Log.w("Shmira", "ignored", ignored);
                }
            }
        });
    }

    /** Sub-supervisor: load my shared device codes from supervisors/{me}. */
    public static void fetchSupervisorDevices(final Context c, final Callback cb) {
        String me = Fb.email(c).toLowerCase();
        if (me.length() == 0) { if (cb != null) cb.done(true, null, "0"); return; }
        Fs.getDoc(c, "supervisors", me, new Fs.DocCallback() {
            public void done(JSONObject doc) {
                int added = 0;
                try {
                    if (doc != null) {
                        JSONArray devs = doc.optJSONArray("devices");
                        if (devs == null && doc.optString("devices").startsWith("["))
                            devs = new JSONArray(doc.optString("devices"));
                        if (devs != null) {
                            int before = Store.devices(c).length();
                            for (int i = 0; i < devs.length(); i++) {
                                String dc = devs.optString(i);
                                if (dc.length() > 0) Store.addDevice(c, dc, "");
                            }
                            added = Store.devices(c).length() - before;
                        }
                    }
                } catch (Exception ignored) {
                    android.util.Log.w("Shmira", "ignored", ignored);
                }
                Store.broadcast(c);
                if (cb != null) cb.done(true, doc, String.valueOf(added));
            }
        });
    }

    // ---- one account = one protected device (Firestore session) ----
    public static String sessionToken(Context c) {
        return c.getSharedPreferences("shmira_session", Context.MODE_PRIVATE)
            .getString("token", "");
    }
    public static boolean kicked(Context c) {
        return c.getSharedPreferences("shmira_session", Context.MODE_PRIVATE)
            .getBoolean("kicked", false);
    }
    private static String deviceId(Context c) {
        try {
            String id = android.provider.Settings.Secure.getString(
                c.getContentResolver(), android.provider.Settings.Secure.ANDROID_ID);
            return id == null ? "" : id;
        } catch (Exception e) { return ""; }
    }
    /** Claim the account for this device (activation / explicit login).
     *  Any other device holding the account gets kicked on its next poll. */
    public static void claimSession(final Context c) {
        try {
            String email = Fb.email(c).toLowerCase();
            if (email.length() == 0) return;
            String token = java.util.UUID.randomUUID().toString();
            c.getSharedPreferences("shmira_session", Context.MODE_PRIVATE).edit()
                .putString("token", token).putBoolean("kicked", false).apply();
            JSONObject doc = new JSONObject();
            doc.put("email", email);
            doc.put("token", token);
            doc.put("device_id", deviceId(c));
            doc.put("code", Store.code(c));
            doc.put("role", Store.ROLE_PROTECTED);
            doc.put("ts", System.currentTimeMillis());
            Fs.writeDoc(c, "sessions", email, doc);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
    /** Poll: if another device claimed the account, mark kicked. A missing
     *  session doc (migration) is claimed by this device once. */
    public static void checkSession(final Context c) {
        final String email = Fb.email(c).toLowerCase();
        if (email.length() == 0) return;
        Fs.getDoc(c, "sessions", email, new Fs.DocCallback() {
            public void done(JSONObject doc) {
                try {
                    String mine = sessionToken(c);
                    if (doc == null || doc.optString("token").length() == 0) {
                        if (!kicked(c)) claimSession(c);
                        return;
                    }
                    boolean otherDevice = !deviceId(c).equals(doc.optString("device_id"));
                    if (otherDevice && !doc.optString("token").equals(mine)) {
                        if (!kicked(c)) {
                            c.getSharedPreferences("shmira_session",
                                    Context.MODE_PRIVATE).edit()
                                .putBoolean("kicked", true).apply();
                            Store.log(c, "החשבון עבר למכשיר אחר — המכשיר הזה נותק");
                            Store.addNotification(c, "connection",
                                "החשבון עבר למכשיר אחר",
                                "המכשיר הזה נותק. בקש קוד חדש מהמפקח כדי לחזור.");
                            Store.broadcast(c);
                        }
                    } else if (kicked(c) && doc.optString("token").equals(mine)) {
                        c.getSharedPreferences("shmira_session",
                                Context.MODE_PRIVATE).edit()
                            .putBoolean("kicked", false).apply();
                        Store.broadcast(c);
                    }
                } catch (Exception ignored) {
                    android.util.Log.w("Shmira", "ignored", ignored);
                }
            }
        });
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
        final String main = c.getSharedPreferences("shmira_invite", Context.MODE_PRIVATE)
                .getString("main", MAIN_EMAIL);
        final String code = Store.code(c);
        if (code.length() == 0) return;
        Fs.getDoc(c, "devices", code, new Fs.DocCallback() {
            public void done(JSONObject existing) {
                try {
                    JSONObject o = new JSONObject();
                    o.put("code", code);
                    o.put("name", Store.myName(c));
                    o.put("phone", Store.myPhone(c));
                    o.put("email", Fb.email(c));
                    o.put("model", android.os.Build.MANUFACTURER + " "
                        + android.os.Build.MODEL);
                    o.put("device_id", android.provider.Settings.Secure.getString(
                        c.getContentResolver(),
                        android.provider.Settings.Secure.ANDROID_ID));
                    o.put("ts", System.currentTimeMillis() / 1000);
                    o.put("session_token", sessionToken(c));
                    o.put("main", main);
                    o.put("protection", Store.protectionOn(c));
                    o.put("accessibility", Store.accessibilityOn(c));
                    o.put("device_admin", Store.deviceAdminOn(c));
                    String rch = Store.requestCodeHash(c);
                    if (rch.length() > 0) o.put("req_code_hash", rch);
                    if (existing == null) {
                        // First registration: include subscription so the
                        // server doc is the source of truth from day one.
                        long exp = expiry(c);
                        if (exp > 0) o.put("expires", exp);
                        o.put("registered", registeredAt(c));
                        // Proof for rules: device creation is tied to the
                        // burned invite (kind/days/used_by checked there),
                        // so a self-created device cannot claim a long or
                        // unlimited subscription.
                        if (inviteHash(c).length() > 0)
                            o.put("invite_hash", inviteHash(c));
                        Fs.writeDevice(c, code, o);
                    } else {
                        // Existing doc: partial update only. expires /
                        // registered are server-owned (supervisor writes
                        // them); the protected side must not rewrite them.
                        adoptServerSubscription(c, existing);
                        Fs.updateDoc(c, "devices", code, o);
                    }
                } catch (Exception ignored) {
                    android.util.Log.w("Shmira", "ignored", ignored);
                }
            }
        });
    }

    /** Guardian fetches protected devices registered under this account. */
    public static void checkPhoneTaken(final Context c, final String phone, final Callback cb) {
        // Firestore: devices where phone == phone (main supervisor reads all;
        // others get an empty result and the check passes, as before on error).
        Fs.queryEquals(c, "devices", "phone", phone, new Fs.DocsCallback() {
            public void done(java.util.List<JSONObject> docs) {
                boolean taken = false;
                for (JSONObject o : docs) {
                    if (!Store.code(c).equals(o.optString("code"))) taken = true;
                }
                cb.done(taken, null, "");
            }
        });
    }
    public static void fetchRegistrations(final Context c, final Callback cb) {
        // Firestore: devices where
        // main == my email, merged with email+device_id dedupe.
        final String meFs = Fb.email(c);
        if (meFs.length() == 0) {
            if (cb != null) cb.done(true, null, "0");
            return;
        }
        if (!MAIN_EMAIL.equalsIgnoreCase(meFs)) {
            fetchSupervisorDevices(c, cb);
            return;
        }
        Fs.queryEquals(c, "devices", "main", meFs, new Fs.DocsCallback() {
            public void done(java.util.List<JSONObject> docs) {
                int added = 0;
                try { added = processRegistrations(c, docs); }
                catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                syncSupervisorDocs(c);
                Store.broadcast(c);
                if (cb != null) cb.done(true, null, String.valueOf(added));
            }
        });
    }


    /** Merge registration docs (Firestore) into the
     *  local device list with email+device_id dedupe. Returns added count. */
    static int processRegistrations(Context c, java.util.List<JSONObject> regs) {
        int added = 0;
        // Keep only newest registration per email+device
        java.util.Map<String, JSONObject> newest =
            new java.util.HashMap<String, JSONObject>();
        for (JSONObject o : regs) {
            String key = o.optString("email") + "|"
                + o.optString("device_id", o.optString("name"));
            JSONObject prev = newest.get(key);
            if (prev == null || o.optLong("ts", 0) > prev.optLong("ts", 0))
                newest.put(key, o);
        }
        for (JSONObject o : newest.values()) {
            try {
                            String code = o.optString("code");
                            if (code.length() == 0) continue;
                            // Bare stale doc (no email/device_id) for a device
                            // that already has a full record: don't re-add it.
                            if (o.optString("email").length() == 0
                                    && o.optString("device_id").length() == 0
                                    && Store.hasFullDeviceNamed(c,
                                        o.optString("name"), code)) continue;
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
        return added;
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
    /** Trusted now (epoch sec): the later of the device clock and the
     *  last server time we saw plus elapsed real time since. Moving the
     *  phone clock backwards cannot extend a subscription. */
    public static long trustedNowSec(Context c) {
        long device = System.currentTimeMillis() / 1000;
        android.content.SharedPreferences p =
            c.getSharedPreferences("shmira_invite", Context.MODE_PRIVATE);
        long server = p.getLong("server_epoch", 0);
        long elapsedAt = p.getLong("server_elapsed", 0);
        if (server <= 0) return device;
        long est = server + Math.max(0,
            (android.os.SystemClock.elapsedRealtime() - elapsedAt) / 1000);
        return Math.max(device, est);
    }

    public static void noteServerTime(Context c, long epochSec) {
        if (epochSec <= 0) return;
        c.getSharedPreferences("shmira_invite", Context.MODE_PRIVATE).edit()
            .putLong("server_epoch", epochSec)
            .putLong("server_elapsed",
                android.os.SystemClock.elapsedRealtime()).apply();
    }

    /** Adopt subscription expiry from the server device doc (server wins
     *  over local). updateTime is Firestore server time. */
    public static void adoptServerSubscription(Context c, JSONObject doc) {
        try {
            if (doc == null) return;
            String upd = doc.optString("_update_time");
            if (upd.length() >= 19) {
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(
                    "yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US);
                f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                noteServerTime(c, f.parse(upd.substring(0, 19)).getTime() / 1000);
            }
            if (doc.has("expires")) {
                c.getSharedPreferences("shmira_invite", Context.MODE_PRIVATE)
                    .edit().putLong("expires", doc.optLong("expires", 0))
                    .putLong("registered", doc.optLong("registered",
                        registeredAt(c))).apply();
            }
        } catch (Exception ignored) {
            android.util.Log.w("Shmira", "ignored", ignored);
        }
    }

    public static boolean expired(Context c) {
        long exp = expiry(c);
        return exp > 0 && trustedNowSec(c) > exp;
    }

    public static String kind(Context c) {
        return c.getSharedPreferences("shmira_invite", Context.MODE_PRIVATE)
                .getString("kind", "");
    }
}
