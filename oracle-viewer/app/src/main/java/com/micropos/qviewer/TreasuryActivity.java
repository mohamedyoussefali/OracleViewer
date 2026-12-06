package com.micropos.qviewer;

import android.app.Activity;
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
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * "الخزينة": shows the cash currently in the box (or in a range of boxes)
 * and lets the user pick the starting and ending box. All numbers come from
 * Oracle, so they follow the active fiscal year.
 */
public class TreasuryActivity extends Activity {

    private final List<Treasury.Box> boxes = new ArrayList<Treasury.Box>();
    private final List<String> labels = new ArrayList<String>();

    private Spinner fromSpinner;
    private Spinner toSpinner;
    private TextView totalValue;
    private TextView status;
    private TextView statusDetail;
    private View statusDot;

    private boolean loading;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().setStatusBarColor(Palette.BLUE_INK);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        DbConfig.init(this);
        setContentView(buildScreen());
        reload();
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

        body.addView(buildSelectors());
        body.addView(buildTotalCard(), cardParams(dp(0), dp(14), 0, 0));
        body.addView(buildStatus());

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
        title.setText("استعلام خزينة");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText("إجمالي النقد في الصندوق");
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

    private View buildSelectors() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
        card.setElevation(dp(1));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        row.addView(label("من خزنة"), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        fromSpinner = new Spinner(this);
        fromSpinner.setBackground(Palette.bordered(Palette.FIELD, dp(10), Palette.LINE, dp(1)));
        LinearLayout.LayoutParams fromParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        fromParams.setMarginStart(dp(8));
        row.addView(fromSpinner, fromParams);

        row.addView(label("إلى خزنة"), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        toSpinner = new Spinner(this);
        toSpinner.setBackground(Palette.bordered(Palette.FIELD, dp(10), Palette.LINE, dp(1)));
        LinearLayout.LayoutParams toParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        toParams.setMarginStart(dp(8));
        row.addView(toSpinner, toParams);

        card.addView(row);

        AdapterView.OnItemSelectedListener listener = new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                updateTotal();
            }

            public void onNothingSelected(AdapterView<?> parent) {
            }
        };
        fromSpinner.setOnItemSelectedListener(listener);
        toSpinner.setOnItemSelectedListener(listener);

        return card;
    }

    private TextView label(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Palette.TEXT);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        view.setTypeface(null, Typeface.BOLD);
        view.setPadding(0, 0, dp(8), 0);
        return view;
    }

    private View buildTotalCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setBackground(Palette.bordered(Palette.CARD, dp(20), Palette.LINE, dp(1)));
        card.setElevation(dp(2));
        card.setPadding(dp(20), dp(24), dp(20), dp(24));

        TextView caption = new TextView(this);
        caption.setText("إجمالي النقد في الصندوق");
        caption.setTextColor(Palette.MUTED);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        caption.setGravity(Gravity.CENTER);
        card.addView(caption);

        totalValue = new TextView(this);
        totalValue.setText("0.00 ج.م");
        totalValue.setTextColor(Palette.GREEN);
        totalValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        totalValue.setTypeface(null, Typeface.BOLD);
        totalValue.setGravity(Gravity.CENTER);
        totalValue.setPadding(0, dp(10), 0, 0);
        card.addView(totalValue);

        return card;
    }

    private View buildStatus() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(14), dp(4), dp(4));

        statusDot = new View(this);
        statusDot.setBackground(Palette.solid(Palette.MUTED, dp(3)));
        row.addView(statusDot, new LinearLayout.LayoutParams(dp(6), dp(6)));

        LinearLayout lines = new LinearLayout(this);
        lines.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams linesParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        linesParams.setMarginStart(dp(6));
        row.addView(lines, linesParams);

        status = new TextView(this);
        status.setTextColor(Palette.MUTED);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        lines.addView(status);

        statusDetail = new TextView(this);
        statusDetail.setTextColor(Palette.RED);
        statusDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        statusDetail.setMaxLines(2);
        statusDetail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        statusDetail.setPadding(0, dp(2), 0, 0);
        statusDetail.setVisibility(View.GONE);
        lines.addView(statusDetail);

        return row;
    }

    private void reload() {
        loading = true;
        status.setText("جارٍ تحميل الخزائن …");
        status.setTextColor(Palette.MUTED);
        statusDetail.setVisibility(View.GONE);
        statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));

        new Thread(new Runnable() {
            public void run() {
                List<Treasury.Box> loaded = null;
                Throwable failure = null;
                try {
                    loaded = Treasury.boxes();
                } catch (Throwable error) {
                    failure = error;
                }
                final List<Treasury.Box> rows = loaded;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loading = false;
                        if (rows != null) {
                            boxes.clear();
                            boxes.addAll(rows);
                            labels.clear();
                            for (Treasury.Box box : boxes) {
                                labels.add(box.label());
                            }
                            ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                                    TreasuryActivity.this,
                                    android.R.layout.simple_spinner_item, labels);
                            adapter.setDropDownViewResource(
                                    android.R.layout.simple_spinner_dropdown_item);
                            fromSpinner.setAdapter(adapter);
                            toSpinner.setAdapter(adapter);
                            if (!boxes.isEmpty()) {
                                toSpinner.setSelection(boxes.size() - 1);
                            }
                            status.setText(String.format(Locale.US,
                                    "%d خزنة", boxes.size()));
                            status.setTextColor(Palette.MUTED);
                            statusDetail.setVisibility(View.GONE);
                            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
                        } else {
                            status.setText("تعذر تحميل الخزائن");
                            status.setTextColor(Palette.TEXT);
                            statusDetail.setText(Treasury.describe(error));
                            statusDetail.setVisibility(View.VISIBLE);
                            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
                        }
                        updateTotal();
                    }
                });
            }
        }).start();
    }

    private void updateTotal() {
        if (boxes.isEmpty() || fromSpinner == null || toSpinner == null) {
            return;
        }
        int fromIndex = fromSpinner.getSelectedItemPosition();
        int toIndex = toSpinner.getSelectedItemPosition();
        if (fromIndex < 0 || toIndex < 0) {
            return;
        }
        if (fromIndex > toIndex) {
            int swap = fromIndex;
            fromIndex = toIndex;
            toIndex = swap;
        }
        double total = 0d;
        for (int i = fromIndex; i <= toIndex && i < boxes.size(); i++) {
            total += boxes.get(i).total;
        }
        totalValue.setText(String.format(Locale.US, "%.2f ج.م", total));
        totalValue.setTextColor(total >= 0 ? Palette.GREEN : Palette.RED);
    }

    private LinearLayout.LayoutParams cardParams(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(left, top, right, bottom);
        return params;
    }
}