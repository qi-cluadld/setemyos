package com.setemy.os.shell;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small control surface used to grant and verify the overlay permissions. */
public class MainActivity extends Activity {

    private LinearLayout status;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(60), dp(24), dp(24));
        root.setBackgroundColor(0xFF07070D);

        TextView title = new TextView(this);
        title.setText("SetemyOS 系统界面");
        title.setTextSize(26);
        title.setTextColor(0xFFFFFFFF);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("状态栏与通知中心以悬浮窗形式运行");
        sub.setTextSize(13);
        sub.setTextColor(0x80FFFFFF);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(6);
        root.addView(sub, sp);

        status = new LinearLayout(this);
        status.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stp.topMargin = dp(28);
        root.addView(status, stp);

        root.addView(button("授予悬浮窗权限", v -> startActivity(
                new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())))),
                btnLp());
        root.addView(button("授予通知使用权", v -> startActivity(
                new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))), btnLp());
        root.addView(button("启动系统界面", v -> {
            startForegroundService(new Intent(this, ShellService.class));
            refresh();
        }), btnLp());

        setContentView(root);
        if (Settings.canDrawOverlays(this)) {
            startForegroundService(new Intent(this, ShellService.class));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        status.removeAllViews();
        status.addView(row("悬浮窗", Settings.canDrawOverlays(this)));
        status.addView(row("通知使用权", notifAllowed()));
        status.addView(row("SetemyOS 1.0", true));
    }

    private boolean notifAllowed() {
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return enabled != null && enabled.contains(getPackageName());
    }

    private TextView row(String label, boolean ok) {
        TextView t = new TextView(this);
        t.setText((ok ? "● " : "○ ") + label + (ok ? "  已就绪" : "  未授权"));
        t.setTextSize(14);
        t.setTextColor(ok ? 0xFF23D3C0 : 0x99FF5C8A);
        t.setPadding(0, dp(6), 0, dp(6));
        return t;
    }

    private TextView button(String text, android.view.View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(15);
        t.setTextColor(0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(14), 0, dp(14));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(dp(16));
        g.setColor(0x1FFFFFFF);
        t.setBackground(g);
        t.setOnClickListener(l);
        return t;
    }

    private LinearLayout.LayoutParams btnLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        return lp;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
