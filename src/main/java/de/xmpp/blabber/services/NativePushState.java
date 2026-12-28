package de.xmpp.blabber.services;

import android.content.Context;
import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.json.JSONObject;
import org.unifiedpush.android.connector.data.PushEndpoint;

/** Private installation state, excluded from account exports and Android backup. */
public final class NativePushState {
    private static final Object LOCK = new Object();
    private final SharedPreferences preferences;
    public NativePushState(Context context) {
        preferences = context.getSharedPreferences("native-push", Context.MODE_PRIVATE);
    }
    public String installation() {
        synchronized (LOCK) {
            String id = preferences.getString("installation", null);
            if (id == null) {
                id = UUID.randomUUID().toString();
                preferences.edit().putString("installation", id).commit();
            }
            return id;
        }
    }
    public void allow(String instance) {
        synchronized (LOCK) {
            Set<String> allowed = instances();
            allowed.add(instance);
            preferences.edit().putStringSet("instances", allowed).commit();
        }
    }
    public Set<String> instances() {
        synchronized (LOCK) {
            return new HashSet<>(preferences.getStringSet("instances", new HashSet<>()));
        }
    }
    public boolean known(String instance) { return instance != null && instances().contains(instance); }
    public void remove(String instance) {
        synchronized (LOCK) {
            Set<String> allowed = instances();
            allowed.remove(instance);
            preferences.edit().putStringSet("instances", allowed).remove("account:" + instance).commit();
        }
    }
    public void resetEndpoint(String instance) { synchronized (LOCK) { preferences.edit().remove("account:" + instance).commit(); } }
    public JSONObject read(String instance) {
        synchronized (LOCK) {
            try { return new JSONObject(preferences.getString("account:" + instance, "{}")); }
            catch (Exception ignored) { return new JSONObject(); }
        }
    }
    private void save(String instance, JSONObject data) {
        preferences.edit().putString("account:" + instance, data.toString()).commit();
    }
    public boolean endpoint(String instance, PushEndpoint endpoint) {
        synchronized (LOCK) {
            if (!known(instance)) return false;
            try {
                JSONObject data = read(instance);
                String publicKey = endpoint.getPubKeySet() == null ? "" : endpoint.getPubKeySet().getPubKey();
                String auth = endpoint.getPubKeySet() == null ? "" : endpoint.getPubKeySet().getAuth();
                if (endpoint.getUrl().equals(data.optString("endpoint"))
                        && publicKey.equals(data.optString("p256dh")) && auth.equals(data.optString("auth"))) return !data.optBoolean("ready");
                data.put("endpoint", endpoint.getUrl()).put("p256dh", publicKey).put("auth", auth)
                        .put("revision", UUID.randomUUID().toString()).put("ready", false).put("status", "registering");
                save(instance, data);
                return true;
            } catch (Exception ignored) { return false; }
        }
    }
    public void status(String instance, String status) {
        synchronized (LOCK) {
            if (!known(instance)) return;
            try {
                JSONObject data = read(instance);
                data.put("status", status).put("ready", false);
                save(instance, data);
            } catch (Exception ignored) {}
        }
    }
    public void status(String instance, String revision, String status) {
        synchronized (LOCK) {
            if (revision.equals(read(instance).optString("revision"))) status(instance, status);
        }
    }
    public boolean acknowledge(String instance, String revision, String node, String secret) {
        synchronized (LOCK) {
            if (!known(instance)) return false;
            try {
                JSONObject data = read(instance);
                if (revision.isEmpty() || !revision.equals(data.optString("revision"))) return false;
                data.put("node", node).put("secret", secret).put("ready", true).put("status", "ready");
                save(instance, data);
                return true;
            } catch (Exception ignored) { return false; }
        }
    }
    public boolean accepts(String instance, byte[] payload) {
        synchronized (LOCK) {
            if (!known(instance) || payload == null || payload.length > 4096) return false;
            try {
                JSONObject message = new JSONObject(new String(payload, StandardCharsets.UTF_8));
                JSONObject state = read(instance);
                return state.optBoolean("ready") && message.optInt("v") == 1 && !message.optBoolean("check")
                        && !state.optString("node").isEmpty() && state.optString("node").equals(message.optString("node"))
                        && PushPolicy.fresh(message.optLong("time"), System.currentTimeMillis());
            } catch (Exception ignored) { return false; }
        }
    }
}
