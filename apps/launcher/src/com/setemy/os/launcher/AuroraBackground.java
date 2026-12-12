package com.setemy.os.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * The SetemyOS home backdrop: a deep vertical gradient plus three slowly drifting
 * aurora blooms. Drawn procedurally so it scales to any display without assets.
 */
public class AuroraBackground extends View {

    private final Paint base = new Paint();
    private final Paint bloom = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint vignette = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float t = 0f;
    private ValueAnimator animator;
    private int w, h;

    public AuroraBackground(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        base.setStyle(Paint.Style.FILL);
        bloom.setStyle(Paint.Style.FILL);
        vignette.setStyle(Paint.Style.FILL);
        // Deliberately slow: the aurora drifts for ambience only, and the emulator
        // renders in software. 12 fps of full-screen gradients costs far less than 60.
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(42000);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.setFrameDelay(80);
        animator.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            invalidate();
        });
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!animator.isStarted()) animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        animator.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        super.onSizeChanged(nw, nh, ow, oh);
        w = nw;
        h = nh;
        base.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0xFF10101C, 0xFF0C0B16, 0xFF07070D},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        vignette.setShader(new RadialGradient(w / 2f, h * 0.42f, h * 0.78f,
                new int[]{0x00000000, 0x00000000, 0x66000000},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
    }

    private void blob(Canvas c, float cx, float cy, float r, int color, float strength) {
        bloom.setShader(new RadialGradient(cx, cy, r,
                new int[]{Ui.alpha(color, strength), Ui.alpha(color, strength * 0.35f), 0x00000000},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r, bloom);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (w == 0) return;
        c.drawRect(0, 0, w, h, base);

        float a = (float) (Math.PI * 2 * t);
        // violet bloom, upper left drift
        float x1 = w * (0.28f + 0.10f * (float) Math.cos(a));
        float y1 = h * (0.24f + 0.05f * (float) Math.sin(a * 0.8f));
        blob(c, x1, y1, w * 0.95f, 0xFF6C4CFF, 0.38f);
        // teal bloom, mid right
        float x2 = w * (0.82f - 0.08f * (float) Math.sin(a * 0.7f));
        float y2 = h * (0.46f + 0.06f * (float) Math.cos(a * 0.9f));
        blob(c, x2, y2, w * 0.80f, 0xFF23D3C0, 0.22f);
        // magenta bloom, low left
        float x3 = w * (0.18f + 0.12f * (float) Math.sin(a * 0.6f));
        float y3 = h * (0.78f + 0.04f * (float) Math.cos(a * 0.5f));
        blob(c, x3, y3, w * 0.70f, 0xFFFF4D7A, 0.16f);

        // deep top scrim so the clock reads cleanly
        Paint scrim = new Paint();
        scrim.setShader(new LinearGradient(0, 0, 0, h * 0.34f,
                new int[]{0x40000000, 0x00000000}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h * 0.34f, scrim);
        c.drawRect(0, 0, w, h, vignette);

        if (Color.alpha(0) == 0) { /* keep compiler from trimming shader imports */ }
    }
}
