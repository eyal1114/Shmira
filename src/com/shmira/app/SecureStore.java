package com.shmira.app;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Encrypts Shmira's own codes at rest with an Android Keystore key.
 *  Only Shmira codes (connection code, request code) go through here —
 *  never personal files, photos or messages. Values are stored as
 *  enc1:<iv>:<ciphertext> (Base64). Plaintext legacy values are read
 *  as-is and migrated by the caller on first read. */
public final class SecureStore {
    private static final String ALIAS = "shmira_codes_v1";
    private static final String PREFIX = "enc1:";

    private SecureStore() {}

    public static boolean isEncrypted(String v) {
        return v != null && v.startsWith(PREFIX);
    }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        }
        KeyGenerator gen = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build());
        return gen.generateKey();
    }

    /** Returns enc1:... or the plaintext itself if Keystore is unavailable
     *  (never lose the code because encryption failed). */
    public static String encrypt(String plain) {
        if (plain == null || plain.length() == 0) return "";
        if (isEncrypted(plain)) return plain;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = cipher.getIV();
            byte[] ct = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return PREFIX + Base64.encodeToString(iv, Base64.NO_WRAP)
                + ":" + Base64.encodeToString(ct, Base64.NO_WRAP);
        } catch (Exception e) {
            android.util.Log.w("Shmira", "code encryption unavailable", e);
            return plain;
        }
    }

    /** Decrypts enc1:...; legacy plaintext passes through unchanged. */
    public static String decrypt(String stored) {
        if (stored == null || stored.length() == 0) return "";
        if (!isEncrypted(stored)) return stored;
        try {
            String[] parts = stored.substring(PREFIX.length()).split(":");
            byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
            byte[] ct = Base64.decode(parts[1], Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(),
                new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) {
            android.util.Log.w("Shmira", "code decryption failed", e);
            return "";
        }
    }
}
