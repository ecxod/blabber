package de.xmpp.blabber.services;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/** Keeps work bounded while idle, and never interrupts a call or a user-started transfer. */
final class PushSyncController {
    private final XmppConnectionService service;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<Runnable> completion = new HashSet<>();
    private long started;
    private long changed;
    private long generation;
    private boolean active;
    private volatile boolean closing;
    private boolean closed;
    private boolean foregroundAllowed;
    private android.os.PowerManager.WakeLock cpu;
    private final Runnable tick = this::tick;
    PushSyncController(XmppConnectionService service) { this.service = service; }
    boolean closing() { return closing; }
    boolean foreground() { return active && foregroundAllowed && !closed; }
    void request(boolean foreground) {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post(() -> request(foreground)); return; }
        if (closed) return;
        long now = SystemClock.elapsedRealtime();
        if (!active) started = now;
        changed = now;
        generation++;
        active = true;
        if (service.checkListeners()) holdCpu();
        foregroundAllowed |= foreground;
        main.removeCallbacks(tick);
        main.postDelayed(tick, 1000);
    }
    void addCallback(Runnable callback) { completion.add(callback); }
    void removeCallback(Runnable callback) { completion.remove(callback); }
    void changed() { main.post(() -> changed = SystemClock.elapsedRealtime()); }
    private void tick() {
        if (closed || closing || !active) return;
        long now = SystemClock.elapsedRealtime();
        if (service.checkListeners()) holdCpu(); else releaseCpu();
        service.getPushManagementService().deliverPendingCalls();
        if (!service.checkListeners() || service.hasProtectedPushWork()) {
            started = now;
            changed = now;
            main.postDelayed(tick, 1000);
            return;
        }
        boolean quiet = now - started >= 10_000L && now - changed >= 3000L && !service.hasPendingPushWork();
        if (quiet || now - started >= 60_000L) {
            closing = true;
            if (cpu != null) cpu.acquire(45_000L);
            long closingGeneration = generation;
            service.disconnectForPushIdle(() -> {
                closing = false;
                if (closed) return;
                if (generation != closingGeneration || !service.checkListeners() || service.hasProtectedPushWork()) {
                    started = SystemClock.elapsedRealtime();
                    changed = started;
                    service.wakePushAccounts();
                    main.postDelayed(tick, 1000);
                    return;
                }
                active = false;
                foregroundAllowed = false;
                releaseCpu();
                service.finishPushIdle();
                for (Runnable callback : new ArrayList<>(completion)) callback.run();
                completion.clear();
            });
        } else main.postDelayed(tick, 1000);
    }
    private void holdCpu() {
        if (cpu == null) {
            android.os.PowerManager manager = (android.os.PowerManager) service.getSystemService(android.content.Context.POWER_SERVICE);
            cpu = manager.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "blabber:push-sync");
            cpu.setReferenceCounted(false);
        }
        if (!cpu.isHeld()) cpu.acquire(65_000L);
    }
    private void releaseCpu() { if (cpu != null && cpu.isHeld()) cpu.release(); }
    void close() {
        closed = true;
        releaseCpu();
        main.removeCallbacksAndMessages(null);
        for (Runnable callback : new ArrayList<>(completion)) callback.run();
        completion.clear();
    }
}
