package eu.siacs.conversations.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.MenuItem;
import android.widget.Toast;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.davemorrissey.labs.subscaleview.ImageSource;
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView;
import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.audio.AudioAttributes;
import com.google.android.exoplayer2.ui.PlayerView;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import eu.siacs.conversations.R;
import eu.siacs.conversations.ui.util.Attachment;
import eu.siacs.conversations.utils.AndroidWindowInsets;
import eu.siacs.conversations.utils.MediaQuality;
import eu.siacs.conversations.utils.ThemeHelper;

/** A local preview: nothing is uploaded until the user presses Send. */
public class MediaSendActivity extends AppCompatActivity {
    public static final String ATTACHMENTS = "media_send_attachments";
    public static final String QUALITY = "media_send_quality";
    public static final String CAPTION = "media_send_caption";
    private final ExecutorService thumbnails = Executors.newSingleThreadExecutor();
    private ArrayList<Attachment> attachments;
    private int index;
    private long position;
    private ExoPlayer player;
    private PlayerView video;
    private SubsamplingScaleImageView photo;
    private Toolbar toolbar;

    public static Intent intent(Activity activity, List<Attachment> attachments) {
        Intent intent = new Intent(activity, MediaSendActivity.class);
        intent.putParcelableArrayListExtra(ATTACHMENTS, new ArrayList<>(attachments));
        for (Attachment attachment : attachments) {
            Uri uri = attachment.getUri();
            if ("content".equals(uri.getScheme())) {
                if (intent.getClipData() == null) intent.setClipData(ClipData.newRawUri("media", uri));
                else intent.getClipData().addItem(new ClipData.Item(uri));
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return intent;
    }

    @Override public void onCreate(Bundle state) {
        setTheme(ThemeHelper.find(this));
        super.onCreate(state);
        setContentView(R.layout.activity_media_send);
        AndroidWindowInsets.apply(this);
        attachments = state == null ? getIntent().getParcelableArrayListExtra(ATTACHMENTS)
                : state.getParcelableArrayList(ATTACHMENTS);
        if (attachments == null || attachments.isEmpty()) { finish(); return; }
        if (state != null) {
            index = Math.min(state.getInt("index"), attachments.size() - 1);
            position = state.getLong("position");
        }
        if (state == null) ((EditText) findViewById(R.id.media_send_caption))
                .setText(getIntent().getStringExtra(CAPTION));
        photo = findViewById(R.id.media_send_photo);
        video = findViewById(R.id.media_send_video);
        toolbar = findViewById(R.id.media_send_toolbar);
        toolbar.setNavigationIcon(R.drawable.ic_close_white_24dp);
        toolbar.setNavigationContentDescription(R.string.cancel);
        toolbar.setNavigationOnClickListener(v -> finish());
        RadioGroup quality = findViewById(R.id.media_send_quality);
        quality.setOnCheckedChangeListener((group, checked) -> ((TextView) findViewById(
                R.id.media_send_quality_hint)).setText(checked == R.id.media_send_hd
                ? R.string.media_hd_hint : R.string.media_standard_hint));
        findViewById(R.id.media_send_confirm).setOnClickListener(v -> confirm());
        toolbar.getMenu().add(0, R.id.media_send_remove, 0, R.string.action_delete).setIcon(R.drawable.ic_delete_white_24dp)
                .setShowAsActionFlags(MenuItem.SHOW_AS_ACTION_ALWAYS)
                .setOnMenuItemClickListener(item -> {
                    releasePlayer();
                    attachments.remove(index);
                    if (attachments.isEmpty()) { finish(); return true; }
                    index = Math.min(index, attachments.size() - 1);
                    position = 0;
                    buildThumbnails();
                    showCurrent();
                    return true;
                });
        buildThumbnails();
    }

    private void buildThumbnails() {
        LinearLayout row = findViewById(R.id.media_send_thumbnails);
        row.removeAllViews();
        int size = Math.round(64 * getResources().getDisplayMetrics().density);
        for (int i = 0; i < attachments.size(); i++) {
            final int item = i;
            ImageButton button = new ImageButton(this);
            button.setId(View.generateViewId());
            button.setTag("media_send_thumbnail_" + i);
            button.setContentDescription(getString(R.string.media_item_number, i + 1, attachments.size()));
            button.setScaleType(ImageView.ScaleType.CENTER_CROP);
            button.setImageResource((attachments.get(i).getMime() != null && attachments.get(i).getMime().startsWith("video/"))
                    ? R.drawable.ic_video_grey600_48dp : R.drawable.ic_image_grey600_48dp);
            row.addView(button, new LinearLayout.LayoutParams(size, size));
            button.setOnClickListener(v -> { releasePlayer(); index = item; position = 0; showCurrent(); });
            Attachment attachment = attachments.get(i);
            thumbnails.execute(() -> {
                Bitmap bitmap = thumbnail(attachment);
                if (bitmap != null) runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) button.setImageBitmap(bitmap);
                    else bitmap.recycle();
                });
            });
        }
    }

    @Override protected void onStart() {
        super.onStart();
        if (attachments != null && !attachments.isEmpty()) showCurrent();
    }

    private void showCurrent() {
        Attachment attachment = attachments.get(index);
        toolbar.setTitle(getString(R.string.media_item_number, index + 1, attachments.size()));
        if (attachment.getMime() != null && attachment.getMime().startsWith("video/")) {
            photo.setVisibility(View.GONE);
            photo.recycle();
            video.setVisibility(View.VISIBLE);
            player = new ExoPlayer.Builder(this).build();
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
            video.setPlayer(player);
            video.setControllerShowTimeoutMs(0);
            player.addListener(new com.google.android.exoplayer2.Player.Listener() {
                @Override public void onPlayerError(com.google.android.exoplayer2.PlaybackException error) {
                    Toast.makeText(MediaSendActivity.this, R.string.media_preview_failed, Toast.LENGTH_LONG).show();
                }
            });
            player.setMediaItem(MediaItem.fromUri(attachment.getUri()));
            player.seekTo(position);
            player.prepare();
        } else {
            video.setVisibility(View.GONE);
            photo.setVisibility(View.VISIBLE);
            photo.setImage(ImageSource.uri(attachment.getUri()));
        }
    }

    private void confirm() {
        findViewById(R.id.media_send_confirm).setEnabled(false);
        String caption = ((EditText) findViewById(R.id.media_send_caption)).getText().toString().trim();
        MediaQuality quality = ((RadioGroup) findViewById(R.id.media_send_quality)).getCheckedRadioButtonId()
                == R.id.media_send_hd ? MediaQuality.HD : MediaQuality.STANDARD;
        Intent result = new Intent().putParcelableArrayListExtra(ATTACHMENTS, attachments)
                .putExtra(QUALITY, quality.name()).putExtra(CAPTION, caption);
        setResult(RESULT_OK, result);
        finish();
    }

    private Bitmap thumbnail(Attachment attachment) {
        try {
            if (attachment.getMime() != null && attachment.getMime().startsWith("video/")) {
                MediaMetadataRetriever metadata = new MediaMetadataRetriever();
                try {
                    metadata.setDataSource(this, attachment.getUri());
                    Bitmap frame = metadata.getFrameAtTime();
                    if (frame == null) return null;
                    Bitmap small = android.media.ThumbnailUtils.extractThumbnail(frame, 128, 128);
                    if (small != frame) frame.recycle();
                    return small;
                } finally { metadata.release(); }
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            try (InputStream input = getContentResolver().openInputStream(attachment.getUri())) {
                BitmapFactory.decodeStream(input, null, options);
            }
            options.inJustDecodeBounds = false;
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 256)
                options.inSampleSize *= 2;
            try (InputStream input = getContentResolver().openInputStream(attachment.getUri())) {
                return BitmapFactory.decodeStream(input, null, options);
            }
        } catch (Exception | OutOfMemoryError error) { return null; }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("index", index);
        state.putLong("position", player == null ? position : player.getCurrentPosition());
        super.onSaveInstanceState(state);
        state.putParcelableArrayList(ATTACHMENTS, attachments);
    }

    private void releasePlayer() {
        if (player != null) { position = player.getCurrentPosition(); player.release(); player = null; }
        if (video != null) video.setPlayer(null);
    }

    @Override protected void onStop() { releasePlayer(); super.onStop(); }
    @Override protected void onDestroy() {
        thumbnails.shutdownNow();
        if (photo != null) photo.recycle();
        super.onDestroy();
    }
}
