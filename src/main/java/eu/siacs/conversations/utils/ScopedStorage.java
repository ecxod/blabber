package eu.siacs.conversations.utils;

import android.content.Context;
import android.os.Environment;
import java.io.File;
import java.io.IOException;
import eu.siacs.conversations.BuildConfig;
import eu.siacs.conversations.persistance.FileBackend;

/** App-owned storage for the Play distribution, without all-files access. */
public final class ScopedStorage {
    private static Context application;
    private ScopedStorage() {}

    public static void initialize(Context context) {
        application = context.getApplicationContext();
    }

    public static File mediaRoot(Context context) {
        File[] directories = context.getExternalMediaDirs();
        if (directories != null) {
            for (File directory : directories) if (directory != null) return directory;
        }
        return new File(context.getFilesDir(), "Media");
    }

    public static File exportDirectory(String name) {
        if (application == null) throw new IllegalStateException("Application storage is not initialized");
        return new File(mediaRoot(application), name);
    }

    public static File legacyRoot() {
        return new File(Environment.getExternalStorageDirectory(), FileBackend.APP_DIRECTORY + "/Media");
    }

    /** Existing absolute paths keep working after the user imports their old media tree. */
    public static File resolve(Context context, File file) {
        if (!BuildConfig.PLAY_SCOPED_STORAGE || file == null) return file;
        File currentRoot = StorageHelper.getConversationsDirectory(context, "null");
        try {
            String legacy = legacyRoot().getCanonicalPath() + File.separator;
            String current = currentRoot.getCanonicalPath() + File.separator;
            String path = file.getCanonicalPath();
            if (path.startsWith(legacy)) {
                File imported = new File(currentRoot, path.substring(legacy.length()));
                if (imported.isFile() && imported.canRead()) return imported;
            } else if (path.startsWith(current) && !file.exists()) {
                File previous = new File(legacyRoot(), path.substring(current.length()));
                if (previous.isFile() && previous.canRead()) return previous;
            }
        } catch (IOException ignored) {
            // A missing file stays missing; callers retain their normal retry/error handling.
        }
        return file;
    }
}
