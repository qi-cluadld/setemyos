package com.setemy.os.shell;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** SetemyOS system UI: status bar and notification shade drawn as overlay windows. */
public class ShellService extends Service {

    private static final String CHANNEL = "setemy_shell";
    private static final int ACCENT = 0xFF6C4CFF;
    private static final int TEAL = 0xFF23D3C0;

    private WindowManager wm;
    private StatusBarView bar;
    private FrameLayout shade;
    private LinearLayout shadePanel;
    private WindowManager.LayoutParams barLp;
    private WindowManager.LayoutParams shadeLp;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat hms = new SimpleDateFormat("H:mm", Locale.getDefault());
    private final SimpleDateFormat day = new SimpleDateFormat("M月d日 EEEE", Locale.CHINA);

    private int battery = -1;
    private boolean charging;
    private boolean wifi;
    private boolean shadeOpen;
    private float shadeH;
    private float downY;
    private float dragStartTy;
    private boolean dragging;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (bar != null) bar.invalidate();
            handler.postDelayed(this, 15000);
        }
    };

    private final BroadcastReceiver batteryRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            battery = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            if (battery >= 0 && scale > 0) battery = battery * 100 / scale;
            int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                    || status == BatteryManager.BATTERY_STATUS_FULL;
            if (bar != null) bar.invalidate();
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        startForeground(1, buildNotification());
        registerReceiver(batteryRx, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        buildWindows();
        handler.post(tick);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (bar == null) buildWindows();
        return START_STICKY;
    }

    private Notification buildNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "SetemyOS 系统界面",
                    NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        return new Notification.Builder(this, CHANNEL)
                .setContentTitle("SetemyOS")
                .setContentText("系统界面正在运行")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setOngoing(true)
                .build();
    }

    // ----------------------------------------------------------------- windows

    private void buildWindows() {
        shadeH = getResources().getDisplayMetrics().heightPixels;

        // shade (below the status bar window)
        shade = new FrameLayout(this);
        shadePanel = new LinearLayout(this);
        shadePanel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadii(new float[]{0, 0, 0, 0, dp(0), dp(0), dp(0), dp(0)});
        bg.setColor(0xFF08080F);
        shadePanel.setBackground(bg);
        shade.addView(shadePanel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        shadeLp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        shadeLp.setFitInsetsTypes(0);
        shadeLp.gravity = Gravity.TOP | Gravity.START;
        wm.addView(shade, shadeLp);
        shade.setTranslationY(-shadeH);

        // status bar (above shade)
        bar = new StatusBarView(this);
        barLp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, (int) (40 * getResources().getDisplayMetrics().density),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        barLp.setFitInsetsTypes(0);
        barLp.gravity = Gravity.TOP | Gravity.START;
        wm.addView(bar, barLp);
        bar.setOnTouchListener(this::onBarTouch);

        buildShadeContent();
    }

    private boolean onBarTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downY = e.getY();
                dragStartTy = shadeOpen ? 0f : -shadeH;
                dragging = true;
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!dragging) return true;
                float dy = e.getY() - downY;
                float ty = Math.max(-shadeH, Math.min(0f, dragStartTy + dy));
                shade.setTranslationY(ty);
                if (!shadeOpen && ty > -shadeH) {
                    shade.setAlpha(1f);
                    bar.setAlpha(1f - (ty + shadeH) / shadeH);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                dragging = false;
                float ty = shade.getTranslationY();
                if (shadeOpen) {
                    if (ty < -shadeH * 0.15f) setShade(false); else setShade(true);
                } else {
                    if (ty > -shadeH * 0.82f) setShade(true); else setShade(false);
                }
                return true;
            }
        }
        return false;
    }

    private void setShade(boolean open) {
        shadeOpen = open;
        shadeLp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | (open ? 0 : WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        shadeLp.alpha = 1f;
        shade.setAlpha(1f);
        try {
            wm.updateViewLayout(shade, shadeLp);
        } catch (Exception ignored) {
        }
        shade.animate().translationY(open ? 0f : -shadeH).setDuration(230).start();
        if (open) refreshShade();
        bar.animate().alpha(open ? 0f : 1f).setDuration(180).start();
    }

    // ---------------------------------------------------------- shade content

    private void buildShadeContent() {
        int pad = dp(24);
        shadePanel.setPadding(pad, dp(52), pad, dp(28));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView date = text("", 13f, 0x99FFFFFF);
        date.setLetterSpacing(0.06f);
        header.addView(date, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView gear = text("设置", 13f, 0xCCFFFFFF);
        gear.setPadding(dp(12), dp(6), 0, dp(6));
        gear.setOnClickListener(v -> {
            setShade(false);
            Intent i = new Intent();
            i.setComponent(new android.content.ComponentName("com.setemy.os.settings",
                    "com.setemy.os.settings.SettingsActivity"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(i);
            } catch (Exception e2) {
                try {
                    startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception ignored) {
                }
            }
        });
        header.addView(gear);
        shadePanel.addView(header);

        TextView clock = text(hm.format(Calendar.getInstance().getTime()), 66f, 0xFFFFFFFF);
        clock.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        clock.setLetterSpacing(-0.03f);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(WRAP, WRAP);
        cp.topMargin = dp(8);
        shadePanel.addView(clock, cp);

        TextView dayText = text("", 13f, 0x80FFFFFF);
        LinearLayout.LayoutParams dp1 = new LinearLayout.LayoutParams(WRAP, WRAP);
        dp1.topMargin = dp(2);
        shadePanel.addView(dayText, dp1);

        date.setText(day.format(Calendar.getInstance().getTime()));
        dayText.setText("SetemyOS 1.0 · Aurora");

        LinearLayout qs = new LinearLayout(this);
        qs.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        qlp.topMargin = dp(26);
        shadePanel.addView(qs, qlp);

        String[][] tiles = {
                {"Wi-Fi", "wifi"}, {"蓝牙", "bt"}, {"勿扰", "dnd"},
                {"手电筒", "torch"}, {"飞行模式", "air"}, {"自动旋转", "rotate"}
        };
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH, WRAP);
            if (r > 0) rlp.topMargin = dp(10);
            qs.addView(row, rlp);
            for (int c = 0; c < 3; c++) {
                String[] t = tiles[r * 3 + c];
                View tile = buildTile(t[0], t[1]);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dp(74), 1f);
                if (c > 0) tlp.leftMargin = dp(10);
                row.addView(tile, tlp);
            }
        }

        BrightnessBar bb = new BrightnessBar(this);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(MATCH, dp(56));
        blp.topMargin = dp(16);
        shadePanel.addView(bb, blp);

        LinearLayout notifHeader = new LinearLayout(this);
        notifHeader.setGravity(Gravity.CENTER_VERTICAL);
        notifHeader.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams nhl = new LinearLayout.LayoutParams(MATCH, WRAP);
        nhl.topMargin = dp(18);
        shadePanel.addView(notifHeader, nhl);
        TextView nt = text("通知", 12f, 0x70FFFFFF);
        nt.setLetterSpacing(0.16f);
        notifHeader.addView(nt, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView clear = text("全部清除", 12f, 0xCC6C4CFF);
        clear.setOnClickListener(v -> {
            NotifListener.clearAll();
            refreshShade();
        });
        notifHeader.addView(clear);

        notifHost = new LinearLayout(this);
        notifHost.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        nlp.topMargin = dp(10);
        shadePanel.addView(notifHost, nlp);

        shadePanel.setOnClickListener(v -> {
        });
    }

    private LinearLayout notifHost;

    private View buildTile(String label, String kind) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(20));
        g.setColor(0x16FFFFFF);
        tile.setBackground(g);

        GlyphView glyph = new GlyphView(this, kind, 0xFFFFFFFF);
        tile.addView(glyph, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView tv = text(label, 11f, 0xCCFFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
        lp.topMargin = dp(6);
        tile.addView(tv, lp);
        tile.setTag(glyph);
        tile.setOnClickListener(v -> toggle(kind, tile, glyph));
        tile.setClickable(true);
        return tile;
    }

    private void paintTile(View tile, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(20));
        if (on) {
            g.setColors(new int[]{0xFF7B5CFF, 0xFF4A2FE0});
            g.setOrientation(GradientDrawable.Orientation.TL_BR);
        } else {
            g.setColor(0x16FFFFFF);
        }
        tile.setBackground(g);
    }

    private void toggle(String kind, View tile, GlyphView glyph) {
        try {
            switch (kind) {
                case "wifi":
                    startActivity(new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    setShade(false);
                    break;
                case "bt":
                    startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    setShade(false);
                    break;
                case "dnd": {
                    NotificationManager nm = getSystemService(NotificationManager.class);
                    boolean on = nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL;
                    nm.setInterruptionFilter(on ? NotificationManager.INTERRUPTION_FILTER_ALL
                            : NotificationManager.INTERRUPTION_FILTER_PRIORITY);
                    paintTile(tile, !on);
                    break;
                }
                case "torch": {
                    CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
                    String id = cm.getCameraIdList()[0];
                    String key = "setemy_torch";
                    boolean on = getSharedPreferences("shell", MODE_PRIVATE).getBoolean(key, false);
                    cm.setTorchMode(id, !on);
                    getSharedPreferences("shell", MODE_PRIVATE).edit().putBoolean(key, !on).apply();
                    paintTile(tile, !on);
                    break;
                }
                case "air": {
                    boolean on = Settings.Global.getInt(getContentResolver(),
                            Settings.Global.AIRPLANE_MODE_ON, 0) == 1;
                    Settings.Global.putInt(getContentResolver(),
                            Settings.Global.AIRPLANE_MODE_ON, on ? 0 : 1);
                    Intent i = new Intent(Intent.ACTION_AIRPLANE_MODE_CHANGED);
                    i.putExtra("state", !on);
                    sendBroadcast(i);
                    paintTile(tile, !on);
                    break;
                }
                case "rotate": {
                    boolean on = Settings.System.getInt(getContentResolver(),
                            Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
                    Settings.System.putInt(getContentResolver(),
                            Settings.System.ACCELEROMETER_ROTATION, on ? 0 : 1);
                    paintTile(tile, !on);
                    break;
                }
            }
        } catch (Exception e) {
            setShade(false);
        }
    }

    private void refreshShade() {
        if (notifHost == null) return;
        notifHost.removeAllViews();
        StatusBarNotification[] list = NotifListener.snapshot();
        int shown = 0;
        if (list != null) {
            for (StatusBarNotification sbn : list) {
                if (sbn.getNotification().getSmallIcon() == null) continue;
                String pkg = sbn.getPackageName();
                if (pkg.equals(getPackageName())) continue;
                View card = notifCard(sbn);
                if (card == null) continue;
                notifHost.addView(card);
                if (++shown >= 4) break;
            }
        }
        if (shown == 0) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(18));
            g.setColor(0x0DFFFFFF);
            empty.setBackground(g);
            empty.setPadding(dp(18), dp(16), dp(18), dp(16));
            empty.addView(text("没有新通知", 13f, 0x99FFFFFF));
            TextView sub = text("通知会以 SetemyOS 样式显示在这里", 11f, 0x55FFFFFF);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
            lp.topMargin = dp(4);
            empty.addView(sub, lp);
            notifHost.addView(empty);
        }
    }

    private View notifCard(StatusBarNotification sbn) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(18));
        g.setColor(0x12FFFFFF);
        g.setStroke(dp(1), 0x14FFFFFF);
        card.setBackground(g);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));

        Notification n = sbn.getNotification();
        ImageView icon = new ImageView(this);
        try {
            icon.setImageDrawable(n.getSmallIcon().loadDrawable(this));
        } catch (Exception ignored) {
        }
        card.addView(icon, new LinearLayout.LayoutParams(dp(26), dp(26)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, WRAP, 1f);
        tl.leftMargin = dp(12);
        card.addView(texts, tl);

        CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        texts.addView(text(title == null ? sbn.getPackageName() : title.toString(), 13f, 0xF2FFFFFF));
        if (text != null) {
            TextView sub = text(text.toString(), 12f, 0x8AFFFFFF);
            sub.setMaxLines(2);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
            lp.topMargin = dp(2);
            texts.addView(sub, lp);
        }

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(MATCH, WRAP);
        clp.topMargin = dp(8);
        card.setLayoutParams(clp);
        return card;
    }

    // --------------------------------------------------------------- helpers

    private TextView text(String s, float size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        shadeH = getResources().getDisplayMetrics().heightPixels;
        if (shade != null && !shadeOpen) shade.setTranslationY(-shadeH);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        try {
            unregisterReceiver(batteryRx);
        } catch (Exception ignored) {
        }
        try {
            if (bar != null) wm.removeView(bar);
            if (shade != null) wm.removeView(shade);
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;

    // ------------------------------------------------------------- inner views

    class StatusBarView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        StatusBarView(Context c) {
            super(c);
            textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            textPaint.setColor(0xFFFFFFFF);
            textPaint.setTextSize(dp(12.5f));
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, h,
                    new int[]{0xF2080812, 0xE6080812}, null, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);

            float cy = dp(20);
            c.drawText(hm.format(Calendar.getInstance().getTime()), dp(22), cy + dp(4), textPaint);

            // battery
            float bx = w - dp(24), by = cy - dp(5);
            float bw = dp(23), bh = dp(11), r = dp(3);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1.2f));
            p.setColor(0x99FFFFFF);
            RectF r1 = new RectF(bx - bw, by, bx, by + bh);
            c.drawRoundRect(r1, r, r, p);
            p.setStyle(Paint.Style.FILL);
            c.drawRoundRect(new RectF(bx + dp(0.5f), by + bh / 3f, bx + dp(2.6f), by + 2 * bh / 3f), dp(1), dp(1), p);
            int lvl = battery < 0 ? 100 : battery;
            p.setColor(charging ? 0xFF23D3C0 : (lvl < 20 ? 0xFFFF5C8A : 0xFFFFFFFF));
            float innerW = (bw - dp(1.2f)) * Math.max(0.05f, lvl / 100f);
            c.drawRoundRect(new RectF(bx - bw + dp(0.9f), by + dp(0.9f), bx - bw + dp(0.9f) + innerW, by + bh - dp(0.9f)),
                    dp(2), dp(2), p);

            // wifi arcs
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1.4f));
            p.setColor(0xCCFFFFFF);
            float wx = bx - bw - dp(16), wy = cy + dp(2), s = dp(4.6f);
            for (int i = 0; i < 3; i++) {
                RectF arc = new RectF(wx - s * (i + 1), wy - s * (i + 1) * 1.1f, wx + s * (i + 1), wy + s * (i + 1) * 1.1f);
                c.drawArc(arc, -135, 90, false, p);
            }
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(wx, wy + dp(1), dp(1.2f), p);
        }
    }

    /** Quick-settings glyphs, drawn procedurally so the shell carries no icon assets. */
    static class GlyphView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String kind;

        GlyphView(Context c, String kind, int color) {
            super(c);
            this.kind = kind;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(c, 1.7f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(color);
        }

        private static float dp(Context c, float v) {
            return v * c.getResources().getDisplayMetrics().density;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f;
            float s = Math.min(w, h) * 0.5f;
            switch (kind) {
                case "wifi": {
                    for (int i = 0; i < 3; i++) {
                        RectF arc = new RectF(cx - s * (i + 1) * 0.42f, cy - s * (i + 1) * 0.42f,
                                cx + s * (i + 1) * 0.42f, cy + s * (i + 1) * 0.42f);
                        c.drawArc(arc, -135, 90, false, p);
                    }
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx, cy + s * 0.14f, dp(getContext(), 1.6f), p);
                    break;
                }
                case "bt": {
                    float hh = s * 0.55f;
                    c.drawLine(cx - s * 0.26f, cy - hh, cx + s * 0.26f, cy + hh, p);
                    c.drawLine(cx - s * 0.26f, cy + hh, cx + s * 0.26f, cy - hh, p);
                    c.drawLine(cx, cy - hh * 1.25f, cx, cy + hh * 1.25f, p);
                    break;
                }
                case "dnd": {
                    c.drawCircle(cx, cy, s * 0.44f, p);
                    c.drawLine(cx - s * 0.30f, cy - s * 0.30f, cx + s * 0.30f, cy + s * 0.30f, p);
                    break;
                }
                case "torch": {
                    p.setStyle(Paint.Style.FILL);
                    c.drawRoundRect(new RectF(cx - s * 0.22f, cy - s * 0.5f, cx + s * 0.22f, cy + s * 0.25f),
                            dp(getContext(), 2), dp(getContext(), 2), p);
                    p.setStyle(Paint.Style.STROKE);
                    for (int i = -1; i <= 1; i++) {
                        c.drawLine(cx + i * s * 0.3f, cy + s * 0.38f, cx + i * s * 0.4f, cy + s * 0.62f, p);
                    }
                    break;
                }
                case "air": {
                    p.setStyle(Paint.Style.FILL);
                    Path plane = new Path();
                    plane.moveTo(cx, cy - s * 0.5f);
                    plane.lineTo(cx + s * 0.14f, cy + s * 0.05f);
                    plane.lineTo(cx + s * 0.5f, cy + s * 0.22f);
                    plane.lineTo(cx + s * 0.5f, cy + s * 0.36f);
                    plane.lineTo(cx + s * 0.12f, cy + s * 0.28f);
                    plane.lineTo(cx + s * 0.06f, cy + s * 0.55f);
                    plane.lineTo(cx + s * 0.2f, cy + s * 0.66f);
                    plane.lineTo(cx + s * 0.2f, cy + s * 0.74f);
                    plane.lineTo(cx, cy + s * 0.68f);
                    plane.lineTo(cx - s * 0.2f, cy + s * 0.74f);
                    plane.lineTo(cx - s * 0.2f, cy + s * 0.66f);
                    plane.lineTo(cx - s * 0.06f, cy + s * 0.55f);
                    plane.lineTo(cx - s * 0.12f, cy + s * 0.28f);
                    plane.lineTo(cx - s * 0.5f, cy + s * 0.36f);
                    plane.lineTo(cx - s * 0.5f, cy + s * 0.22f);
                    plane.lineTo(cx - s * 0.14f, cy + s * 0.05f);
                    plane.close();
                    c.drawPath(plane, p);
                    break;
                }
                case "rotate": {
                    RectF arc = new RectF(cx - s * 0.45f, cy - s * 0.45f, cx + s * 0.45f, cy + s * 0.45f);
                    c.drawArc(arc, -60, 250, false, p);
                    p.setStyle(Paint.Style.FILL);
                    Path head = new Path();
                    head.moveTo(cx + s * 0.30f, cy - s * 0.52f);
                    head.lineTo(cx + s * 0.58f, cy - s * 0.30f);
                    head.lineTo(cx + s * 0.24f, cy - s * 0.16f);
                    head.close();
                    c.drawPath(head, p);
                    break;
                }
                default:
                    c.drawCircle(cx, cy, s * 0.4f, p);
            }
        }
    }

    /** Brightness slider bound to Settings.System. */
    class BrightnessBar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float value;

        BrightnessBar(Context c) {
            super(c);
            try {
                value = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128) / 255f;
            } catch (Exception e) {
                value = 0.6f;
            }
            setClickable(true);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cy = h / 2f;
            float left = dp(34), right = w - dp(2);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1.6f));
            p.setColor(0x99FFFFFF);
            float sx = dp(12), sy = cy - dp(1);
            c.drawCircle(sx, sy, dp(5), p);
            for (int i = 0; i < 6; i++) {
                double a = Math.PI * (1.0 / 6 + i / 12.0);
                c.drawLine(sx + (float) Math.cos(a) * dp(8), sy - (float) Math.sin(a) * dp(8),
                        sx + (float) Math.cos(a) * dp(12), sy - (float) Math.sin(a) * dp(12), p);
            }

            p.setStyle(Paint.Style.FILL);
            p.setColor(0x22FFFFFF);
            c.drawRoundRect(new RectF(left, cy - dp(5), right, cy + dp(5)), dp(5), dp(5), p);
            p.setColor(0xFFFFFFFF);
            c.drawRoundRect(new RectF(left, cy - dp(5), left + (right - left) * value, cy + dp(5)), dp(5), dp(5), p);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(left + (right - left) * value, cy, dp(8), p);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float left = dp(34), right = getWidth() - dp(2);
            float v = (e.getX() - left) / Math.max(1, right - left);
            value = Math.max(0.02f, Math.min(1f, v));
            try {
                Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS,
                        Math.round(value * 255));
            } catch (Exception ignored) {
            }
            invalidate();
            return true;
        }
    }
}
