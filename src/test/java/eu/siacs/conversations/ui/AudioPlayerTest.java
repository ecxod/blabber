package eu.siacs.conversations.ui;

import static org.junit.Assert.*;

import android.Manifest;
import android.app.Application;
import android.app.AppOpsManager;
import android.content.Intent;
import android.media.MediaPlayer;
import android.os.Environment;
import android.os.Process;
import android.os.storage.StorageManager;
import android.provider.Settings;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowEnvironment;
import org.robolectric.shadows.ShadowMediaPlayer;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.shadows.StorageVolumeBuilder;

import eu.siacs.conversations.R;
import eu.siacs.conversations.entities.Account;
import eu.siacs.conversations.entities.Conversation;
import eu.siacs.conversations.entities.DownloadableFile;
import eu.siacs.conversations.entities.Message;
import eu.siacs.conversations.persistance.FileBackend;
import eu.siacs.conversations.services.AudioPlayer;
import eu.siacs.conversations.ui.adapter.MessageAdapter;
import eu.siacs.conversations.xmpp.Jid;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, application = Application.class)
public class AudioPlayerTest {
    public static class PlayerActivity extends XmppActivity {
        @Override protected void refreshUiReal() { }
        @Override void onBackendConnected() { }
    }

    private PlayerActivity activity;
    private AudioPlayer playback;
    private DownloadableFile file;
    private ImageButton button;
    private SeekBar progress;
    private final List<MediaPlayer> players = new ArrayList<>();

    @Before
    public void setUp() throws Exception {
        // Attach the real activity context/window without starting XMPP or emoji services.
        activity = Robolectric.buildActivity(PlayerActivity.class).get();
        activity.setTheme(R.style.ConversationsTheme);
        Shadows.shadowOf(activity.getApplication()).denyPermissions(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
                Manifest.permission.RECORD_AUDIO);
        file = new DownloadableFile(activity.getFilesDir(), "received-voice.m4a");
        Files.write(file.toPath(), new byte[]{1, 2, 3, 4});
        MessageAdapter adapter = new MessageAdapter(activity, new ArrayList<>()) {
            @Override public FileBackend getFileBackend() {
                return new FileBackend(null) {
                    @Override public DownloadableFile getFile(Message message) { return file; }
                };
            }
        };
        playback = new AudioPlayer(adapter);
        ShadowMediaPlayer.setCreateListener((player, shadow) -> players.add(player));
        // Simulate decoding, while exercising the actual click, data source, and player lifecycle.
        ShadowMediaPlayer.setMediaInfoProvider(source -> new ShadowMediaPlayer.MediaInfo(5000, 0));
        RelativeLayout row = new RelativeLayout(activity);
        TextView runtime = new TextView(activity);
        runtime.setId(R.id.runtime);
        row.addView(runtime);
        progress = new SeekBar(activity);
        progress.setId(R.id.progress);
        row.addView(progress);
        LinearLayout controls = new LinearLayout(activity);
        row.addView(controls);
        button = new ImageButton(activity);
        button.setId(R.id.play_pause);
        controls.addView(button);
        Account account = new Account(Jid.of("receiver@example.invalid"), "");
        Conversation conversation = new Conversation("Sender", account,
                Jid.of("sender@example.invalid"), Conversation.MODE_SINGLE);
        Message received = new Message(conversation, "", Message.ENCRYPTION_NONE, Message.STATUS_RECEIVED);
        received.setType(Message.TYPE_FILE);
        playback.init(row, received);
    }

    private void setSharedStorageAccess(boolean allowed) {
        File shared = ShadowEnvironment.addExternalDir("shared");
        Shadows.shadowOf(activity.getSystemService(StorageManager.class)).addStorageVolume(
                new StorageVolumeBuilder("primary", shared, "Shared storage", Process.myUserHandle(),
                        Environment.MEDIA_MOUNTED).setIsEmulated(true).build());
        Shadows.shadowOf(activity.getSystemService(AppOpsManager.class)).setMode(
                "android:manage_external_storage", Process.myUid(), activity.getPackageName(),
                allowed ? AppOpsManager.MODE_ALLOWED : AppOpsManager.MODE_ERRORED);
        assertEquals(allowed, Environment.isExternalStorageManager());
    }

