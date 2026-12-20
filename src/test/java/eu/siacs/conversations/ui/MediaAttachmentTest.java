package eu.siacs.conversations.ui;

import static org.junit.Assert.*;

import android.Manifest;
import android.app.Application;
import android.content.Intent;
import android.net.Uri;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import eu.siacs.conversations.R;
import eu.siacs.conversations.entities.Account;
import eu.siacs.conversations.entities.Conversation;
import eu.siacs.conversations.entities.DownloadableFile;
import eu.siacs.conversations.entities.Message;
import eu.siacs.conversations.persistance.FileBackend;
import eu.siacs.conversations.ui.adapter.MessageAdapter;
import eu.siacs.conversations.xmpp.Jid;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33, 36}, application = Application.class)
public class MediaAttachmentTest {
    @Test
    public void receivedMp4AndIphoneMovReachInternalViewerWithoutLegacyGrants() throws Exception {
        AudioPlayerTest.PlayerActivity activity =
                Robolectric.buildActivity(AudioPlayerTest.PlayerActivity.class).get();
        activity.setTheme(R.style.ConversationsTheme);
        Shadows.shadowOf(activity.getApplication()).denyPermissions(
                Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE);
        Account account = new Account(Jid.of("receiver@example.invalid"), "");
        Conversation conversation = new Conversation("Sender", account,
                Jid.of("sender@example.invalid"), Conversation.MODE_SINGLE);
        for (String extension : new String[]{"mp4", "mov"}) {
            // Match the Git flavor's private-storage directory, outside external FileProvider roots.
            File directory = new File(activity.getFilesDir(), "blabber.im Videos");
            directory.mkdirs();
            DownloadableFile file = new DownloadableFile(directory, "iphone-video." + extension);
            Files.write(file.toPath(), new byte[]{1, 2, 3, 4});
            Message received = new Message(conversation, "", Message.ENCRYPTION_NONE, Message.STATUS_RECEIVED);
            received.setType(Message.TYPE_FILE);
            MessageAdapter adapter = new MessageAdapter(activity, new ArrayList<>()) {
                @Override public FileBackend getFileBackend() {
                    return new FileBackend(null) {
                        @Override public DownloadableFile getFile(Message message) { return file; }
                    };
                }
            };
            adapter.openDownloadable(received);
            Intent intent = Shadows.shadowOf(activity).getNextStartedActivity();
            assertNotNull("Received " + extension + " must open instead of requesting old storage grants", intent);
            assertEquals(MediaViewerActivity.class.getName(), intent.getComponent().getClassName());
            assertEquals(Uri.fromFile(file), intent.getParcelableExtra("video"));
            assertEquals(0, intent.getFlags() & (Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            assertNull(Shadows.shadowOf(activity).getLastRequestedPermission());
        }
    }
}
