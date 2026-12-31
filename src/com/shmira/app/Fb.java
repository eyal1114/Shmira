package com.shmira.app;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Firebase Authentication (email/password) over REST — no SDK dependency. */
public class Fb {
    static final String API_KEY = Registry.FIREBASE_API_KEY;
    static final String PROJECT = Registry.FIREBASE_PROJECT;
    private static final String BASE = "https://identitytoolkit.googleapis.com/v1/accounts:";

    public interface Callback { void done(boolean ok, String message); }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("shmira_fb", Context.MODE_PRIVATE);
    }
    public static String uid(Context c) { return prefs(c).getString("uid", ""); }
    public static String email(Context c) { return prefs(c).getString("email", ""); }
    /** Tokens are Keystore-encrypted at rest (SecureStore); legacy
     *  plaintext values are migrated on first read. */
    public static String idToken(Context c) {
        String stored = prefs(c).getString("id_token", "");
        String plain = SecureStore.decrypt(stored);
        if (plain.length() > 0 && !SecureStore.isEncrypted(stored))
            prefs(c).edit().putString("id_token",
                SecureStore.encrypt(plain)).apply();
        return plain;
    }
    public static String refreshToken(Context c) {
        String stored = prefs(c).getString("refresh_token", "");
        String plain = SecureStore.decrypt(stored);
        if (plain.length() > 0 && !SecureStore.isEncrypted(stored))
            prefs(c).edit().putString("refresh_token",
                SecureStore.encrypt(plain)).apply();
        return plain;
    }
    public static void saveTokens(Context c, String idToken, String refresh) {
        prefs(c).edit()
            .putString("id_token", SecureStore.encrypt(idToken))
            .putString("refresh_token", SecureStore.encrypt(refresh))
            .apply();
    }
    public static boolean signedIn(Context c) { return uid(c).length() > 0; }
    public static void signOut(Context c) { prefs(c).edit().clear().apply(); }

    private static void save(Context c, JSONObject r, String email) {
        prefs(c).edit()
            .putString("uid", r.optString("localId"))
            .putString("email", email)
            .putString("id_token", SecureStore.encrypt(r.optString("idToken")))
            .putString("refresh_token",
                SecureStore.encrypt(r.optString("refreshToken")))
            .apply();
    }

    private static JSONObject post(String url, JSONObject body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(15000);
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setDoOutput(true);
        OutputStream os = conn.getOutputStream();
        os.write(body.toString().getBytes("UTF-8"));
        os.close();
        int code = conn.getResponseCode();
        InputStream is = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
        BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        JSONObject r = new JSONObject(sb.toString());
        if (code < 200 || code >= 300) {
            String msg = r.optJSONObject("error") != null
                ? r.getJSONObject("error").optString("message") : "HTTP " + code;
            throw new Exception(msg);
        }
        return r;
    }

    static String hebrewError(String msg) {
        if (msg == null) return "שגיאה לא ידועה";
        if (msg.contains("EMAIL_EXISTS")) return "המייל הזה כבר רשום — היכנס במקום להירשם";
        if (msg.contains("EMAIL_NOT_FOUND") || msg.contains("INVALID_LOGIN_CREDENTIALS")
                || msg.contains("INVALID_PASSWORD"))
            return "מייל או סיסמה שגויים";
        if (msg.contains("WEAK_PASSWORD")) return "סיסמה חלשה — לפחות 6 תווים";
        if (msg.contains("INVALID_EMAIL")) return "כתובת מייל לא תקינה";
        if (msg.contains("TOO_MANY_ATTEMPTS")) return "יותר מדי ניסיונות — נסה שוב מאוחר יותר";
        if (msg.contains("USER_DISABLED")) return "החשבון חסום";
        return "שגיאת שרת: " + msg;
    }

    private static void auth(final Context c, final String op, final String email,
                             final String pass, final Callback cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    JSONObject body = new JSONObject();
                    body.put("email", email);
                    body.put("password", pass);
                    body.put("returnSecureToken", true);
                    JSONObject r = post(BASE + op + "?key=" + API_KEY, body);
                    save(c, r, email);
                    cb.done(true, "signUp".equals(op) ? "החשבון נוצר בשרת ✓" : "מחובר ✓");
                } catch (Exception e) {
                    cb.done(false, hebrewError(e.getMessage()));
                }
            }
        }).start();
    }

    public static void signUp(Context c, String email, String pass, Callback cb) {
        auth(c, "signUp", email, pass, cb);
    }
    public static void signIn(Context c, String email, String pass, Callback cb) {
        auth(c, "signInWithPassword", email, pass, cb);
    }

    public static final String WEB_CLIENT_ID = Registry.WEB_CLIENT_ID;
    public static String displayName(Context c) { return prefs(c).getString("name", ""); }

    /** Exchange a Google ID token for a Firebase session. */
    public static void signInWithGoogle(final Context c, final String idToken,
                                        final Callback cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    JSONObject body = new JSONObject();
                    body.put("postBody", "id_token=" + idToken + "&providerId=google.com");
                    body.put("requestUri", "http://localhost");
                    body.put("returnSecureToken", true);
                    body.put("returnIdpCredential", true);
                    JSONObject r = post(BASE + "signInWithIdp?key=" + API_KEY, body);
                    String email = r.optString("email");
                    save(c, r, email);
                    prefs(c).edit().putString("name", r.optString("displayName")).apply();
                    cb.done(true, email);
                } catch (Exception e) {
                    cb.done(false, hebrewError(e.getMessage()));
                }
            }
        }).start();
    }

    public static void resetPassword(final String email, final Callback cb) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    JSONObject body = new JSONObject();
                    body.put("requestType", "PASSWORD_RESET");
                    body.put("email", email);
                    post(BASE + "sendOobCode?key=" + API_KEY, body);
                    cb.done(true, "נשלח מייל לאיפוס סיסמה ל־" + email);
                } catch (Exception e) {
                    cb.done(false, hebrewError(e.getMessage()));
                }
            }
        }).start();
    }
}
