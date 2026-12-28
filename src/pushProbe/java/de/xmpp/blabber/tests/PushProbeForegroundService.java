package de.xmpp.blabber.tests;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import de.xmpp.blabber.R;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** A short foreground transition to verify the distributor's background-start grant. */
public final class PushProbeForegroundService extends Service {
    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(new NotificationChannel(
                    "probe-sync", "Push wake-up check", NotificationManager.IMPORTANCE_LOW));
            Notification.Builder builder = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "probe-sync") : new Notification.Builder(this);
            Notification notification = builder.setSmallIcon(R.drawable.ic_link_white_24dp)
                    .setContentTitle("Blabber Push Probe").setContentText("Push wake-up check").build();
            if (Build.VERSION.SDK_INT >= 34) startForeground(17038, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(17038, notification);
            new Thread(() -> {
                try {
                    JSONObject result = new JSONObject().put("foreground", true).put("digest", intent.getStringExtra("digest"))
                            .put("receivedAt", System.currentTimeMillis());
                    java.net.HttpURLConnection connection = null;
                    try {
                        connection = (java.net.HttpURLConnection) new java.net.URL("https://xmpp.de/").openConnection();
                        connection.setRequestMethod("HEAD");
                        connection.setInstanceFollowRedirects(false);
                        connection.setConnectTimeout(5000); connection.setReadTimeout(5000);
                        int status = connection.getResponseCode();
                        result.put("network", status >= 200 && status < 600);
                    } catch (Exception error) {
                        result.put("network", false).put("networkErrorClass", error.getClass().getSimpleName());
                    } finally { if (connection != null) connection.disconnect(); }
                    save(result);
                } catch (Exception ignored) {
                } finally { stopForeground(true); stopSelf(startId); }
            }, "Blabber-push-network-probe").start();
            return START_NOT_STICKY;
        } catch (Exception error) {
            try { save(new JSONObject().put("foreground", false).put("digest", intent.getStringExtra("digest"))
                    .put("errorClass", error.getClass().getSimpleName())); }
            catch (Exception ignored) {}
        }
        stopSelf(startId);
        return START_NOT_STICKY;
    }
    private void save(JSONObject result) throws Exception {
        File directory = new File(getFilesDir(), "push-probe"); directory.mkdirs();
        try (FileOutputStream stream = new FileOutputStream(new File(directory, "foreground.json"))) {
            stream.write(result.toString().getBytes(StandardCharsets.UTF_8));
        }
    }
}
