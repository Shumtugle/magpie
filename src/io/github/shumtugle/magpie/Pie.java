package io.github.shumtugle.magpie;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;

/**
 * What can be done with a piece, as a ring around the finger instead of a
 * row of capsules over the text: each thing a slice with its mark, and in the
 * middle the name of the slice under the finger.
 *
 * The finger that opened it may stay down and slide onto a slice; let go
 * there, it is done. Opened by a touch, the ring waits for another: a slice
 * touched is done, the middle or the outside closes it. It grows out of its
 * centre and folds back into it, and stays whole on the screen wherever it was
 * opened.
 */
final class Pie extends View {

    /** One slice: its mark, its name, and what it does. */
    static final class Slice {
        final int mark;
        final String name;
        final Runnable act;

        Slice(int mark, String name, Runnable act) {
            this.mark = mark;
            this.name = name;
            this.act = act;
        }
    }

    interface Gone {
        void gone();
    }

    private final ArrayList<Slice> slices;
    private final Gone gone;
    private final String title;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint solid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint name = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path wedge = new Path();
    private final RectF outer = new RectF();
    private final RectF inner = new RectF();
    private final float wantX;
    private final float wantY;
    private float cx;
    private float cy;
    private final float rIn;
    private final float rOut;
    private int lit = -1;
    private float grown;
    private boolean leaving;
    private boolean moved;
    private float downX;
    private float downY;

    Pie(Context c, float x, float y, String title, ArrayList<Slice> slices, Gone gone) {
        super(c);
        this.slices = slices;
        this.gone = gone;
        this.title = title;
        wantX = x;
        wantY = y;
        rIn = Round.px(54f);
        rOut = Round.px(146f);
        Glyph.pens(pen, solid, Round.px(1.05f));
        name.setTextSize(Letter.size(Letter.LABEL_L));
        name.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
    }

    /** It grows out of its centre. */
    void open() {
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(Pace.SHEET + 80L);
        a.setInterpolator(Pace.EMPHASIS);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator v) {
                grown = (Float) v.getAnimatedValue();
                invalidate();
            }
        });
        a.start();
    }

    void heldAt(float x, float y) {
        downX = x;
        downY = y;
    }

    /** It folds back into its centre, and is gone. */
    void dismiss() {
        if (leaving) {
            return;
        }
        leaving = true;
        ValueAnimator a = ValueAnimator.ofFloat(grown, 0f);
        a.setDuration(Pace.LEAVE);
        a.setInterpolator(Pace.AWAY);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator v) {
                grown = (Float) v.getAnimatedValue();
                invalidate();
                if (grown <= 0.001f && getParent() != null) {
                    ((android.view.ViewGroup) getParent()).removeView(Pie.this);
                    gone.gone();
                }
            }
        });
        a.start();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        float pad = rOut + Round.px(8f);
        cx = Math.max(pad, Math.min(getWidth() - pad, wantX));
        cy = Math.max(pad, Math.min(getHeight() - pad, wantY));
    }

    /** The slice under a point, or -1 for the middle and the outside. */
    private int sliceAt(float x, float y) {
        float dx = x - cx;
        float dy = y - cy;
        double d = Math.hypot(dx, dy);
        if (d < rIn || d > rOut + Round.px(36f) || slices.isEmpty()) {
            return -1;
        }
        double angle = Math.toDegrees(Math.atan2(dy, dx)) + 90.0 + 180.0 / slices.size();
        angle = ((angle % 360.0) + 360.0) % 360.0;
        return (int) (angle / (360.0 / slices.size())) % slices.size();
    }

    private void light(int at) {
        if (at != lit) {
            lit = at;
            if (at >= 0) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            invalidate();
        }
    }

    /** The finger that opened it, still down, moves: the slice under it lights. */
    void follow(float x, float y) {
        if (Math.abs(x - downX) + Math.abs(y - downY) > Round.px(10f)) {
            moved = true;
        }
        light(sliceAt(x, y));
    }

    /** That finger lets go: on a slice it is done; still, the ring waits; elsewhere it goes. */
    void release(float x, float y) {
        int at = sliceAt(x, y);
        if (at >= 0 && moved) {
            choose(at);
        } else if (moved) {
            dismiss();
        } else {
            light(-1);
        }
    }

    private void choose(int at) {
        if (leaving) {
            return;
        }
        light(at);
        final Slice s = slices.get(at);
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        dismiss();
        post(new Runnable() {
            public void run() {
                s.act.run();
            }
        });
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int at = sliceAt(e.getX(), e.getY());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                light(at);
                return true;
            case MotionEvent.ACTION_UP:
                if (at >= 0) {
                    choose(at);
                } else {
                    dismiss();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                light(-1);
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (grown <= 0f) {
            return;
        }
        fill.setStyle(Paint.Style.FILL);
        fill.setColor((Math.round(0x66 * grown) << 24));
        canvas.drawRect(0, 0, getWidth(), getHeight(), fill);

        float r1 = rIn * (0.6f + 0.4f * grown);
        float r2 = rIn + (rOut - rIn) * grown;
        outer.set(cx - r2, cy - r2, cx + r2, cy + r2);
        inner.set(cx - r1, cy - r1, cx + r1, cy + r1);
        int n = slices.size();
        float sweep = 360f / n;
        for (int i = 0; i < n; i++) {
            float start = -90f - sweep / 2f + i * sweep + 1.2f;
            float span = sweep - 2.4f;
            wedge.reset();
            wedge.arcTo(outer, start, span);
            wedge.arcTo(inner, start + span, -span);
            wedge.close();
            fill.setColor(i == lit ? Tone.of(Tone.SECONDARY_CONTAINER) : Tone.of(Tone.SURFACE_HIGHEST));
            canvas.drawPath(wedge, fill);
            double mid = Math.toRadians(start + span / 2f);
            float gr = (r1 + r2) / 2f;
            float gx = cx + (float) (Math.cos(mid) * gr);
            float gy = cy + (float) (Math.sin(mid) * gr);
            int ink = i == lit ? Tone.of(Tone.ON_SECONDARY_CONTAINER) : Tone.of(Tone.ON_SURFACE);
            pen.setColor(ink);
            solid.setColor(ink);
            cut.setColor(i == lit ? Tone.of(Tone.SECONDARY_CONTAINER) : Tone.of(Tone.SURFACE_HIGHEST));
            pen.setAlpha(Math.round(255 * grown));
            solid.setAlpha(Math.round(255 * grown));
            Glyph.mark(canvas, slices.get(i).mark, gx, gy, Round.px(1.05f) * grown, pen, solid, cut);
        }
        fill.setColor(Tone.of(Tone.PRIMARY_CONTAINER));
        canvas.drawCircle(cx, cy, r1 - Round.px(4f), fill);
        name.setColor(Tone.of(Tone.ON_PRIMARY_CONTAINER));
        name.setAlpha(Math.round(255 * grown));
        String said = lit >= 0 ? slices.get(lit).name : title;
        CharSequence fit = TextUtils.ellipsize(said, name, (r1 - Round.px(8f)) * 2f, TextUtils.TruncateAt.END);
        Paint.FontMetrics m = name.getFontMetrics();
        canvas.drawText(fit, 0, fit.length(), cx, cy - (m.ascent + m.descent) / 2f, name);
    }
}
