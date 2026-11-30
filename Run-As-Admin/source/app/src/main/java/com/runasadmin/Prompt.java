package com.runasadmin;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.text.TextUtils;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.Switch;
import android.widget.TextView;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The "Give the app all permissions" popup. A full-screen overlay window: the screen behind is
 * greyed out and nothing behind it can be touched until you choose. Built in code (no layouts, no
 * AndroidX) and thrown away as soon as it closes, so it costs nothing while hidden.
 */
final class Prompt {
    interface Listener {
        void onGrant(Set<Perms.Item> chosen);
        void onCancel();
    }

    // Colours from the mockup.
    private static final int SCRIM = 0xB3000000;
    private static final int CARD = 0xFF1F1F1F;
    private static final int TITLE = 0xFFC9C9C9;
    private static final int TEXT = 0xFFDADADA;
    private static final int DIM_TEXT = 0xFF8C8C8C;
    private static final int BUTTON = 0xFF7F9AB8;
    private static final int BUTTON_TEXT = 0xFFE3ECF6;
    private static final int TRACK_OFF = 0xFF3A3A3A;
    private static final int THUMB_OFF = 0xFF9A9A9A;

    private final Context ctx;
    private final WindowManager wm;
    private final String pkg;
    private final List<Perms.Item> items;
    private final Listener listener;
    private final float dp;
    private final Scrim root;
    private final LinearLayout card;
    private ScrollView list;
    private boolean busy;

    /** Builds the popup for a service. */
    static Prompt create(Context service, String pkg, List<Perms.Item> items, Listener listener) {
        // A window context is the supported way for a service to show an overlay window.
        Display display = service.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        Context window = service.createDisplayContext(display)
                .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
        return new Prompt(window, pkg, items, listener);
    }

