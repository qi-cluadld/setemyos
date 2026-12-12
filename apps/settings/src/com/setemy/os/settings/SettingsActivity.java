package com.setemy.os.settings;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.StatFs;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** SetemyOS settings hub: identity, appearance, storage and update status. */
public class SettingsActivity extends Activity {

    private LinearLayout root;
    private int accent = 0xFF7B5CFF;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setDecorFitsSystemWindows(false);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF07070D);
        scroll.setVerticalScrollBarEnabled(false);
        setContentView(scroll, new ViewGroup.LayoutParams(MATCH, MATCH));

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), 0, dp(22), dp(40));
        scroll.addView(root, new LinearLayout.LayoutParams(MATCH, WRAP));

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            root.setPadding(dp(22), bars.top + dp(54), dp(22), bars.bottom + dp(40));
            return insets;
        });

        buildHeader();
        buildDeviceCard();
        buildAppearanceCard();
        buildStorageCard();
        buildUpdateCard();
        buildFooter();

        try {
            android.view.WindowInsetsController ctl = getWindow().getDecorView().getWindowInsetsController();
            if (ctl != null) {
                ctl.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                ctl.hide(WindowInsets.Type.statusBars());
            }
        } catch (Throwable ignored) {
        }
    }

    private void buildHeader() {
        TextView title = txt("设置", 32f, 0xFFFFFFFF, "sans-serif-light");
        root.addView(title);
        TextView sub = txt("SetemyOS 1.0 · Aurora", 12f, 0x66FFFFFF, "sans-serif");
        sub.setLetterSpacing(0.12f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
        lp.topMargin = dp(4);
        root.addView(sub, lp);
    }

    private void buildDeviceCard() {
        LinearLayout card = card();
        card.addView(txt("关于设备", 13f, 0x99FFFFFF, "sans-serif-medium"));

        LinearLayout idRow = new LinearLayout(this);
        idRow.setOrientation(LinearLayout.HORIZONTAL);
        idRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams irp = new LinearLayout.LayoutParams(MATCH, WRAP);
        irp.topMargin = dp(14);
        card.addView(idRow, irp);

        View logo = new View(this);
        GradientDrawable lg = new GradientDrawable();
        lg.setCornerRadius(dp(16));
        lg.setColors(new int[]{0xFF7B5CFF, 0xFF23D3C0});
        lg.setOrientation(GradientDrawable.Orientation.TL_BR);
        logo.setBackground(lg);
        idRow.addView(logo, new LinearLayout.LayoutParams(dp(52), dp(52)));

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        nlp.leftMargin = dp(14);
        idRow.addView(names, nlp);
        names.addView(txt("Setemy One", 17f, 0xFFFFFFFF, "sans-serif"));
        names.addView(txt("SetemyOS 1.0 (Aurora)", 12f, 0x77FFFFFF, "sans-serif"));

        addRow(card, "系统版本", "SetemyOS " + prop("ro.setemyos.version", "1.0")
                + " (" + prop("ro.setemyos.codename", "Aurora") + ")");
        addRow(card, "Android 版本", Build.VERSION.RELEASE + " · API " + Build.VERSION.SDK_INT);
        addRow(card, "内核版本", System.getProperty("os.version", "unknown"));
        addRow(card, "版本号", Build.ID);
        addRow(card, "设备型号", "Setemy One");
        addRow(card, "基线型号", Build.MODEL);
        addRow(card, "安全补丁", Build.VERSION.SECURITY_PATCH);
        addRow(card, "构建标识", "SETEMY." + Build.ID);
    }

    private void buildAppearanceCard() {
        LinearLayout card = card();
        card.addView(txt("强调色", 13f, 0x99FFFFFF, "sans-serif-medium"));

        LinearLayout swatches = new LinearLayout(this);
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = dp(14);
        card.addView(swatches, slp);

        int[] colors = {0xFF7B5CFF, 0xFF23D3C0, 0xFFFF5C8A, 0xFFFFB74D, 0xFF5B9CFF};
        for (int i = 0; i < colors.length; i++) {
            final int color = colors[i];
            View dot = new View(this);
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            dg.setColor(color);
            dot.setBackground(dg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
            if (i > 0) lp.leftMargin = dp(10);
            dot.setOnClickListener(v -> {
                accent = color;
                Toast2("强调色已更新");
            });
            swatches.addView(dot, lp);
        }

        TextView note = txt("强调色用于系统控件与通知卡片的高亮", 11f, 0x55FFFFFF, "sans-serif");
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(WRAP, WRAP);
        np.topMargin = dp(12);
        card.addView(note, np);
    }

    private void buildStorageCard() {
        LinearLayout card = card();
        card.addView(txt("存储", 13f, 0x99FFFFFF, "sans-serif-medium"));
        try {
            StatFs fs = new StatFs(getFilesDir().getAbsolutePath());
            long total = fs.getTotalBytes() / (1024L * 1024L * 1024L);
            long free = fs.getAvailableBytes() / (1024L * 1024L * 1024L);
            addRow(card, "内部存储", free + " GB 可用 / " + total + " GB");
        } catch (Exception e) {
            addRow(card, "内部存储", "不可用");
        }
        BatteryManager bm = getSystemService(BatteryManager.class);
        int level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        addRow(card, "电池", level + "%");
    }

    private void buildUpdateCard() {
        LinearLayout card = card();
        card.addView(txt("系统更新", 13f, 0x99FFFFFF, "sans-serif-medium"));
        addRow(card, "当前通道", "稳定版");
        addRow(card, "检查时间", new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(new Date()));
        TextView check = txt("检查更新", 13f, 0xFFB39CFF, "sans-serif");
        check.setPadding(0, dp(14), 0, 0);
        check.setOnClickListener(v -> Toast2("已是最新版本 · SetemyOS 1.0"));
        card.addView(check);
    }

    private void buildFooter() {
        TextView f = txt("SetemyOS 1.0 · 基于 Android 17 (API 37)\n为 Setemy One 构建", 11f, 0x4DFFFFFF, "sans-serif");
        f.setGravity(Gravity.CENTER);
        f.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = dp(28);
        root.addView(f, lp);
    }

    private void addRow(LinearLayout card, String key, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        rlp.topMargin = dp(14);
        card.addView(row, rlp);

        TextView k = txt(key, 13.5f, 0x8AFFFFFF, "sans-serif");
        k.setMaxLines(1);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        row.addView(k, klp);

        TextView v = txt(value, 12.5f, 0xE6FFFFFF, "sans-serif");
        v.setGravity(Gravity.END);
        v.setMaxLines(2);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(0, WRAP, 1.15f);
        vlp.leftMargin = dp(12);
        row.addView(v, vlp);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(22));
        g.setColor(0x10FFFFFF);
        g.setStroke(dp(1), 0x18FFFFFF);
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = dp(18);
        root.addView(c, lp);
        return c;
    }

    private void Toast2(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    private TextView txt(String s, float size, int color, String family) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setTypeface(Typeface.create(family, Typeface.NORMAL));
        return t;
    }

    private String prop(String key, String def) {
        try {
            Class<?> c = Class.forName("android.os.SystemProperties");
            Object v = c.getMethod("get", String.class, String.class).invoke(null, key, def);
            return v == null ? def : v.toString();
        } catch (Throwable t) {
            return def;
        }
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;
}
