package com.shmira.app;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Minimal MQTT 3.1.1 client (QoS 0) over the public HiveMQ broker.
 * Replaces ntfy.sh, whose free tier rate-limits (429) our message volume.
 * Prototype only: a paid product needs our own backend with auth.
 */
public final class Mqtt {
    private static final String HOST = "broker.hivemq.com";
    private static final int PORT = 1883;

    public interface Handler { void onMessage(String topic, String payload); }

    private static void writeVarInt(OutputStream out, int value) throws Exception {
        do {
            int b = value % 128;
            value /= 128;
            if (value > 0) b |= 0x80;
            out.write(b);
        } while (value > 0);
    }

    private static void writeString(ByteArrayOutputStream out, String s) throws Exception {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        out.write((b.length >> 8) & 0xFF);
        out.write(b.length & 0xFF);
        out.write(b);
    }

    private static Socket connect() throws Exception {
        Socket socket = new Socket(HOST, PORT);
        socket.setSoTimeout(30000);
        OutputStream out = socket.getOutputStream();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeString(body, "MQTT");
        body.write(4);      // protocol level 3.1.1
        body.write(0x02);   // clean session
        body.write(0); body.write(60); // keepalive 60s
        writeString(body, "shmira-" + UUID.randomUUID().toString().substring(0, 12));
        out.write(0x10);
        writeVarInt(out, body.size());
        out.write(body.toByteArray());
        out.flush();
        // CONNACK: 0x20 0x02 flags rc
        InputStream in = socket.getInputStream();
        int type = in.read();
        int len = readVarInt(in);
        byte[] ack = readFully(in, len);
        if (type != 0x20 || len < 2 || ack[1] != 0) {
            socket.close();
            throw new Exception("mqtt connack " + type);
        }
        return socket;
    }

    private static int readVarInt(InputStream in) throws Exception {
        int value = 0, multiplier = 1, b;
        do {
            b = in.read();
            if (b < 0) throw new Exception("eof");
            value += (b & 0x7F) * multiplier;
            multiplier *= 128;
        } while ((b & 0x80) != 0);
        return value;
    }

    private static byte[] readFully(InputStream in, int len) throws Exception {
        byte[] buf = new byte[len];
        int off = 0;
        while (off < len) {
            int n = in.read(buf, off, len - off);
            if (n < 0) throw new Exception("eof");
            off += n;
        }
        return buf;
    }

    private static void subscribe(Socket socket, String[] topics) throws Exception {
        OutputStream out = socket.getOutputStream();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(0); body.write(1); // packet id
        for (String t : topics) {
            writeString(body, t);
            body.write(0); // QoS 0
        }
        out.write(0x82);
        writeVarInt(out, body.size());
        out.write(body.toByteArray());
        out.flush();
    }

    /** Publish one message; retained messages are replayed to new subscribers. */
    public static boolean publish(String topic, String payload, boolean retained) {
        Socket socket = null;
        try {
            socket = connect();
            OutputStream out = socket.getOutputStream();
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            writeString(body, topic);
            body.write(payload.getBytes(StandardCharsets.UTF_8));
            out.write(retained ? 0x31 : 0x30);
            writeVarInt(out, body.size());
            out.write(body.toByteArray());
            out.write(0xE0); out.write(0); // DISCONNECT
            out.flush();
            Thread.sleep(150);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (socket != null) try { socket.close(); } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        }
    }

    /** Collect messages (incl. retained) for a few seconds. */
    public static List<String[]> collect(String[] topics, long millis) {
        List<String[]> out = new ArrayList<String[]>();
        Socket socket = null;
        try {
            socket = connect();
            subscribe(socket, topics);
            socket.setSoTimeout(1000);
            long end = System.currentTimeMillis() + millis;
            InputStream in = socket.getInputStream();
            while (System.currentTimeMillis() < end) {
                try {
                    int type = in.read();
                    if (type < 0) break;
                    int len = readVarInt(in);
                    byte[] body = readFully(in, len);
                    if ((type & 0xF0) == 0x30 && body.length > 2) {
                        int tlen = ((body[0] & 0xFF) << 8) | (body[1] & 0xFF);
                        String topic = new String(body, 2, tlen, StandardCharsets.UTF_8);
                        String payload = new String(body, 2 + tlen,
                            body.length - 2 - tlen, StandardCharsets.UTF_8);
                        out.add(new String[]{topic, payload});
                    }
                } catch (java.net.SocketTimeoutException e) {
                    // keep waiting until deadline
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (socket != null) try { socket.close(); } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        }
        return out;
    }

    /** Long-lived subscription; returns when stop flips or connection drops. */
    public static void listen(String[] topics, Handler handler, boolean[] stop) throws Exception {
        Socket socket = connect();
        try {
            subscribe(socket, topics);
            socket.setSoTimeout(45000);
            InputStream in = socket.getInputStream();
            OutputStream out = socket.getOutputStream();
            long lastPing = System.currentTimeMillis();
            while (!stop[0]) {
                int type;
                try {
                    type = in.read();
                } catch (java.net.SocketTimeoutException e) {
                    out.write(0xC0); out.write(0); out.flush(); // PINGREQ
                    continue;
                }
                if (type < 0) break;
                int len = readVarInt(in);
                byte[] body = readFully(in, len);
                if ((type & 0xF0) == 0x30 && body.length > 2) {
                    int tlen = ((body[0] & 0xFF) << 8) | (body[1] & 0xFF);
                    String topic = new String(body, 2, tlen, StandardCharsets.UTF_8);
                    String payload = new String(body, 2 + tlen,
                        body.length - 2 - tlen, StandardCharsets.UTF_8);
                    handler.onMessage(topic, payload);
                }
                if (System.currentTimeMillis() - lastPing > 40000) {
                    lastPing = System.currentTimeMillis();
                    out.write(0xC0); out.write(0); out.flush();
                }
            }
        } finally {
            try { socket.close(); } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        }
    }
}
