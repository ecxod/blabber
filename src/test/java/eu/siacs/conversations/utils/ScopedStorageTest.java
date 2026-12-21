package eu.siacs.conversations.utils;

import static org.junit.Assert.*;
import android.app.Application;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import androidx.core.content.FileProvider;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Robolectric;
import eu.siacs.conversations.services.XmppConnectionService;
import org.robolectric.annotation.Config;
import eu.siacs.conversations.BuildConfig;
import eu.siacs.conversations.persistance.FileBackend;
import eu.siacs.conversations.ui.LegacyMediaImportActivity;
import eu.siacs.conversations.ui.MediaExportActivity;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, application = Application.class)
public class ScopedStorageTest {
    Application app;
    @Before public void setup() {
        app=RuntimeEnvironment.getApplication();
        ScopedStorage.initialize(app);
        FileBackend.STORAGE_INDEX.set(0);
        // Each Robolectric method has a new data directory; reattach the provider as
        // Android does at process startup so its cached roots belong to this fixture.
        new FileProvider().attachInfo(app, app.getPackageManager().resolveContentProvider(
                app.getPackageName()+".files", PackageManager.GET_META_DATA));
    }

    @Test public void playUsesWritableAppMediaWithoutAllFilesAccess() throws Exception {
        File root=StorageHelper.getConversationsDirectory(app, "null");
        if (BuildConfig.PLAY_SCOPED_STORAGE) {
            assertEquals(ScopedStorage.mediaRoot(app), root);
            assertTrue(root.isDirectory() || root.mkdirs());
            File recording=new File(StorageHelper.getConversationsDirectory(app, "Audios"), "test.m4a");
            assertTrue(recording.getParentFile().isDirectory() || recording.getParentFile().mkdirs());
            Files.write(recording.toPath(), new byte[]{1,2,3});
            assertArrayEquals(new byte[]{1,2,3}, Files.readAllBytes(recording.toPath()));
            assertEquals("content", FileProvider.getUriForFile(app, app.getPackageName()+".files", recording).getScheme());
            assertTrue(StorageHelper.getBackupDirectory(null).startsWith(root.getAbsolutePath()+File.separator));
        } else assertEquals(ScopedStorage.legacyRoot(), root);
        PackageInfo info=app.getPackageManager().getPackageInfo(app.getPackageName(), PackageManager.GET_PERMISSIONS);
        assertEquals(!BuildConfig.PLAY_SCOPED_STORAGE, Arrays.asList(info.requestedPermissions).contains("android.permission.MANAGE_EXTERNAL_STORAGE"));
    }

    @Test public void absoluteLegacyReferencesResolveAfterImportWithoutRewritingTheDatabase() throws Exception {
        File old=new File(ScopedStorage.legacyRoot(), "blabber.im Audios/Sent/voice.m4a");
        File imported=new File(ScopedStorage.mediaRoot(app), "blabber.im Audios/Sent/voice.m4a");
        assertTrue(imported.getParentFile().isDirectory() || imported.getParentFile().mkdirs());
        Files.write(imported.toPath(), new byte[]{4});
        assertEquals(BuildConfig.PLAY_SCOPED_STORAGE ? imported : old, ScopedStorage.resolve(app, old));
        File unrelated=new File(app.getFilesDir(), "other.m4a");
        assertSame(unrelated, ScopedStorage.resolve(app, unrelated));
        File missing = new File(old.getAbsolutePath()+".missing");
        assertSame(missing, ScopedStorage.resolve(app, missing));
    }

    @Test public void revokedLegacyAccessAndSdcardAliasesStillResolveTheImportedCopy() throws Exception {
        File imported=new File(ScopedStorage.mediaRoot(app), "blabber.im Audios/old.m4a");
        assertTrue(imported.getParentFile().isDirectory() || imported.getParentFile().mkdirs());
        Files.write(imported.toPath(), new byte[]{7});
        File denied=new File(ScopedStorage.legacyRoot(), "blabber.im Audios/old.m4a") {
            @Override public String getCanonicalPath() throws java.io.IOException { throw new java.io.IOException("Legacy access revoked"); }
        };
        assertEquals(BuildConfig.PLAY_SCOPED_STORAGE ? imported : denied, ScopedStorage.resolve(app, denied));
        File alias=new File("/sdcard/blabber.im/Media/blabber.im Audios/old.m4a");
        assertEquals(BuildConfig.PLAY_SCOPED_STORAGE ? imported : alias, ScopedStorage.resolve(app, alias));
    }

    @Test public void malformedLegacyReferencesCannotEscapeTheMediaFolder() throws Exception {
        File outside=new File(ScopedStorage.mediaRoot(app).getParentFile(), "outside.m4a");
        Files.write(outside.toPath(), new byte[]{9});
        File invalid=new File(ScopedStorage.legacyRoot(), "../outside.m4a");
        assertSame(invalid, ScopedStorage.resolve(app, invalid));
    }

    @Test public void privateMediaStillSupportsPlaybackAndSharing() throws Exception {
        FileBackend.STORAGE_INDEX.set(1);
        File voice = new File(StorageHelper.getConversationsDirectory(app, "Audios"), "private.m4a");
        assertTrue(voice.getParentFile().isDirectory() || voice.getParentFile().mkdirs());
        Files.write(voice.toPath(), new byte[]{5});
        assertTrue(voice.getAbsolutePath().startsWith(app.getFilesDir().getAbsolutePath()+File.separator));
        assertTrue(PermissionUtils.canReadMedia(app, voice));
        assertEquals("content", FileProvider.getUriForFile(app, app.getPackageName()+".files", voice).getScheme());
    }

    @Test public void playCameraCaptureUsesGrantedCacheUrisInsteadOfWritingToDcim() {
        if (!BuildConfig.PLAY_SCOPED_STORAGE) FileBackend.STORAGE_INDEX.set(1);
        FileBackend backend=new FileBackend(Robolectric.buildService(XmppConnectionService.class).get());
        Uri photo=backend.getTakePhotoUri();
        Uri video=backend.getTakeVideoUri();
        assertEquals("content", photo.getScheme());
        assertEquals("content", video.getScheme());
        if (BuildConfig.PLAY_SCOPED_STORAGE) {
            assertTrue(photo.getPath().startsWith("/cache/Camera/"));
            assertTrue(video.getPath().startsWith("/cache/Camera/"));
        }
    }

    @Test public void migrationPickerRequestsReadAccessAndExportLetsTheUserChooseADestination() {
        Intent picker=LegacyMediaImportActivity.createPicker();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, picker.getAction());
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, picker.getFlags());
        Intent save=MediaExportActivity.createPicker(new Intent().putExtra("name", "video.mp4").putExtra("mime", "video/mp4"));
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, save.getAction());
        assertTrue(save.hasCategory(Intent.CATEGORY_OPENABLE));
        assertEquals("video/mp4", save.getType());
        assertEquals("video.mp4", save.getStringExtra(Intent.EXTRA_TITLE));
    }
}
