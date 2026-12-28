package de.xmpp.blabber.tests;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.os.Build;
import java.io.File;
import java.nio.charset.StandardCharsets;
import android.content.Intent;
import android.util.Base64;
import java.security.MessageDigest;
import androidx.core.content.ContextCompat;
import org.json.JSONObject;
import org.unifiedpush.android.connector.PushService;
import org.unifiedpush.android.connector.FailedReason;
import org.unifiedpush.android.connector.data.PushEndpoint;
import org.unifiedpush.android.connector.data.PushMessage;
import de.xmpp.blabber.R;

public final class PushProbeService extends PushService {
    private void save(String name, JSONObject json) {
        try {
            File directory = new File(getFilesDir(), "push-probe");
            directory.mkdirs();
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(new File(directory, name))) {
                out.write(json.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception error) { throw new IllegalStateException("Probe result could not be saved", error); }
    }
    @Override public void onNewEndpoint(PushEndpoint endpoint, String instance) {
        try {
            JSONObject json = new JSONObject().put("endpoint", endpoint.getUrl()).put("instance", instance);
            if (endpoint.getPubKeySet() != null) json.put("keys", new JSONObject()
                    .put("p256dh", endpoint.getPubKeySet().getPubKey()).put("auth", endpoint.getPubKeySet().getAuth()));
            save("endpoint.json", json);
        } catch (Exception error) { throw new IllegalStateException(error); }
    }
    @Override public void onMessage(PushMessage message, String instance) {
        try {
            save("receipt.json", new JSONObject().put("instance", instance).put("decrypted", message.getDecrypted())
                    .put("body", new String(message.getContent(), StandardCharsets.UTF_8)).put("receivedAt", System.currentTimeMillis()));
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(new NotificationChannel(
                    "push-probe", "Blabber Push Probe", NotificationManager.IMPORTANCE_LOW));
            Notification.Builder builder = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "push-probe") : new Notification.Builder(this);
            manager.notify(17037, builder.setSmallIcon(R.drawable.ic_link_white_24dp)
                    .setContentTitle("Blabber Push Probe").setContentText("Push-Test empfangen").build());
            String digest = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(message.getContent()), Base64.NO_WRAP);
            Intent work = new Intent(this, PushProbeForegroundService.class).putExtra("digest", digest);
            try {
                if (Build.VERSION.SDK_INT >= 26) ContextCompat.startForegroundService(this, work);
                else startService(work);
            } catch (RuntimeException error) {
                save("foreground.json", new JSONObject().put("foreground", false).put("digest", digest)
                        .put("errorClass", error.getClass().getSimpleName()));
            }
        } catch (Exception error) { throw new IllegalStateException(error); }
    }
    @Override public void onRegistrationFailed(FailedReason reason, String instance) {
        try { save("failed.json", new JSONObject().put("reason", reason.toString())); }
        catch (Exception error) { throw new IllegalStateException(error); }
    }
    @Override public void onUnregistered(String instance) {}
}
