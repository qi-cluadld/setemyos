package com.setemy.os.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

/** A rounded-square app tile used by the home grid and the dock. */
public class IconView extends View {

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path clip = new Path();
    private final RectF r = new RectF();
    private Bitmap bitmap;
    private int accent;
    private boolean dock;
    private float radiusDp = 18f;
    private float insetDp = 13f;

    public IconView(Context c) {
        super(c);
        accent = 0xFFFFFFFF;
        bg.setStyle(Paint.Style.FILL);
    }

    public void bind(Drawable d, int accentColor, boolean dockStyle) {
        accent = accentColor;
        dock = dockStyle;
        bitmap = toBitmap(d, 256);
        invalidate();
    }

    public void bindLetter(String text, int accentColor, boolean dockStyle) {
        accent = accentColor;
        dock = dockStyle;
        bitmap = null;
        invalidate();
    }

    private static Bitmap toBitmap(Drawable d, int size) {
        if (d == null) return null;
        try {
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas bc = new Canvas(b);
            d.setBounds(0, 0, size, size);
            d.draw(bc);
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float radius = Ui.dp(getContext(), radiusDp);
        r.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(r, radius, radius, Path.Direction.CW);
        c.save();
        c.clipPath(clip);

        int top = Ui.alpha(accent, dock ? 0.20f : 0.14f);
        int bottom = Ui.alpha(accent, dock ? 0.06f : 0.04f);
        bg.setShader(new android.graphics.LinearGradient(0, 0, 0, h, top, bottom,
                android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(r, bg);
        bg.setShader(null);
        c.restore();

        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Ui.dp(getContext(), 0.8f));
        stroke.setColor(Ui.alpha(0xFFFFFFFF, 0.16f));
        c.drawRoundRect(r.left + stroke.getStrokeWidth() / 2, r.top + stroke.getStrokeWidth() / 2,
                r.right - stroke.getStrokeWidth() / 2, r.bottom - stroke.getStrokeWidth() / 2,
                radius, radius, stroke);

        if (bitmap != null && !bitmap.isRecycled()) {
            float pad = Ui.dp(getContext(), insetDp);
            c.drawBitmap(bitmap, null, new RectF(pad, pad, w - pad, h - pad), fg);
        }
    }
}
