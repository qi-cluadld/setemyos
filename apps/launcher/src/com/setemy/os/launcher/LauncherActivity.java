package com.setemy.os.launcher;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** SetemyOS home surface: clock, search, app grid, dock and the all-apps drawer. */
public class LauncherActivity extends Activity {

    private static final int ACCENT_VIOLET = 0xFF7B5CFF;
    private static final int ACCENT_TEAL = 0xFF23D3C0;
    private static final int ACCENT_PINK = 0xFFFF5C8A;
    private static final int ACCENT_AMBER = 0xFFFFB74D;
    private static final int ACCENT_BLUE = 0xFF5B9CFF;

    private FrameLayout root;
    private LinearLayout content;
    private TextView clockView;
    private TextView dateView;
    private FrameLayout drawerRoot;
    private LinearLayout drawerGridHost;
    private EditText searchBox;
    private LinearLayout sheet;

    private final List<ResolveInfo> allApps = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("M月d日 EEEE", Locale.CHINA);

    private PackageManager pm;
    private float d;
    private boolean drawerOpen = false;
    private float touchStartY;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateClock();
            handler.postDelayed(this, 20000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pm = getPackageManager();
        d = getResources().getDisplayMetrics().density;

        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarContrastEnforced(false);

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF07070D);
        setContentView(root, new ViewGroup.LayoutParams(MATCH, MATCH));

