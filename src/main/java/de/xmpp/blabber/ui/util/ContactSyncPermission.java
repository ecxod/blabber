package de.xmpp.blabber.ui.util;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.preference.PreferenceManager;
import android.provider.Settings;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import de.xmpp.blabber.R;

/** Phone-book access is optional and is requested only after an explicit menu action. */
public final class ContactSyncPermission {
    private static final String REQUESTED = "phone_contacts_permission_requested";
    private ContactSyncPermission() {}
    public static void request(Activity activity, int requestCode) {
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                || PreferenceManager.getDefaultSharedPreferences(activity).getBoolean(REQUESTED, false)
                || activity.shouldShowRequestPermissionRationale(Manifest.permission.READ_CONTACTS)) {
            // Android alone controls grants, including a previous permanent denial.
            activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:" + activity.getPackageName())));
            return;
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.phone_contacts_title)
                .setMessage(R.string.phone_contacts_explanation)
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> remember(activity))
                .setOnCancelListener(dialog -> remember(activity))
                .setPositiveButton(R.string.next, (dialog, which) -> {
                    remember(activity);
                    activity.requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, requestCode);
                }).show();
    }
    private static void remember(Activity activity) {
        PreferenceManager.getDefaultSharedPreferences(activity).edit().putBoolean(REQUESTED, true).apply();
    }
}
