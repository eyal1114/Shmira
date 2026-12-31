package com.shmira.app;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Firestore REST (no SDK, no Blaze/FCM): device registration, subscription,
 *  and stage-1 parallel transport — guardian commands + protected requests
 *  are written here and polled from here. */
public class Fs {
    public interface DocsCallback { void done(java.util.List<JSONObject> docs); }
    public interface DocCallback { void done(JSONObject doc); }
    public interface BoolCallback { void done(boolean ok); }
    private static String token(Context c) {
        try {
            String refresh = Fb.refreshToken(c);
            if (refresh.length() == 0) return Fb.idToken(c);
            String body = "grant_type=refresh_token&refresh_token="
                + java.net.URLEncoder.encode(refresh, "UTF-8");
            HttpURLConnection conn = (HttpURLConnection) new URL(
                "https://securetoken.googleapis.com/v1/token?key=" + Fb.API_KEY).openConnection();
            conn.setConnectTimeout(10000); conn.setReadTimeout(10000);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            OutputStream os = conn.getOutputStream();
            os.write(body.getBytes("UTF-8")); os.close();
            String resp = read(conn);
            JSONObject r = new JSONObject(resp);
            String t = r.optString("id_token");
            if (t.length() > 0) {
                Fb.saveTokens(c, t, r.optString("refresh_token", refresh));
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
            else if (v instanceof JSONArray) {
                JSONArray vals = new JSONArray();
                JSONArray arr = (JSONArray) v;
                for (int i = 0; i < arr.length(); i++) {
                    Object item = arr.get(i);
                    JSONObject w = new JSONObject();
                    if (item instanceof Number)
                        w.put("integerValue", String.valueOf(((Number) item).longValue()));
                    else if (item instanceof Boolean) w.put("booleanValue", item);
                    else w.put("stringValue", String.valueOf(item));
                    vals.put(w);
                }
                wrap.put("arrayValue", new JSONObject().put("values", vals));
            } else wrap.put("stringValue", String.valueOf(v));
            f.put(k, wrap);
        }
        JSONObject out = new JSONObject(); out.put("fields", f); return out;
    }

    public static void writeDevice(final Context c, final String code, final JSONObject plain) {
        writeDoc(c, "devices", code, plain);
    }

    /** Full-document PATCH (replaces all fields). Fire-and-forget. */
    public static void writeDoc(final Context c, final String col, final String id, final JSONObject plain) {
        patch(c, col, id, plain, false, null);
    }
    public static void writeDoc(final Context c, final String col, final String id,
                                final JSONObject plain, final BoolCallback cb) {
        patch(c, col, id, plain, false, cb);
    }

    /** Partial PATCH: only the given fields are touched (updateMask). */
    public static void updateDoc(final Context c, final String col, final String id, final JSONObject plain) {
        patch(c, col, id, plain, true, null);
    }
    public static void updateDoc(final Context c, final String col, final String id,
                                 final JSONObject plain, final BoolCallback cb) {
        patch(c, col, id, plain, true, cb);
    }

    private static void patch(final Context c, final String col, final String id,
                              final JSONObject plain, final boolean partial,
                              final BoolCallback cb) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() { public void run() {
            try {
                String t = token(app);
                if (t.length() == 0) { if (cb != null) cb.done(false); return; }
                StringBuilder url = new StringBuilder(
                    "https://firestore.googleapis.com/v1/projects/" + Fb.PROJECT
                    + "/databases/(default)/documents/" + col + "/"
                    + java.net.URLEncoder.encode(id, "UTF-8"));
                if (partial) {
                    java.util.Iterator<String> it = plain.keys();
                    boolean first = true;
                    while (it.hasNext()) {
                        url.append(first ? "?" : "&").append("updateMask.fieldPaths=")
                           .append(java.net.URLEncoder.encode(it.next(), "UTF-8"));
                        first = false;
                    }
                }
                HttpURLConnection conn = (HttpURLConnection) new URL(url.toString()).openConnection();
                conn.setConnectTimeout(10000); conn.setReadTimeout(10000);
                conn.setRequestMethod("PATCH");
                conn.setDoOutput(true);
                conn.setRequestProperty("Authorization", "Bearer " + t);
                conn.setRequestProperty("Content-Type", "application/json");
                OutputStream os = conn.getOutputStream();
                os.write(fields(plain).toString().getBytes("UTF-8")); os.close();
                int rc = conn.getResponseCode();
                read(conn);
                if (cb != null) cb.done(rc >= 200 && rc < 300);
            } catch (Exception ignored) {
                android.util.Log.w("Shmira", "ignored", ignored);
                if (cb != null) cb.done(false);
            }
        }}).start();
    }

    /** Inverse of fields(): Firestore typed values -> plain JSONObject.
     *  Nested objects/arrays were stored as JSON strings, so parse them back. */
    private static JSONObject unfields(JSONObject doc) throws Exception {
        JSONObject out = new JSONObject();
        JSONObject f = doc.optJSONObject("fields");
        if (f == null) return out;
        java.util.Iterator<String> it = f.keys();
        while (it.hasNext()) {
            String k = it.next();
            JSONObject wrap = f.optJSONObject(k);
            if (wrap == null) continue;
            if (wrap.has("booleanValue")) out.put(k, wrap.optBoolean("booleanValue"));
            else if (wrap.has("integerValue")) {
                try { out.put(k, Long.parseLong(wrap.optString("integerValue"))); }
                catch (Exception e) { out.put(k, wrap.optString("integerValue")); }
            } else if (wrap.has("doubleValue")) out.put(k, wrap.optDouble("doubleValue"));
            else if (wrap.has("stringValue")) {
                String s = wrap.optString("stringValue");
                String trimmed = s.trim();
                if (trimmed.startsWith("{")) {
                    try { out.put(k, new JSONObject(trimmed)); continue; }
                    catch (Exception ignored) {}
                } else if (trimmed.startsWith("[")) {
                    try { out.put(k, new JSONArray(trimmed)); continue; }
                    catch (Exception ignored) {}
                }
                out.put(k, s);
            }
        }
        String upd = doc.optString("updateTime");
        if (upd.length() > 0) out.put("_update_time", upd);
        String name = doc.optString("name");
        int slash = name.lastIndexOf('/');
        if (slash >= 0) out.put("_doc_id", name.substring(slash + 1));
        return out;
    }

    /** Single document GET. Callback (background thread) gets null on
     *  missing doc / no auth / any failure. */
    public static void getDoc(final Context c, final String col, final String id,
                              final DocCallback cb) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() { public void run() {
            JSONObject out = null;
            try {
                String t = token(app);
                if (t.length() > 0) {
                    HttpURLConnection conn = (HttpURLConnection) new URL(
                        "https://firestore.googleapis.com/v1/projects/" + Fb.PROJECT
                        + "/databases/(default)/documents/" + col + "/"
                        + java.net.URLEncoder.encode(id, "UTF-8")).openConnection();
                    conn.setConnectTimeout(10000); conn.setReadTimeout(10000);
                    conn.setRequestProperty("Authorization", "Bearer " + t);
                    String resp = read(conn);
                    JSONObject doc = new JSONObject(resp);
                    if (doc.has("fields")) out = unfields(doc);
                }
            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            cb.done(out);
        }}).start();
    }

    /** Delete one document. Callback gets true on 2xx. */
    public static void deleteDoc(final Context c, final String col,
                                 final String id, final BoolCallback cb) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() { public void run() {
            boolean ok = false;
            try {
                String t = token(app);
                if (t.length() > 0) {
                    HttpURLConnection conn = (HttpURLConnection) new URL(
                        "https://firestore.googleapis.com/v1/projects/"
                        + Fb.PROJECT + "/databases/(default)/documents/"
                        + col + "/" + java.net.URLEncoder.encode(id, "UTF-8"))
                        .openConnection();
                    conn.setConnectTimeout(10000); conn.setReadTimeout(10000);
                    conn.setRequestMethod("DELETE");
                    conn.setRequestProperty("Authorization", "Bearer " + t);
                    int rc = conn.getResponseCode();
                    read(conn);
                    ok = rc >= 200 && rc < 300;
                }
            } catch (Exception ignored) {
                android.util.Log.w("Shmira", "ignored", ignored);
            }
            if (cb != null) cb.done(ok);
        }}).start();
    }

    /** Delete a customer completely from the server: requests, events
     *  and commands for the device, the device doc itself, and the
     *  account session. Rules allow this only for the main supervisor
     *  (commands/requests/events/devices delete = isMain). Callback
     *  reports how many docs were deleted and whether the device doc
     *  itself is gone. Local copies are the caller's job. */
    public interface DeleteCallback { void done(int deleted, boolean deviceGone); }
    public static void deleteCustomerData(final Context c, final String code,
                                          final String email,
                                          final DeleteCallback cb) {
        final String[] cols = {"requests", "events", "commands"};
        final int[] deleted = new int[]{0};
        final int[] remaining = new int[]{cols.length};
        for (final String col : cols) {
            queryEquals(c, col, "device_code", code, new DocsCallback() {
                public void done(java.util.List<JSONObject> docs) {
                    final int[] left = new int[]{docs.size()};
                    if (docs.isEmpty()) { finishCol(); return; }
                    for (JSONObject d : docs) {
                        String id = d.optString("_doc_id");
                        if (id.length() == 0) id = d.optString("id");
                        deleteDoc(c, col, id, new BoolCallback() {
                            public void done(boolean ok) {
                                synchronized (deleted) {
                                    if (ok) deleted[0]++;
                                    if (--left[0] == 0) finishCol();
                                }
                            }
                        });
                    }
                }
                private void finishCol() {
                    synchronized (deleted) {
                        if (--remaining[0] > 0) return;
                    }
                    deleteDoc(c, "devices", code, new BoolCallback() {
                        public void done(final boolean deviceGone) {
                            if (email != null && email.length() > 0) {
                                deleteDoc(c, "sessions", email,
                                    new BoolCallback() {
                                        public void done(boolean ok) {
                                            cb.done(deleted[0], deviceGone);
                                        }
                                    });
                            } else cb.done(deleted[0], deviceGone);
                        }
                    });
                }
            });
        }
    }

    /** Equality query over REST runQuery. The filter field must let the
     *  security rules prove access (e.g. email == own email, or main user),
     *  otherwise Firestore rejects the whole query. Callback runs on a
     *  background thread; on any failure it receives an empty list. */
    public static void queryEquals(final Context c, final String col,
                                   final String field, final String value,
                                   final DocsCallback cb) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() { public void run() {
            java.util.List<JSONObject> out = new java.util.ArrayList<JSONObject>();
            try {
                String t = token(app);
                if (t.length() > 0) {
                    JSONObject valueObj = new JSONObject().put("stringValue", value);
                    JSONObject fieldFilter = new JSONObject()
                        .put("field", new JSONObject().put("fieldPath", field))
                        .put("op", "EQUAL")
                        .put("value", valueObj);
                    JSONObject structured = new JSONObject()
                        .put("from", new JSONArray().put(
                            new JSONObject().put("collectionId", col)))
                        .put("where", new JSONObject().put("fieldFilter", fieldFilter))
                        .put("limit", 500);
                    JSONObject body = new JSONObject().put("structuredQuery", structured);
                    HttpURLConnection conn = (HttpURLConnection) new URL(
                        "https://firestore.googleapis.com/v1/projects/" + Fb.PROJECT
                        + "/databases/(default)/documents:runQuery").openConnection();
                    conn.setConnectTimeout(10000); conn.setReadTimeout(15000);
                    conn.setRequestMethod("POST");
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Authorization", "Bearer " + t);
                    conn.setRequestProperty("Content-Type", "application/json");
                    OutputStream os = conn.getOutputStream();
                    os.write(body.toString().getBytes("UTF-8")); os.close();
                    JSONArray rows = new JSONArray(read(conn));
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject doc = rows.optJSONObject(i) == null ? null
                            : rows.optJSONObject(i).optJSONObject("document");
                        if (doc != null) out.add(unfields(doc));
                    }
                }
            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            cb.done(out);
        }}).start();
    }
}
