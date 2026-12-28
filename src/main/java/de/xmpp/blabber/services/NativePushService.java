package de.xmpp.blabber.services;

import android.content.Intent;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import org.unifiedpush.android.connector.PushService;
import org.unifiedpush.android.connector.FailedReason;
import org.unifiedpush.android.connector.data.PushEndpoint;
import org.unifiedpush.android.connector.data.PushMessage;
import de.xmpp.blabber.utils.Compatibility;

/** Receives authenticated SDK events; no account passwords or message content traverse push. */
public final class NativePushService extends PushService {
    @Override public void onNewEndpoint(PushEndpoint endpoint, String instance) {
        NativePushState state = new NativePushState(this);
        if (state.endpoint(instance, endpoint) && !PushManagementService.endpointChanged(instance)) PushSyncJob.schedule(this, false);
    }
    @Override public void onMessage(PushMessage message, String instance) {
        NativePushState state = new NativePushState(this);
        if (!state.accepts(instance, message.getContent())) return;
        boolean urgent = true;
        try { urgent = new JSONObject(new String(message.getContent(), StandardCharsets.UTF_8)).optBoolean("urgent", true); }
        catch (Exception ignored) {}
        Intent sync = new Intent(this, XmppConnectionService.class).setAction(XmppConnectionService.ACTION_NATIVE_PUSH);
        if (!urgent || !Compatibility.startService(this, sync)) PushSyncJob.schedule(this, urgent);
    }
    @Override public void onRegistrationFailed(FailedReason reason, String instance) {
        new NativePushState(this).status(instance, "provider-error");
        PushManagementService.stateChanged();
    }
    @Override public void onUnregistered(String instance) {
        new NativePushState(this).status(instance, "unregistered");
        PushManagementService.stateChanged();
    }
}
