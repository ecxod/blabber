package eu.siacs.conversations.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;
import android.widget.TextView;
import android.view.View;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import eu.siacs.conversations.R;

/** User-selected destinations use SAF grants rather than access to all shared files. */
public class MediaExportActivity extends Activity {
    private static final int SAVE_DOCUMENT = 811;
    private boolean exporting;
    private final java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean(false);

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_media_transfer);
        ((TextView)findViewById(R.id.media_transfer_title)).setText(R.string.media_export_title);
        ((TextView)findViewById(R.id.media_transfer_status)).setText(R.string.media_export_choose_destination);
        findViewById(R.id.media_transfer_select).setVisibility(View.GONE);
        findViewById(R.id.media_transfer_close).setOnClickListener(v -> { cancelled.set(true); finish(); });
        if (state == null) startActivityForResult(createPicker(getIntent()), SAVE_DOCUMENT);
        else if (state.getBoolean("exporting")) {
            Toast.makeText(this, R.string.media_export_failed, Toast.LENGTH_LONG).show();
            finish();
        }
    }

    public static Intent createPicker(Intent source) {
        String mime = source.getStringExtra("mime");
        return new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime == null ? "application/octet-stream" : mime)
                .putExtra(Intent.EXTRA_TITLE, source.getStringExtra("name"));
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != SAVE_DOCUMENT) return;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) { finish(); return; }
        if (exporting) return;
        exporting = true;
        Uri destination = data.getData();
        String sourcePath = getIntent().getStringExtra("source");
        if (sourcePath == null) { finish(); return; }
        File source = new File(sourcePath);
        ((TextView)findViewById(R.id.media_transfer_status)).setText(R.string.media_export_running);
        new Thread(() -> {
            boolean success = false;
            try (InputStream input = new FileInputStream(source); OutputStream output = getContentResolver().openOutputStream(destination)) {
                if (output == null) throw new java.io.IOException("No output stream");
                byte[] buffer = new byte[65536]; int count;
                while ((count=input.read(buffer))!=-1) {
                    if (cancelled.get()) throw new java.io.IOException("Export cancelled");
                    output.write(buffer,0,count);
                }
                success = true;
            } catch (Exception ignored) {}
            final boolean saved = success;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(this, saved ? R.string.media_export_done : R.string.media_export_failed, Toast.LENGTH_LONG).show();
                finish();
            });
        }, "blabber-media-export").start();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("exporting", exporting);
        super.onSaveInstanceState(state);
    }
    @Override public void onBackPressed() { cancelled.set(true); super.onBackPressed(); }
    @Override protected void onDestroy() { cancelled.set(true); super.onDestroy(); }
}
