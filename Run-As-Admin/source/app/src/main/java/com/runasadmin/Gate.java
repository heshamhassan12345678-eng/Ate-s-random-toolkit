package com.runasadmin;

import android.content.Intent;
import android.os.Binder;
import android.os.Parcel;

/**
 * A hand-written android.app.IActivityController. Android calls {@link #onTransact} with code 1
 * (activityStarting) before it starts any activity. Returning false stops that launch.
 *
 * <p>Written by hand instead of from the hidden AIDL so it works on every Android version: the six
 * transaction codes below have been the same from Android 5 to 15. Every call other than
 * activityStarting answers "carry on as normal".
 *
 * <p>Android calls this while holding its window-manager lock, so {@link Callback#onStarting} must
 * return fast and must not call back into the activity or window manager.
 */
final class Gate extends Binder {
    static final String DESCRIPTOR = "android.app.IActivityController";

    private static final int ACTIVITY_STARTING = 1;        // boolean activityStarting(in Intent, String pkg)
    private static final int ACTIVITY_RESUMING = 2;        // boolean activityResuming(String pkg)
    private static final int APP_CRASHED = 3;              // boolean appCrashed(...)
    private static final int APP_EARLY_NOT_RESPONDING = 4; // int appEarlyNotResponding(...)
    private static final int APP_NOT_RESPONDING = 5;       // int appNotResponding(...)
    private static final int SYSTEM_NOT_RESPONDING = 6;    // int systemNotResponding(String)

    interface Callback {
        /** @return true to let the activity start, false to hold it. */
        boolean onStarting(Intent intent, String pkg);
    }

    private final Callback callback;

    Gate(Callback callback) {
        this.callback = callback;
        attachInterface(null, DESCRIPTOR);
    }

    @Override
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws android.os.RemoteException {
        if (code < ACTIVITY_STARTING || code > SYSTEM_NOT_RESPONDING) {
            return super.onTransact(code, data, reply, flags);
        }
        int answer;
        switch (code) {
            case ACTIVITY_STARTING:
                boolean allow = true;
                try {
                    data.enforceInterface(DESCRIPTOR);
                    Intent intent = data.readInt() != 0 ? Intent.CREATOR.createFromParcel(data) : null;
                    String pkg = data.readString();
                    allow = callback.onStarting(intent, pkg);
                } catch (Throwable ignored) {
                    // Never block a launch because of our own bug.
                }
                answer = allow ? 1 : 0;
                break;
            case ACTIVITY_RESUMING:
            case APP_CRASHED:
                answer = 1; // true = normal behaviour
                break;
            case SYSTEM_NOT_RESPONDING:
                answer = -1; // -1 = let the watchdog do its normal thing
                break;
            default:
                answer = 0; // 0 = normal ANR handling
                break;
        }
        if (reply != null) {
            reply.writeNoException();
            reply.writeInt(answer);
        }
        return true;
    }
}
