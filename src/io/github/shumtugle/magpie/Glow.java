package io.github.shumtugle.magpie;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * The ground the screens stand on: a dark plate lit from above, as by a lamp
 * at its upper left, with a fainter answer of another tone from the lower
 * right. Each screen brings its own tone; the plate stays the same.
 */
final class Glow extends Drawable {

    private final int ground;
    private final int tint;
    private final int answer;
    private final float corner;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path edge = new Path();

    Glow(int ground, int tint, int answer, float corner) {
        this.ground = ground;
        this.tint = tint;
        this.answer = answer;
        this.corner = corner;
    }

    /** A colour at a share of its own strength. */
    private static int faint(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        float w = b.width();
        float h = b.height();
        edge.reset();
        edge.addRoundRect(new RectF(b), corner, corner, Path.Direction.CW);
        c.save();
        c.clipPath(edge);
        c.drawColor(ground);
        boolean dark = (Color.red(ground) + Color.green(ground) + Color.blue(ground)) < 3 * 128;
        int strong = dark ? 0x5C : 0x30;
        paint.setShader(new RadialGradient(b.left + w * 0.28f, b.top + h * 0.06f, Math.max(w, h) * 0.72f,
            new int[] {faint(tint, strong), faint(tint, strong / 3), faint(tint, 0)},
            new float[] {0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(b, paint);
        paint.setShader(new RadialGradient(b.left + w * 0.92f, b.top + h * 0.96f, Math.max(w, h) * 0.55f,
            new int[] {faint(answer, strong / 2), faint(answer, 0)}, null, Shader.TileMode.CLAMP));
        c.drawRect(b, paint);
        paint.setShader(null);
        c.restore();
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
