package com.runasadmin;

import android.app.Application;
import android.content.pm.PackageManager;

import rikka.shizuku.Shizuku;

/**
 * Starts the watcher whenever Shizuku is (or becomes) available. Shizuku wakes this app by itself
 * when it starts, so after a reboot you only need to start Shizuku, not open this app.
 */
public final class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Shizuku.addBinderReceivedListenerSticky(() -> {
            if (Root.ready()) WatchService.start(this);
        });
        Shizuku.addBinderDeadListener(() -> {
            WatchService s = WatchService.instance;
            if (s != null) s.onShizukuGone();
        });
        Shizuku.addRequestPermissionResultListener((code, result) -> {
            if (result == PackageManager.PERMISSION_GRANTED) WatchService.start(this);
        });
    }
}