    @After
    public void tearDown() {
        if (playback != null) playback.stop();
    }

    @Test
    @Config(sdk = {33, 36})
    public void receivedAudioStartsPausesResumesAndCompletesWithLegacyPermissionsDenied() {
        setSharedStorageAccess(true);
        button.performClick();
        assertEquals("Click must reach MediaPlayer instead of requesting obsolete permissions", 1, players.size());
        MediaPlayer player = players.get(0);
        assertTrue(player.isPlaying());
        assertTrue(progress.isEnabled());
        assertNull(Shadows.shadowOf(activity).getLastRequestedPermission());
        button.performClick();
        assertFalse(player.isPlaying());
        button.performClick();
        assertTrue(player.isPlaying());
        Shadows.shadowOf(player).invokeCompletionListener();
        assertEquals(ShadowMediaPlayer.State.END, Shadows.shadowOf(player).getState());
        assertFalse(progress.isEnabled());
    }

    @Test
    @Config(sdk = {23, 36})
    public void readablePrivateAudioNeedsNeitherStorageNorMicrophonePermission() {
        if (android.os.Build.VERSION.SDK_INT >= 30) setSharedStorageAccess(false);
        button.performClick();
        assertEquals(1, players.size());
        assertTrue(players.get(0).isPlaying());
        assertNull(Shadows.shadowOf(activity).getLastRequestedPermission());
    }

    @Test
    public void missingFileShowsAnErrorAndNextClickCanStartPlayback() throws Exception {
        setSharedStorageAccess(true);
        assertTrue(file.delete());
        button.performClick();
        assertEquals(ShadowMediaPlayer.State.END, Shadows.shadowOf(players.get(0)).getState());
        assertEquals(activity.getString(R.string.unable_to_play_audio), ShadowToast.getTextOfLatestToast());
        Files.write(file.toPath(), new byte[]{1, 2, 3, 4});
        button.performClick();
        assertEquals(2, players.size());
        assertTrue(players.get(1).isPlaying());
    }

    @Test
    public void decoderErrorReleasesPlayerAndReportsFailure() {
        button.performClick();
        MediaPlayer player = players.get(0);
        Shadows.shadowOf(player).invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, -1004);
        assertEquals(ShadowMediaPlayer.State.END, Shadows.shadowOf(player).getState());
        assertFalse(progress.isEnabled());
        assertEquals(activity.getString(R.string.unable_to_play_audio), ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void missingSharedAccessOpensModernSettingsInsteadOfLegacyPermissionRequest() {
        setSharedStorageAccess(false);
        file = new DownloadableFile(file.getAbsolutePath()) {
            @Override public boolean canRead() { return false; }
        };
        button.performClick();
        assertTrue(players.isEmpty());
        assertNull(Shadows.shadowOf(activity).getLastRequestedPermission());
        if (eu.siacs.conversations.BuildConfig.PLAY_SCOPED_STORAGE) {
            assertEquals(activity.getString(R.string.media_file_unavailable), ShadowToast.getTextOfLatestToast());
            assertNull(Shadows.shadowOf(activity).getNextStartedActivityForResult());
            return;
        }
        android.app.Dialog dialog = ShadowAlertDialog.getLatestDialog();
        ((androidx.appcompat.app.AlertDialog) dialog).getButton(
                androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        Intent intent = Shadows.shadowOf(activity).getNextStartedActivityForResult().intent;
        assertEquals(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, intent.getAction());
        assertEquals("package:" + activity.getPackageName(), intent.getDataString());
    }
}
