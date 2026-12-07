package com.micropos.qviewer;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * A floating support button shown above every screen. It is drawn by hand
 * (a headset on a royal-blue badge with a soft pulse halo), can be dragged
 * anywhere on the screen, snaps to the nearest side and remembers where the
 * user left it. Tapping opens the support dialog with the two numbers and
 * call / WhatsApp actions.
 */
final class SupportOverlay implements Application.ActivityLifecycleCallbacks {

    private static final String FAB_TAG = "qviewer_support_fab";
    private static final String PREFS = "qviewer_support_overlay";
    private static final String KEY_X = "fab_x_fraction";
    private static final String KEY_Y = "fab_y_fraction";
    private static final String[] NUMBERS = {"01000708595", "01550222550"};

    private static final int FAB_SIZE_DP = 64;
    private static final int FAB_MARGIN_DP = 14;

    @Override
    public void onActivityResumed(Activity activity) {
        if (activity instanceof IntroActivity || activity instanceof ScanActivity) {
            return;
        }
        attach(activity);
    }

    private void attach(final Activity activity) {
        View decor = activity.getWindow().getDecorView();
        if (!(decor instanceof ViewGroup)) return;
        final ViewGroup root = (ViewGroup) decor;
        if (root.findViewWithTag(FAB_TAG) != null) return;

        final int size = dp(activity, FAB_SIZE_DP);
        final int margin = dp(activity, FAB_MARGIN_DP);
        final SharedPreferences prefs =
                activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

        final SupportFab fab = new SupportFab(activity);
        fab.setTag(FAB_TAG);
        fab.setContentDescription("الدعم الفني");
        fab.setClickable(true);
        fab.setFocusable(true);
        fab.setElevation(dp(activity, 12));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size);
        lp.gravity = Gravity.TOP | Gravity.START;
        fab.setLayoutParams(lp);

