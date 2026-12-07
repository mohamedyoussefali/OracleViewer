package com.micropos.qviewer;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * A small floating support button shown above every screen, opening a dialog
 * with the two technical-support numbers and call / WhatsApp actions.
 */
final class SupportOverlay implements Application.ActivityLifecycleCallbacks {

    private static final String FAB_TAG = "qviewer_support_fab";
    private static final String[] NUMBERS = {"01000708595", "01550222550"};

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

        final TextView fab = new TextView(activity);
        fab.setTag(FAB_TAG);
        fab.setText("🎧");
        fab.setTextSize(26);
        fab.setTextColor(Color.WHITE);
        fab.setGravity(Gravity.CENTER);
        fab.setIncludeFontPadding(false);
        fab.setContentDescription("الدعم الفني");
        fab.setBackground(Palette.gradient(
                Palette.BLUE, Palette.BLUE_DEEP,
                GradientDrawable.Orientation.TL_BR, dp(activity, 28)));
        fab.setElevation(dp(activity, 8));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(activity, 56), dp(activity, 56));
        lp.gravity = Gravity.BOTTOM | Gravity.END;
        lp.setMargins(dp(activity, 16), dp(activity, 16),
                dp(activity, 16), dp(activity, 24));
        fab.setLayoutParams(lp);
        fab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (activity.isFinishing()) return;
                showSupportDialog(activity);
            }
        });

        root.addView(fab);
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

    @Override public void onActivityCreated(Activity activity, Bundle savedInstanceState) { }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityPaused(Activity activity) { }
    @Override public void onActivityStopped(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) { }
    @Override public void onActivityDestroyed(Activity activity) { }
}
