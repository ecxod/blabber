package eu.siacs.conversations.utils;

import static org.junit.Assert.*;

import android.Manifest;
import eu.siacs.conversations.BuildConfig;
import android.app.AppOpsManager;
import android.app.Application;
import android.os.Environment;
import android.os.Process;
import android.os.storage.StorageManager;

import java.io.File;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.StorageVolumeBuilder;
import org.robolectric.shadows.ShadowEnvironment;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, application = Application.class)
public class AttachmentPermissionsTest {
    private static final List<String> VOICE_PERMISSIONS = Arrays.asList(
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.RECORD_AUDIO);

    private void setSharedStorageAccess(Application app, int mode) {
        // The JVM has no mounted shared volume until the fixture supplies one.
        File external = ShadowEnvironment.addExternalDir("shared");
        StorageManager storage = app.getSystemService(StorageManager.class);
        Shadows.shadowOf(storage).addStorageVolume(new StorageVolumeBuilder(
                "primary", external, "Shared storage",
                Process.myUserHandle(), Environment.MEDIA_MOUNTED).setIsEmulated(true).build());
        AppOpsManager appOps = app.getSystemService(AppOpsManager.class);
        Shadows.shadowOf(appOps).setMode("android:manage_external_storage",
                Process.myUid(), app.getPackageName(), mode);
    }

    @Test
    @Config(sdk = {30, 33, 36})
    public void recordingAndSendingUseActualStorageAccessInsteadOfObsoleteRuntimeGrants() {
        Application app = RuntimeEnvironment.getApplication();
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE);
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        setSharedStorageAccess(app, AppOpsManager.MODE_ALLOWED);
        assertTrue(Environment.isExternalStorageManager());
        assertTrue(PermissionUtils.missingAttachmentPermissions(app, VOICE_PERMISSIONS, false).isEmpty());
        // The separate permission check when committing a finished recording must pass too.
        assertTrue(PermissionUtils.missingAttachmentPermissions(app,
                Collections.singletonList(Manifest.permission.WRITE_EXTERNAL_STORAGE), false).isEmpty());
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO);
        assertEquals(Collections.singletonList(Manifest.permission.RECORD_AUDIO),
                PermissionUtils.missingAttachmentPermissions(app, VOICE_PERMISSIONS, false));
    }

    @Test
    public void missingSharedStorageAccessIsNotSilentlyBypassed() {
        Application app = RuntimeEnvironment.getApplication();
        setSharedStorageAccess(app, AppOpsManager.MODE_ERRORED);
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE);
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        assertFalse(Environment.isExternalStorageManager());
        assertEquals(BuildConfig.PLAY_SCOPED_STORAGE ? Collections.emptyList() : VOICE_PERMISSIONS.subList(0, 2),
                PermissionUtils.missingAttachmentPermissions(app, VOICE_PERMISSIONS, false));
    }

    @Test
    public void internalFilesNeedOnlyMicrophoneAccess() {
        Application app = RuntimeEnvironment.getApplication();
        setSharedStorageAccess(app, AppOpsManager.MODE_ERRORED);
        Shadows.shadowOf(app).denyPermissions(VOICE_PERMISSIONS.toArray(new String[0]));
        assertEquals(Collections.singletonList(Manifest.permission.RECORD_AUDIO),
                PermissionUtils.missingAttachmentPermissions(app, VOICE_PERMISSIONS, true));
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        assertTrue(PermissionUtils.missingAttachmentPermissions(app, VOICE_PERMISSIONS, true).isEmpty());
    }

    @Test
    @Config(sdk = 23)
    public void olderAndroidStillRequestsMissingLegacyGrants() {
        Application app = RuntimeEnvironment.getApplication();
        Shadows.shadowOf(app).denyPermissions(VOICE_PERMISSIONS.toArray(new String[0]));
        assertEquals(BuildConfig.PLAY_SCOPED_STORAGE ? Collections.singletonList(Manifest.permission.RECORD_AUDIO) : VOICE_PERMISSIONS,
                PermissionUtils.missingAttachmentPermissions(app, VOICE_PERMISSIONS, false));
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.WRITE_EXTERNAL_STORAGE,
                Manifest.permission.RECORD_AUDIO);
        assertEquals(BuildConfig.PLAY_SCOPED_STORAGE ? Collections.emptyList() : Collections.singletonList(Manifest.permission.READ_EXTERNAL_STORAGE),
                PermissionUtils.missingAttachmentPermissions(app, VOICE_PERMISSIONS, false));
    }
}
