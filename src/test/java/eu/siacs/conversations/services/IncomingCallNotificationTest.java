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
    @Test @Config(sdk={30,34,36})
    public void systemCallActionsOpenTheSameSessionAndOnlyAnswerAcceptsIt() throws Exception {
        XmppConnectionService service=org.robolectric.Robolectric.buildService(XmppConnectionService.class).get();
        eu.siacs.conversations.entities.Account account=new eu.siacs.conversations.entities.Account(
                eu.siacs.conversations.xmpp.Jid.of("own@example.invalid"), "");
        eu.siacs.conversations.xmpp.jingle.AbstractJingleConnection.Id id=
                eu.siacs.conversations.xmpp.jingle.AbstractJingleConnection.Id.of(account,
                        eu.siacs.conversations.xmpp.Jid.of("peer@example.invalid/iphone"), "incoming-session");
        java.lang.reflect.Method create=NotificationService.class.getDeclaredMethod("createPendingRtpSession",
                eu.siacs.conversations.xmpp.jingle.AbstractJingleConnection.Id.class, String.class, int.class);
        create.setAccessible(true);
        for (String action : new String[]{Intent.ACTION_VIEW, RtpSessionActivity.ACTION_ACCEPT_CALL}) {
            PendingIntent pending=(PendingIntent) create.invoke(service.getNotificationService(),id,action,
                    Intent.ACTION_VIEW.equals(action) ? 101 : 103);
            pending.send();
            Intent opened=org.robolectric.Shadows.shadowOf(service.getApplication()).getNextStartedActivity();
            assertEquals(RtpSessionActivity.class.getName(),opened.getComponent().getClassName());
            assertEquals(action,opened.getAction());
            assertEquals("incoming-session",opened.getStringExtra(RtpSessionActivity.EXTRA_SESSION_ID));
            assertEquals("peer@example.invalid/iphone",opened.getStringExtra(RtpSessionActivity.EXTRA_WITH));
            assertEquals("own@example.invalid",opened.getStringExtra(RtpSessionActivity.EXTRA_ACCOUNT));
            assertNull(org.robolectric.Shadows.shadowOf(service.getApplication()).getNextStartedActivity());
        }
    }

}
