package de.xmpp.blabber.services;

import static org.junit.Assert.*;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 36}, application = Application.class)
public class ForegroundChannelStartupTest {
    @Test
    public void firstStartHasServiceChannelsBeforeBackgroundChannelWorkCompletes() throws Exception {
        XmppConnectionService service = Robolectric.buildService(XmppConnectionService.class).get();
        NotificationManager manager = service.getSystemService(NotificationManager.class);
        assertNull(manager.getNotificationChannel(NotificationService.FOREGROUND_CHANNEL_ID));
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch blocked = new CountDownLatch(1);
        CountDownLatch drained = new CountDownLatch(1);
        service.mNotificationChannelExecutor.execute(() -> {
            blocked.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        try {
            assertTrue(blocked.await(5, TimeUnit.SECONDS));
            service.updateNotificationChannels();
            Notification notification = service.getNotificationService().createForegroundNotification();
            assertNotNull("Channel must exist before startForeground", manager.getNotificationChannel(notification.getChannelId()));
            assertNotNull(manager.getNotificationChannel(NotificationService.ONGOING_CALLS_CHANNEL_ID));
            assertNotNull(notification.getSmallIcon());
            assertEquals("status", manager.getNotificationChannel(notification.getChannelId()).getGroup());
            assertEquals("calls", manager.getNotificationChannel(NotificationService.ONGOING_CALLS_CHANNEL_ID).getGroup());
        } finally {
            release.countDown();
            service.mNotificationChannelExecutor.execute(drained::countDown);
            assertTrue(drained.await(5, TimeUnit.SECONDS));
        }
    }

    @Test
    public void repeatedInitializationKeepsExistingChannelSettings() {
        XmppConnectionService service = Robolectric.buildService(XmppConnectionService.class).get();
        NotificationManager manager = service.getSystemService(NotificationManager.class);
        NotificationChannel existing = new NotificationChannel(NotificationService.FOREGROUND_CHANNEL_ID,
                "User channel", NotificationManager.IMPORTANCE_NONE);
        existing.setShowBadge(true);
        manager.createNotificationChannel(existing);
        service.getNotificationService().initializeForegroundChannels();
        service.getNotificationService().initializeForegroundChannels();
        NotificationChannel retained = manager.getNotificationChannel(NotificationService.FOREGROUND_CHANNEL_ID);
        assertEquals(NotificationManager.IMPORTANCE_NONE, retained.getImportance());
        assertEquals("User channel", retained.getName());
        assertTrue(retained.canShowBadge());
    }
}