        fab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (activity.isFinishing()) return;
                showSupportDialog(activity);
            }
        });
        fab.setOnTouchListener(new DragTouchListener(activity, margin, prefs));

        final boolean hasSavedPosition = prefs.contains(KEY_X) && prefs.contains(KEY_Y);
        final float savedX = prefs.getFloat(KEY_X, 1f);
        final float savedY = prefs.getFloat(KEY_Y, 0.68f);

        fab.setAlpha(0f);
        fab.setScaleX(0.4f);
        fab.setScaleY(0.4f);
        root.addView(fab);

        fab.post(new Runnable() {
            @Override
            public void run() {
                if (!fab.isAttachedToWindow()) return;
                int maxX = Math.max(0, root.getWidth() - fab.getWidth());
                int maxY = Math.max(0, root.getHeight() - fab.getHeight());
                float x = hasSavedPosition
                        ? clamp(savedX, 0f, 1f) * maxX
                        : Math.max(0, maxX - margin);
                float y = hasSavedPosition
                        ? clamp(savedY, 0f, 1f) * maxY
                        : Math.max(0, maxY * 0.62f);
                fab.setX(x);
                fab.setY(y);
                fab.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(280)
                        .setInterpolator(new OvershootInterpolator(1.8f))
                        .start();
            }
        });
    }

    /** Drags the badge around, snaps it to the nearest side and stores the spot. */
    private static final class DragTouchListener implements View.OnTouchListener {

        private final int slop;
        private final int margin;
        private final SharedPreferences prefs;
        private float downRawX;
        private float downRawY;
        private float startX;
        private float startY;
        private boolean dragging;
        private boolean moved;

        DragTouchListener(Context context, int margin, SharedPreferences prefs) {
            this.slop = ViewConfiguration.get(context).getScaledTouchSlop();
            this.margin = margin;
            this.prefs = prefs;
        }

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    startX = v.getX();
                    startY = v.getY();
                    dragging = false;
                    moved = false;
                    v.animate().scaleX(1.08f).scaleY(1.08f).setDuration(120).start();
                    return true;

                case MotionEvent.ACTION_MOVE: {
                    float dx = event.getRawX() - downRawX;
                    float dy = event.getRawY() - downRawY;
                    if (!dragging && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                        dragging = true;
                        moved = true;
                        v.setAlpha(0.92f);
                    }
                    if (dragging) {
                        View parent = (View) v.getParent();
                        if (parent == null) return true;
                        v.setX(clamp(startX + dx, 0f,
                                Math.max(0f, parent.getWidth() - v.getWidth())));
                        v.setY(clamp(startY + dy, 0f,
                                Math.max(0f, parent.getHeight() - v.getHeight())));
                    }
                    return true;
                }

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(140).start();
                    if (moved) {
                        snapToSide(v, margin, prefs);
                    } else if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                        v.performClick();
                    }
                    dragging = false;
                    return true;
                }

                default:
                    return false;
            }
        }
    }

    private static void snapToSide(View v, int margin, SharedPreferences prefs) {
        View parent = (View) v.getParent();
        if (parent == null) return;
        float maxX = Math.max(0f, parent.getWidth() - v.getWidth());
        float maxY = Math.max(0f, parent.getHeight() - v.getHeight());
        float centerX = v.getX() + v.getWidth() / 2f;
        float targetX = centerX < parent.getWidth() / 2f
                ? Math.min(margin, maxX)
                : Math.max(0f, maxX - margin);
        float targetY = clamp(v.getY(), 0f, maxY);

        v.animate()
                .x(targetX)
                .y(targetY)
                .setDuration(220)
                .setInterpolator(new DecelerateInterpolator())
                .start();

        prefs.edit()
                .putFloat(KEY_X, maxX > 0f ? targetX / maxX : 1f)
                .putFloat(KEY_Y, maxY > 0f ? targetY / maxY : 0.62f)
                .apply();
    }

    /** The badge itself: gradient circle, white headset icon and a pulse halo. */
    private static final class SupportFab extends View {

        private final Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arcRect = new RectF();
        private final RectF circleBounds = new RectF();
        private final Path micPath = new Path();

        private ValueAnimator pulseAnimator;
        private float pulse;
        private float radius;

        SupportFab(Context context) {
            super(context);
            circlePaint.setStyle(Paint.Style.FILL);
            ringPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setColor(0x33FFFFFF);
            iconPaint.setStyle(Paint.Style.STROKE);
            iconPaint.setColor(Color.WHITE);
            iconPaint.setStrokeCap(Paint.Cap.ROUND);
            iconPaint.setStrokeJoin(Paint.Join.ROUND);
            setClipToOutline(false);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    if (circleBounds.isEmpty()) return;
                    outline.setOval(
                            Math.round(circleBounds.left), Math.round(circleBounds.top),
                            Math.round(circleBounds.right), Math.round(circleBounds.bottom));
                }
            });
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w == 0 || h == 0) return;
            float cx = w / 2f;
            float cy = h / 2f;
            radius = Math.min(w, h) * 0.40f;
            circleBounds.set(cx - radius, cy - radius, cx + radius, cy + radius);
            circlePaint.setShader(new LinearGradient(
                    cx - radius, cy - radius, cx + radius, cy + radius,
                    Palette.BLUE, Palette.BLUE_DEEP, Shader.TileMode.CLAMP));
            rimPaint.setStrokeWidth(radius * 0.045f);
            ringPaint.setStrokeWidth(radius * 0.09f);
            invalidateOutline();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (radius <= 0f || w == 0 || h == 0) return;
            float cx = w / 2f;
            float cy = h / 2f;
            float r = radius;

            if (pulse > 0f) {
                ringPaint.setColor(Palette.BLUE);
                ringPaint.setAlpha((int) ((1f - pulse) * 90f));
                canvas.drawCircle(cx, cy, r + pulse * (r * 0.22f), ringPaint);
            }

            canvas.drawCircle(cx, cy, r, circlePaint);
            canvas.drawCircle(cx, cy, r * 0.90f, rimPaint);

            drawHeadset(canvas, cx, cy, r);
        }

        private void drawHeadset(Canvas canvas, float cx, float cy, float r) {
            float band = r * 0.56f;
            float bandCy = cy - r * 0.02f;

            // The band sweeps clockwise from the left ear cup over the top to the right.
            arcRect.set(cx - band, bandCy - band, cx + band, bandCy + band);
            iconPaint.setStrokeWidth(r * 0.13f);
            canvas.drawArc(arcRect, 195f, 150f, false, iconPaint);

            float cupX = band * 0.92f;
            float cupTop = bandCy - band * 0.18f;
            float cupBottom = bandCy + band * 0.36f;
            iconPaint.setStrokeWidth(r * 0.22f);
            canvas.drawLine(cx - cupX, cupTop, cx - cupX, cupBottom, iconPaint);
            canvas.drawLine(cx + cupX, cupTop, cx + cupX, cupBottom, iconPaint);

            // Short boom microphone curving in from the right cup.
            micPath.reset();
            micPath.moveTo(cx + cupX, cupBottom);
            micPath.quadTo(cx + band * 0.45f, bandCy + band * 0.95f,
                    cx + band * 0.02f, bandCy + band * 0.68f);
            iconPaint.setStrokeWidth(r * 0.085f);
            iconPaint.setStyle(Paint.Style.STROKE);
            canvas.drawPath(micPath, iconPaint);

            iconPaint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx + band * 0.02f, bandCy + band * 0.68f, r * 0.075f, iconPaint);
            iconPaint.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            startPulse();
        }

        @Override
        protected void onDetachedFromWindow() {
            stopPulse();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == VISIBLE) {
                startPulse();
            } else {
                stopPulse();
            }
        }

        private void startPulse() {
            if (pulseAnimator != null) return;
            pulseAnimator = ValueAnimator.ofFloat(0f, 1f);
            pulseAnimator.setDuration(2000);
            pulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
            pulseAnimator.setRepeatMode(ValueAnimator.RESTART);
            pulseAnimator.setStartDelay(400);
            pulseAnimator.setInterpolator(new DecelerateInterpolator());
            pulseAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    pulse = (Float) animation.getAnimatedValue();
                    invalidate();
                }
            });
            pulseAnimator.start();
        }

        private void stopPulse() {
            if (pulseAnimator != null) {
                pulseAnimator.cancel();
                pulseAnimator = null;
            }
            pulse = 0f;
            invalidate();
        }
    }

    private void showSupportDialog(Activity activity) {
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        LinearLayout outer = new LinearLayout(activity);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dp(activity, 20), dp(activity, 20),
                dp(activity, 20), dp(activity, 20));

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Palette.solid(Color.WHITE, dp(activity, 24)));
        panel.setPadding(dp(activity, 16), dp(activity, 18),
                dp(activity, 16), dp(activity, 16));
        panel.setElevation(dp(activity, 10));

        TextView title = new TextView(activity);
        title.setText("أرقام الدعم الفني");
        title.setTextColor(Palette.BLUE_INK);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.RIGHT);
        title.setTextDirection(View.TEXT_DIRECTION_RTL);
        panel.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        for (int i = 0; i < NUMBERS.length; i++) {
            View card = buildNumberCard(activity, NUMBERS[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(activity, 14);
            panel.addView(card, lp);
        }

        outer.addView(panel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(outer);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams wlp = window.getAttributes();
            wlp.dimAmount = 0.55f;
            window.setAttributes(wlp);
            window.setGravity(Gravity.CENTER);
        }
        dialog.show();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private View buildNumberCard(final Activity activity, final String number) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Palette.bordered(
                Color.WHITE, dp(activity, 18), Palette.LINE, dp(activity, 1)));
        card.setPadding(dp(activity, 14), dp(activity, 14),
                dp(activity, 14), dp(activity, 14));
        card.setElevation(dp(activity, 2));

        FrameLayout head = new FrameLayout(activity);

        TextView phone = new TextView(activity);
        phone.setText("📞");
        phone.setTextSize(22);
        phone.setIncludeFontPadding(false);
        phone.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams phoneLp = new FrameLayout.LayoutParams(
                dp(activity, 34), dp(activity, 34));
        phoneLp.gravity = Gravity.LEFT | Gravity.CENTER_VERTICAL;
        head.addView(phone, phoneLp);

        TextView digits = new TextView(activity);
        digits.setText(number);
        digits.setTextColor(Palette.TEXT);
        digits.setTextSize(22);
        digits.setTypeface(Typeface.DEFAULT_BOLD);
        digits.setGravity(Gravity.CENTER);
        digits.setIncludeFontPadding(false);
        head.addView(digits, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        card.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        // Keep the blue call button on the left and WhatsApp on the right,
        // matching the reference layout regardless of the device RTL setting.
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        TextView call = actionButton(activity, "اتصال", Palette.BLUE);
        call.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    activity.startActivity(new Intent(
                            Intent.ACTION_DIAL, Uri.parse("tel:" + number)));
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(activity, "مفيش تطبيق اتصال", Toast.LENGTH_SHORT).show();
                }
            }
        });
        LinearLayout.LayoutParams callLp = new LinearLayout.LayoutParams(
                0, dp(activity, 48), 1f);
        callLp.setMarginEnd(dp(activity, 6));
        actions.addView(call, callLp);

        TextView whatsapp = actionButton(activity, "واتساب", 0xFF25D366);
        whatsapp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String international = "20" + number.substring(1);
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://wa.me/" + international)));
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(activity, "مفيش تطبيق يفتح واتساب", Toast.LENGTH_SHORT).show();
                }
            }
        });
        LinearLayout.LayoutParams waLp = new LinearLayout.LayoutParams(
                0, dp(activity, 48), 1f);
        waLp.setMarginStart(dp(activity, 6));
        actions.addView(whatsapp, waLp);

        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsLp.topMargin = dp(activity, 12);
        card.addView(actions, actionsLp);

        return card;
    }

    private TextView actionButton(Activity activity, String label, int color) {
        TextView button = new TextView(activity);
        button.setText(label);
        button.setTextColor(Color.WHITE);
        button.setTextSize(16);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setGravity(Gravity.CENTER);
        button.setClickable(true);
        button.setFocusable(true);
        button.setBackground(Palette.solid(color, dp(activity, 12)));
        return button;
    }

    private int dp(Context context, float value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static float clamp(float value, float min, float max) {
        return value < min ? min : (value > max ? max : value);
    }

    @Override public void onActivityCreated(Activity activity, Bundle savedInstanceState) { }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityPaused(Activity activity) { }
    @Override public void onActivityStopped(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) { }
    @Override public void onActivityDestroyed(Activity activity) { }
}
