package com.shmira.app;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Firestore REST: device registration + subscription (stage A). */
public class Fs {
    private static String token(Context c) {
        try {
            String refresh = c.getSharedPreferences("shmira_fb", Context.MODE_PRIVATE)
                .getString("refresh_token", "");
            if (refresh.length() == 0) return Fb.idToken(c);
            String body = "grant_type=refresh_token&refresh_token="
                + java.net.URLEncoder.encode(refresh, "UTF-8");
            HttpURLConnection conn = (HttpURLConnection) new URL(
                "https://securetoken.googleapis.com/v1/token?key=" + Fb.API_KEY).openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            OutputStream os = conn.getOutputStream();
            os.write(body.getBytes("UTF-8")); os.close();
            String resp = read(conn);
            JSONObject r = new JSONObject(resp);
            String t = r.optString("id_token");
            if (t.length() > 0) {
                c.getSharedPreferences("shmira_fb", Context.MODE_PRIVATE).edit()
                    .putString("id_token", t)
                    .putString("refresh_token", r.optString("refresh_token", refresh)).apply();
                return t;
            }
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        return Fb.idToken(c);
    }

    private static String read(HttpURLConnection conn) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(
            conn.getResponseCode() < 400 ? conn.getInputStream() : conn.getErrorStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder(); String line;
        while ((line = br.readLine()) != null) sb.append(line);
        return sb.toString();
    }

    private static JSONObject fields(JSONObject plain) throws Exception {
        JSONObject f = new JSONObject();
        java.util.Iterator<String> it = plain.keys();
        while (it.hasNext()) {
            String k = it.next(); Object v = plain.get(k);
            JSONObject wrap = new JSONObject();
            if (v instanceof Number) wrap.put("integerValue", String.valueOf(((Number) v).longValue()));
            else if (v instanceof Boolean) wrap.put("booleanValue", v);
            else wrap.put("stringValue", String.valueOf(v));
            f.put(k, wrap);
        }
        JSONObject out = new JSONObject(); out.put("fields", f); return out;
    }

    public static void writeDevice(final Context c, final String code, final JSONObject plain) {
        writeDoc(c, "devices", code, plain);
    }
    public static void writeDoc(final Context c, final String col, final String id, final JSONObject plain) {
        new Thread(new Runnable() { public void run() {
            try {
                String t = token(c); if (t.length() == 0) return;
                URL u = new URL("https://firestore.googleapis.com/v1/projects/" + Fb.PROJECT
                    + "/databases/(default)/documents/" + col + "/" + id);
                HttpURLConnection conn = (HttpURLConnection) u.openConnection();
                conn.setRequestMethod("PATCH");
                conn.setDoOutput(true);
                conn.setRequestProperty("Authorization", "Bearer " + t);
                conn.setRequestProperty("Content-Type", "application/json");
                OutputStream os = conn.getOutputStream();
                os.write(fields(plain).toString().getBytes("UTF-8")); os.close();
                read(conn);
            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        }}).start();
    }
}
