package de.xmpp.blabber.ui;

import static org.junit.Assert.*;
import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import androidx.appcompat.app.AppCompatActivity;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import de.xmpp.blabber.R;
import de.xmpp.blabber.ui.util.ContactSyncPermission;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {23, 36}, application = android.app.Application.class)
public class ContactSyncPermissionTest {
    public static class Host extends AppCompatActivity {
        @Override public void onCreate(Bundle state) { setTheme(R.style.ConversationsTheme); super.onCreate(state); }
    }
    @Before public void reset() {
        Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).denyPermissions(Manifest.permission.READ_CONTACTS);
        android.preference.PreferenceManager.getDefaultSharedPreferences(org.robolectric.RuntimeEnvironment.getApplication()).edit().clear().commit();
    }
    @Test public void cancelIsRememberedAcrossActivityInstancesWithoutRequestingPermission() {
        try (org.robolectric.android.controller.ActivityController<Host> first = Robolectric.buildActivity(Host.class).setup()) {
            ContactSyncPermission.request(first.get(), 91);
            androidx.appcompat.app.AlertDialog dialog = (androidx.appcompat.app.AlertDialog) ShadowDialog.getLatestDialog();
            assertNotNull(dialog); assertTrue(dialog.isShowing());
            dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertNull(Shadows.shadowOf(first.get()).getLastRequestedPermission());
        }
        try (org.robolectric.android.controller.ActivityController<Host> second = Robolectric.buildActivity(Host.class).setup()) {
            ContactSyncPermission.request(second.get(), 91);
            Intent settings = Shadows.shadowOf(second.get()).getNextStartedActivity();
            assertNotNull(settings);
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, settings.getAction());
            assertNull(Shadows.shadowOf(second.get()).getLastRequestedPermission());
        }
    }
    @Test public void acceptingRequestsOnlyContactsAndDoesNotRepeatAfterDenial() {
        try (org.robolectric.android.controller.ActivityController<Host> host = Robolectric.buildActivity(Host.class).setup()) {
            ContactSyncPermission.request(host.get(), 91);
            androidx.appcompat.app.AlertDialog dialog = (androidx.appcompat.app.AlertDialog) ShadowDialog.getLatestDialog();
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            Object requested = Shadows.shadowOf(host.get()).getLastRequestedPermission();
            assertNotNull(requested);
            ContactSyncPermission.request(host.get(), 91);
            assertSame(requested, Shadows.shadowOf(host.get()).getLastRequestedPermission());
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Shadows.shadowOf(host.get()).getNextStartedActivity().getAction());
        }
    }
}
