package com.micropos.qviewer;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/**
 * First screen of the app: a short, polished intro that shows the brand
 * mark and name, then hands off to {@link FiscalYearActivity}. Runs once per
 * launch; the fiscal-year screen keeps responsibility for the updater check.
 */
public class IntroActivity extends Activity {

    private static final long DISPLAY_MS = 2400L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean navigated;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().setStatusBarColor(Palette.BLUE_INK);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        setContentView(buildScreen());

        com.micropos.qviewer.update.UpdateScheduler.schedule(this);

        handler.postDelayed(new Runnable() {
            @Override public void run() {
                goNext();
            }
        }, DISPLAY_MS);
    }

    @Override
    public void onBackPressed() {
        // Keep the intro non-skippable so the brand moment always plays.
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void goNext() {
        if (navigated || isFinishing()) return;
        navigated = true;
        startActivity(new Intent(this, FiscalYearActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private View buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackground(Palette.gradient(Palette.BLUE_INK, Palette.BLUE_DEEP,
                GradientDrawable.Orientation.TL_BR, 0));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        // Soft radial glow behind the mark.
        View glow = new View(this);
        glow.setBackground(Palette.solid(0x22FFFFFF, dp(120)));
        LinearLayout.LayoutParams glowParams = new LinearLayout.LayoutParams(dp(240), dp(240));
        glowParams.gravity = Gravity.CENTER;
        // placeholder; replaced below by a centered container
        root.addView(glow, glowParams);

        // We want the mark centered; rebuild using a centered column instead.
        root.removeAllViews();

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        // Logo badge.
        ImageView logo = new ImageView(this);
        logo.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        logo.setBackground(Palette.solid(Color.WHITE, dp(26)));
        logo.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(dp(112), dp(112));
        logoParams.bottomMargin = dp(22);
        column.addView(logo, logoParams);

        // App name.
        TextView title = new TextView(this);
        title.setText("رسالة تك");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setLetterSpacing(0.02f);
        column.addView(title);

        // Accent line.
        View accent = new View(this);
        accent.setBackground(Palette.solid(Palette.MAGENTA, dp(3)));
        LinearLayout.LayoutParams accentParams = new LinearLayout.LayoutParams(dp(46), dp(3));
        accentParams.topMargin = dp(10);
        accentParams.bottomMargin = dp(14);
        accentParams.gravity = Gravity.CENTER_HORIZONTAL;
        column.addView(accent, accentParams);

        // Tagline.
        TextView tag = new TextView(this);
        tag.setText("نظام إدارة المبيعات والمخزون");
        tag.setTextColor(Palette.WHITE_70);
        tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tag.setGravity(Gravity.CENTER);
        column.addView(tag);

        // Loading indicator.
        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setMax(100);
        try {
            progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        } catch (Throwable ignored) {
        }
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(dp(120), dp(4));
        progressParams.topMargin = dp(34);
        progressParams.gravity = Gravity.CENTER_HORIZONTAL;
        column.addView(progress, progressParams);

        // Status caption.
        TextView caption = new TextView(this);
        caption.setText("جارٍ التحضير …");
        caption.setTextColor(Palette.WHITE_70);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        caption.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        captionParams.topMargin = dp(10);
        column.addView(caption, captionParams);

        // Version at the bottom.
        TextView version = new TextView(this);
        version.setText("الإصدار " + appVersion());
        version.setTextColor(0x80FFFFFF);
        version.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        version.setGravity(Gravity.CENTER);

        // Wrap column + version in a full-height layout with weight.
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setGravity(Gravity.CENTER);
        wrapper.addView(column, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setGravity(Gravity.CENTER);
        bottom.setPadding(0, 0, 0, dp(24));
        bottom.addView(version);
        wrapper.addView(bottom);

        root.addView(wrapper, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Fade-in on the whole content.
        AlphaAnimation fadeIn = new AlphaAnimation(0f, 1f);
        fadeIn.setDuration(700);
        root.startAnimation(fadeIn);

        return root;
    }

    private String appVersion() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }
}
