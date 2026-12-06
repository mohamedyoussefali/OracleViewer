package com.micropos.qviewer;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * "استعلام عميل": one place that gathers every customer-related screen —
 * the customer book, cash payments to customers, customer statements and the
 * saved cash payment vouchers — so the user reaches them through a single
 * home entry instead of four separate buttons.
 */
public class CustomerInquiryActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().setStatusBarColor(Palette.BLUE_INK);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        setContentView(buildScreen());
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private View buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Palette.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        root.addView(buildHeader());

        View accent = new View(this);
        accent.setBackground(Palette.gradient(Palette.MAGENTA, Palette.BLUE,
                GradientDrawable.Orientation.LEFT_RIGHT, 0));
        root.addView(accent, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(14), dp(14), dp(14));
        body.addView(buildMenu());
        root.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        return root;
    }

    private View buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackground(Palette.gradient(Palette.BLUE, Palette.BLUE_DEEP,
                GradientDrawable.Orientation.TL_BR, 0));
        header.setPadding(dp(18), dp(16), dp(18), dp(15));

        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);

        TextView mark = new TextView(this);
        mark.setText("\u2261");
        mark.setTextColor(Color.WHITE);
        mark.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        mark.setTypeface(null, Typeface.BOLD);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(Palette.solid(Palette.WHITE_15, dp(10)));
        line.addView(mark, new LinearLayout.LayoutParams(dp(36), dp(36)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titlesParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titlesParams.setMarginStart(dp(12));
        line.addView(titles, titlesParams);

        TextView title = new TextView(this);
        title.setText("استعلام عميل");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText("العملاء • وارد نقدية • كشف حساب • أذون وارد");
        sub.setMaxLines(1);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sub.setTextColor(Palette.WHITE_70);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        sub.setPadding(0, dp(3), 0, 0);
        titles.addView(sub);

        line.addView(buildBackButton());

        header.addView(line);
        return header;
    }

    private View buildBackButton() {
        LinearLayout back = new LinearLayout(this);
        back.setOrientation(LinearLayout.HORIZONTAL);
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setBackground(Palette.bordered(Palette.WHITE_15, dp(19), Palette.WHITE_35, dp(1)));
        back.setPadding(dp(13), 0, dp(13), 0);
        back.setClickable(true);
        back.setFocusable(true);
        back.setContentDescription("رجوع");

        TextView arrow = new TextView(this);
        arrow.setText("\u2192");
        arrow.setTextColor(Color.WHITE);
        arrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        arrow.setTypeface(null, Typeface.BOLD);
        arrow.setIncludeFontPadding(false);
        back.addView(arrow);

        TextView label = new TextView(this);
        label.setText("رجوع");
        label.setTextColor(Color.WHITE);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        label.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.setMarginStart(dp(6));
        back.addView(label, labelParams);

        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        params.setMarginStart(dp(10));
        back.setLayoutParams(params);
        return back;
    }

    private View buildMenu() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Palette.bordered(Palette.CARD, dp(20), Palette.LINE, dp(1)));
        card.setElevation(dp(2));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        card.addView(menuButton("العملاء", "أضف عميلًا جديدًا أو ابحث وعدّل واحذف",
                Palette.MAGENTA_DEEP, Palette.MAGENTA, new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new Intent(CustomerInquiryActivity.this,
                                CustomersActivity.class));
                    }
                }));

        card.addView(menuButton("وارد نقدية للعملاء", "ابحث باسم العميل أو بكوده وسجّل دفعة",
                Palette.MAGENTA, Palette.MAGENTA_DEEP, new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new Intent(CustomerInquiryActivity.this,
                                CustomerPaymentActivity.class));
                    }
                }));

        card.addView(menuButton("كشف حساب العميل", "حركات العميل ورصيده والدفعات السابقة",
                Palette.BLUE, Palette.BLUE_INK, new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new Intent(CustomerInquiryActivity.this,
                                CustomerStatementActivity.class));
                    }
                }));

        card.addView(menuButton("أذون وارد النقدية", "ابحث عن إذن الصرف السابق وعدّله أو احذفه",
                Palette.BLUE_INK, Palette.BLUE, new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new Intent(CustomerInquiryActivity.this,
                                CustomerReceiptsActivity.class));
                    }
                }));

        return card;
    }

    private View menuButton(String title, String subtitle, int textColor, int borderColor,
                            View.OnClickListener listener) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, dp(10), 0, 0);

        TextView button = new TextView(this);
        button.setText(title);
        button.setTextColor(textColor);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        button.setTypeface(null, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        button.setBackground(Palette.bordered(Palette.CARD, dp(14), borderColor, dp(1)));
        button.setPadding(0, dp(13), 0, dp(13));
        button.setClickable(true);
        button.setFocusable(true);
        button.setOnClickListener(listener);
        block.addView(button, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        TextView hint = new TextView(this);
        hint.setText(subtitle);
        hint.setTextColor(Palette.MUTED);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(6), 0, 0);
        block.addView(hint);

        return block;
    }
}
