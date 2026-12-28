package de.xmpp.blabber.services;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.IBinder;
import java.util.concurrent.atomic.AtomicInteger;

/** One-shot OS-scheduled fallback for token refresh and background-start restrictions. */
public final class PushSyncJob extends JobService {
    private static final int JOB_ID = 0x426c50;
    private static final AtomicInteger BINDING = new AtomicInteger();
    private static volatile PushSyncJob running;
    private volatile JobParameters current;
    private XmppConnectionService service;
    private boolean bound;
    private boolean awaitingConnection;
    private final Runnable finished = this::finish;
    static boolean isBinding() { return BINDING.get() > 0; }
    static boolean isRunning() { PushSyncJob active=running; return active != null && active.current != null; }
    public static void schedule(Context context, boolean urgent) {
        PushSyncJob active = running;
        if (active != null && active.current != null) {
            Context application = context.getApplicationContext();
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (active.current == null) schedule(application, urgent);
                else if (active.service != null) active.service.beginPushSync(false);
            });
            return;
        }
        JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler == null) return;
        JobInfo.Builder builder = new JobInfo.Builder(JOB_ID, new ComponentName(context, PushSyncJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
        if (urgent && Build.VERSION.SDK_INT >= 31) builder.setExpedited(true);
        try {
            if (scheduler.schedule(builder.build()) == JobScheduler.RESULT_SUCCESS) return;
        } catch (IllegalArgumentException | IllegalStateException ignored) {}
        if (Build.VERSION.SDK_INT >= 31) builder.setExpedited(false);
        try { scheduler.schedule(builder.build()); } catch (RuntimeException ignored) {}
    }
    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            endAwaiting();
            if(current==null)return;
            service = ((XmppConnectionService.XmppConnectionBinder) binder).getService();
            service.beginBoundPushSync(finished);
        }
        @Override public void onServiceDisconnected(ComponentName name) { service = null; finish(); }
    };
    @Override public boolean onStartJob(JobParameters parameters) {
        current = parameters;
        running = this;
        awaitingConnection = true;
        BINDING.incrementAndGet();
        try { bound = bindService(new Intent(this, XmppConnectionService.class), connection, Context.BIND_AUTO_CREATE); }
        catch (RuntimeException ignored) { bound = false; }
        if (!bound) { endAwaiting(); current = null; if (running == this) running = null; return false; }
        return true;
    }
    private void endAwaiting() {
        if (awaitingConnection) { awaitingConnection = false; BINDING.decrementAndGet(); }
    }
    private void release() {
        if (running == this) running = null;
        endAwaiting();
        if (service != null) service.removePushSyncCallback(finished);
        service = null;
        if (bound) { bound = false; unbindService(connection); }
    }
    private void finish() {
        JobParameters parameters = current;
        current = null;
        release();
        if (parameters != null) jobFinished(parameters, false);
    }
    @Override public boolean onStopJob(JobParameters parameters) {
        current = null;
        release();
        return true;
    }
    @Override public void onDestroy() { release(); super.onDestroy(); }
}
