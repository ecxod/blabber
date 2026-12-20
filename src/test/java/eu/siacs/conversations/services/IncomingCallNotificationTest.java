package eu.siacs.conversations.services;

import static org.junit.Assert.*;
import android.app.Application;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.Intent;
import androidx.core.app.NotificationCompat;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import eu.siacs.conversations.R;
import eu.siacs.conversations.ui.RtpSessionActivity;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=36,application=Application.class)
public class IncomingCallNotificationTest {
    @Test public void nativeIncomingCallContainsWorkingAnswerAndRejectActions() {
        Application app=RuntimeEnvironment.getApplication();
        PendingIntent answer=PendingIntent.getActivity(app,101,new Intent(app,RtpSessionActivity.class)
                .setAction(RtpSessionActivity.ACTION_ACCEPT_CALL),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent reject=PendingIntent.getBroadcast(app,102,new Intent("test.reject"),PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder builder=new NotificationCompat.Builder(app,"calls")
                .setSmallIcon(R.drawable.ic_call_white_24dp).setCategory(NotificationCompat.CATEGORY_CALL);
        assertTrue(NotificationService.applyIncomingCallStyle(builder,"Peer",false,reject,answer));
        Notification notification=builder.build();
        assertEquals(1,notification.extras.getInt("android.callType"));
        boolean foundAnswer=false,foundReject=false;
        for(Notification.Action action:notification.actions) {
            foundAnswer |= answer.equals(action.actionIntent);
            foundReject |= reject.equals(action.actionIntent);
        }
        assertTrue(foundAnswer);assertTrue(foundReject);
    }
    @Test @Config(sdk=30) public void olderAndroidKeepsLegacyCallButtons() {
        Application app=RuntimeEnvironment.getApplication();
        assertFalse(NotificationService.applyIncomingCallStyle(new NotificationCompat.Builder(app,"calls"),
                "Peer",false,null,null));
    }
}
