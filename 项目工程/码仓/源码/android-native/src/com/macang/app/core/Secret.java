package com.macang.app.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * 令牌加密存储：Android Keystore AES-256-GCM。
 * 与 H5 侧 MainActivity.SecretStore 使用同一 alias 与同一 SharedPreferences 文件，
 * 因此升级到原生壳后可直接复用老用户已存的令牌，无需重新登录。
 */
public final class Secret {

    private static final String KS = "AndroidKeyStore";
    private static final String ALIAS = "macang_secret_v1";
    private static final String PREF = "macang_secrets";

    private static Context ctx;

    public static void init(Context c) { ctx = c.getApplicationContext(); }

    private static SharedPreferences sp() {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static SecretKey key() {
        try {
            KeyStore ks = KeyStore.getInstance(KS);
            ks.load(null);
            if (ks.containsAlias(ALIAS)) return (SecretKey) ks.getKey(ALIAS, null);
            KeyGenerator kg = KeyGenerator.getInstance("AES", KS);
            KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build();
            kg.init(spec);
            return kg.generateKey();
        } catch (Throwable e) {
            return null;
        }
    }

    public static String get(String k) {
        try {
            String blob = sp().getString(k, "");
            if (blob == null || blob.length() == 0) return "";
            byte[] all = Base64.decode(blob, Base64.NO_WRAP);
            byte[] iv = new byte[12];
            System.arraycopy(all, 0, iv, 0, 12);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            byte[] plain = c.doFinal(all, 12, all.length - 12);
            return new String(plain, "UTF-8");
        } catch (Throwable e) {
            return "";
        }
    }

    public static boolean put(String k, String v) {
        try {
            SharedPreferences p = sp();
            if (v == null || v.length() == 0) {
                p.edit().remove(k).apply();
                return true;
            }
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = c.getIV();
            byte[] enc = c.doFinal(v.getBytes("UTF-8"));
            byte[] out = new byte[iv.length + enc.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(enc, 0, out, iv.length, enc.length);
            p.edit().putString(k, Base64.encodeToString(out, Base64.NO_WRAP)).apply();
            return true;
        } catch (Throwable e) {
            return false;
        }
    }
}
