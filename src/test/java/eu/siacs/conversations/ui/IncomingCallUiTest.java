package eu.siacs.conversations.ui;

import static org.junit.Assert.*;
import android.app.Application;
import android.os.Bundle;
import android.content.Intent;
import androidx.appcompat.app.AppCompatActivity;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.RobolectricTestRunner;
import eu.siacs.conversations.R;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=36,application=Application.class)
public class IncomingCallUiTest {
    public static class VisibleActivity extends AppCompatActivity {
        @Override public void onCreate(Bundle state) { setTheme(R.style.ConversationsTheme);super.onCreate(state); }
    }
    @Test public void visibleAppShowsIncomingCallOnceWithoutAutomaticallyAcceptingIt() {
        try(ActivityController<VisibleActivity> c=Robolectric.buildActivity(VisibleActivity.class).setup()) {
            IncomingCallUi ui=new IncomingCallUi();
            assertTrue(ui.show(c.get(),"own@example.invalid","peer@example.invalid/iphone","call-1",()->true));
            Intent intent=Shadows.shadowOf(c.get()).getNextStartedActivity();
            assertEquals(RtpSessionActivity.class.getName(),intent.getComponent().getClassName());
            assertEquals(Intent.ACTION_VIEW,intent.getAction());
            assertEquals("call-1",intent.getStringExtra(RtpSessionActivity.EXTRA_SESSION_ID));
            assertEquals("peer@example.invalid/iphone",intent.getStringExtra(RtpSessionActivity.EXTRA_WITH));
            assertEquals("own@example.invalid",intent.getStringExtra(RtpSessionActivity.EXTRA_ACCOUNT));
            assertFalse(ui.show(c.get(),"own@example.invalid","peer@example.invalid/iphone","call-1",()->true));
            assertNull(Shadows.shadowOf(c.get()).getNextStartedActivity());
        }
    }
    @Test public void backgroundAndStaleCallsNeverLaunchAnActivity() {
        try(ActivityController<VisibleActivity> c=Robolectric.buildActivity(VisibleActivity.class).setup()) {
            IncomingCallUi ui=new IncomingCallUi();
            assertFalse(ui.show(c.get(),"own","peer","old",()->false));
            c.pause();
            assertFalse(ui.show(c.get(),"own","peer","new",()->true));
            assertNull(Shadows.shadowOf(c.get()).getNextStartedActivity());
            c.resume();
            assertTrue(ui.show(c.get(),"own","peer","new",()->true));
        }
    }
    @Test public void newCallFromSamePeerIsPresented() {
        try(ActivityController<VisibleActivity> c=Robolectric.buildActivity(VisibleActivity.class).setup()) {
            IncomingCallUi ui=new IncomingCallUi();
            assertTrue(ui.show(c.get(),"own","peer","one",()->true));
            assertTrue(ui.show(c.get(),"own","peer","two",()->true));
        }
    }
}
