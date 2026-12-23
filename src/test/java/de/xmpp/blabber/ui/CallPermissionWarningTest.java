package de.xmpp.blabber.ui;

import static org.junit.Assert.*;
import android.app.Application;
import android.app.Dialog;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import de.xmpp.blabber.R;
import de.xmpp.blabber.ui.util.CallPermissionWarning;
import de.xmpp.blabber.utils.CallPermissions;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,36},application=Application.class)
public class CallPermissionWarningTest {
    public static class Host extends AppCompatActivity {
        @Override public void onCreate(Bundle state){setTheme(R.style.ConversationsTheme);super.onCreate(state);setContentView(R.layout.call_permission_warning);}
        @Override public boolean hasWindowFocus(){return true;}
    }
    private CallPermissions.State missing(){return CallPermissions.evaluate(false,true,false,false,true,null);}
    @Test public void dismissingExplanationLeavesWarningAndNewStartWarnsAgain() {
        try(org.robolectric.android.controller.ActivityController<Host> host=Robolectric.buildActivity(Host.class).setup()) {
            Host activity=host.get();CallPermissionWarning warning=new CallPermissionWarning(activity,this::missing,null);warning.refresh();
            AlertDialog dialog=(AlertDialog)ShadowDialog.getLatestDialog();assertTrue(dialog.isShowing());
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(View.VISIBLE,activity.findViewById(R.id.call_permission_warning).getVisibility());
            warning.refresh();assertFalse(dialog.isShowing());
            warning.stop();warning.refresh();assertTrue(ShadowDialog.getLatestDialog().isShowing());warning.stop();
        }
    }
    @Test public void returningWithGrantsClearsPersistentWarning() {
        try(org.robolectric.android.controller.ActivityController<Host> host=Robolectric.buildActivity(Host.class).setup()) {
            AtomicReference<CallPermissions.State> state=new AtomicReference<>(missing());Host activity=host.get();
            CallPermissionWarning warning=new CallPermissionWarning(activity,state::get,null);warning.refresh();
            state.set(CallPermissions.evaluate(true,true,true,true,true,null));warning.refresh();
            assertEquals(View.GONE,activity.findViewById(R.id.call_permission_warning).getVisibility());
            assertFalse(ShadowDialog.getLatestDialog().isShowing());warning.stop();
        }
    }
    @Test public void setupIsExplicitAndTargetsThePermissionScreen() {
        try(org.robolectric.android.controller.ActivityController<Host> host=Robolectric.buildActivity(Host.class).setup()) {
            Host activity=host.get();CallPermissionWarning warning=new CallPermissionWarning(activity,this::missing,null);warning.refresh();
            assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
            ((AlertDialog)ShadowDialog.getLatestDialog()).getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();android.content.Intent intent=Shadows.shadowOf(activity).getNextStartedActivity();
            assertEquals(CallPermissionsActivity.class.getName(),intent.getComponent().getClassName());
            assertTrue(intent.getBooleanExtra(CallPermissionsActivity.EXTRA_REQUEST,false));warning.stop();
        }
    }
}
