package eu.siacs.conversations.ui;

import static org.junit.Assert.*;
import android.app.Application;
import android.content.ComponentName;
import android.content.pm.ActivityInfo;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import eu.siacs.conversations.R;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=36,application=Application.class)
public class MediaViewerControlsTest {
    @Test public void visibleCloseButtonFinishesViewer(){
        try(ActivityController<MediaViewerActivity> c=Robolectric.buildActivity(MediaViewerActivity.class).create()){
            assertNotNull(c.get().findViewById(R.id.media_viewer_close));
            c.get().findViewById(R.id.media_viewer_close).performClick();
            assertTrue(c.get().isFinishing());
        }
    }
    @Test public void closeMenuActionFinishesViewer(){
        MediaViewerActivity a=Robolectric.buildActivity(MediaViewerActivity.class).get();
        a.performViewerAction(R.id.action_close_media);
        assertTrue(a.isFinishing());
    }
    @Test public void viewerUsesExistingChatTaskInsteadOfIsolatedSingleInstance() throws Exception {
        Application app=RuntimeEnvironment.getApplication();
        ActivityInfo info=app.getPackageManager().getActivityInfo(new ComponentName(app,MediaViewerActivity.class),0);
        assertEquals(ActivityInfo.LAUNCH_MULTIPLE,info.launchMode);
    }
}
