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
