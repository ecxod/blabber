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
    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context context = getTargetContext();
            if (!context.getPackageName().equals("de.xmpp.blabber.pushprobe")) throw new IllegalStateException("Isolated package required");
            java.util.List<String> distributors = UnifiedPush.getDistributors(context);
            if (!distributors.contains(context.getPackageName())) throw new IllegalStateException("Google distributor is unavailable");
            UnifiedPush.saveDistributor(context, context.getPackageName());
            UnifiedPush.register(context, "probe", "Blabber Push Probe", arguments.getString("vapid"));
            File directory = new File(context.getFilesDir(), "push-probe");
            long deadline = System.currentTimeMillis() + 30000;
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
