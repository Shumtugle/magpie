package io.github.shumtugle.magpie;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;

/**
 * A way through a whole piece: an engraved scale down the right edge of the
 * text, one tick for every block, the first at the top and the last at the
 * bottom, as on a cartographer's rule.
 *
 * A thin thread stands at the edge with the needle where the eye is in the
 * piece.
 * The needle is taken hold of where it stands, so the edge of the page still
 * turns it. Taken hold of, the scale runs out of the needle to both ends, over a dark
 * strip that rises from the edge. It is laid out once, where it was taken
 * hold of, and magnified there as under a loupe: near the finger the ticks
 * are long and apart, a small movement is a page; toward the ends they grow
 * short and crowd, so the same movement passes tens and then hundreds. The
 * spacing is logarithmic, as the scales of a slide rule crowd toward their
 * end, and fitted to the screen, so the ends are always at the ends; a piece
 * short enough to stand at full spacing is spread evenly. To go finely
 * somewhere far off, the finger lets go there and takes the needle again.
 *
 * Headings are long ticks; the one before and the one after the section in
 * hand are named at theirs, on light tabs. The needle has weight: it follows the finger a
 * moment behind, and the ticks it passes lengthen as it goes by. A plate by
 * it, lighter than the ground so it stands out from it, names the block: its number, its section, its first words, and each new
 * block comes into the plate from the side the finger moves to. Every block
 * passed ticks under the finger, every heading knocks; let go, the text
 * stands where the needle is.
 */
final class Scale extends View {

    /** What the scale is laid along: blocks, told by number. */
    interface Track {
        int count();

        /** The heading a block stands under, or empty when the piece has none. */
        String section(int i);

        /** The first words of a page, or empty for a page that is a picture. */
        String words(int i);

        /** The page shown now. */
        int current();

        /** A mark somewhere along the piece, or -1 for none. */
        int voice();

        /** The piece stands at a block, at once. */
        void bring(int i);

        /** The finger let go: the page is the one to stay at. */
        void landed(int i);
    }

    private static final float NEAR = 24f;
    private static final float TICK = 15f;
    private static final float CHAPTER = 26f;
    private static final float NEEDLE = 17f;
    private static final float ZONE = 52f;
    /** How far above or below the needle a finger still takes hold of it. */
    private static final float GRIP = 40f;
    private static final float THREAD = 28f;
    private static final float SHADE = 250f;


    private Track track;
    private boolean[] opens = new boolean[0];
    private boolean sectioned;
    private int count;
    private float limitTop;
    private float limitBottom;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint number = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shape = new RectF();
    private final Path path = new Path();

    private float needleShown;
    private boolean pulling;
    private final Runnable pull = new Runnable() {
        @Override
        public void run() {
            float gap = needleY - needleShown;
            needleShown += gap * 0.32f;
            if (Math.abs(gap) < 0.5f && !held) {
                needleShown = needleY;
                pulling = false;
                invalidate();
                return;
            }
            invalidate();
            postOnAnimation(this);
        }
    };
    private int leaving = -1;
    private float turnSide = 1f;
    private float turned = 1f;
    private ValueAnimator turning;

    /** How much the thread shows, and how much the scale. */
    private float shown;
    private float risen;
    private ValueAnimator showing;
    private ValueAnimator rising;

    private boolean held;
    private int grab;
    private float grabY;
    private float needleY;
    private float pos;
    private int told = -1;
    private long toldAt;
    private final Half up = new Half();
    private final Half down = new Half();

    /**
     * One half of the scale: pages away from where it was taken hold of, set
     * out over a distance of the screen. Near spacing is the finger's page;
     * if every page can have it and more, the pages are spread evenly,
     * otherwise the spacing falls away on a logarithm whose one free number
     * is found so the last page lands on the end.
     */
    private static final class Half {
        boolean even;
        float step;
        float span;
        float fine;

        void fit(int rows, float distance, float near) {
            if (rows <= 0 || distance <= 0f) {
                even = true;
                step = near;
                return;
            }
            if (near * rows <= distance) {
                even = true;
                step = distance / rows;
                return;
            }
            even = false;
            // fine * ln(1 + rows / fine) grows with fine toward rows; it is found by halving.
            float want = distance / near;
            double lo = 1e-4;
            double hi = 1e7;
            for (int k = 0; k < 60; k++) {
                double mid = (lo + hi) / 2.0;
                double got = mid * Math.log(1.0 + rows / mid);
                if (got < want) {
                    lo = mid;
                } else {
                    hi = mid;
                }
            }
            fine = (float) ((lo + hi) / 2.0);
            span = near * fine;
        }

