package eu.siacs.conversations;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import androidx.multidex.MultiDexApplication;

import eu.siacs.conversations.utils.AndroidWindowInsets;
import eu.siacs.conversations.utils.SentryManager;

public class BlabberApplication extends MultiDexApplication {

    @Override
    public void onCreate() {
        super.onCreate();
        eu.siacs.conversations.utils.ScopedStorage.initialize(this);
        SentryManager.applyConfiguration(this);
        registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(Activity activity) {
                AndroidWindowInsets.apply(activity);
            }
            @Override public void onActivityCreated(Activity activity, Bundle state) {}
            @Override public void onActivityResumed(Activity activity) {}
            @Override public void onActivityPaused(Activity activity) {}
            @Override public void onActivityStopped(Activity activity) {}
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
            @Override public void onActivityDestroyed(Activity activity) {}
        });
    }
}
