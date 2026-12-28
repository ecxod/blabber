package de.xmpp.blabber.tests;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.io.File;
import org.unifiedpush.android.connector.UnifiedPush;

/** Registers only the isolated debug fixture; no XMPP accounts are involved. */
public final class PushProbeInstrumentation extends Instrumentation {
    private Bundle arguments;
    @Override public void onCreate(Bundle arguments) { this.arguments = arguments; super.onCreate(arguments); start(); }
    private void nativeSetup(Context context, Bundle result) throws Exception {
        org.json.JSONObject input = new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(
                new File(context.getFilesDir(), "native-fixture.json").toPath()), java.nio.charset.StandardCharsets.UTF_8));
        if ("inspect".equals(arguments.getString("phase"))) {
            android.database.sqlite.SQLiteDatabase database = de.xmpp.blabber.persistance.DatabaseBackend.getInstance(context).getReadableDatabase();
            try (android.database.Cursor cursor = database.rawQuery("SELECT COUNT(*) FROM messages WHERE body=?", new String[]{input.optString("expected")})) {
                cursor.moveToFirst(); result.putInt("expectedMessages", cursor.getInt(0));
            }
            return;
        }
        UnifiedPush.unregister(context, "probe");
        java.util.concurrent.CountDownLatch bound = new java.util.concurrent.CountDownLatch(1);
        de.xmpp.blabber.services.XmppConnectionService[] service = new de.xmpp.blabber.services.XmppConnectionService[1];
        android.content.ServiceConnection connection = new android.content.ServiceConnection() {
            @Override public void onServiceConnected(android.content.ComponentName name, android.os.IBinder binder) {
                service[0] = ((de.xmpp.blabber.services.XmppConnectionService.XmppConnectionBinder) binder).getService();
                bound.countDown();
            }
            @Override public void onServiceDisconnected(android.content.ComponentName name) {}
        };
        boolean didBind = context.bindService(new android.content.Intent(context, de.xmpp.blabber.services.XmppConnectionService.class), connection, Context.BIND_AUTO_CREATE);
        try {
            if (!didBind || !bound.await(20, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("No fixture service");
            if (!service[0].restoredFromDatabaseLatch.await(30, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("Database restore timed out");
            de.xmpp.blabber.xmpp.Jid jid = de.xmpp.blabber.xmpp.Jid.of(input.getString("jid"));
            if (!jid.getLocal().startsWith("blabber-push-test-")) throw new IllegalStateException("Temporary push test account required");
            de.xmpp.blabber.entities.Account existing = service[0].findAccountByJid(jid);
            de.xmpp.blabber.entities.Account account = existing == null ? new de.xmpp.blabber.entities.Account(jid, input.getString("password")) : existing;
            if (existing == null) runOnMainSync(() -> service[0].createAccount(account));
            runOnMainSync(() -> service[0].beginPushSync(false));
            long deadline = System.currentTimeMillis() + 55_000L;
            de.xmpp.blabber.services.NativePushState state = new de.xmpp.blabber.services.NativePushState(context);
            while (System.currentTimeMillis() < deadline && !state.read(account.getUuid()).optBoolean("ready")) Thread.sleep(100);
            org.json.JSONObject registration = state.read(account.getUuid());
            result.putBoolean("ready", registration.optBoolean("ready"));
            result.putString("status", registration.optString("status"));
            result.putString("accountStatus", account.getStatus().toString());
            result.putString("provider", service[0].getPushManagementService().provider());
            if ("push-settings".equals(arguments.getString("phase"))) {
                Activity activity=startActivitySync(new android.content.Intent(context,de.xmpp.blabber.ui.PushSettingsActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                java.util.concurrent.atomic.AtomicBoolean shown=new java.util.concurrent.atomic.AtomicBoolean();
                runOnMainSync(()-> {
                    android.widget.TextView provider=activity.findViewById(de.xmpp.blabber.R.id.push_provider_status);
                    shown.set(provider!=null && provider.getText().length()>0);
                });
                result.putBoolean("pushSettingsShown",shown.get());
                runOnMainSync(activity::finish);
            }
            if ("room-setup".equals(arguments.getString("phase"))) {
                long onlineDeadline=System.currentTimeMillis()+30000L;
                while(!account.isOnlineAndConnected() && System.currentTimeMillis()<onlineDeadline)Thread.sleep(100);
                if(!account.isOnlineAndConnected())throw new IllegalStateException("Fixture account offline");
                de.xmpp.blabber.xmpp.Jid room=de.xmpp.blabber.xmpp.Jid.of(input.getString("room"));
                if(!room.getLocal().startsWith("blabber-push-test-"))throw new IllegalStateException("Temporary room required");
                de.xmpp.blabber.entities.Conversation[] conversation=new de.xmpp.blabber.entities.Conversation[1];
                runOnMainSync(()-> {
                    conversation[0]=service[0].findOrCreateConversation(account,room.withResource("NativeB"),true,true,false);
                    if(!conversation[0].getMucOptions().online())service[0].joinMuc(conversation[0]);
                });
                long roomDeadline=System.currentTimeMillis()+25000L;
                while(!conversation[0].getMucOptions().online() && System.currentTimeMillis()<roomDeadline)Thread.sleep(100);
                result.putBoolean("roomOnline",conversation[0].getMucOptions().online());
                if(!conversation[0].getMucOptions().online())throw new IllegalStateException("Room join failed");
                java.util.concurrent.CountDownLatch idle=new java.util.concurrent.CountDownLatch(1);
                runOnMainSync(()->service[0].beginBoundPushSync(idle::countDown));
                result.putBoolean("cleanIdle",idle.await(65,java.util.concurrent.TimeUnit.SECONDS));
            }
            if ("client-version".equals(arguments.getString("phase")) && registration.optBoolean("ready")) {
                de.xmpp.blabber.xmpp.Jid peer = de.xmpp.blabber.xmpp.Jid.of(input.getString("peer"));
                long presenceDeadline = System.currentTimeMillis() + 20000L;
                while (System.currentTimeMillis() < presenceDeadline
                        && account.getRoster().getContact(peer).getPresences().getPresencesMap().isEmpty()) Thread.sleep(100);
                runOnMainSync(() -> service[0].findOrCreateConversation(account, peer, false, false));
                android.content.Intent profile = new android.content.Intent(context, de.xmpp.blabber.ui.ContactDetailsActivity.class)
                        .setAction(de.xmpp.blabber.ui.ContactDetailsActivity.ACTION_VIEW_CONTACT)
                        .putExtra("account", account.getJid().asBareJid().toEscapedString())
                        .putExtra("contact", peer.asBareJid().toEscapedString()).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                Activity activity = startActivitySync(profile);
                java.util.concurrent.atomic.AtomicReference<String> label = new java.util.concurrent.atomic.AtomicReference<>("");
                long versionDeadline = System.currentTimeMillis() + 20000L;
                while (System.currentTimeMillis() < versionDeadline) {
                    runOnMainSync(() -> {
                        android.widget.TextView view = activity.findViewById(de.xmpp.blabber.R.id.contact_client_versions);
                        label.set(view == null ? "" : view.getText().toString());
                    });
                    if (label.get().contains("Blabber 9.8.7-fixture")) break;
                    Thread.sleep(100);
                }
                result.putBoolean("clientVersionShown", label.get().contains("Blabber 9.8.7-fixture"));
                runOnMainSync(activity::finish);
            }
        } finally { if (didBind) context.unbindService(connection); }
    }
    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context context = getTargetContext();
            if (!context.getPackageName().equals("de.xmpp.blabber.pushprobe")) throw new IllegalStateException("Isolated package required");
            if ("keyboard".equals(arguments.getString("phase"))) {
                String mode = arguments.getString("mode", "normal");
                android.content.Intent editor = new android.content.Intent().setClassName(context.getPackageName(),
                        "de.xmpp.blabber.tests.KeyboardProbeActivity").putExtra("mode",mode)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                Activity activity = startActivitySync(editor);
                Thread.sleep(1500);
                Bundle ready = new Bundle(); ready.putString("keyboardProbeReady", mode); sendStatus(0,ready);
                Thread.sleep(15000);
                runOnMainSync(activity::finish);
                result.putString("keyboardProbeCompleted",mode);
                finish(Activity.RESULT_OK,result); return;
            }
            if ("true".equals(arguments.getString("native"))) {
                nativeSetup(context, result);
                finish(Activity.RESULT_OK, result);
                return;
            }
            java.util.List<String> distributors = UnifiedPush.getDistributors(context);
            boolean google = distributors.contains(context.getPackageName());
            String selected = google ? context.getPackageName() : distributors.size() == 1 ? distributors.get(0) : null;
            if (selected == null) throw new IllegalStateException("Single external distributor required when Google is absent");
            String expected = arguments.getString("expectedDistributor");
            if (expected != null && !expected.equals(selected)) throw new IllegalStateException("Unexpected distributor selection");
            UnifiedPush.unregister(context, "probe");
            File directory = new File(context.getFilesDir(), "push-probe");
            directory.mkdirs();
            for (String name : new String[]{"endpoint.json", "failed.json", "receipt.json", "foreground.json"}) new File(directory, name).delete();
            UnifiedPush.saveDistributor(context, selected);
            UnifiedPush.register(context, "probe", "Blabber Push Probe", arguments.getString("vapid"));
            result.putBoolean("googleAvailable", google);
            result.putString("selectedDistributor", selected);
            long deadline = System.currentTimeMillis() + 60000;
            while (System.currentTimeMillis() < deadline && !new File(directory, "endpoint.json").exists()
                    && !new File(directory, "failed.json").exists()) Thread.sleep(100);
            result.putBoolean("registered", new File(directory, "endpoint.json").exists());
            result.putBoolean("failed", new File(directory, "failed.json").exists());
            finish(Activity.RESULT_OK, result);
        } catch (Exception error) {
            result.putString("error", error.toString()); finish(Activity.RESULT_CANCELED, result);
        }
    }
}
