package eu.siacs.conversations.persistance;

import static org.junit.Assert.*;
import android.app.Application;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import java.lang.reflect.Constructor;
import java.util.Collections;
import java.util.UUID;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=36, application=Application.class)
public class MediaAvailabilityTest {
    @Test public void importedFilesClearTheirMissingFlagWithoutRestoringDeletedMessages() throws Exception {
        Constructor<DatabaseBackend> constructor=DatabaseBackend.class.getDeclaredConstructor(Context.class);
        constructor.setAccessible(true);
        try (DatabaseBackend backend=constructor.newInstance(RuntimeEnvironment.getApplication())) {
            SQLiteDatabase db=backend.getWritableDatabase();
            String uuid=UUID.randomUUID().toString();
            db.execSQL("INSERT INTO messages(uuid,type,relativeFilePath,file_deleted,deleted) VALUES(?,2,?,1,0)",
                    new Object[]{uuid,"voice.m4a"});
            assertTrue(backend.hasStoredMedia());
            DatabaseBackend.FilePathInfo info=backend.getFilePathInfo().get(0);
            assertTrue(info.FileDeleted);
            assertTrue(info.setFileDeleted(false));
            backend.markFilesAsChanged(Collections.singletonList(info));
            assertFalse(backend.getFilePathInfo().get(0).FileDeleted);
            assertFalse(backend.getFilePathInfo().get(0).setFileDeleted(false));
            db.execSQL("UPDATE messages SET deleted=1 WHERE uuid=?", new Object[]{uuid});
            assertFalse(backend.hasStoredMedia());
        }
    }
}
