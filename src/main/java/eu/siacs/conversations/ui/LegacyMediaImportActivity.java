package eu.siacs.conversations.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.widget.Button;
import android.widget.TextView;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import eu.siacs.conversations.BuildConfig;
import eu.siacs.conversations.R;
import eu.siacs.conversations.utils.LegacyMediaImporter;
import eu.siacs.conversations.utils.StorageHelper;
import eu.siacs.conversations.persistance.DatabaseBackend;
import androidx.appcompat.app.AlertDialog;

public class LegacyMediaImportActivity extends XmppActivity {
    private static final int PICK_FOLDER = 810;
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private boolean copying;

    public static boolean offerIfNeeded(XmppActivity activity) {
        if (!BuildConfig.PLAY_SCOPED_STORAGE || activity.xmppConnectionService == null || activity.isFinishing()) return false;
        android.content.SharedPreferences preferences = activity.getPreferences();
        if (preferences.getBoolean("play_media_import_offered", false)) return false;
        preferences.edit().putBoolean("play_media_import_offered", true).apply();
        if (activity.xmppConnectionService.usingInnerStorage() || !DatabaseBackend.getInstance(activity).hasStoredMedia()) return false;
        new AlertDialog.Builder(activity).setTitle(R.string.legacy_media_import_title)
                .setMessage(R.string.legacy_media_import_offer)
                .setPositiveButton(R.string.legacy_media_import_title, (dialog, which) -> activity.startActivity(new Intent(activity, LegacyMediaImportActivity.class)))
                .setNegativeButton(android.R.string.cancel, null).show();
        return true;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!BuildConfig.PLAY_SCOPED_STORAGE) { finish(); return; }
        setContentView(R.layout.activity_media_transfer);
        ((TextView)findViewById(R.id.media_transfer_title)).setText(R.string.legacy_media_import_title);
        ((TextView)findViewById(R.id.media_transfer_status)).setText(R.string.legacy_media_import_description);
        Button select = findViewById(R.id.media_transfer_select);
        select.setText(R.string.legacy_media_select_folder);
        select.setOnClickListener(v -> startActivityForResult(createPicker(), PICK_FOLDER));
        findViewById(R.id.media_transfer_close).setOnClickListener(v -> { cancelled.set(true); finish(); });
    }

    public static Intent createPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:blabber.im/Media"));
        return intent;
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_FOLDER || resultCode != Activity.RESULT_OK || data == null || data.getData() == null || copying) return;
        copying = true;
        final Uri tree = data.getData();
        findViewById(R.id.media_transfer_select).setEnabled(false);
        ((TextView)findViewById(R.id.media_transfer_status)).setText(R.string.legacy_media_import_running);
        new Thread(() -> {
            int count = 0;
            boolean success = false;
            try { count = new LegacyMediaImporter(getContentResolver(), tree,
                    StorageHelper.getConversationsDirectory(this, "null"), cancelled).copy(); success = true; }
            catch (IOException | RuntimeException ignored) { /* Only a generic result is shown; no message content is logged. */ }
            final int imported = count;
            final boolean complete = success;
            runOnUiThread(() -> {
                copying = false;
                if (xmppConnectionService != null) xmppConnectionService.restartFileObserver();
                if (isFinishing() || isDestroyed()) return;
                findViewById(R.id.media_transfer_select).setEnabled(true);
                ((TextView)findViewById(R.id.media_transfer_status)).setText(complete
                        ? getString(R.string.legacy_media_import_done, imported) : getString(R.string.legacy_media_import_failed));
            });
        }, "blabber-media-import").start();
    }

    @Override public void onBackPressed() { cancelled.set(true); super.onBackPressed(); }
    @Override protected void onDestroy() { cancelled.set(true); super.onDestroy(); }
    @Override void onBackendConnected() {}
    @Override protected void refreshUiReal() {}
}
