package eu.siacs.conversations.crypto.otr;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;
import eu.siacs.conversations.entities.Account;

/** Long-term OTR identities are wrapped by account-specific Android Keystore keys. */
final class OtrIdentityStore {
    private final SharedPreferences preferences;
    OtrIdentityStore(Context context) { preferences = context.getSharedPreferences("otr-identities", Context.MODE_PRIVATE); }
    private String scope(Account account) throws Exception {
        String identity = account.getUuid() + "/" + account.getJid().asBareJid().toEscapedString();
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
        StringBuilder text = new StringBuilder();
        for (byte value : digest) text.append(String.format(Locale.ROOT,"%02x",value & 255));
        return text.toString();
    }
    synchronized byte[] identity(Account account) throws IOException {
        byte[] privateKey = null;
        try {
            String scope = scope(account);
            String alias = "blabber.otr." + scope;
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");store.load(null);
            String stored = preferences.getString("identity." + scope, null);
            if (stored != null && !store.containsAlias(alias)) throw new IOException("The OTR identity cannot be unlocked. Its fingerprint has not been replaced.");
            if (!store.containsAlias(alias)) {
                KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
                generator.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
                generator.generateKey();
            }
            SecretKey wrappingKey = (SecretKey)store.getKey(alias,null);
            byte[] aad = scope.getBytes(StandardCharsets.UTF_8);
            if (stored == null) {
                JSONObject request = new JSONObject().put("operation","identity").put("account",account.getJid().asBareJid().toEscapedString());
                JSONObject result = OtrJson.call(request);
                privateKey = Base64.decode(result.getString("key"),Base64.NO_WRAP);
                result.remove("key");
                if (privateKey.length == 0 || privateKey.length > 4096) throw new IOException("Invalid OTR identity size.");
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,wrappingKey);cipher.updateAAD(aad);
                byte[] iv = cipher.getIV();
                if (iv.length != 12) throw new IOException("Unsupported OTR identity wrapping nonce.");
                byte[] encrypted = cipher.doFinal(privateKey);
                byte[] envelope = ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array();
                if (!preferences.edit().putString("identity."+scope,Base64.encodeToString(envelope,Base64.NO_WRAP))
                        .putString("fingerprint."+scope,result.getString("ownFingerprint")).commit()) throw new IOException("Could not save the OTR identity.");
            } else {
                if (stored.length() > 16 * 1024) throw new IOException("Invalid stored OTR identity.");
                byte[] envelope = Base64.decode(stored,Base64.NO_WRAP);
                if (envelope.length < 29 || envelope.length > 8192) throw new IOException("Invalid stored OTR identity.");
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,wrappingKey,new GCMParameterSpec(128,envelope,0,12));cipher.updateAAD(aad);
                privateKey = cipher.doFinal(envelope,12,envelope.length-12);
                JSONObject request = new JSONObject().put("operation","identityInfo").put("account",account.getJid().asBareJid().toEscapedString())
                        .put("key",Base64.encodeToString(privateKey,Base64.NO_WRAP));
                String fingerprint = OtrJson.call(request).getString("ownFingerprint");
                if (!fingerprint.equals(preferences.getString("fingerprint."+scope,""))) throw new IOException("The stored OTR identity does not match its fingerprint.");
            }
            byte[] result = privateKey;
            privateKey = null;
            return result;
        } catch (IOException error) { throw error; }
        catch (Exception error) { throw new IOException("The OTR identity could not be unlocked. It has not been replaced.",error); }
        finally { if (privateKey != null) Arrays.fill(privateKey,(byte)0); }
    }
    synchronized void forget(Account account) throws IOException {
        try {
            String scope=scope(account);
            SharedPreferences.Editor editor=preferences.edit().remove("identity."+scope).remove("fingerprint."+scope);
            for(String key:preferences.getAll().keySet()) if(key.startsWith("trusted."+account.getUuid()+"/"))editor.remove(key);
            if(!editor.commit())throw new IOException("Could not remove the stored OTR identity.");
            KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
            if(store.containsAlias("blabber.otr."+scope))store.deleteEntry("blabber.otr."+scope);
        }catch(IOException error){throw error;}
        catch(Exception error){throw new IOException("Could not remove the OTR wrapping key.",error);}
    }
    boolean trusted(Account account, String peer, String fingerprint) {
        if (fingerprint == null || !fingerprint.matches("[a-fA-F0-9]{40}")) return false;
        return preferences.getStringSet("trusted."+account.getUuid()+"/"+peer,Collections.emptySet()).contains(fingerprint.toLowerCase(Locale.ROOT));
    }
    synchronized void trust(Account account,String peer,String fingerprint) throws IOException {
        if (fingerprint == null || !fingerprint.matches("[a-fA-F0-9]{40}")) throw new IOException("No OTR fingerprint to verify.");
        String key="trusted."+account.getUuid()+"/"+peer;
        HashSet<String> values = new HashSet<>(preferences.getStringSet(key,Collections.emptySet()));
        values.add(fingerprint.toLowerCase(Locale.ROOT));
        if (!preferences.edit().putStringSet(key,values).commit()) throw new IOException("Could not save the verified OTR fingerprint.");
    }
}
