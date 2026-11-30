package com.runasadmin;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import rikka.shizuku.Shizuku;

/** "Still in beta, nothing is here" plus one line that says whether Shizuku is set up. */
public final class MainActivity extends Activity {
    private static final String SHIZUKU = "moe.shizuku.privileged.api";
    private static final int REQUEST = 7;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refresh;
    private final Shizuku.OnRequestPermissionResultListener onResult = (c, r) -> refresh();
    private TextView status;
    private boolean askedThisTime;
    private float dp;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        dp = getResources().getDisplayMetrics().density;

        FrameLayout root = new FrameLayout(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);

        TextView title = new TextView(this);
        title.setText("Still in beta");
        title.setTextSize(32);
        title.setTextColor(0xFFC9C9C9);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        col.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Nothing is here yet.");
        sub.setTextSize(16);
        sub.setTextColor(0xFF8C8C8C);
        sub.setPadding(0, px(8), 0, 0);
        col.addView(sub);
        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        status = new TextView(this);
        status.setTextSize(14);
        status.setTextColor(0xFFE3ECF6);
        status.setGravity(Gravity.CENTER);
        status.setPadding(px(18), px(12), px(18), px(12));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(0xFF1F1F1F);
        pill.setCornerRadius(px(14));
        status.setBackground(pill);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.setMargins(px(24), 0, px(24), px(48));
        root.addView(status, lp);

        setContentView(root);
        Shizuku.addRequestPermissionResultListener(onResult);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(refresh);
    }

    @Override
    protected void onDestroy() {
        Shizuku.removeRequestPermissionResultListener(onResult);
        super.onDestroy();
    }

    private void refresh() {
        handler.removeCallbacks(refresh);
        boolean running;
        try {
            running = Shizuku.pingBinder();
        } catch (Throwable t) {
            running = false;
        }
        if (!running) {
            show("Shizuku isn't running. Start it, then come back.", this::openShizuku);
            handler.postDelayed(refresh, 2000);
            return;
        }
        if (Shizuku.isPreV11()) {
            show("Your Shizuku is too old. Please update it.", this::openShizuku);
            return;
        }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            if (Shizuku.shouldShowRequestPermissionRationale()) {
                show("Shizuku access was denied. Allow Run As Admin in the Shizuku app.", this::openShizuku);
            } else {
                show("Tap to allow Shizuku access", this::askShizuku);
                if (!askedThisTime) askShizuku();
            }
            return;
        }
        String problem = WatchService.problem;
        if (problem != null) {
            show(problem + "\nTap to try again.", () -> {
                WatchService.problem = null;
                refresh();
            });
            return;
        }
        WatchService.start(this);
        if (WatchService.armed) {
            show("On: new apps will ask before they open", null);
        } else {
            show("Starting…", null);
            handler.postDelayed(refresh, 1000);
        }
    }

    private void askShizuku() {
        askedThisTime = true;
        try {
            Shizuku.requestPermission(REQUEST);
        } catch (Throwable ignored) {
        }
    }

    private void openShizuku() {
        Intent i = getPackageManager().getLaunchIntentForPackage(SHIZUKU);
        if (i != null) startActivity(i);
    }

    private void show(String text, Runnable onTap) {
        status.setText(text);
        status.setOnClickListener(onTap == null ? null : v -> onTap.run());
    }

    private int px(float v) {
        return Math.round(v * dp);
    }
}