    Prompt(Context window, String pkg, List<Perms.Item> items, Listener listener) {
        this.ctx = new android.view.ContextThemeWrapper(window, android.R.style.Theme_Material_NoActionBar);
        this.wm = window.getSystemService(WindowManager.class);
        this.pkg = pkg;
        this.items = items;
        this.listener = listener;
        this.dp = ctx.getResources().getDisplayMetrics().density;

        root = new Scrim(ctx);
        root.setBackgroundColor(SCRIM);
        root.setFocusableInTouchMode(true);
        root.setClickable(true); // swallow taps on the greyed background

        card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(CARD, 28));
        int pad = px(28);
        card.setPadding(pad, pad, pad, px(24));
        card.setClickable(true);
        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        cardLp.leftMargin = cardLp.rightMargin = px(24);
        root.addView(card, cardLp);
    }

    void show() {
        showAsk();
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.CENTER;
        lp.setTitle("RunAsAdmin");
        wm.addView(root, lp);
        root.requestFocus();
    }

    void dismiss() {
        try {
            wm.removeViewImmediate(root);
        } catch (Throwable ignored) {
        }
    }

    /** Screen 1: "Give the app all permissions" — Yes / No (choose them). */
    private void showAsk() {
        card.removeAllViews();
        list = null;
        addHeader();
        TextView title = text("Give the app all permissions", 26, TITLE);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setGravity(Gravity.CENTER);
        card.addView(title, matchWrap(0, px(8)));
        card.addView(new Space(ctx), new LinearLayout.LayoutParams(1, px(56)));

        LinearLayout row = buttonRow();
        row.addView(button("Yes", v -> grant(new HashSet<>(items))));
        row.addView(new Space(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
        row.addView(button("No, choose them", v -> showChoose()));
        card.addView(row);
    }

    /** Screen 2: a toggle for every permission. Anything left off is denied. */
    private void showChoose() {
        card.removeAllViews();
        addHeader();
        TextView title = text("Choose permissions", 22, TITLE);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        card.addView(title, matchWrap(0, 0));
        card.addView(text("Anything you leave off is denied, and the app won't be able to ask for it.", 13, DIM_TEXT),
                matchWrap(px(6), px(12)));

        Set<Perms.Item> chosen = new HashSet<>();
        LinearLayout rows = new LinearLayout(ctx);
        rows.setOrientation(LinearLayout.VERTICAL);
        for (Perms.Item item : items) rows.addView(toggleRow(item, chosen));
        list = new ScrollView(ctx);
        list.setVerticalScrollBarEnabled(false);
        list.addView(rows);
        card.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, listHeight(root.getHeight())));

        LinearLayout buttons = buttonRow();
        ((LinearLayout.LayoutParams) buttons.getLayoutParams()).topMargin = px(16);
        TextView back = button("Back", v -> showAsk());
        back.setBackground(null);
        back.setTextColor(BUTTON);
        buttons.addView(back);
        buttons.addView(new Space(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
        buttons.addView(button("Grant", v -> grant(chosen)));
        card.addView(buttons);
    }

    /** Shown while the shell commands run. */
    private void showBusy() {
        busy = true;
        card.removeAllViews();
        list = null;
        addHeader();
        TextView t = text("Setting up permissions…", 20, TITLE);
        t.setGravity(Gravity.CENTER);
        card.addView(t, matchWrap(px(8), px(24)));
    }

    private void grant(Set<Perms.Item> chosen) {
        if (busy) return;
        showBusy();
        listener.onGrant(chosen);
    }

    private void addHeader() {
        PackageManager pm = ctx.getPackageManager();
        LinearLayout header = new LinearLayout(ctx);
        header.setGravity(Gravity.CENTER);
        try {
            Drawable icon = pm.getApplicationIcon(pkg);
            ImageView iv = new ImageView(ctx);
            iv.setImageDrawable(icon);
            header.addView(iv, new LinearLayout.LayoutParams(px(28), px(28)));
        } catch (Throwable ignored) {
        }
        String name = pkg;
        try {
            name = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Throwable ignored) {
        }
        TextView label = text(name, 14, DIM_TEXT);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = px(10);
        header.addView(label, lp);
        card.addView(header, matchWrap(0, px(18)));
    }

    private View toggleRow(Perms.Item item, Set<Perms.Item> chosen) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, px(10), 0, px(10));

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(text(item.title, 16, TEXT));
        if (item.note != null) texts.addView(text(item.note, 12, DIM_TEXT));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(ctx);
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{BUTTON_TEXT, THUMB_OFF}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{BUTTON, TRACK_OFF}));
        sw.setOnCheckedChangeListener((b, on) -> {
            if (on) chosen.add(item);
            else chosen.remove(item);
        });
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    private LinearLayout buttonRow() {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private TextView button(String label, View.OnClickListener onClick) {
        TextView b = text(label, 16, BUTTON_TEXT);
        b.setBackground(round(BUTTON, 10));
        b.setPadding(px(18), px(10), px(18), px(10));
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(onClick);
        return b;
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(px(radiusDp));
        return d;
    }

    private LinearLayout.LayoutParams matchWrap(int top, int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = top;
        lp.bottomMargin = bottom;
        return lp;
    }

    private int listHeight(int screenHeight) {
        int rowHeight = px(56);
        int max = screenHeight > 0 ? (int) (screenHeight * 0.45f) : px(320);
        return Math.min(max, rowHeight * Math.max(1, items.size()));
    }

    private int px(float dps) {
        return Math.round(dps * dp);
    }

    /** Root view: keeps the card a sensible width on rotation and treats Back as "not now". */
    private final class Scrim extends FrameLayout {
        Scrim(Context c) {
            super(c);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            post(() -> {
                ViewGroup.LayoutParams lp = card.getLayoutParams();
                lp.width = Math.min(w - px(48), px(420));
                card.setLayoutParams(lp);
                if (list != null) {
                    ViewGroup.LayoutParams l = list.getLayoutParams();
                    l.height = listHeight(h);
                    list.setLayoutParams(l);
                }
            });
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP && !busy) listener.onCancel();
                return true;
            }
            return super.dispatchKeyEvent(event);
        }
    }
}
