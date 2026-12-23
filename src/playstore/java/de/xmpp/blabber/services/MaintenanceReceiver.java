package de.xmpp.blabber.services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.google.firebase.installations.FirebaseInstallations;

import de.xmpp.blabber.BuildConfig;
import de.xmpp.blabber.Config;
import de.xmpp.blabber.utils.Compatibility;

public class MaintenanceReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Log.d(Config.LOGTAG, "received intent in maintenance receiver");
        final String string = BuildConfig.APPLICATION_ID + ".RENEW_INSTANCE_ID";
        if (string.equals(intent.getAction())) {
            renewInstanceToken(context);
        }
    }

    private void renewInstanceToken(final Context context) {
        FirebaseInstallations.getInstance().delete().addOnSuccessListener(unused -> {
            final Intent intent = new Intent(context, XmppConnectionService.class);
            intent.setAction(XmppConnectionService.ACTION_FCM_TOKEN_REFRESH);
            Compatibility.startService(context, intent);
        });
    }
}