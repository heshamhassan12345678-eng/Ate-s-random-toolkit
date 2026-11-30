package com.runasadmin;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The only thing that runs in the background. It keeps two small sets of package names in memory
 * and answers Android's "may this activity start?" question with a set lookup, so it uses no CPU
 * between launches. The popup is only built when a new app is opened.
 *
 * <p>A newly installed app goes into {@code pending}. The first time anything tries to open it,
 * the launch is held (the app doesn't run at all), the popup is shown, permissions are applied,
 * and then the app is opened for real.
 */
public final class WatchService extends Service implements Gate.Callback {
    private static final String TAG = "RunAsAdmin";
    private static final String CHANNEL = "watch";
    private static final long GRANT_TIMEOUT_MS = 20_000;

    static volatile WatchService instance;
    /** True while the system is asking us before each launch. */
    static volatile boolean armed;
    /** Why turning on failed, shown on the main screen. */
    static volatile String problem;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    /** Every package that existed when we looked, so a brand-new one stands out. */
    private final Set<String> known = ConcurrentHashMap.newKeySet();
    /** Installed after Run As Admin was set up and not opened yet. Saved across restarts. */
    private final Set<String> pending = ConcurrentHashMap.newKeySet();
    private volatile boolean knownReady;
    private volatile boolean canAsk;
    private volatile String showing;
    private Prompt prompt;
    private Gate gate;
    private SharedPreferences prefs;

    static void start(Context c) {
        try {
            c.startForegroundService(new Intent(c, WatchService.class));
        } catch (Throwable t) {
            Log.w(TAG, "Couldn't start the watcher", t);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        goForeground();
        prefs = getSharedPreferences("state", MODE_PRIVATE);
        pending.addAll(prefs.getStringSet("pending", Collections.emptySet()));
        gate = new Gate(this);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_FULLY_REMOVED);
        f.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(packages, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(packages, f);
        }
        bg.execute(this::snapshot);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        bg.execute(this::arm);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        instance = null;
        armed = false;
        canAsk = false;
        try {
            unregisterReceiver(packages);
        } catch (Throwable ignored) {
        }
        if (prompt != null) prompt.dismiss();
        prompt = null;
        showing = null;
        bg.shutdown();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    /** Shizuku went away: nothing can be granted, so step aside and free the memory. */
    void onShizukuGone() {
        armed = false;
        canAsk = false;
        stopSelf();
    }

    // ---------------------------------------------------------------- setup (background thread)

    private void arm() {
        if (!Root.ready()) {
            armed = false;
            main.post(this::stopSelf);
            return;
        }
        try {
            selfSetup();
        } catch (Throwable t) {
            Log.w(TAG, "Self setup failed", t);
        }
        canAsk = Settings.canDrawOverlays(this);
        if (!canAsk) problem = "Couldn't get permission to show the popup over other apps.";
        try {
            Root.setActivityController(gate);
            armed = true;
            if (canAsk) problem = null;
        } catch (Throwable t) {
            armed = false;
            Throwable cause = t.getCause() != null ? t.getCause() : t;
            problem = "Couldn't hook app launches: " + cause;
            Log.e(TAG, "Couldn't register with the system", t);
        }
    }

    /** Gives ourselves the overlay permission and a battery exemption (so we can restart in the background). */
    private void selfSetup() throws Exception {
        String me = getPackageName();
        boolean overlay = Settings.canDrawOverlays(this);
        boolean battery = getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(me);
        if (overlay && battery) return;
        StringBuilder s = new StringBuilder();
        if (!overlay) s.append("cmd appops set ").append(me).append(" SYSTEM_ALERT_WINDOW allow\n");
        if (!battery) s.append("cmd deviceidle whitelist +").append(me).append('\n');
        Root.sh(s.toString());
    }

    /** Learns which apps exist, and catches apps installed while we weren't running. */
    private void snapshot() {
        long last = prefs.getLong("lastScan", 0);
        long now = System.currentTimeMillis();
        List<String> fresh = new ArrayList<>();
        try {
            for (PackageInfo p : getPackageManager().getInstalledPackages(0)) {
                known.add(p.packageName);
                if (last != 0 && p.firstInstallTime > last && isUserApp(p.applicationInfo)) {
                    fresh.add(p.packageName);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Couldn't list apps", t);
            return;
        }
        knownReady = true;
        for (String p : fresh) if (hasSomethingToAsk(p)) pending.add(p);
        pending.removeIf(p -> !known.contains(p));
        savePending();
        prefs.edit().putLong("lastScan", now).apply();
    }

    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent.getData() == null) return;
            String pkg = intent.getData().getSchemeSpecificPart();
            if (Intent.ACTION_PACKAGE_FULLY_REMOVED.equals(intent.getAction())) {
                known.remove(pkg);
                if (pending.remove(pkg)) savePending();
                return;
            }
            if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return; // an update
            // known.add is false if a launch already beat this broadcast to it.
            if (!known.add(pkg)) return;
            pending.add(pkg); // straight away, so even a very quick "Open" is caught
            bg.execute(() -> {
                try {
                    ApplicationInfo ai = getPackageManager().getApplicationInfo(pkg, 0);
                    if (!isUserApp(ai) || !hasSomethingToAsk(pkg)) pending.remove(pkg);
                } catch (Throwable t) {
                    pending.remove(pkg);
                }
                savePending();
                prefs.edit().putLong("lastScan", System.currentTimeMillis()).apply();
            });
        }
    };

    private boolean isUserApp(ApplicationInfo ai) {
        return ai != null && (ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0
                && !ai.packageName.equals(getPackageName());
    }

    private boolean hasSomethingToAsk(String pkg) {
        try {
            return !Perms.read(getPackageManager(), pkg).isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    private void savePending() {
        prefs.edit().putStringSet("pending", new HashSet<>(pending)).apply();
    }

    // ------------------------------------------------- called by Android before every activity start

    /**
     * Runs on a binder thread while Android holds its window-manager lock: only set lookups here,
     * plus one package-manager call for an app so new its install broadcast hasn't arrived yet.
     */
    @Override
    public boolean onStarting(Intent intent, String pkg) {
        if (!armed || !canAsk || pkg == null) return true;
        if (pkg.equals(showing)) return false;
        if (pending.contains(pkg)) {
            hold(pkg, intent);
            return false;
        }
        if (knownReady && !known.contains(pkg)) {
            boolean isNew = false;
            try {
                PackageInfo p = getPackageManager().getPackageInfo(pkg, 0);
                isNew = isUserApp(p.applicationInfo)
                        && p.firstInstallTime > prefs.getLong("lastScan", Long.MAX_VALUE);
            } catch (Throwable ignored) {
                // Not installed for this user (e.g. a work-profile app): leave it alone.
            }
            known.add(pkg);
            if (isNew) {
                pending.add(pkg);
                hold(pkg, intent);
                return false;
            }
        }
        return true;
    }

    private void hold(String pkg, Intent intent) {
        main.post(() -> ask(pkg, intent));
    }

    // ---------------------------------------------------------------------- popup (main thread)

    private void ask(String pkg, Intent intent) {
        if (showing != null) return;
        List<Perms.Item> items;
        try {
            items = Perms.read(getPackageManager(), pkg);
        } catch (PackageManager.NameNotFoundException e) {
            finish(pkg);
            return;
        }
        if (items.isEmpty() || !Root.ready()) {
            // Nothing to ask, or no Shizuku to grant with: just let the app open.
            finish(pkg);
            launch(pkg, intent);
            return;
        }
        showing = pkg;
        prompt = Prompt.create(this, pkg, items, new Prompt.Listener() {
            @Override
            public void onGrant(Set<Perms.Item> chosen) {
                main.postDelayed(() -> close(pkg, intent, true), GRANT_TIMEOUT_MS);
                bg.execute(() -> {
                    try {
                        Perms.apply(pkg, items, chosen);
                    } catch (Throwable t) {
                        Log.e(TAG, "Granting failed for " + pkg, t);
                    }
                    main.post(() -> close(pkg, intent, true));
                });
            }

            @Override
            public void onCancel() {
                close(pkg, intent, false); // stays pending: asks again next time it's opened
            }
        });
        try {
            prompt.show();
        } catch (Throwable t) {
            Log.e(TAG, "Couldn't show the popup", t);
            canAsk = false;
            prompt = null;
            showing = null;
            finish(pkg);
            launch(pkg, intent);
        }
    }

    private void close(String pkg, Intent intent, boolean open) {
        if (prompt == null || !pkg.equals(showing)) return;
        if (open) {
            finish(pkg);
            launch(pkg, intent); // while our window is still up, so Android lets us start it
        }
        prompt.dismiss();
        prompt = null;
        showing = null;
    }

    private void finish(String pkg) {
        if (pending.remove(pkg)) savePending();
    }

    private void launch(String pkg, Intent held) {
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null && held != null) i = new Intent(held);
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Throwable t) {
            Log.w(TAG, "Couldn't open " + pkg, t);
        }
    }

    // ------------------------------------------------------------------------------ notification

    private void goForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Watching for new apps", NotificationManager.IMPORTANCE_MIN);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Watching for new apps")
                .setContentText("New apps will ask for permissions before they open")
                .setContentIntent(open)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }
}
