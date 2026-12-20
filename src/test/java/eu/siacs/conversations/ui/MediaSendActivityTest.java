package eu.siacs.conversations.ui;

import static org.junit.Assert.*;
import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.net.Uri;
import android.widget.EditText;
import android.widget.RadioGroup;
import androidx.appcompat.widget.Toolbar;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import eu.siacs.conversations.R;
import eu.siacs.conversations.ui.util.Attachment;
import eu.siacs.conversations.utils.MediaQuality;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=36,application=Application.class)
public class MediaSendActivityTest {
    private Intent intent(int count) throws Exception {
        Application app=RuntimeEnvironment.getApplication();
        File file=new File(app.getCacheDir(),"composer-photo.png");
        Files.write(file.toPath(), Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aY9sAAAAASUVORK5CYII="));
        ArrayList<Attachment> media=new ArrayList<>();
        for(int i=0;i<count;i++) media.addAll(Attachment.of(app,Uri.fromFile(file),Attachment.Type.IMAGE));
        return new Intent(app,MediaSendActivity.class).putParcelableArrayListExtra(MediaSendActivity.ATTACHMENTS,media);
    }
    @Test public void sendReturnsCaptionAndHdChoiceWithoutStartingAnyUpload() throws Exception {
        try(ActivityController<MediaSendActivity> c=Robolectric.buildActivity(MediaSendActivity.class,intent(1)).setup()) {
            MediaSendActivity a=c.get();
            ((EditText)a.findViewById(R.id.media_send_caption)).setText("  Urlaub  ");
            ((RadioGroup)a.findViewById(R.id.media_send_quality)).check(R.id.media_send_hd);
            a.findViewById(R.id.media_send_confirm).performClick();
            assertEquals(Activity.RESULT_OK,Shadows.shadowOf(a).getResultCode());
            Intent result=Shadows.shadowOf(a).getResultIntent();
            assertEquals("Urlaub",result.getStringExtra(MediaSendActivity.CAPTION));
            assertEquals(MediaQuality.HD.name(),result.getStringExtra(MediaSendActivity.QUALITY));
            assertEquals(1,result.getParcelableArrayListExtra(MediaSendActivity.ATTACHMENTS).size());
        }
    }
    @Test public void rotationRetainsSelectedMediaCaptionAndQuality() throws Exception {
        try(ActivityController<MediaSendActivity> c=Robolectric.buildActivity(MediaSendActivity.class,intent(2)).setup()) {
            MediaSendActivity a=c.get();
            ((EditText)a.findViewById(R.id.media_send_caption)).setText("Beide Fotos");
            ((RadioGroup)a.findViewById(R.id.media_send_quality)).check(R.id.media_send_hd);
            a.findViewById(R.id.media_send_thumbnails).findViewWithTag("media_send_thumbnail_1").performClick();
            c.recreate(); a=c.get();
            assertEquals("2 / 2",((Toolbar)a.findViewById(R.id.media_send_toolbar)).getTitle());
            assertEquals("Beide Fotos",((EditText)a.findViewById(R.id.media_send_caption)).getText().toString());
            assertEquals(R.id.media_send_hd,((RadioGroup)a.findViewById(R.id.media_send_quality)).getCheckedRadioButtonId());
        }
    }
    @Test public void removingMediaSurvivesRotationAndRemovingLastItemCancels() throws Exception {
        try(ActivityController<MediaSendActivity> c=Robolectric.buildActivity(MediaSendActivity.class,intent(2)).setup()) {
            MediaSendActivity a=c.get();
            ((Toolbar)a.findViewById(R.id.media_send_toolbar)).getMenu().performIdentifierAction(R.id.media_send_remove,0);
            c.recreate(); a=c.get();
            assertEquals("1 / 1",((Toolbar)a.findViewById(R.id.media_send_toolbar)).getTitle());
            ((Toolbar)a.findViewById(R.id.media_send_toolbar)).getMenu().performIdentifierAction(R.id.media_send_remove,0);
            assertTrue(a.isFinishing());
            assertEquals(Activity.RESULT_CANCELED,Shadows.shadowOf(a).getResultCode());
        }
    }
    @Test public void closingPreviewCancelsWithoutReturningMediaToSend() throws Exception {
        try(ActivityController<MediaSendActivity> c=Robolectric.buildActivity(MediaSendActivity.class,intent(1)).setup()) {
            c.get().onBackPressed();
            assertTrue(c.get().isFinishing());
            assertEquals(Activity.RESULT_CANCELED,Shadows.shadowOf(c.get()).getResultCode());
        }
    }
}
