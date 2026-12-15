package vn.loglens.app.monitor;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import org.json.JSONObject;

/**
 * Explicit opt-in, device-local credentials. Only authenticated ciphertext goes into preferences.
 */
public final class RememberedLogin {
    private static final String FILE = "loglens_remembered_login_v1";
    private static final String ALIAS = "LogLens.RememberedLogin.v1";

    private RememberedLogin() {
    }

    public static final class Credentials {
        public final String username, password;

        private Credentials(String username, String password) {
            this.username = username;
            this.password = password;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    private static KeyStore keyStore() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        return store;
    }

    private static SecretKey key(boolean create) throws Exception {
        KeyStore store = keyStore();
        if (store.containsAlias(ALIAS)) {
            return (SecretKey) store.getKey(ALIAS, null);
        }
        if (!create) {
            throw new java.security.KeyStoreException("Remembered login key unavailable");
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(
                new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }

    private static byte[] aad(String base) {
        return ("LogLens.RememberedLogin.v1|" + base).getBytes(StandardCharsets.UTF_8);
    }

    public static synchronized Credentials load(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean("enabled", false)) {
            return null;
        }
        try {
            String base = ServerConfig.url(c);
            if (!base.equals(p.getString("server", ""))) {
                clear(c);
                return null;
            }
            String encoded = p.getString("ciphertext", ""), encodedIv = p.getString("iv", "");
            if (encoded.isEmpty() || encoded.length() > 8192 || encodedIv.length() > 64) {
                throw new IllegalStateException("Invalid saved login");
            }
            byte[] iv = Base64.decode(encodedIv, Base64.NO_WRAP);
            if (iv.length != 12) {
                throw new IllegalStateException("Invalid saved login IV");
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(128, iv));
            cipher.updateAAD(aad(base));
            JSONObject payload = new JSONObject(
                    new String(cipher.doFinal(Base64.decode(encoded, Base64.NO_WRAP)), StandardCharsets.UTF_8));
            String username = payload.getString("username"), password = payload.getString("password");
            if (username.trim().isEmpty() || username.length() > 100 || password.isEmpty() || password.length() > 256) {
                throw new IllegalStateException("Invalid saved login fields");
            }
            return new Credentials(username, password);
        } catch (Exception unavailable) {
            clear(c);
            return null;
        }
    }

    public static synchronized boolean save(Context c, String expectedBase, String username, String password,
            boolean remember) {
        if (!remember) {
            return clear(c);
        }
        try {
            if (!expectedBase.equals(ServerConfig.url(c)) || username.trim().isEmpty() || username.length() > 100 ||
                    password.isEmpty() || password.length() > 256) {
                return false;
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(true));
            cipher.updateAAD(aad(expectedBase));
            byte[] plaintext = new JSONObject().put("username", username).put("password", password).toString()
                    .getBytes(StandardCharsets.UTF_8);
            byte[] encrypted;
            try {
                encrypted = cipher.doFinal(plaintext);
            } finally {
                java.util.Arrays.fill(plaintext, (byte) 0);
            }
            boolean saved = prefs(c).edit().clear().putBoolean("enabled", true).putString("server", expectedBase)
                    .putString("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                    .putString("ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit();
            if (!saved) {
                clear(c);
            }
            return saved;
        } catch (Exception unavailable) {
            clear(c);
            return false;
        }
    }

    /**
     * Deleting both the encrypted record and its key makes unchecking effective immediately.
     */
    public static synchronized boolean clear(Context c) {
        boolean recordRemoved = false, keyRemoved = false;
        try {
            recordRemoved = prefs(c).edit().clear().commit();
        } catch (RuntimeException ignored) {
        }
        try {
            KeyStore store = keyStore();
            if (store.containsAlias(ALIAS)) {
                store.deleteEntry(ALIAS);
            }
            keyRemoved = true;
        } catch (Exception ignored) {
        }
        return recordRemoved || keyRemoved;
    }
}
