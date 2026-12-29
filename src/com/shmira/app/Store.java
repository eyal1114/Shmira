package com.shmira.app;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.MediaStore;
import android.provider.Settings;
import android.telephony.TelephonyManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class Store {
    public static final String ROLE_PROTECTED = "protected";
    public static final String ROLE_GUARDIAN = "guardian";
    public static final String ACTION_UPDATE = "com.shmira.app.UPDATE";

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("shmira", Context.MODE_PRIVATE);
    }

    public static String role(Context c) { return prefs(c).getString("role", ""); }
    public static void setRole(Context c, String r) { prefs(c).edit().putString("role", r).apply(); }
    public static String code(Context c) { return prefs(c).getString("code", ""); }
    public static void setCode(Context c, String code) { prefs(c).edit().putString("code", normalizeCode(code)).apply(); }
    public static boolean protectionOn(Context c) { return prefs(c).getBoolean("protection_on", false); }
    public static void setProtectionOn(Context c, boolean on) { prefs(c).edit().putBoolean("protection_on", on).apply(); }
    public static boolean guardianConnected(Context c) { return prefs(c).getBoolean("guardian_connected", false); }
    public static void setGuardianConnected(Context c, boolean on) { prefs(c).edit().putBoolean("guardian_connected", on).apply(); }
    public static String deviceName(Context c) {
        String n = prefs(c).getString("device_name", "");
        if (n.length() == 0) {
            n = android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL;
        }
        return n;
    }
    public static void setDeviceName(Context c, String n) { prefs(c).edit().putString("device_name", n.trim()).apply(); }
    public static String guardianStatus(Context c) { return prefs(c).getString("guardian_status", ""); }
    public static void setGuardianStatus(Context c, String s) { prefs(c).edit().putString("guardian_status", s).apply(); }

    public static String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.US).replaceAll("[^A-Z0-9]", "");
    }

    public static String displayCode(String code) {
        String n = normalizeCode(code);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n.length(); i++) {
            if (i > 0 && i % 4 == 0) sb.append('-');
            sb.append(n.charAt(i));
        }
        return sb.toString();
    }

    public static String newCode() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 16; i++) sb.append(alphabet.charAt(r.nextInt(alphabet.length())));
        return sb.toString();
    }

    public static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.US, "%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    public static String topic(Context c) { return topicFor(code(c)); }
    public static String topicFor(String code) {
        return "shmira1-" + sha256("shmira:" + normalizeCode(code)).substring(0, 36);
    }

    // ---- registration (name + phone, asked on fresh install) ----
    public static String myName(Context c) { return prefs(c).getString("my_name", ""); }
    public static String myPhone(Context c) { return prefs(c).getString("my_phone", ""); }
    public static void setMyPhone(Context c, String phone) {
        prefs(c).edit().putString("my_phone", phone).apply();
    }
    public static boolean registered(Context c) { return myName(c).length() > 0; }
    public static void setRegistration(Context c, String name, String phone) {
        prefs(c).edit().putString("my_name", name.trim())
            .putString("my_phone", phone.trim()).apply();
        if (deviceName(c).equals(android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL)
                || prefs(c).getString("device_name", "").length() == 0) {
            setDeviceName(c, name.trim());
        }
    }

    // ---- guardian: multiple protected devices ----
    public static JSONArray devices(Context c) {
        try { return new JSONArray(prefs(c).getString("devices", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }
    private static void saveDevices(Context c, JSONArray a) {
        prefs(c).edit().putString("devices", a.toString()).apply();
    }
    /** Migrate the old single-device pairing into the devices list. */
    public static void migrateDevices(Context c) {
        if (!ROLE_GUARDIAN.equals(role(c))) return;
        if (devices(c).length() > 0) return;
        if (code(c).length() == 0) return;
        addDevice(c, code(c), "");
        setActiveCode(c, code(c));
    }
    public static void addDevice(Context c, String code, String name) {
        addDevice(c, code, name, "");
    }
    public static void setDeviceSubscription(Context c, String code, long registered, long expires) {
        try {
            JSONArray a = devices(c);
            for (int i = 0; i < a.length(); i++) {
                JSONObject ex = a.getJSONObject(i);
                if (ex.optString("code").equals(normalizeCode(code))) {
                    if (registered > 0) ex.put("registered", registered);
                    ex.put("expires", expires);
                    saveDevices(c, a); return;
                }
            }
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
    public static void addDevice(Context c, String code, String name, String phone) {
        try {
            String n = normalizeCode(code);
            JSONArray a = devices(c);
            for (int i = 0; i < a.length(); i++) {
                JSONObject ex = a.getJSONObject(i);
                if (ex.optString("code").equals(n)) {
                    if (name != null && name.length() > 0) ex.put("owner", name);
                    if (phone != null && phone.length() > 0) ex.put("phone", phone);
                    saveDevices(c, a);
                    return;
                }
            }
            JSONObject d = new JSONObject();
            d.put("code", n);
            d.put("name", "");
            d.put("owner", name == null ? "" : name);
            d.put("phone", phone == null ? "" : phone);
            d.put("status", "");
            d.put("last", 0);
            a.put(d);
            saveDevices(c, a);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
    public static void removeDevice(Context c, String code) {
        try {
            String n = normalizeCode(code);
            JSONArray a = devices(c); JSONArray out = new JSONArray();
            for (int i = 0; i < a.length(); i++) {
                if (!a.getJSONObject(i).optString("code").equals(n)) out.put(a.get(i));
            }
            saveDevices(c, out);
            if (n.equals(activeCode(c))) {
                setActiveCode(c, out.length() > 0 ? out.getJSONObject(0).optString("code") : "");
            }
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
    public static JSONObject device(Context c, String code) {
        JSONArray a = devices(c);
        String n = normalizeCode(code);
        for (int i = 0; i < a.length(); i++) {
            JSONObject d = a.optJSONObject(i);
            if (d != null && d.optString("code").equals(n)) return d;
        }
        return null;
    }
    public static void updateDeviceIdentity(Context c, String code, String owner, String phone) {
        try {
            if ((owner == null || owner.length() == 0) && (phone == null || phone.length() == 0)) return;
            JSONArray a = devices(c);
            for (int i = 0; i < a.length(); i++) {
                JSONObject d = a.getJSONObject(i);
                if (d.optString("code").equals(normalizeCode(code))) {
                    if (owner != null && owner.length() > 0) d.put("owner", owner);
                    if (phone != null && phone.length() > 0) d.put("phone", phone);
                }
            }
            saveDevices(c, a);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
    public static void updateDeviceUsername(Context c, String code, String username) {
        try {
            if (username == null || username.length() == 0) return;
            JSONArray a = devices(c);
            for (int i = 0; i < a.length(); i++) {
                JSONObject d = a.getJSONObject(i);
                if (d.optString("code").equals(normalizeCode(code))) {
                    d.put("username", username);
                }
            }
            saveDevices(c, a);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
    public static void updateDeviceId(Context c, String code, String deviceId) {
        try {
            if (deviceId == null || deviceId.length() == 0) return;
            JSONArray a = devices(c);
            for (int i = 0; i < a.length(); i++) {
                JSONObject d = a.getJSONObject(i);
                if (d.optString("code").equals(normalizeCode(code))) d.put("device_id", deviceId);
            }
            saveDevices(c, a);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
    public static void updateDevice(Context c, String code, String name, String status) {
        try {
            String n = normalizeCode(code);
            JSONArray a = devices(c);
            boolean found = false;
            for (int i = 0; i < a.length(); i++) {
                JSONObject d = a.getJSONObject(i);
                if (d.optString("code").equals(n)) {
                    if (name != null && name.length() > 0) d.put("name", name);
                    if (status != null && status.length() > 0) d.put("status", status);
                    d.put("last", System.currentTimeMillis());
                    d.put("fail", 0);
                    found = true;
                }
            }
            if (!found) {
                JSONObject d = new JSONObject();
                d.put("code", n); d.put("name", name == null ? "" : name);
                d.put("status", status == null ? "" : status);
                d.put("last", System.currentTimeMillis());
                a.put(d);
            }
            saveDevices(c, a);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
    public static String activeCode(Context c) {
        String a = prefs(c).getString("active_code", "");
        if (a.length() > 0) return a;
        JSONArray d = devices(c);
        return d.length() > 0 ? d.optJSONObject(0).optString("code") : code(c);
    }
    public static void setActiveCode(Context c, String code) {
        prefs(c).edit().putString("active_code", normalizeCode(code)).apply();
        setCode(c, code);
    }
    public static String deviceDisplayName(Context c, String code) {
        JSONObject d = device(c, code);
        if (d != null && d.optString("owner").length() > 0) return d.optString("owner");
        String name = d == null ? "" : d.optString("name");
        return name.length() > 0 ? name : "מכשיר " + displayCode(code).substring(0, 4);
    }
    public static void markDeviceCheckFailed(Context c, String code) {
        try {
            JSONArray a = devices(c);
            for (int i = 0; i < a.length(); i++) {
                JSONObject d = a.getJSONObject(i);
                if (d.optString("code").equals(normalizeCode(code))) {
                    d.put("fail", System.currentTimeMillis());
                }
            }
            saveDevices(c, a);
            broadcast(c);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
    public static String devicePhone(Context c, String code) {
        JSONObject d = device(c, code);
        return d == null ? "" : d.optString("phone");
    }

    // ---- heartbeat (protected side: last time the guardian answered) ----
    public static long lastGuardianSeen(Context c) { return prefs(c).getLong("last_guardian_seen", 0); }
    public static void noteGuardianSeen(Context c) {
        prefs(c).edit().putLong("last_guardian_seen", System.currentTimeMillis())
            .putBoolean("guardian_connected", true).apply();
    }
    public static boolean guardianLinkOk(Context c) {
        long last = lastGuardianSeen(c);
        return last > 0 && System.currentTimeMillis() - last < 16 * 60000L;
    }

    // ---- supervisor PIN (set remotely by guardian; protects local changes) ----
    public static boolean hasPin(Context c) { return prefs(c).getString("pin_hash", "").length() > 0; }
    public static void setPin(Context c, String pin) {
        prefs(c).edit().putString("pin_hash", pin == null || pin.length() == 0 ? "" : sha256("pin:" + pin)).apply();
    }
    public static boolean pinOk(Context c, String pin) {
        String h = prefs(c).getString("pin_hash", "");
        return h.length() == 0 || h.equals(sha256("pin:" + (pin == null ? "" : pin.trim())));
    }

    // ---- allowed apps ----
    public static Set<String> allowed(Context c) {
        return new HashSet<String>(prefs(c).getStringSet("allowed", new HashSet<String>()));
    }
    public static void setAllowed(Context c, Set<String> set) {
        prefs(c).edit().putStringSet("allowed", new HashSet<String>(set)).apply();
    }
    public static void setAppAllowed(Context c, String pkg, boolean allow) {
        Set<String> s = allowed(c);
        if (allow) s.add(pkg); else s.remove(pkg);
        setAllowed(c, s);
    }
    public static boolean isAllowed(Context c, String pkg) { return allowed(c).contains(pkg); }

    /**
     * Strict mode (0.5): when protection is on, EVERYTHING is blocked except
     * essentials (home, dialer, system UI) and what the supervisor approved.
     * No default-approved apps. One-time migration clears old defaults.
     */
    public static void ensureDefaults(Context c) {
        if (prefs(c).getBoolean("strict_v1", false)) return;
        if (ROLE_PROTECTED.equals(role(c))) {
            setAllowed(c, new HashSet<String>());
            log(c, "מצב הגנה מלא: כל האפליקציות חסומות עד אישור המפקח");
        }
        prefs(c).edit().putBoolean("strict_v1", true)
            .putBoolean("defaults_done", true).apply();
    }

    public static String defaultDialer(Context c) {
        try {
            TelephonyManager tm = (TelephonyManager) c.getSystemService(Context.TELECOM_SERVICE);
            // TelecomManager.getDefaultDialerPackage via reflection-free path:
            android.telecom.TelecomManager tcm =
                (android.telecom.TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
            String p = tcm == null ? null : tcm.getDefaultDialerPackage();
            return p == null ? "" : p;
        } catch (Exception e) { return ""; }
    }

    public static String defaultSms(Context c) {
        try {
            String p = android.provider.Telephony.Sms.getDefaultSmsPackage(c);
            return p == null ? "" : p;
        } catch (Exception e) { return ""; }
    }

    public static String cameraPackage(Context c) {
        try {
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            ResolveInfo ri = c.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            return ri == null || ri.activityInfo == null ? "" : ri.activityInfo.packageName;
        } catch (Exception e) { return ""; }
    }

    public static String homePackage(Context c) {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = c.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            return ri == null || ri.activityInfo == null ? "" : ri.activityInfo.packageName;
        } catch (Exception e) { return ""; }
    }

    public static boolean alwaysAllowed(Context c, String pkg) {
        if (pkg == null || pkg.length() == 0) return true;
        if (pkg.equals(c.getPackageName())) return true;
        if (pkg.equals("com.android.systemui")) return true;
        if (pkg.equals("android")) return true;
        if (pkg.equals(homePackage(c))) return true;
        if (pkg.equals(defaultDialer(c))) return true;
        if (pkg.equals("com.android.incallui") || pkg.equals("com.google.android.dialer")
                || pkg.equals("com.samsung.android.incallui")) return true;
        if (pkg.equals("com.google.android.permissioncontroller")
                || pkg.equals("com.android.permissioncontroller")) return true;
        // Keyboards are always allowed
        if (pkg.equals("com.google.android.inputmethod.latin")
                || pkg.equals("com.samsung.android.honeyboard")
                || pkg.equals("com.touchtype.swiftkey")
                || pkg.equals("com.microsoft.swiftkey")
                || pkg.contains("inputmethod")
                || pkg.contains("keyboard")) return true;
        return false;
    }

    // ---- temporary allows ----
    public static long tempAllUntil(Context c) { return prefs(c).getLong("temp_all_until", 0); }
    public static void setTempAll(Context c, int minutes) {
        long until = minutes <= 0 ? 0 : System.currentTimeMillis() + minutes * 60000L;
        prefs(c).edit().putLong("temp_all_until", until).apply();
    }
    public static void setTempApp(Context c, String pkg, int minutes) {
        try {
            JSONObject o = new JSONObject(prefs(c).getString("temp_apps", "{}"));
            if (minutes <= 0) o.remove(pkg);
            else o.put(pkg, System.currentTimeMillis() + minutes * 60000L);
            prefs(c).edit().putString("temp_apps", o.toString()).apply();
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
    public static long tempAppUntil(Context c, String pkg) {
        try {
            JSONObject o = new JSONObject(prefs(c).getString("temp_apps", "{}"));
            return o.optLong(pkg, 0);
        } catch (Exception e) { return 0; }
    }

    // ---- kosher store install session ----
    public static String pendingInstall(Context c) {
        long until = prefs(c).getLong("pending_install_until", 0);
        if (until < System.currentTimeMillis()) return "";
        return prefs(c).getString("pending_install_pkg", "");
    }
    public static void setPendingInstall(Context c, String pkg, int minutes) {
        prefs(c).edit()
            .putString("pending_install_pkg", pkg)
            .putLong("pending_install_start", System.currentTimeMillis())
            .putLong("pending_install_until", System.currentTimeMillis() + minutes * 60000L)
            .apply();
        setTempApp(c, Catalog.PLAY_STORE_PKG, minutes);
    }
    public static void clearPendingInstall(Context c) {
        prefs(c).edit().putString("pending_install_pkg", "")
            .putLong("pending_install_until", 0).apply();
    }
    public static long pendingInstallStart(Context c) {
        return prefs(c).getLong("pending_install_start", 0);
    }

    /** Apps the guardian explicitly blocked; the protected side cannot override this. */
    public static boolean guardianBlocked(Context c, String pkg) {
        return prefs(c).getStringSet("guardian_blocked", new HashSet<String>()).contains(pkg);
    }
    public static void setGuardianBlocked(Context c, String pkg, boolean blocked) {
        Set<String> set = new HashSet<String>(prefs(c).getStringSet("guardian_blocked", new HashSet<String>()));
        if (blocked) set.add(pkg); else set.remove(pkg);
        prefs(c).edit().putStringSet("guardian_blocked", set).apply();
    }

    public static boolean isInstalled(Context c, String pkg) {
        try { c.getPackageManager().getPackageInfo(pkg, 0); return true; }
        catch (Exception e) { return false; }
    }

    /** Basic everyday apps open automatically, no supervisor approval needed.
     *  The supervisor can still block any of them explicitly. */
    public static boolean whitelisted(Context c, String pkg) {
        org.json.JSONArray white = config(c).optJSONArray("whitelist_apps");
        if (white != null) for (int i = 0; i < white.length(); i++)
            if (pkg.equals(white.optString(i))) return true;
        return false;
    }
    public static boolean basicAllowed(Context c, String pkg) {
        org.json.JSONArray white = config(c).optJSONArray("whitelist_apps");
        if (white != null) {
            for (int i = 0; i < white.length(); i++) {
                if (pkg.equals(white.optString(i))) return true;
            }
        }
        if (pkg.contains("dialer") || pkg.contains("inputmethod")
                || pkg.contains("smartcapture") || pkg.contains("incallui"))
            return true;
        org.json.JSONArray list = config(c).optJSONArray("basic_apps");
        if (list != null) {
            for (int i = 0; i < list.length(); i++) {
                if (pkg.equals(list.optString(i))) return true;
            }
            return false;
        }
        if (!basicAllowed(pkg)) return false;
        org.json.JSONObject cfg = config(c);
        if (("com.whatsapp".equals(pkg) || "com.whatsapp.w4b".equals(pkg))
                && cfg.has("basic_whatsapp") && !cfg.optBoolean("basic_whatsapp")) return false;
        if (pkg.contains("settings") && cfg.has("basic_settings")
                && !cfg.optBoolean("basic_settings")) return false;
        return true;
    }
    public static boolean basicAllowed(String pkg) {
        switch (pkg) {
            case "com.whatsapp":
            case "com.whatsapp.w4b":
            case "com.android.settings":
            case "com.samsung.android.settings":
            case "com.google.android.dialer":
            case "com.samsung.android.dialer":
            case "com.android.contacts":
            case "com.samsung.android.app.contacts":
            case "com.google.android.apps.messaging":
            case "com.samsung.android.messaging":
            case "com.android.mms":
            case "com.google.android.GoogleCamera":
            case "com.android.camera":
            case "com.android.camera2":
            case "com.sec.android.app.camera":
            case "com.google.android.apps.photos":
            case "com.sec.android.gallery3d":
            case "com.samsung.android.gallery":
            case "com.google.android.deskclock":
            case "com.sec.android.app.clockpackage":
            case "com.android.calculator2":
            case "com.google.android.calculator":
            case "com.sec.android.app.popupcalculator":
            case "com.google.android.calendar":
            case "com.samsung.android.calendar":
            case "com.google.android.documentsui":
            case "com.sec.android.app.myfiles":
            case "com.google.android.apps.maps":
            case "com.waze":
            // banks
            case "com.leumi.leumiwallet":
            case "com.ideomobile.hapoalim":
            case "com.ideomobile.discount":
            case "com.MizrahiTefahot.nh":
            // health funds
            case "clalit.android":
            case "com.ideomobile.maccabi":
            case "org.meuhedet.android":
            case "leumit.mobile":
            // government / transport / utilities
            case "com.govil.mygov":
            case "com.alert.meserhadash":
            case "com.tranzmate":
            case "com.unicell.pangoandroid":
            case "air.com.cellogroup.Cellopark":
            case "co.hopon.client":
            case "com.pcentra.ravkavonlinemobile":
            case "com.gettaxi.android":
            case "com.android.dialer":
            case "com.samsung.android.contacts":
            case "com.google.android.contacts":
            case "com.android.messaging":
            case "com.google.android.apps.nbu.files":
            case "com.android.documentsui":
            case "com.google.android.apps.tachyon":
            case "com.google.android.apps.meetings":
            case "us.zoom.videomeetings":
            case "com.microsoft.teams":
            case "com.skype.raider":
            case "com.google.android.gm":
            case "com.microsoft.office.outlook":
            case "com.samsung.android.email.provider":
            case "com.google.android.apps.docs":
            case "com.google.android.apps.docs.editors.docs":
            case "com.google.android.apps.docs.editors.sheets":
            case "com.google.android.apps.docs.editors.slides":
            case "com.google.android.apps.drive":
            case "com.dropbox.android":
            case "com.google.android.keep":
            case "com.samsung.android.app.notes":
            case "com.microsoft.office.onenote":
            case "com.google.android.apps.translate":
            case "com.google.android.apps.recorder":
            case "com.sec.android.app.voicenote":
            case "com.samsung.android.voicenote":
            case "com.google.android.apps.wellbeing":
            case "com.samsung.android.forest":
            case "com.google.android.apps.safetyhub":
            case "com.samsung.android.sm":
            case "com.samsung.android.lool":
            case "com.google.android.apps.restore":
            case "com.samsung.android.smartswitch":
            case "com.google.android.apps.nbu.paisa.user":
            case "com.samsung.android.spay":
            case "com.google.android.apps.walletnfcrel":
            case "com.fibi.nativeapp":
            case "com.bankjerusalem":
            case "com.onezero.app":
            case "com.pepper.app":
            case "com.ideomobile.leumicard":
            case "com.isracard.hatavot":
            case "com.cal.mobile":
            case "com.amex.mobile":
            case "com.bit.app":
            case "com.paybox.app":
            case "com.leumi.pay":
            case "com.hapoalim.pay":
            case "com.poalim.mobile":
            case "com.unionbank.mobile":
            case "com.mercantile.mobile":
            case "com.clalit.myhealth":
            case "com.maccabi.health":
            case "com.meuhedet.app":
            case "com.leumit.app":
            case "il.gov.health":
            case "com.mda.app":
            case "il.org.mda.mymada":
            case "il.gov.mygov":
            case "com.govil.govid":
            case "il.gov.population":
            case "com.btl.app":
            case "il.gov.tax":
            case "com.ewavemobile.electriccompany":
            case "com.mekorot.app":
            case "com.israelpost.israelpost":
            case "il.co.post":
            case "il.co.bezeq.my":
            case "com.hot.app":
            case "com.yes.app":
            case "com.partner.app":
            case "com.cellcom.app":
            case "com.pelephone.app":
            case "com.google.android.apps.mapslite":
            case "com.here.app.maps":
            case "com.sygic.aura":
            case "com.rail.app":
            case "il.co.rail":
            case "com.egged.egg":
            case "com.dan.app":
            case "com.metropoline.app":
            case "com.kavim.app":
            case "com.superbus.app":
            case "com.afikim.app":
            case "com.nateev.app":
            case "com.yandex.yango":
            case "com.uber.app":
            case "com.lyft.app":
            case "com.bolt.app":
            case "co.pushapp.israir":
            case "il.co.elal.mobile":
            case "com.arkia.app":
            case "com.Shufersal":
            case "com.superup.ramilevy":
            case "com.victory.app":
            case "com.yochananof.app":
            case "com.wolt.android":
            case "com.tenbis.tbapp":
            case "com.cibus.app":
            case "org.sefaria.sefaria":
            case "org.chabad.mobile.he":
            case "org.chabad.mitzvot":
            case "com.tehilim.book":
            case "il.co.siddur":
            case "com.rustybrick.siddur":
            case "org.torah.app":
            case "com.gindin.zmanim.android":
            case "il.co.zmanim":
            case "com.shabbat.app":
            case "com.kosher.app":
            case "net.linnovate.hidabroot":
            case "il.co.hidabroot":
            case "inn.co.il":
            case "il.co.inn":
            case "kikar.hashabat":
            case "il.co.kikar":
            case "co.bhol.app":
            case "il.co.bhol":
            case "com.mishnah.app":
            case "com.gemara.app":
            case "org.dafyomi.app":
            case "com.mogy.dafyomi":
            case "com.tanach.app":
            case "org.tanach.app":
            case "com.chumash.app":
            case "com.iend.hebrewcalendar":
            case "il.co.luach":
            case "com.hebrewcalendar.app":
            case "com.google.android.apps.weather":
            case "com.samsung.android.weather":
            case "com.accuweather.android":
            case "com.weather.Weather":
            case "com.google.android.apps.bard":
            case "com.openai.chatgpt":
            case "com.adobe.reader":
            case "com.microsoft.office.word":
            case "com.microsoft.office.excel":
            case "com.google.zxing.client.android":
            case "com.gamma.scan":
            case "com.teamviewer.teamviewer.market.mobile":
            case "com.anydesk.anydeskandroid":
                return true;
            default:
                return false;
        }
    }

    public static void setUpdateInstallWindow(Context c, int minutes) {
        prefs(c).edit().putLong("update_install_until",
                System.currentTimeMillis() + minutes * 60000L).apply();
    }
    public static boolean isInstaller(String pkg) {
        return "com.google.android.packageinstaller".equals(pkg)
                || "com.android.packageinstaller".equals(pkg)
                || "com.samsung.android.packageinstaller".equals(pkg);
    }

    public static boolean blacklisted(Context c, String pkg) {
        org.json.JSONArray black = config(c).optJSONArray("blacklist_apps");
        if (black != null) {
            for (int i = 0; i < black.length(); i++) {
                if (pkg.equals(black.optString(i))) return true;
            }
        }
        return false;
    }

    public static boolean canOpen(Context c, String pkg) {
        if (!protectionOn(c)) return true;
        if (alwaysAllowed(c, pkg)) return true;
        // Play Store open only during a store install session for one chosen app
        if (Catalog.PLAY_STORE_PKG.equals(pkg) && pendingInstall(c).length() > 0) return true;
        if (blacklisted(c, pkg)) return false;
        if (isInstaller(pkg) && prefs(c).getLong("update_install_until", 0)
                > System.currentTimeMillis()) return true;
        if (basicAllowed(c, pkg) && !guardianBlocked(c, pkg)) return true;
        long now = System.currentTimeMillis();
        if (tempAllUntil(c) > now) return true;
        if (tempAppUntil(c, pkg) > now) return true;
        return isAllowed(c, pkg);
    }

    public static String appLabel(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return String.valueOf(pm.getApplicationLabel(ai));
        } catch (Exception e) { return pkg; }
    }

    public static class AppItem {
        public String pkg; public String label;
        AppItem(String p, String l) { pkg = p; label = l; }
    }

    public static List<AppItem> launchableApps(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
        HashSet<String> seen = new HashSet<String>();
        ArrayList<AppItem> out = new ArrayList<AppItem>();
        for (ResolveInfo ri : list) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(c.getPackageName()) || seen.contains(pkg)) continue;
            seen.add(pkg);
            out.add(new AppItem(pkg, String.valueOf(ri.loadLabel(pm))));
        }
        Collections.sort(out, new Comparator<AppItem>() {
            public int compare(AppItem a, AppItem b) { return a.label.compareToIgnoreCase(b.label); }
        });
        return out;
    }

    // ---- guardian-side known apps of the protected device ----
    private static String knownKey(String code) {
        return "known_apps_" + sha256(normalizeCode(code)).substring(0, 12);
    }
    public static void saveKnownApps(Context c, String code, JSONArray apps) {
        prefs(c).edit().putString(knownKey(code), apps.toString()).apply();
    }
    public static JSONArray knownApps(Context c, String code) {
        try { return new JSONArray(prefs(c).getString(knownKey(code), "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }
    public static void mergeKnownApps(Context c, String code, JSONArray chunk, boolean reset) {
        try {
            JSONArray cur = reset ? new JSONArray() : knownApps(c, code);
            HashSet<String> seen = new HashSet<String>();
            for (int i = 0; i < cur.length(); i++) seen.add(cur.getJSONObject(i).optString("p"));
            for (int i = 0; i < chunk.length(); i++) {
                JSONObject o = chunk.getJSONObject(i);
                if (!seen.contains(o.optString("p"))) cur.put(o);
            }
            saveKnownApps(c, code, cur);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    // ---- guardian-side pending requests ----
    public static JSONArray requests(Context c) {
        try { return new JSONArray(prefs(c).getString("requests", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }
    public static void addRequest(Context c, JSONObject req) {
        try {
            if (prefs(c).getStringSet("handled_requests",
                    new java.util.HashSet<String>()).contains(req.optString("id"))) return;
            JSONArray a = requests(c);
            for (int i = 0; i < a.length(); i++) {
                if (a.getJSONObject(i).optString("id").equals(req.optString("id"))) return;
            }
            a.put(req);
            prefs(c).edit().putString("requests", a.toString()).apply();
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
    public static void removeRequest(Context c, String id) {
        try {
            java.util.Set<String> handled = new java.util.HashSet<String>(
                prefs(c).getStringSet("handled_requests", new java.util.HashSet<String>()));
            handled.add(id);
            prefs(c).edit().putStringSet("handled_requests", handled).apply();
            JSONArray a = requests(c); JSONArray out = new JSONArray();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                if (!o.optString("id").equals(id)) out.put(o);
                else Net.clearRetainedRequest(c, o.optString("code"));
            }
            prefs(c).edit().putString("requests", out.toString()).apply();
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    // ---- log + dedupe + stream cursor ----
    public static void log(Context c, String text) {
        String time = new SimpleDateFormat("HH:mm", Locale.US).format(new Date());
        String cur = prefs(c).getString("log", "");
        String next = time + "  " + text + (cur.length() > 0 ? "\n" + cur : "");
        String[] lines = next.split("\n");
        if (lines.length > 80) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 80; i++) { if (i > 0) sb.append('\n'); sb.append(lines[i]); }
            next = sb.toString();
        }
        prefs(c).edit().putString("log", next).apply();
        broadcast(c);
    }
    public static String logText(Context c) { return prefs(c).getString("log", ""); }

    // ---- notifications history (all alerts shown to user) ----
    public static void addNotification(Context c, String kind, String title, String text) {
        try {
            org.json.JSONArray a = notifications(c);
            if (a.length() > 0) {
                org.json.JSONObject last = a.optJSONObject(0);
                if (last != null && kind.equals(last.optString("kind"))
                        && title.equals(last.optString("title"))
                        && text.equals(last.optString("text"))
                        && System.currentTimeMillis() - last.optLong("ts") < 120000) return;
            }
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("ts", System.currentTimeMillis());
            o.put("kind", kind); o.put("title", title); o.put("text", text);
            org.json.JSONArray out = new org.json.JSONArray();
            out.put(o);
            for (int i = 0; i < a.length() && i < 199; i++) out.put(a.optJSONObject(i));
            prefs(c).edit().putString("notifications", out.toString()).apply();
            broadcast(c);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
    public static org.json.JSONArray notifications(Context c) {
        try { return new org.json.JSONArray(prefs(c).getString("notifications", "[]")); }
        catch (Exception e) { return new org.json.JSONArray(); }
    }
    public static void clearNotifications(Context c) {
        prefs(c).edit().remove("notifications").apply(); broadcast(c);
    }

    public static boolean seenMessage(Context c, String id) {
        Set<String> s = prefs(c).getStringSet("seen_ids", new HashSet<String>());
        return s.contains(id);
    }
    public static void markSeen(Context c, String id) {
        HashSet<String> s = new HashSet<String>(prefs(c).getStringSet("seen_ids", new HashSet<String>()));
        s.add(id);
        if (s.size() > 200) {
            Iterator<String> it = s.iterator();
            while (s.size() > 150 && it.hasNext()) { it.next(); it.remove(); }
        }
        prefs(c).edit().putStringSet("seen_ids", s).apply();
    }

    public static long lastSeenTs(Context c) { return prefs(c).getLong("last_ts", 0); }
    public static void setLastSeenTs(Context c, long ts) {
        if (ts > lastSeenTs(c)) prefs(c).edit().putLong("last_ts", ts).apply();
    }

    public static boolean accessibilityOn(Context c) {
        try {
            String enabled = Settings.Secure.getString(
                c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return enabled != null && enabled.contains(c.getPackageName());
        } catch (Exception e) { return false; }
    }

    public static void broadcast(Context c) {
        try { c.sendBroadcast(new Intent(ACTION_UPDATE).setPackage(c.getPackageName())); }
        catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    // ---- theme ----
    // ---- remote visual/behavior config from the computer editor ----
    public static void saveConfig(Context c, String json) {
        prefs(c).edit().putString("remote_config", json).apply();
        broadcast(c);
    }
    public static org.json.JSONObject globalConfig(Context c) {
        try { return new org.json.JSONObject(prefs(c).getString("global_config", "{}")); }
        catch (Exception e) { return new org.json.JSONObject(); }
    }
    public static void saveGlobalConfig(Context c, String json) {
        prefs(c).edit().putString("global_config", json).apply();
        broadcast(c);
    }
    public static org.json.JSONObject config(Context c) {
        try {
            org.json.JSONObject out = new org.json.JSONObject(
                prefs(c).getString("global_config", "{}"));
            org.json.JSONObject dev = new org.json.JSONObject(
                prefs(c).getString("remote_config", "{}"));
            java.util.Iterator<String> keys = dev.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                if (k.startsWith("ota_") || k.equals("whitelist_apps")
                        || k.equals("blacklist_apps")) continue;
                out.put(k, dev.get(k));
            }
            return out;
        } catch (Exception e) { return new org.json.JSONObject(); }
    }
    public static String configText(Context c, String key, String def) {
        String v = config(c).optString(key, "");
        return v.length() > 0 ? v : def;
    }
    public static boolean configBool(Context c, String key, boolean def) {
        org.json.JSONObject o = config(c);
        return o.has(key) ? o.optBoolean(key) : def;
    }
    public static void addInboxMessage(Context c, String title, String body) {
        try {
            JSONArray a = new JSONArray(prefs(c).getString("inbox", "[]"));
            JSONObject m = new JSONObject();
            m.put("title", title); m.put("body", body);
            m.put("ts", System.currentTimeMillis());
            JSONArray out = new JSONArray();
            out.put(m);
            for (int i = 0; i < a.length() && i < 29; i++) out.put(a.get(i));
            prefs(c).edit().putString("inbox", out.toString()).apply();
            broadcast(c);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
    public static JSONArray inbox(Context c) {
        try { return new JSONArray(prefs(c).getString("inbox", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }
    public static String requestCode(Context c) { return prefs(c).getString("request_code", ""); }
    public static void setRequestCode(Context c, String code) {
        prefs(c).edit().putString("request_code", code.trim()).apply();
    }
    public static boolean darkMode(Context c) { return prefs(c).getBoolean("dark_mode", false); }
    public static void setDarkMode(Context c, boolean dark) {
        prefs(c).edit().putBoolean("dark_mode", dark).apply();
    }

    // ---- daily stats ----
    public static void noteBlockedToday(Context c) {
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        int count = day.equals(prefs(c).getString("blocked_day", ""))
            ? prefs(c).getInt("blocked_count", 0) : 0;
        prefs(c).edit().putString("blocked_day", day)
            .putInt("blocked_count", count + 1).apply();
    }
    public static int blockedToday(Context c) {
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        return day.equals(prefs(c).getString("blocked_day", ""))
            ? prefs(c).getInt("blocked_count", 0) : 0;
    }

    // ---- protected-side request tracking ----
    public static JSONArray myRequests(Context c) {
        try { return new JSONArray(prefs(c).getString("my_requests", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }
    public static void addMyRequest(Context c, String id, String label) {
        try {
            JSONArray a = myRequests(c);
            JSONObject o = new JSONObject();
            o.put("id", id); o.put("label", label);
            o.put("status", "pending"); o.put("ts", System.currentTimeMillis());
            JSONArray out = new JSONArray();
            out.put(o);
            for (int i = 0; i < a.length() && i < 30; i++) out.put(a.get(i));
            prefs(c).edit().putString("my_requests", out.toString()).apply();
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
    public static void updateMyRequest(Context c, String id, String label, String status) {
        try {
            JSONArray a = myRequests(c);
            boolean done = false;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                if (!done && "pending".equals(o.optString("status"))
                        && (o.optString("id").equals(id) || o.optString("label").equals(label)
                            || o.optString("label").endsWith(label))) {
                    o.put("status", status); done = true;
                }
            }
            prefs(c).edit().putString("my_requests", a.toString()).apply();
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    public static void resetAll(Context c) {
        prefs(c).edit().clear().apply();
    }
}
