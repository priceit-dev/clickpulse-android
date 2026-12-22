package kr.priceit.clickpulse;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

final class Vault implements ChatGptAuth.Vault {
    private final SharedPreferences storage;
    private final String name;
    private final android.os.UserManager users;
    private final SharedPreferences settings;
    Vault(Context c, String name) {
        this.name=name;
        users=c.getSystemService(android.os.UserManager.class);
        settings=c.getSharedPreferences("settings",Context.MODE_PRIVATE);
        storage=c.getSharedPreferences("protected",Context.MODE_PRIVATE);
    }
    private SecretKey key(boolean create) throws Exception {
        String alias="clickpulse."+name;
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        // containsAlias hides Keystore errors and says "no key". getKey throws on them.
        java.security.Key saved=store.getKey(alias,null);
        if (saved!=null) return (SecretKey)saved;
        if (!create) throw new Failure(Failure.Reason.VAULT);
        KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).setRandomizedEncryptionRequired(true).build());
        return gen.generateKey();
    }
    public synchronized JSONObject read() throws Exception {
        String value=storage.getString(name,null);
        if (value==null) return new JSONObject();
        try {
            String[] parts=value.split("[.]",-1);
            if (parts.length!=2) throw new IllegalArgumentException();
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));
            c.updateAAD(name.getBytes(StandardCharsets.UTF_8));
            return new JSONObject(new String(c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),StandardCharsets.UTF_8));
        } catch (Exception e) {
            if (!users.isUserUnlocked()) throw new Failure(Failure.Reason.VAULT);
            // A cause means the Keystore could not answer now. Without one the key is gone for good.
            boolean invalid=e instanceof KeyPermanentlyInvalidatedException
                    || e instanceof java.security.UnrecoverableKeyException && e.getCause()==null;
            if (!invalid && !(e instanceof Failure || e instanceof BadPaddingException ||
                    e instanceof IllegalArgumentException || e instanceof org.json.JSONException ||
                    e instanceof java.security.InvalidAlgorithmParameterException))
                throw new Failure(Failure.Reason.VAULT);
            // Corrupt data cannot be reused. A transient Keystore outage must never erase credentials.
            if (invalid) {
                KeyStore store=KeyStore.getInstance("AndroidKeyStore");
                store.load(null);
                store.deleteEntry("clickpulse."+name);
            }
            clear();
            if (!"tasks".equals(name)) {
                if (!storage.edit().remove("tasks").commit()) throw new Failure(Failure.Reason.VAULT);
                settings.edit().remove("allowed").remove("target").remove("model").remove("consent")
                        .putBoolean("reconnect",true).apply();
            }
            return new JSONObject();
        }
    }
    public synchronized void save(JSONObject value) throws Exception {
        try {
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE,key(true));
            c.updateAAD(name.getBytes(StandardCharsets.UTF_8));
            byte[] bytes=c.doFinal(value.toString().getBytes(StandardCharsets.UTF_8));
            String record=Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+"."+Base64.encodeToString(bytes,Base64.NO_WRAP);
            if (!storage.edit().putString(name,record).commit()) throw new IllegalStateException();
        } catch (Exception e) { throw new Failure(Failure.Reason.VAULT); }
    }
    synchronized void clear() throws Exception {
        if (!storage.edit().remove(name).commit()) throw new Failure(Failure.Reason.VAULT);
    }
}
