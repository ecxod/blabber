package eu.siacs.conversations.utils;

import static org.junit.Assert.*;

import android.Manifest;
import eu.siacs.conversations.BuildConfig;
import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.pm.ServiceInfo;
import android.view.View;
import android.widget.FrameLayout;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, application = Application.class)
public class Android36CompatibilityTest {
    @Test
    public void protectsContentFromSystemBarsAndKeyboardWithoutAccumulatingPadding() {
        try (org.robolectric.android.controller.ActivityController<Activity> controller =
                     Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            activity.setContentView(new FrameLayout(activity));
            View content = activity.findViewById(android.R.id.content);
            content.setPadding(2, 3, 4, 5);
            AndroidWindowInsets.apply(activity);
            WindowInsetsCompat shown = new WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 24, 0, 32))
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 240))
                    .build();
            ViewCompat.dispatchApplyWindowInsets(content, shown);
            assertEquals(27, content.getPaddingTop());
            assertEquals(245, content.getPaddingBottom());
            AndroidWindowInsets.apply(activity);
            ViewCompat.dispatchApplyWindowInsets(content, shown);
            assertEquals(27, content.getPaddingTop());
            assertEquals(245, content.getPaddingBottom());
            WindowInsetsCompat hidden = new WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 24, 0, 32))
                    .build();
            ViewCompat.dispatchApplyWindowInsets(content, hidden);
            assertEquals(37, content.getPaddingBottom());
        }
    }

    @Test
    public void declaresForegroundTypesForMessagingCallsAndBackups() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        ServiceInfo messaging = app.getPackageManager().getServiceInfo(new ComponentName(
                app.getPackageName(), "eu.siacs.conversations.services.XmppConnectionService"), 0);
        assertFalse(messaging.exported);
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                messaging.getForegroundServiceType() & ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                messaging.getForegroundServiceType() & ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA,
                messaging.getForegroundServiceType() & ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
        for (String name : new String[]{"ExportBackupService", "ImportBackupService"}) {
            ServiceInfo backup = app.getPackageManager().getServiceInfo(new ComponentName(
                    app.getPackageName(), "eu.siacs.conversations.services." + name), 0);
            assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, backup.getForegroundServiceType());
        }
    }

    @Test
    @Config(sdk = 23)
    public void legacyStorageRequiresBothReadAndWriteGrants() {
        Application app = RuntimeEnvironment.getApplication();
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE);
        assertEquals(BuildConfig.PLAY_SCOPED_STORAGE, Compatibility.hasStoragePermission(app));
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        assertEquals(BuildConfig.PLAY_SCOPED_STORAGE, Compatibility.hasStoragePermission(app));
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE);
        assertTrue(Compatibility.hasStoragePermission(app));
    }
}
