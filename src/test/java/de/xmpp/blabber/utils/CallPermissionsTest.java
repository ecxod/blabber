package de.xmpp.blabber.utils;

import static org.junit.Assert.*;
import android.Manifest;
import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.preference.PreferenceManager;
import android.provider.Settings;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import de.xmpp.blabber.services.NotificationService;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,33,36},application=Application.class)
public class CallPermissionsTest {
    private Application app(){return RuntimeEnvironment.getApplication();}
    private void permitAll() {
        Shadows.shadowOf(app().getPackageManager()).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY,true);
        Shadows.shadowOf(app()).grantPermissions(Manifest.permission.RECORD_AUDIO,Manifest.permission.CAMERA);
        if(Build.VERSION.SDK_INT>=33)Shadows.shadowOf(app()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        Shadows.shadowOf((NotificationManager)app().getSystemService(Context.NOTIFICATION_SERVICE)).setNotificationsEnabled(true);
    }
    @Test @Config(sdk={33,36}) public void oldAskedMarkerDoesNotHideDisabledNotifications() {
        permitAll();PreferenceManager.getDefaultSharedPreferences(app()).edit().putBoolean("notification_permission_requested",true).commit();
        Shadows.shadowOf((NotificationManager)app().getSystemService(Context.NOTIFICATION_SERVICE)).setNotificationsEnabled(false);
        assertTrue(CallPermissions.read(app(),null).missing.contains(CallPermissions.Issue.NOTIFICATIONS));
    }
    @Test public void revokedAndRestoredMicrophoneAndCameraAreReadFresh() {
        permitAll();Shadows.shadowOf(app()).denyPermissions(Manifest.permission.RECORD_AUDIO,Manifest.permission.CAMERA);
        CallPermissions.State denied=CallPermissions.read(app(),null);
        assertTrue(denied.missing.contains(CallPermissions.Issue.MICROPHONE));assertTrue(denied.missing.contains(CallPermissions.Issue.CAMERA));
        Shadows.shadowOf(app()).grantPermissions(Manifest.permission.RECORD_AUDIO,Manifest.permission.CAMERA);
        CallPermissions.State granted=CallPermissions.read(app(),null);
        assertFalse(granted.missing.contains(CallPermissions.Issue.MICROPHONE));assertFalse(granted.missing.contains(CallPermissions.Issue.CAMERA));
    }
    @Test public void cameraIsOnlyRequestedOnCameraDevicesAndGrantedPermissionsAreSkipped() {
        permitAll();Shadows.shadowOf(app()).denyPermissions(Manifest.permission.CAMERA);
        assertTrue(CallPermissions.missingRuntime(app()).contains(Manifest.permission.CAMERA));
        assertFalse(CallPermissions.missingRuntime(app()).contains(Manifest.permission.RECORD_AUDIO));
        Shadows.shadowOf(app().getPackageManager()).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY,false);
        assertFalse(CallPermissions.read(app(),null).missing.contains(CallPermissions.Issue.CAMERA));
        assertFalse(CallPermissions.missingRuntime(app()).contains(Manifest.permission.CAMERA));
    }
    @Test @Config(sdk={33,36}) public void blockedCallChannelIsDetectedEvenWithGlobalPermission() {
        permitAll();NotificationManager manager=(NotificationManager)app().getSystemService(Context.NOTIFICATION_SERVICE);
        manager.createNotificationChannel(new NotificationChannel(NotificationService.DEFAULT_INCOMING_CALLS_CHANNEL_ID,"Calls",NotificationManager.IMPORTANCE_NONE));
        CallPermissions.State state=CallPermissions.read(app(),null);
        assertFalse(state.missing.contains(CallPermissions.Issue.NOTIFICATIONS));
        assertTrue(state.missing.contains(CallPermissions.Issue.CALL_CHANNEL));
        assertEquals(NotificationService.DEFAULT_INCOMING_CALLS_CHANNEL_ID,state.blockedChannel);
    }
    @Test @Config(sdk={33,36}) public void obsoleteUnselectedContactChannelsDoNotCauseWarnings() {
        permitAll();NotificationManager manager=(NotificationManager)app().getSystemService(Context.NOTIFICATION_SERVICE);
        manager.createNotificationChannel(new NotificationChannel("XxXx_incoming_calls_obsolete_1","Old call",NotificationManager.IMPORTANCE_NONE));
        assertFalse(CallPermissions.read(app(),null).missing.contains(CallPermissions.Issue.CALL_CHANNEL));
    }
    @Test public void settingsAlwaysTargetTheCurrentInstallation() {
        Intent microphone=CallPermissions.settings(app(),CallPermissions.Issue.MICROPHONE,null);
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,microphone.getAction());
        assertEquals("package:"+app().getPackageName(),microphone.getDataString());
        Intent notifications=CallPermissions.settings(app(),CallPermissions.Issue.NOTIFICATIONS,null);
        if(Build.VERSION.SDK_INT>=26)assertEquals(app().getPackageName(),notifications.getStringExtra(Settings.EXTRA_APP_PACKAGE));
        else assertEquals(microphone.getData(),notifications.getData());
    }
    @Test public void cameraDenialAndScreenPresentationAreDistinctFromMicrophoneAccess() {
        CallPermissions.State state=CallPermissions.evaluate(true,true,true,false,false,null);
        assertFalse(state.missing.contains(CallPermissions.Issue.MICROPHONE));
        assertTrue(state.missing.contains(CallPermissions.Issue.CAMERA));assertTrue(state.missing.contains(CallPermissions.Issue.FULL_SCREEN));
        assertFalse(state.ready());assertTrue(CallPermissions.evaluate(true,true,true,true,true,null).ready());
    }
}