        float at(float rows) {
            return even ? rows * step : span * (float) Math.log(1.0 + rows / fine);
        }

        float rows(float distance) {
            return even ? distance / step : fine * (float) (Math.exp(distance / span) - 1.0);
        }
    }

    Scale(Context c) {
        super(c);
        small.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        small.setTextSize(sp(13));
        title.setTypeface(Typeface.create(Typeface.SERIF, Typeface.ITALIC));
        title.setTextSize(sp(17));
        number.setTypeface(Typeface.create(Typeface.SERIF, Typeface.NORMAL));
        number.setTextSize(sp(22));
        number.setTextAlign(Paint.Align.CENTER);
        label.setTypeface(Typeface.create(Typeface.SERIF, Typeface.NORMAL));
        label.setTextSize(sp(15));
        label.setTextAlign(Paint.Align.CENTER);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private float sp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics());
    }

    private float px(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    void setTrack(Track t) {
        track = t;
        invalidate();
    }

    /** The part of the height the scale may use, clear of the bars above and below. */
    void setLimits(float top, float bottom) {
        limitTop = top;
        limitBottom = bottom;
        invalidate();
    }

    /** The thread comes with the bars and goes with them. */
    void show(boolean on) {
        if (showing != null) {
            showing.cancel();
        }
        showing = ValueAnimator.ofFloat(shown, on ? 1f : 0f);
        showing.setDuration(on ? 220 : 160);
        showing.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                shown = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        showing.start();
    }

    private void riseTo(float to, long over) {
        if (rising != null) {
            rising.cancel();
        }
        rising = ValueAnimator.ofFloat(risen, to);
        rising.setDuration(over);
        rising.setInterpolator(to > risen ? new PathInterpolator(0.05f, 0.7f, 0.1f, 1f) : new DecelerateInterpolator());
        rising.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                risen = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        rising.start();
    }

    /** Chapters are read afresh at every hold, as the pages move when the letters change size. */
    private void readSections() {
        count = track.count();
        opens = new boolean[count];
        int n = 0;
        String before = null;
        for (int i = 0; i < count; i++) {
            String s = track.section(i);
            opens[i] = s.length() > 0 && (i == 0 || !s.equals(before));
            before = s;
            if (opens[i]) {
                n++;
            }
        }
        // Chapters a page long or shorter are no chapters on the scale: a long tick at every page says nothing.
        if (n * 2 > count) {
            java.util.Arrays.fill(opens, false);
            sectioned = false;
        } else {
            sectioned = n > 0;
        }
    }

    private int last() {
        return count - 1;
    }

    private float top() {
        return limitTop > 0 ? limitTop : px(24);
    }

    private float bottom() {
        return limitBottom > 0 ? limitBottom : getHeight() - px(24);
    }

    private float yOf(float i) {
        return i < grab ? grabY - up.at(grab - i) : grabY + down.at(i - grab);
    }

    private float pageAt(float y) {
        float r = y < grabY ? grab - up.rows(grabY - y) : grab + down.rows(y - grabY);
        return Math.max(0f, Math.min(last(), r));
    }

    /** The piece stands at the block the needle points at. */
    private void follow() {
        int i = Math.round(pos);
        if (i != told) {
            track.bring(i);
            long now = System.currentTimeMillis();
            if (now - toldAt > 24L) {
                performHapticFeedback(opens.length > i && opens[i] ? HapticFeedbackConstants.KEYBOARD_TAP
                        : HapticFeedbackConstants.CLOCK_TICK);
                toldAt = now;
            }
            if (told >= 0 && held) {
                turnPlate(told, i > told ? 1f : -1f);
            }
            told = i;
        }
    }

    private void turnPlate(int from, float side) {
        leaving = from;
        turnSide = side;
        if (turning != null) {
            turning.cancel();
        }
        turned = 0f;
        turning = ValueAnimator.ofFloat(0f, 1f);
        turning.setDuration(170L);
        turning.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                turned = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        turning.start();
    }

    private void pullNeedle() {
        if (!pulling) {
            pulling = true;
            postOnAnimation(pull);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (track == null) {
            return false;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (shown < 0.5f || track.count() < 2) {
                    return false;
                }
                // Only the needle is taken hold of: the rest of the edge still turns and swipes the page.
                float at = top() + (bottom() - top()) * track.current() / (float) (track.count() - 1);
                boolean inZone = e.getX() >= getWidth() - px(ZONE);
                if (!inZone || Math.abs(e.getY() - at) > px(GRIP)) {
                    return false;
                }
                readSections();
                held = true;
                grabY = Math.max(top(), Math.min(bottom(), e.getY()));
                grab = Math.max(0, Math.min(last(), track.current()));
                up.fit(grab, grabY - top(), px(NEAR));
                down.fit(last() - grab, bottom() - grabY, px(NEAR));
                needleY = grabY;
                needleShown = grabY;
                pos = grab;
                told = -1;
                follow();
                leaving = -1;
                turned = 1f;
                pullNeedle();
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                riseTo(1f, 300);
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                Trace.note("scale: held at " + (grab + 1) + " of " + count);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!held) {
                    return false;
                }
                needleY = Math.max(top(), Math.min(bottom(), e.getY()));
                pos = pageAt(needleY);
                follow();
                pullNeedle();
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (!held) {
                    return false;
                }
                held = false;
                pos = Math.round(pos);
                follow();
                track.landed(Math.round(pos));
                riseTo(0f, 220);
                Trace.note("scale: let go at " + (Math.round(pos) + 1));
                return true;
            }
            default:
                return true;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(pull);
        pulling = false;
        for (ValueAnimator a : new ValueAnimator[] {turning, showing, rising}) {
            if (a != null) {
                a.cancel();
            }
        }
        super.onDetachedFromWindow();
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void onDraw(Canvas canvas) {
        if (track == null || track.count() < 2) {
            return;
        }
        if (risen > 0.01f) {
            scale(canvas);
        }
        if (shown > 0.01f && risen < 0.99f) {
            rider(canvas, shown * (1f - risen));
        }
    }

    private float threadX() {
        return getWidth() - px(THREAD);
    }

    private static int alpha(int color, float a) {
        return (Math.round(((color >>> 24) & 255) * Math.max(0f, Math.min(1f, a))) << 24) | (color & 0x00FFFFFF);
    }

    /** While the bars are up: a faint thread, the needle where the eye is, the voice's mark. */
    private void rider(Canvas canvas, float a) {
        int n = track.count();
        float x = threadX();
        float t = top();
        float b = bottom();
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(alpha(Tone.of(Tone.OUTLINE), 0.45f * a));
        paint.setStrokeWidth(Math.max(1f, px(1.2f)));
        canvas.drawLine(x, t, x, b, paint);
        int v = track.voice();
        if (v >= 0) {
            voiceMark(canvas, x, t + (b - t) * v / (float) (n - 1), a);
        }
        float y = t + (b - t) * track.current() / (float) (n - 1);
        needle(canvas, x, y, px(NEEDLE) * 0.7f, a);
    }

    private void scale(Canvas canvas) {
        float a = risen;
        float w = getWidth();
        float h = getHeight();
        float x = threadX();

        // A dark strip rises from the edge in place of a panel: the page stays seen.
        paint.setShader(new LinearGradient(w, 0f, w - px(SHADE), 0f, alpha(Tone.of(Tone.SURFACE_LOWEST), 0.93f * a),
                alpha(Tone.of(Tone.SURFACE_LOWEST), 0f), Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRect(w - px(SHADE), 0f, w, h, paint);
        paint.setShader(null);

        float spread = 0.3f + 0.7f * a;
        float first = grabY + (yOf(0) - grabY) * spread;
        float end = grabY + (yOf(last()) - grabY) * spread;
        paint.setColor(alpha(Tone.of(Tone.OUTLINE), 0.6f * a));
        paint.setStrokeWidth(Math.max(1f, px(1.3f)));
        canvas.drawLine(x, first, x, end, paint);
        cap(canvas, x, first, a);
        cap(canvas, x, end, a);

        int here = Math.round(pos);
        int start = -1;
        int next = -1;
        float lastY = Float.NaN;
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i <= last(); i++) {
            boolean chapter = sectioned && opens[i];
            if (chapter) {
                if (i <= here) {
                    start = i;
                } else if (next < 0) {
                    next = i;
                }
            }
            float y = grabY + (yOf(i) - grabY) * spread;
            float room = Math.min(i > 0 ? Math.abs(yOf(i) - yOf(i - 1)) : Float.MAX_VALUE,
                    i < last() ? Math.abs(yOf(i + 1) - yOf(i)) : Float.MAX_VALUE) * spread;
            if (room == Float.MAX_VALUE) {
                room = px(NEAR);
            }
            // Ticks too close to be told apart are left out, chapters never.
            if (!chapter && !Float.isNaN(lastY) && y - lastY < px(1.6f)) {
                continue;
            }
            float len = chapter ? px(CHAPTER) : Math.max(px(3f), Math.min(px(TICK), room * 0.8f));
            float near = (y - needleShown) / px(70f);
            len *= 1f + 0.6f * (float) Math.exp(-near * near);
            if (Math.abs(y - needleShown) < px(NEEDLE) * 0.9f) {
                lastY = y;
                continue;
            }
            paint.setStrokeWidth(chapter ? px(2.2f) : Math.max(1f, Math.min(px(1.6f), room * 0.35f)));
            paint.setColor(alpha(chapter ? Tone.of(Tone.PRIMARY) : Tone.of(Tone.OUTLINE), (chapter ? 1f : 0.85f) * a));
            canvas.drawLine(x - len, y, x, y, paint);
            lastY = y;
        }
        paint.setStrokeCap(Paint.Cap.BUTT);

        int v = track.voice();
        if (v >= 0) {
            voiceMark(canvas, x, grabY + (yOf(v) - grabY) * spread, a);
        }

        if (sectioned) {
            int previous = -1;
            for (int j = (start < 0 ? -1 : start - 1); j >= 0; j--) {
                if (opens[j]) {
                    previous = j;
                    break;
                }
            }
            if (previous >= 0) {
                chapterLabel(canvas, previous, grabY + (yOf(previous) - grabY) * spread, x, a);
            }
            if (next >= 0) {
                chapterLabel(canvas, next, grabY + (yOf(next) - grabY) * spread, x, a);
            }
        }

        needle(canvas, x, needleShown, px(NEEDLE) * (0.7f + 0.3f * a), a);
        plate(canvas, here, x - px(NEEDLE) * 2.2f - px(10), a);
    }

    /** An end of the scale: a short crossbar, where the piece begins or ends. */
    private void cap(Canvas canvas, float x, float y, float a) {
        paint.setColor(alpha(Tone.of(Tone.OUTLINE), a));
        paint.setStrokeWidth(px(2f));
        canvas.drawLine(x - px(7), y, x + px(7), y, paint);
    }

    /** The voice's mark: a small brass wedge on the outer side of the thread, pointing at its page. */
    private void voiceMark(Canvas canvas, float x, float y, float a) {
        float s = px(6);
        path.reset();
        path.moveTo(x + px(3), y);
        path.lineTo(x + px(3) + s * 1.6f, y - s);
        path.lineTo(x + px(3) + s * 1.6f, y + s);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(alpha(Tone.of(Tone.PRIMARY), a));
        canvas.drawPath(path, paint);
    }

    /**
     * The needle: a compass needle lying across the thread, its red half
     * pointing in at the page, its pale half out, a brass pivot between.
     */
    private void needle(Canvas canvas, float x, float y, float r, float a) {
        float half = r * 0.42f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(alpha(0xFF000000, 0.35f * a));
        path.reset();
        path.moveTo(x - r * 1.9f, y + px(2));
        path.lineTo(x, y - half + px(2));
        path.lineTo(x + r * 1.2f, y + px(2));
        path.lineTo(x, y + half + px(2));
        path.close();
        canvas.drawPath(path, paint);
        path.reset();
        path.moveTo(x - r * 1.9f, y);
        path.lineTo(x, y - half);
        path.lineTo(x, y + half);
        path.close();
        paint.setColor(alpha(Tone.of(Tone.TERTIARY), a));
        canvas.drawPath(path, paint);
        path.reset();
        path.moveTo(x + r * 1.2f, y);
        path.lineTo(x, y - half);
        path.lineTo(x, y + half);
        path.close();
        paint.setColor(alpha(Tone.of(Tone.ON_SURFACE), a));
        canvas.drawPath(path, paint);
        paint.setColor(alpha(Tone.of(Tone.OUTLINE), a));
        canvas.drawCircle(x, y, r * 0.28f, paint);
        paint.setColor(alpha(Tone.of(Tone.SURFACE_LOWEST), a));
        canvas.drawCircle(x, y, r * 0.11f, paint);
    }

    /** The name of the chapter a long tick opens, on a brass-edged tab beside the scale. */
    private void chapterLabel(Canvas canvas, int i, float y, float x, float a) {
        if (Math.abs(y - needleShown) < px(62f) || y < top() - px(4f) || y > bottom() + px(4f)) {
            return;
        }
        String name = TextUtils.ellipsize(track.section(i), label, px(170f), TextUtils.TruncateAt.END).toString();
        float tall = px(34f);
        float wide = Math.max(tall, label.measureText(name) + px(22f));
        float right = x - px(CHAPTER) - px(10f);
        shape.set(right - wide, y - tall / 2f, right, y + tall / 2f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(alpha(0xFF000000, 0.22f * a));
        shape.offset(0f, px(2f));
        canvas.drawRoundRect(shape, tall / 2f, tall / 2f, paint);
        shape.offset(0f, -px(2f));
        paint.setColor(alpha(Tone.of(Tone.SURFACE_HIGHEST), a));
        canvas.drawRoundRect(shape, tall / 2f, tall / 2f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(px(1f));
        paint.setColor(alpha(Tone.of(Tone.OUTLINE), 0.8f * a));
        canvas.drawRoundRect(shape, tall / 2f, tall / 2f, paint);
        paint.setStyle(Paint.Style.FILL);
        label.setColor(alpha(Tone.of(Tone.ON_SURFACE), a));
        Paint.FontMetrics m = label.getFontMetrics();
        canvas.drawText(name, shape.centerX(), y - (m.ascent + m.descent) / 2f, label);
    }

    /**
     * By the needle, the page it points at: its number in a brass ring, its
     * chapter, its first words. A new page comes in from the side the finger
     * moves to while the one before leaves by the other.
     */
    private void plate(Canvas canvas, int i, float right, float a) {
        float tall = px(98f);
        float left = px(14f);
        float top = needleShown - tall / 2f;
        top = Math.max(top() - px(30f), Math.min(bottom() + px(30f) - tall, top));
        float corner = px(24f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(alpha(0xFF000000, 0.35f * a));
        shape.set(left + px(1f), top + px(5f), right + px(1f), top + tall + px(5f));
        canvas.drawRoundRect(shape, corner, corner, paint);
        shape.set(left, top, right, top + tall);
        paint.setColor(alpha(Tone.of(Tone.SURFACE_HIGHEST), a));
        canvas.drawRoundRect(shape, corner, corner, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(px(1.2f));
        paint.setColor(alpha(Tone.of(Tone.OUTLINE), 0.8f * a));
        canvas.drawRoundRect(shape, corner, corner, paint);
        paint.setStyle(Paint.Style.FILL);

        canvas.save();
        path.reset();
        path.addRoundRect(shape, corner, corner, Path.Direction.CW);
        canvas.clipPath(path);
        float travel = tall * 0.55f;
        if (leaving >= 0 && turned < 1f) {
            leaf(canvas, leaving, left, top - turnSide * turned * travel, right, tall, a * (1f - turned));
            leaf(canvas, i, left, top + turnSide * (1f - turned) * travel, right, tall, a * turned);
        } else {
            leaf(canvas, i, left, top, right, tall, a);
        }
        canvas.restore();
    }

    private void leaf(Canvas canvas, int i, float left, float top, float right, float tall, float a) {
        float pad = px(12f);
        float side = tall - 2f * pad;
        float cx = left + pad + side / 2f;
        float cy = top + tall / 2f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(px(1.5f));
        paint.setColor(alpha(Tone.of(Tone.OUTLINE), a));
        canvas.drawCircle(cx, cy, side / 2f, paint);
        paint.setStyle(Paint.Style.FILL);
        number.setColor(alpha(Tone.of(Tone.PRIMARY), a));
        String num = String.valueOf(i + 1);
        number.setTextSize(sp(num.length() > 3 ? 17 : 22));
        Paint.FontMetrics nm = number.getFontMetrics();
        canvas.drawText(num, cx, cy - (nm.ascent + nm.descent) / 2f, number);

        float tx = left + pad + side + px(14f);
        int maxW = Math.round(Math.max(px(40f), right - px(16f) - tx));
        String section = track.section(i);
        String where = Words.s("scale_where").replace("{i}", String.valueOf(i + 1)).replace("{n}", String.valueOf(count));
        String sub = section.isEmpty() ? where : section + "  ·  " + where;
        small.setColor(alpha(Tone.of(Tone.ON_SURFACE_VARIANT), a));
        CharSequence line = TextUtils.ellipsize(sub, small, maxW, TextUtils.TruncateAt.END);
        String words = track.words(i);
        title.setColor(alpha(Tone.of(Tone.ON_SURFACE), a));
        android.text.StaticLayout set = android.text.StaticLayout.Builder
                .obtain(words, 0, words.length(), title, maxW)
                .setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setIncludePad(false)
                .build();
        Paint.FontMetrics sm = small.getFontMetrics();
        float subTall = sm.descent - sm.ascent;
        float block = (words.isEmpty() ? 0 : set.getHeight() + px(4f)) + subTall;
        float y0 = top + (tall - block) / 2f;
        canvas.drawText(line, 0, line.length(), tx, y0 - sm.ascent, small);
        if (!words.isEmpty()) {
            canvas.save();
            canvas.translate(tx, y0 + subTall + px(4f));
            set.draw(canvas);
            canvas.restore();
        }
    }
}