        root.addView(new AuroraBackground(this), new FrameLayout.LayoutParams(MATCH, MATCH));
        buildHome();
        buildDrawer();

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            int top = Math.max(bars.top, dp(40)); // never slide under the SetemyOS status bar
            content.setPadding(dp(22), top + dp(14), dp(22), bars.bottom + dp(8));
            View p = drawerRoot.findViewById(1001);
            if (p != null) {
                FrameLayout.LayoutParams dlp = (FrameLayout.LayoutParams) p.getLayoutParams();
                dlp.topMargin = top + dp(28);
                p.setLayoutParams(dlp);
            }
            return insets;
        });

        loadApps();
        updateClock();
        hideSystemStatusBar();
    }

    /**
     * SetemyOS paints its own status bar (apps/shell), so the platform one is hidden while
     * the home surface is in front. Must run after setContentView(): the decor view only
     * exists from then on.
     */
    private void hideSystemStatusBar() {
        try {
            WindowInsetsController ctl = getWindow().getDecorView().getWindowInsetsController();
            if (ctl != null) {
                ctl.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                ctl.hide(WindowInsets.Type.statusBars());
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(tick);
        handler.post(tick);
        if (drawerOpen) closeDrawer(false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    @Override
    public void onBackPressed() {
        if (sheet != null) {
            hideSheet();
            return;
        }
        if (drawerOpen) {
            closeDrawer(true);
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------------------ home

    private void buildHome() {
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        root.addView(content, new FrameLayout.LayoutParams(MATCH, MATCH));

        TextView overline = txt("SETEMY OS", 10f, 0x70FFFFFF, "sans-serif-medium");
        overline.setLetterSpacing(0.42f);
        content.addView(overline);

        clockView = txt("--:--", 76f, 0xFFFFFFFF, "sans-serif-thin");
        clockView.setFontFeatureSettings("tnum");
        clockView.setLetterSpacing(-0.03f);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(WRAP, WRAP);
        cp.topMargin = dp(2);
        content.addView(clockView, cp);

        dateView = txt("", 13f, 0xB3FFFFFF, "sans-serif");
        dateView.setLetterSpacing(0.06f);
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(WRAP, WRAP);
        dp2.topMargin = dp(2);
        content.addView(dateView, dp2);

        content.addView(space(26));

        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(18), 0, dp(18), 0);
        GradientDrawable pg = new GradientDrawable();
        pg.setCornerRadius(dp(26));
        pg.setColor(0x16FFFFFF);
        pg.setStroke(dp(1), 0x1FFFFFFF);
        pill.setBackground(pg);
        pill.addView(new SearchGlyph(this, 0xCCFFFFFF), new LinearLayout.LayoutParams(dp(18), dp(18)));
        TextView hint = txt("搜索应用、设置或联系人", 14f, 0x8AFFFFFF, "sans-serif");
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(WRAP, WRAP);
        hp.leftMargin = dp(12);
        pill.addView(hint, hp);
        pill.setOnClickListener(v -> openDrawer());
        content.addView(pill, new LinearLayout.LayoutParams(MATCH, dp(52)));

        content.addView(space(30));

        LinearLayout gridHost = new LinearLayout(this);
        gridHost.setOrientation(LinearLayout.VERTICAL);
        content.addView(gridHost);

        content.addView(space(0), new LinearLayout.LayoutParams(MATCH, 1, 1f));

        // page dots
        LinearLayout dots = new LinearLayout(this);
        dots.setGravity(Gravity.CENTER);
        for (int i = 0; i < 3; i++) {
            View dot = new View(this);
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            dg.setColor(i == 0 ? 0xFFFFFFFF : 0x40FFFFFF);
            dot.setBackground(dg);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(i == 0 ? 7 : 6), dp(i == 0 ? 7 : 6));
            dl.setMargins(dp(3), 0, dp(3), 0);
            dots.addView(dot, dl);
        }
        content.addView(dots);

        content.addView(space(16));

        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable dkg = new GradientDrawable();
        dkg.setCornerRadius(dp(30));
        dkg.setColor(0x14FFFFFF);
        dkg.setStroke(dp(1), 0x1CFFFFFF);
        dock.setBackground(dkg);
        content.addView(dock, new LinearLayout.LayoutParams(MATCH, dp(82)));

        content.addView(space(10));

        // gesture bar
        View bar = new View(this);
        GradientDrawable bgd = new GradientDrawable();
        bgd.setCornerRadius(dp(3));
        bgd.setColor(0x59FFFFFF);
        bar.setBackground(bgd);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(112), dp(4));
        blp.gravity = Gravity.CENTER_HORIZONTAL;
        content.addView(bar, blp);
        content.addView(space(6));

        View.OnLongClickListener sheetTrigger = v -> {
            showSheet();
            return true;
        };
        clockView.setOnLongClickListener(sheetTrigger);
        clockView.setLongClickable(true);

        // stash references the app loader will fill in
        pendingGrid = gridHost;
        pendingDock = dock;
    }

    private LinearLayout pendingGrid;
    private LinearLayout pendingDock;

    private void loadApps() {
        new Thread(() -> {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> found = pm.queryIntentActivities(i, 0);
            List<ResolveInfo> sorted = new ArrayList<>();
            for (ResolveInfo ri : found) {
                if (!ri.activityInfo.packageName.equals(getPackageName())) sorted.add(ri);
            }
            Collections.sort(sorted, Comparator.comparing(
                    ri -> ri.loadLabel(pm).toString().toLowerCase(Locale.getDefault())));
            handler.post(() -> {
                allApps.clear();
                allApps.addAll(sorted);
                populateHome();
                populateDrawer("");
            });
        }).start();
    }

    private void populateHome() {
        if (pendingGrid == null) return;
        pendingGrid.removeAllViews();
        pendingDock.removeAllViews();

        List<ResolveInfo> home = pick(new String[]{
                "settings", "camera", "chrome", "clock",
                "calculator", "calendar", "documents", "photos"
        }, 8);
        for (int i = 0; i < home.size(); i++) {
            if (i % 4 == 0) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                pendingGrid.addView(row);
            }
            LinearLayout row = (LinearLayout) pendingGrid.getChildAt(pendingGrid.getChildCount() - 1);
            View item = tile(home.get(i), false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            lp.topMargin = dp(14);
            row.addView(item, lp);
        }

        List<ResolveInfo> dock = pick(new String[]{"dialer", "messaging", "camera", "chrome"}, 4);
        for (ResolveInfo ri : dock) {
            pendingDock.addView(tile(ri, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
        }
    }

    /** Picks up to {@code count} apps by package/label keyword, then fills from the full list. */
    private List<ResolveInfo> pick(String[] keys, int count) {
        List<ResolveInfo> out = new ArrayList<>();
        for (String k : keys) {
            ResolveInfo ri = find(k);
            if (ri != null && !out.contains(ri)) out.add(ri);
        }
        for (ResolveInfo ri : allApps) {
            if (out.size() >= count) break;
            if (!out.contains(ri)) out.add(ri);
        }
        return out;
    }

    /** Matches by package keyword first, then by (localized) label, then falls back to any app. */
    private ResolveInfo find(String key) {
        String k = key.toLowerCase(Locale.ROOT);
        for (ResolveInfo ri : allApps) {
            if (ri.activityInfo.packageName.toLowerCase(Locale.ROOT).contains(k)) return ri;
        }
        String zh = ZH_ALIAS.get(key);
        for (ResolveInfo ri : allApps) {
            String label = ri.loadLabel(pm).toString().toLowerCase(Locale.ROOT);
            if (label.contains(k) || (zh != null && label.contains(zh))) return ri;
        }
        return null;
    }

    private static final java.util.Map<String, String> ZH_ALIAS = new java.util.HashMap<>();

    static {
        ZH_ALIAS.put("settings", "设置");
        ZH_ALIAS.put("camera", "相机");
        ZH_ALIAS.put("clock", "时钟");
        ZH_ALIAS.put("calculator", "计算器");
        ZH_ALIAS.put("calendar", "日历");
        ZH_ALIAS.put("documents", "文件");
        ZH_ALIAS.put("photos", "相册");
        ZH_ALIAS.put("dialer", "电话");
        ZH_ALIAS.put("messaging", "信息");
    }

    private View emptyTile() {
        return new View(this);
    }

    private View tile(ResolveInfo ri, boolean dock) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER_HORIZONTAL);

        IconView icon = new IconView(this);
        icon.bind(ri.loadIcon(pm), accentFor(ri), dock);
        int size = dock ? 52 : 56;
        v.addView(icon, new LinearLayout.LayoutParams(dp(size), dp(size)));

        if (!dock) {
            TextView label = txt(ri.loadLabel(pm).toString(), 11f, 0xCFFFFFFF, "sans-serif");
            label.setSingleLine(true);
            label.setGravity(Gravity.CENTER);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
            lp.topMargin = dp(6);
            lp.leftMargin = dp(2);
            lp.rightMargin = dp(2);
            v.addView(label, lp);
        }

        v.setClickable(true);
        v.setOnClickListener(x -> launchApp(ri));
        return v;
    }

    private int accentFor(ResolveInfo ri) {
        String key = ri.activityInfo.packageName + ri.loadLabel(pm);
        int h = Math.abs(key.hashCode());
        int[] palette = {ACCENT_VIOLET, ACCENT_TEAL, ACCENT_PINK, ACCENT_AMBER, ACCENT_BLUE};
        return palette[h % palette.length];
    }

    private void launchApp(ResolveInfo ri) {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        i.setComponent(new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "无法打开 " + ri.loadLabel(pm), Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------- drawer

    private void buildDrawer() {
        drawerRoot = new FrameLayout(this);
        drawerRoot.setVisibility(View.GONE);
        drawerRoot.setClickable(true);
        root.addView(drawerRoot, new FrameLayout.LayoutParams(MATCH, MATCH));

        View scrim = new View(this);
        scrim.setBackgroundColor(0xCC000000);
        scrim.setOnClickListener(v -> closeDrawer(true));
        drawerRoot.addView(scrim, new FrameLayout.LayoutParams(MATCH, MATCH));

        LinearLayout panel = new LinearLayout(this);
        panel.setId(1001);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(22), dp(10), dp(22), dp(10));
        GradientDrawable pg = new GradientDrawable();
        pg.setCornerRadii(new float[]{dp(30), dp(30), dp(30), dp(30), 0, 0, 0, 0});
        pg.setColor(0xF20A0A12);
        panel.setBackground(pg);

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(MATCH, MATCH);
        plp.topMargin = dp(60);
        drawerRoot.addView(panel, plp);

        View handle = new View(this);
        GradientDrawable hg = new GradientDrawable();
        hg.setCornerRadius(dp(2));
        hg.setColor(0x40FFFFFF);
        handle.setBackground(hg);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(36), dp(4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.topMargin = dp(8);
        panel.addView(handle, hlp);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hhp = new LinearLayout.LayoutParams(MATCH, WRAP);
        hhp.topMargin = dp(14);
        panel.addView(header, hhp);

        TextView title = txt("全部应用", 22f, 0xFFFFFFFF, "sans-serif");
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        header.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1f));

        TextView close = txt("关闭", 13f, 0x99FFFFFF, "sans-serif");
        close.setPadding(dp(14), dp(8), dp(14), dp(8));
        close.setOnClickListener(v -> closeDrawer(true));
        header.addView(close);

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable sg = new GradientDrawable();
        sg.setCornerRadius(dp(20));
        sg.setColor(0x14FFFFFF);
        sg.setStroke(dp(1), 0x1CFFFFFF);
        searchRow.setBackground(sg);
        LinearLayout.LayoutParams srp = new LinearLayout.LayoutParams(MATCH, dp(42));
        srp.topMargin = dp(12);
        panel.addView(searchRow, srp);

        searchRow.addView(new SearchGlyph(this, 0x88FFFFFF), new LinearLayout.LayoutParams(dp(15), dp(15)));

        searchBox = new EditText(this);
        searchBox.setBackground(null);
        searchBox.setHint("搜索");
        searchBox.setHintTextColor(0x66FFFFFF);
        searchBox.setTextColor(0xFFFFFFFF);
        searchBox.setTextSize(14f);
        searchBox.setSingleLine(true);
        searchBox.setPadding(dp(10), 0, 0, 0);
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(MATCH, MATCH);
        searchRow.addView(searchBox, sbp);
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                populateDrawer(s.toString().trim());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        LinearLayout.LayoutParams scp = new LinearLayout.LayoutParams(MATCH, 0, 1f);
        scp.topMargin = dp(8);
        panel.addView(scroll, scp);

        drawerGridHost = new LinearLayout(this);
        drawerGridHost.setOrientation(LinearLayout.VERTICAL);
        drawerGridHost.setPadding(0, dp(6), 0, dp(20));
        scroll.addView(drawerGridHost, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    private void populateDrawer(String query) {
        if (drawerGridHost == null) return;
        drawerGridHost.removeAllViews();
        List<ResolveInfo> shown = new ArrayList<>();
        for (ResolveInfo ri : allApps) {
            String label = ri.loadLabel(pm).toString();
            if (query.isEmpty() || label.toLowerCase(Locale.getDefault()).contains(query.toLowerCase(Locale.getDefault()))) {
                shown.add(ri);
            }
        }
        LinearLayout row = null;
        for (int i = 0; i < shown.size(); i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH, WRAP);
                rlp.topMargin = dp(16);
                drawerGridHost.addView(row, rlp);
            }
            View item = tile(shown.get(i), false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            row.addView(item, lp);
        }
        if (shown.isEmpty()) {
            TextView empty = txt("没有匹配的应用", 14f, 0x77FFFFFF, "sans-serif");
            empty.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(MATCH, WRAP);
            elp.topMargin = dp(60);
            drawerGridHost.addView(empty, elp);
        }
    }

    private void openDrawer() {
        if (drawerOpen) return;
        drawerOpen = true;
        drawerRoot.setVisibility(View.VISIBLE);
        drawerRoot.setAlpha(0f);
        drawerRoot.animate().alpha(1f).setDuration(180).start();
        LinearLayout panel = drawerRoot.findViewById(1001);
        panel.setTranslationY(Ui.dp(this, 60));
        panel.animate().translationY(0f).setDuration(220).start();
        searchBox.setText("");
        populateDrawer("");
    }

    private void closeDrawer(boolean animate) {
        if (!drawerOpen) return;
        drawerOpen = false;
        if (!animate) {
            drawerRoot.setVisibility(View.GONE);
            return;
        }
        drawerRoot.animate().alpha(0f).setDuration(140).withEndAction(() -> {
            drawerRoot.setVisibility(View.GONE);
            drawerRoot.setAlpha(1f);
        }).start();
    }

    // ----------------------------------------------------------------- sheet

    private void showSheet() {
        if (sheet != null) return;
        FrameLayout overlay = new FrameLayout(this);
        overlay.setClickable(true);
        overlay.setOnClickListener(v -> hideSheet());
        root.addView(overlay, new FrameLayout.LayoutParams(MATCH, MATCH));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(8), dp(18), dp(26));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadii(new float[]{dp(28), dp(28), dp(28), dp(28), 0, 0, 0, 0});
        bg.setColor(0xFF101018);
        panel.setBackground(bg);
        panel.setOnClickListener(v -> {
        });
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(MATCH, WRAP);
        plp.gravity = Gravity.BOTTOM;
        overlay.addView(panel, plp);

        View handle = new View(this);
        GradientDrawable hg = new GradientDrawable();
        hg.setCornerRadius(dp(2));
        hg.setColor(0x40FFFFFF);
        handle.setBackground(hg);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(36), dp(4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.topMargin = dp(6);
        hlp.bottomMargin = dp(16);
        panel.addView(handle, hlp);

        panel.addView(sheetRow("壁纸与主题", "更换桌面风格与强调色", 0xFF7B5CFF, v -> {
            hideSheet();
            Toast.makeText(this, "壁纸引擎在 SetemyOS 1.0 中为静态极光", Toast.LENGTH_SHORT).show();
        }));
        panel.addView(sheetRow("系统设置", "SetemyOS 设置中心", 0xFF23D3C0, v -> {
            hideSheet();
            openSettings();
        }));
        panel.addView(sheetRow("关于 SetemyOS", "版本 1.0 · Aurora", 0xFFFF5C8A, v -> {
            hideSheet();
            Toast.makeText(this, "SetemyOS 1.0 (Aurora) · 基于 Android 17", Toast.LENGTH_LONG).show();
        }));

        sheet = panel;
        overlay.setAlpha(0f);
        overlay.animate().alpha(1f).setDuration(160).start();
        panel.setTranslationY(Ui.dp(this, 220));
        panel.animate().translationY(0).setDuration(240).start();
    }

    private View sheetRow(String title, String sub, int accent, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(14), 0, dp(14));
        row.setOnClickListener(click);

        View dot = new View(this);
        GradientDrawable dg = new GradientDrawable();
        dg.setShape(GradientDrawable.OVAL);
        dg.setColor(accent);
        dot.setBackground(dg);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dlp.rightMargin = dp(14);
        row.addView(dot, dlp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(txt(title, 15f, 0xFFFFFFFF, "sans-serif"));
        TextView s = txt(sub, 12f, 0x70FFFFFF, "sans-serif");
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(WRAP, WRAP);
        sp.topMargin = dp(2);
        texts.addView(s, sp);
        row.addView(texts, new LinearLayout.LayoutParams(0, WRAP, 1f));
        return row;
    }

    private void hideSheet() {
        if (sheet == null) return;
        ViewGroup parent = (ViewGroup) sheet.getParent();
        if (parent != null) root.removeView(parent);
        sheet = null;
    }

    private void openSettings() {
        Intent i = new Intent();
        i.setComponent(new ComponentName("com.setemy.os.settings", "com.setemy.os.settings.SettingsActivity"));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {
            }
        }
    }

    // ----------------------------------------------------------------- utils

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (!drawerOpen && sheet == null) {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                touchStartY = ev.getY();
            } else if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
                if (touchStartY - ev.getY() > dp(110)) {
                    openDrawer();
                    return true;
                }
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private void updateClock() {
        Calendar now = Calendar.getInstance();
        if (clockView != null) clockView.setText(timeFmt.format(now.getTime()));
        if (dateView != null) dateView.setText(dateFmt.format(now.getTime()));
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

    private View space(int v) {
        View s = new View(this);
        s.setLayoutParams(new LinearLayout.LayoutParams(1, dp(v)));
        return s;
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    // ------------------------------------------------------------ mini views

    static class SearchGlyph extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        SearchGlyph(android.content.Context c, int color) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.dp(c, 1.8f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(color);
        }

        @Override
        protected void onDraw(Canvas c) {
            float r = Math.min(getWidth(), getHeight()) * 0.34f;
            float cx = getWidth() * 0.44f, cy = getHeight() * 0.44f;
            c.drawCircle(cx, cy, r, p);
            c.drawLine(cx + r * 0.72f, cy + r * 0.72f, getWidth() * 0.90f, getHeight() * 0.90f, p);
        }
    }

    static class AuroraMark extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float t;

        AuroraMark(android.content.Context c) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.dp(c, 1.2f));
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            p.setColor(0x26FFFFFF);
            c.drawCircle(cx, cy, Math.min(w, h) * 0.46f, p);
            p.setColor(0x12FFFFFF);
            c.drawCircle(cx, cy, Math.min(w, h) * 0.34f, p);
            p.setColor(0x33FFFFFF);
            c.drawLine(cx - w * 0.10f, cy, cx + w * 0.10f, cy, p);
            c.drawLine(cx, cy - h * 0.10f, cx, cy + h * 0.10f, p);
        }
    }
}
