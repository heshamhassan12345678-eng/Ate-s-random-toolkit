package com.runasadmin;

import android.content.pm.PackageManager;
import android.os.Build;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Process;
import android.util.Log;

import org.lsposed.hiddenapibypass.HiddenApiBypass;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.List;

import rikka.shizuku.Shizuku;
import rikka.shizuku.ShizukuBinderWrapper;
import rikka.shizuku.ShizukuRemoteProcess;
import rikka.shizuku.SystemServiceHelper;

/** Everything that needs Shizuku (shell or root rights). */
final class Root {
    private static final String TAG = "RunAsAdmin";
    private static boolean exempted;

    private Root() {}

    /** Shizuku is running, new enough, and has allowed this app. */
    static boolean ready() {
        try {
            return Shizuku.pingBinder() && !Shizuku.isPreV11()
                    && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    private static synchronized void exemptHiddenApis() {
        if (exempted) return;
        exempted = HiddenApiBypass.addHiddenApiExemptions("L");
    }

    /**
     * Registers {@code controller} with the system as its IActivityController (what `am monitor`
     * uses). From then on Android asks it before starting any activity, so a new app can be held
     * before it runs. The registration lives in the system, so it keeps working while this process
     * lives, even if Shizuku stops.
     */
    static void setActivityController(IBinder controller) throws Exception {
        exemptHiddenApis();
        Integer code = SystemServiceHelper.getTransactionCode(
                "android.app.IActivityManager$Stub", "setActivityController");
        if (code == null) throw new IllegalStateException("setActivityController not found");
        IBinder am = new ShizukuBinderWrapper(SystemServiceHelper.getSystemService("activity"));
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken("android.app.IActivityManager");
            data.writeStrongBinder(controller);
            data.writeInt(0); // imAMonkey = false
            am.transact(code, data, reply, 0);
            reply.readException();
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    /** Runs a shell script as shell/root through Shizuku and returns its output (stdout + stderr). */
    static String sh(String script) throws Exception {
        Method newProcess = Shizuku.class.getDeclaredMethod(
                "newProcess", String[].class, String[].class, String.class);
        newProcess.setAccessible(true);
        ShizukuRemoteProcess p = (ShizukuRemoteProcess) newProcess.invoke(
                null, new String[]{"sh"}, null, null);
        try (OutputStream in = p.getOutputStream()) {
            in.write(("exec 2>&1\n" + script + "\nexit 0\n").getBytes(StandardCharsets.UTF_8));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream is = p.getInputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) out.write(buf, 0, n);
        }
        p.waitFor();
        String result = out.toString("UTF-8");
        if (!result.isEmpty()) Log.d(TAG, result);
        return result;
    }

    /**
     * Android 11 and 12 have no `pm set-permission-flags`, so set "user set + user fixed" through
     * the permission service directly. That flag is what "Don't ask again" sets: the app's
     * permission request is then denied at once, without a dialog.
     */
    static void fixDeniedLegacy(String pkg, List<String> perms) throws Exception {
        exemptHiddenApis();
        IBinder binder = new ShizukuBinderWrapper(SystemServiceHelper.getSystemService("permissionmgr"));
        Object service = Class.forName("android.permission.IPermissionManager$Stub")
                .getMethod("asInterface", IBinder.class).invoke(null, binder);
        Method update = service.getClass().getMethod("updatePermissionFlags",
                String.class, String.class, int.class, int.class, boolean.class, int.class);
        final int flags = 1 /* FLAG_PERMISSION_USER_SET */ | 2 /* FLAG_PERMISSION_USER_FIXED */;
        int userId = Process.myUid() / 100000;
        for (String perm : perms) {
            try {
                // Android 11 takes (permission, package); Android 12 swapped them to (package, permission).
                if (Build.VERSION.SDK_INT == Build.VERSION_CODES.R) {
                    update.invoke(service, perm, pkg, flags, flags, false, userId);
                } else {
                    update.invoke(service, pkg, perm, flags, flags, false, userId);
                }
            } catch (Throwable t) {
                Log.w(TAG, "Couldn't fix " + perm + " for " + pkg, t);
            }
        }
    }
}
