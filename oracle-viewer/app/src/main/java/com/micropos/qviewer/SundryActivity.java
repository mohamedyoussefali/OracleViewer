package com.micropos.qviewer;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.DatePicker;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * "وارد وصادر نثريات": the miscellaneous income and expense movements
 * (TRANS_TYPE 8 وارد نثريات and 9 صرف نثريات). The user picks a date range, a
 * range of boxes (خزنة) and a range of employees (موظف), the same filters as
 * "صندوق الكاشير", then sees the movements grouped by day with three totals:
 * إجمالي وارد النثريات، إجمالي صادر النثريات، صافي النثريات.
 *
 * All numbers come from Oracle ({@link CashierBox#loadSundry}), so they follow
 * the active fiscal year. The same report prints or goes out as a one-page A4
 * PDF ({@link SundryPdf}).
 *
 * Two buttons add a new movement: "+ وارد نثريات" and "+ صرف نثريات" open
 * {@link SundryFormActivity}, and the report reloads when the form returns.
 * A third button opens {@link SundryRecordsActivity} to search, edit and
 * delete saved نثريات movements; the report reloads when it returns.
 */
public class SundryActivity extends Activity {

    private static final int REQ_FORM = 2401;
    private static final int REQ_RECORDS = 2402;

    private TextView fromDateView;
    private TextView toDateView;
    private Spinner fromBoxSpinner;
    private Spinner toBoxSpinner;
    private Spinner fromEmpSpinner;
    private Spinner toEmpSpinner;
    private Button showButton;
    private Button printButton;
    private Button shareButton;
    private Button retry;

    private TextView incomingValue;
    private TextView spentValue;
    private TextView netValue;
    private LinearLayout netBar;

    private TextView status;
    private TextView statusDetail;
    private View statusDot;

    private ListAdapter adapter;
    private final List<Line> lines = new ArrayList<Line>();
    private final List<CashierBox.Option> boxes = new ArrayList<CashierBox.Option>();
    private final List<CashierBox.Option> employees = new ArrayList<CashierBox.Option>();

    private Date fromDate;
    private Date toDate;
    private CashierBox.Report report;
    private boolean filtersReady;
    private boolean loadingFilters;
    private boolean loading;
    private String loadError;

    private final SimpleDateFormat dateFormat =
            new SimpleDateFormat("dd/MM/yyyy", Locale.US);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().setStatusBarColor(Palette.BLUE_INK);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        DbConfig.init(this);

        Calendar calendar = Calendar.getInstance();
        toDate = CashierBox.startOfDay(calendar.getTime());
        calendar.set(Calendar.DAY_OF_MONTH, 1);
        fromDate = CashierBox.startOfDay(calendar.getTime());

        setContentView(buildScreen());
        loadFilters();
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

        root.addView(buildFilters());
        root.addView(buildTotals());
        root.addView(buildStatus());

        ListView listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setCacheColorHint(Color.TRANSPARENT);
        listView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        listView.setPadding(dp(12), dp(2), dp(12), dp(10));
        listView.setClipToPadding(false);
        adapter = new ListAdapter();
        listView.setAdapter(adapter);
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View empty = buildEmpty();
        root.addView(empty, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        listView.setEmptyView(empty);

        return root;
    }

    private View buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackground(Palette.gradient(Palette.BLUE, Palette.BLUE_DEEP,
                GradientDrawable.Orientation.TL_BR, 0));
        header.setPadding(dp(18), dp(14), dp(18), dp(13));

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
        title.setText("وارد وصادر نثريات");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText("حركة النثريات  •  السنة المالية " + DbConfig.active());
        sub.setMaxLines(1);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sub.setTextColor(Palette.WHITE_70);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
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

    /** The date, box and employee range, then the show / print / send buttons. */
    private View buildFilters() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
        card.setElevation(dp(1));
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.setMargins(dp(12), dp(10), dp(12), 0);
        card.setLayoutParams(cardParams);

        fromDateView = dateChip(dateFormat.format(fromDate));
        fromDateView.setContentDescription("تاريخ البداية");
        fromDateView.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickDate(true);
            }
        });
        toDateView = dateChip(dateFormat.format(toDate));
        toDateView.setContentDescription("تاريخ النهاية");
        toDateView.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickDate(false);
            }
        });
        card.addView(filterRow("من تاريخ", fromDateView, "إلى تاريخ", toDateView));

        fromBoxSpinner = fieldSpinner();
        toBoxSpinner = fieldSpinner();
        card.addView(filterRow("من خزنة", fromBoxSpinner, "إلى خزنة", toBoxSpinner));

        fromEmpSpinner = fieldSpinner();
        toEmpSpinner = fieldSpinner();
        card.addView(filterRow("من موظف", fromEmpSpinner, "إلى موظف", toEmpSpinner));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsParams.topMargin = dp(3);
        actions.setLayoutParams(actionsParams);

        showButton = new Button(this);
        showButton.setText("عرض التقرير");
        showButton.setAllCaps(false);
        showButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        showButton.setTextColor(Color.WHITE);
        showButton.setTypeface(null, Typeface.BOLD);
        showButton.setBackground(Palette.gradient(Palette.BLUE, Palette.BLUE_DEEP,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(12)));
        showButton.setPadding(dp(6), 0, dp(6), 0);
        showButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                runReport();
            }
        });
        LinearLayout.LayoutParams showParams = new LinearLayout.LayoutParams(0, dp(40), 1.3f);
        showParams.setMarginEnd(dp(6));
        actions.addView(showButton, showParams);

        printButton = smallAction("طباعة", Palette.BLUE);
        printButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                printReport();
            }
        });
        LinearLayout.LayoutParams printParams = new LinearLayout.LayoutParams(0, dp(40), 0.8f);
        printParams.setMarginEnd(dp(6));
        actions.addView(printButton, printParams);

        shareButton = smallAction("إرسال PDF", Palette.MAGENTA_DEEP);
        shareButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                shareReport();
            }
        });
        actions.addView(shareButton, new LinearLayout.LayoutParams(0, dp(40), 1.05f));

        card.addView(actions);

        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams addRowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addRowParams.topMargin = dp(7);
        addRow.setLayoutParams(addRowParams);

        Button addIn = addAction("+ وارد نثريات", Palette.GREEN);
        addIn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openForm(SundryEntry.TYPE_IN);
            }
        });
        LinearLayout.LayoutParams addInParams = new LinearLayout.LayoutParams(0, dp(38), 1f);
        addInParams.setMarginEnd(dp(6));
        addRow.addView(addIn, addInParams);

        Button addOut = addAction("+ صرف نثريات", Palette.RED);
        addOut.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openForm(SundryEntry.TYPE_OUT);
            }
        });
        addRow.addView(addOut, new LinearLayout.LayoutParams(0, dp(38), 1f));

        card.addView(addRow);

        Button records = recordsAction();
        records.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openRecords();
            }
        });
        LinearLayout.LayoutParams recordsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
        recordsParams.topMargin = dp(6);
        card.addView(records, recordsParams);
        return card;
    }

    private Button recordsAction() {
        Button button = new Button(this);
        button.setText("سجلات النثريات: بحث وتعديل وحذف");
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        button.setTextColor(Palette.BLUE);
        button.setTypeface(null, Typeface.BOLD);
        button.setBackground(Palette.bordered(Palette.BLUE_TINT, dp(12), Palette.BLUE, dp(1)));
        button.setPadding(dp(4), 0, dp(4), 0);
        return button;
    }

    private void openRecords() {
        startActivityForResult(new Intent(this, SundryRecordsActivity.class), REQ_RECORDS);
    }

    private Button addAction(String label, int color) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        button.setTextColor(Color.WHITE);
        button.setTypeface(null, Typeface.BOLD);
        button.setBackground(Palette.solid(color, dp(12)));
        button.setPadding(dp(4), 0, dp(4), 0);
        return button;
    }

    private void openForm(int type) {
        Intent intent = new Intent(this, SundryFormActivity.class);
        intent.putExtra(SundryFormActivity.EXTRA_TYPE, type);
        startActivityForResult(intent, REQ_FORM);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if ((requestCode == REQ_FORM || requestCode == REQ_RECORDS)
                && resultCode == RESULT_OK) {
            runReport();
        }
    }

    private LinearLayout filterRow(String label1, View field1, String label2, View field2) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.bottomMargin = dp(7);
        row.setLayoutParams(rowParams);

        row.addView(fieldLabel(label1));
        LinearLayout.LayoutParams firstParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        firstParams.setMarginStart(dp(4));
        firstParams.setMarginEnd(dp(6));
        row.addView(field1, firstParams);

        row.addView(fieldLabel(label2));
        LinearLayout.LayoutParams secondParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        secondParams.setMarginStart(dp(4));
        row.addView(field2, secondParams);
        return row;
    }

    private TextView fieldLabel(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Palette.TEXT);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        view.setTypeface(null, Typeface.BOLD);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private TextView dateChip(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Palette.TEXT);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        view.setTypeface(null, Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setBackground(Palette.bordered(Palette.FIELD, dp(10), Palette.LINE, dp(1)));
        view.setPadding(dp(4), dp(8), dp(4), dp(8));
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    private Spinner fieldSpinner() {
        Spinner spinner = new Spinner(this);
        spinner.setBackground(Palette.bordered(Palette.FIELD, dp(10), Palette.LINE, dp(1)));
        return spinner;
    }

    private Button smallAction(String label, int color) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        button.setTextColor(color);
        button.setTypeface(null, Typeface.BOLD);
        button.setBackground(Palette.bordered(Palette.CARD, dp(12), Palette.LINE, dp(1)));
        button.setPadding(dp(4), 0, dp(4), 0);
        button.setEnabled(false);
        button.setAlpha(0.45f);
        return button;
    }

    private View buildTotals() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
        card.setElevation(dp(1));
        card.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.setMargins(dp(12), dp(8), dp(12), dp(6));
        card.setLayoutParams(cardParams);

        incomingValue = totalValue(Palette.GREEN);
        spentValue = totalValue(Palette.RED);
        netValue = totalValue(Palette.GREEN);
        netValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams firstParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        firstParams.setMarginEnd(dp(5));
        row.addView(totalTile("إجمالي وارد النثريات", incomingValue), firstParams);
        row.addView(totalTile("إجمالي صادر النثريات", spentValue), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row);

        netBar = new LinearLayout(this);
        netBar.setOrientation(LinearLayout.HORIZONTAL);
        netBar.setGravity(Gravity.CENTER_VERTICAL);
        netBar.setBackground(Palette.solid(Palette.BLUE_TINT, dp(10)));
        netBar.setPadding(dp(10), dp(7), dp(10), dp(7));
        LinearLayout.LayoutParams netParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        netParams.topMargin = dp(6);
        netBar.setLayoutParams(netParams);

        TextView netCaption = new TextView(this);
        netCaption.setText("صافي النثريات");
        netCaption.setTextColor(Palette.BLUE_INK);
        netCaption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        netCaption.setTypeface(null, Typeface.BOLD);
        netBar.addView(netCaption, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        netBar.addView(netValue);
        card.addView(netBar);

        setZeroTotals();
        return card;
    }

    private LinearLayout totalTile(String captionText, TextView value) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setBackground(Palette.solid(Palette.FIELD, dp(10)));
        tile.setPadding(dp(8), dp(6), dp(8), dp(6));

        TextView caption = new TextView(this);
        caption.setText(captionText);
        caption.setTextColor(Palette.MUTED);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        caption.setMaxLines(1);
        caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tile.addView(caption);

        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        valueParams.topMargin = dp(3);
        tile.addView(value, valueParams);
        return tile;
    }

    private TextView totalValue(int color) {
        TextView value = new TextView(this);
        value.setTextColor(color);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        value.setTypeface(null, Typeface.BOLD);
        value.setMaxLines(1);
        return value;
    }

    private void setZeroTotals() {
        incomingValue.setText("0.00");
        spentValue.setText("0.00");
        netValue.setText("0.00");
        netValue.setTextColor(Palette.GREEN);
        netBar.setBackground(Palette.solid(Palette.BLUE_TINT, dp(10)));
    }

    private View buildStatus() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), 0, dp(16), dp(4));

        statusDot = new View(this);
        statusDot.setBackground(Palette.solid(Palette.MUTED, dp(3)));
        row.addView(statusDot, new LinearLayout.LayoutParams(dp(6), dp(6)));

        LinearLayout linesHolder = new LinearLayout(this);
        linesHolder.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams linesParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        linesParams.setMarginStart(dp(6));
        row.addView(linesHolder, linesParams);

        status = new TextView(this);
        status.setTextColor(Palette.MUTED);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        status.setMaxLines(1);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        linesHolder.addView(status);

        statusDetail = new TextView(this);
        statusDetail.setTextColor(Palette.RED);
        statusDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        statusDetail.setMaxLines(2);
        statusDetail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        statusDetail.setVisibility(View.GONE);
        linesHolder.addView(statusDetail);

        retry = new Button(this);
        retry.setText("إعادة المحاولة");
        retry.setAllCaps(false);
        retry.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        retry.setTextColor(Color.WHITE);
        retry.setBackground(Palette.solid(Palette.RED, dp(10)));
        retry.setPadding(dp(10), 0, dp(10), 0);
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!filtersReady) {
                    loadFilters();
                } else {
                    runReport();
                }
            }
        });
        LinearLayout.LayoutParams retryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        retryParams.setMarginStart(dp(8));
        row.addView(retry, retryParams);
        return row;
    }

    private View buildEmpty() {
        LinearLayout empty = new LinearLayout(this);
        empty.setOrientation(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        empty.setPadding(dp(24), dp(28), dp(24), dp(24));

        TextView title = new TextView(this);
        title.setText("لا توجد حركة نثريات في هذه الفترة");
        title.setTextColor(Palette.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        empty.addView(title);

        TextView hint = new TextView(this);
        hint.setText("غيّر الفترة أو الخزنة أو الموظف ثم اضغط عرض التقرير");
        hint.setTextColor(Palette.MUTED);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(6), 0, 0);
        empty.addView(hint);

        return empty;
    }

    private void pickDate(final boolean fromField) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(fromField ? fromDate : toDate);
        DatePickerDialog dialog = new DatePickerDialog(this,
                new DatePickerDialog.OnDateSetListener() {
                    public void onDateSet(DatePicker view, int year, int month, int day) {
                        Calendar picked = Calendar.getInstance();
                        picked.set(year, month, day, 0, 0, 0);
                        picked.set(Calendar.MILLISECOND, 0);
                        if (fromField) {
                            fromDate = picked.getTime();
                            fromDateView.setText(dateFormat.format(fromDate));
                        } else {
                            toDate = picked.getTime();
                            toDateView.setText(dateFormat.format(toDate));
                        }
                    }
                },
                calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH));
        dialog.show();
    }

    /** Reads the boxes and the employees that fill the range selectors. */
    private void loadFilters() {
        if (loadingFilters) {
            return;
        }
        loadingFilters = true;
        loadError = null;
        retry.setVisibility(View.GONE);
        updateStatus();
        setReportButtons(false);

        new Thread(new Runnable() {
            public void run() {
                List<CashierBox.Option> loadedBoxes = null;
                List<CashierBox.Option> loadedEmployees = null;
                Throwable failure = null;
                try {
                    loadedBoxes = CashierBox.boxes();
                    loadedEmployees = CashierBox.employees();
                } catch (Throwable error) {
                    failure = error;
                }
                final List<CashierBox.Option> boxRows = loadedBoxes;
                final List<CashierBox.Option> empRows = loadedEmployees;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loadingFilters = false;
                        if (error != null) {
                            loadError = OracleSource.describeError(error);
                            updateStatus();
                            return;
                        }
                        bindFilters(boxRows, empRows);
                        runReport();
                    }
                });
            }
        }).start();
    }

    private void bindFilters(List<CashierBox.Option> boxRows,
                             List<CashierBox.Option> empRows) {
        boxes.clear();
        boxes.addAll(boxRows);
        employees.clear();
        employees.add(new CashierBox.Option(0, "كل الموظفين"));
        employees.addAll(empRows);

        ArrayAdapter<String> boxAdapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, labelsOf(boxes));
        boxAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        fromBoxSpinner.setAdapter(boxAdapter);
        toBoxSpinner.setAdapter(boxAdapter);
        fromBoxSpinner.setSelection(0);
        toBoxSpinner.setSelection(Math.max(0, boxes.size() - 1));

        ArrayAdapter<String> empAdapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, labelsOf(employees));
        empAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        fromEmpSpinner.setAdapter(empAdapter);
        toEmpSpinner.setAdapter(empAdapter);
        fromEmpSpinner.setSelection(0);
        toEmpSpinner.setSelection(0);

        filtersReady = true;
    }

    private List<String> labelsOf(List<CashierBox.Option> options) {
        List<String> labels = new ArrayList<String>();
        for (CashierBox.Option option : options) {
            labels.add(option.label);
        }
        return labels;
    }

    private CashierBox.Option selected(Spinner spinner, List<CashierBox.Option> options) {
        int position = spinner == null ? -1 : spinner.getSelectedItemPosition();
        if (position < 0 || position >= options.size()) {
            return options.isEmpty() ? null : options.get(0);
        }
        return options.get(position);
    }

    /** Reads the report for the ranges on screen, after swapping an inverted range. */
    private void runReport() {
        if (loading || loadingFilters) {
            return;
        }
        if (!filtersReady) {
            loadFilters();
            return;
        }
        if (fromDate == null) {
            fromDate = CashierBox.startOfDay(new Date());
        }
        if (toDate == null) {
            toDate = fromDate;
        }
        if (fromDate.after(toDate)) {
            Date swap = fromDate;
            fromDate = toDate;
            toDate = swap;
            fromDateView.setText(dateFormat.format(fromDate));
            toDateView.setText(dateFormat.format(toDate));
        }

        CashierBox.Option fromBox = selected(fromBoxSpinner, boxes);
        CashierBox.Option toBox = selected(toBoxSpinner, boxes);
        if (fromBox == null || toBox == null) {
            return;
        }
        if (fromBox.id > toBox.id) {
            int a = fromBoxSpinner.getSelectedItemPosition();
            int b = toBoxSpinner.getSelectedItemPosition();
            fromBoxSpinner.setSelection(b);
            toBoxSpinner.setSelection(a);
            CashierBox.Option swap = fromBox;
            fromBox = toBox;
            toBox = swap;
        }

        CashierBox.Option fromEmp = selected(fromEmpSpinner, employees);
        CashierBox.Option toEmp = selected(toEmpSpinner, employees);
        if (fromEmp == null || toEmp == null) {
            return;
        }
        if (fromEmp.id > 0 && toEmp.id > 0 && fromEmp.id > toEmp.id) {
            int a = fromEmpSpinner.getSelectedItemPosition();
            int b = toEmpSpinner.getSelectedItemPosition();
            fromEmpSpinner.setSelection(b);
            toEmpSpinner.setSelection(a);
            CashierBox.Option swap = fromEmp;
            fromEmp = toEmp;
            toEmp = swap;
        }

        final Date from = fromDate;
        final Date to = toDate;
        final CashierBox.Option boxFrom = fromBox;
        final CashierBox.Option boxTo = toBox;
        final CashierBox.Option empFrom = fromEmp;
        final CashierBox.Option empTo = toEmp;

        loading = true;
        loadError = null;
        retry.setVisibility(View.GONE);
        updateStatus();
        setReportButtons(false);

        new Thread(new Runnable() {
            public void run() {
                CashierBox.Report loaded = null;
                Throwable failure = null;
                try {
                    loaded = CashierBox.loadSundry(from, to, boxFrom, boxTo, empFrom, empTo);
                } catch (Throwable error) {
                    failure = error;
                }
                final CashierBox.Report result = loaded;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loading = false;
                        if (result != null) {
                            report = result;
                            loadError = null;
                        } else {
                            report = null;
                            loadError = OracleSource.describeError(error);
                        }
                        applyReport();
                    }
                });
            }
        }).start();
    }

    private void applyReport() {
        lines.clear();
        if (report != null) {
            for (CashierBox.Day day : report.days) {
                lines.add(new Line(Line.DAY, day, null));
                for (CashierBox.Row row : day.rows) {
                    lines.add(new Line(Line.ROW, day, row));
                }
                lines.add(new Line(Line.DAY_TOTAL, day, null));
            }
            if (!lines.isEmpty()) {
                lines.add(new Line(Line.REPORT_TOTAL, null, null));
            }
            incomingValue.setText(Item.amount(report.incoming));
            spentValue.setText(Item.amount(report.spent));
            netValue.setText(Item.amount(report.netBox));
            netValue.setTextColor(report.netBox < 0 ? Palette.RED : Palette.GREEN);
            netBar.setBackground(Palette.solid(
                    report.netBox < 0 ? Palette.RED_TINT : Palette.BLUE_TINT, dp(10)));
        } else {
            setZeroTotals();
        }
        adapter.setRows(lines);
        updateStatus();
        setReportButtons(report != null && !loading && loadError == null);
    }

    private void setReportButtons(boolean enabled) {
        if (printButton != null) {
            printButton.setEnabled(enabled);
            printButton.setAlpha(enabled ? 1f : 0.45f);
        }
        if (shareButton != null) {
            shareButton.setEnabled(enabled);
            shareButton.setAlpha(enabled ? 1f : 0.45f);
        }
    }

    private void updateStatus() {
        if (loadError != null) {
            status.setText(filtersReady ? "تعذر تحميل وارد وصادر النثريات"
                    : "تعذر تحميل الخزائن والموظفين");
            status.setTextColor(Palette.TEXT);
            statusDetail.setText(loadError);
            statusDetail.setVisibility(View.VISIBLE);
            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
            retry.setVisibility(View.VISIBLE);
        } else if (loadingFilters || loading) {
            status.setText("جارٍ تحميل حركة النثريات …");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else if (report != null) {
            status.setText(String.format(Locale.US, "%d حركة  •  %d يوم  •  صافي النثريات %s ج.م",
                    report.count, report.days.size(), Item.amount(report.netBox)));
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
        } else {
            status.setText("اختر الفترة ثم اضغط عرض التقرير");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.MUTED, dp(3)));
        }
    }

    private void printReport() {
        if (report == null) {
            return;
        }
        PrintManager manager = (PrintManager) getSystemService(Context.PRINT_SERVICE);
        if (manager == null) {
            toast("خدمة الطباعة غير متاحة على هذا الجهاز");
            return;
        }
        PrintAttributes attributes = new PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .build();
        String year = DbConfig.active();
        manager.print(SundryPdf.jobName(year),
                new SundryPdf.Adapter(this, report, year), attributes);
    }

    private void shareReport() {
        if (report == null) {
            return;
        }
        final CashierBox.Report snapshot = report;
        final String year = DbConfig.active();
        toast("جارٍ تجهيز ملف PDF …");
        new Thread(new Runnable() {
            public void run() {
                File file = null;
                String failure = null;
                try {
                    file = SundryPdf.save(SundryActivity.this, snapshot, year);
                } catch (Throwable error) {
                    failure = OracleSource.describeError(error);
                }
                final File saved = file;
                final String problem = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (saved == null) {
                            toast("تعذر إنشاء ملف PDF: " + problem);
                            return;
                        }
                        sendPdf(saved, snapshot);
                    }
                });
            }
        }).start();
    }

    private void sendPdf(File file, CashierBox.Report snapshot) {
        Uri uri = StatementFiles.uriFor(file);
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("application/pdf");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_SUBJECT,
                "وارد وصادر نثريات " + snapshot.fromDateLabel + " - " + snapshot.toDateLabel);
        send.putExtra(Intent.EXTRA_TEXT, "تقرير وارد وصادر النثريات\nمن "
                + snapshot.fromDateLabel + " إلى " + snapshot.toDateLabel
                + "\n" + snapshot.boxLabel + "  •  " + snapshot.employeeLabel
                + "\nإجمالي وارد النثريات: " + Item.amount(snapshot.incoming) + " ج.م"
                + "  •  إجمالي صادر النثريات: " + Item.amount(snapshot.spent) + " ج.م"
                + "\nصافي النثريات: " + Item.amount(snapshot.netBox) + " ج.م");
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        try {
            startActivity(Intent.createChooser(send, "إرسال تقرير وارد وصادر النثريات"));
        } catch (Throwable error) {
            toast("لا يوجد تطبيق على الجهاز يمكنه إرسال PDF");
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    /** One line of the detail list: a day header, a movement or a subtotal. */
    private static final class Line {
        static final int DAY = 0;
        static final int ROW = 1;
        static final int DAY_TOTAL = 2;
        static final int REPORT_TOTAL = 3;

        final int kind;
        final CashierBox.Day day;
        final CashierBox.Row row;

        Line(int kind, CashierBox.Day day, CashierBox.Row row) {
            this.kind = kind;
            this.day = day;
            this.row = row;
        }
    }

    private boolean isIncoming(CashierBox.Row row) {
        return row.kind == CashierBox.OTHER_IN;
    }

    private CharSequence amountsText(CashierBox.Row row) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        if (isIncoming(row)) {
            appendPart(text, "وارد " + Item.amount(row.incoming), Palette.GREEN);
        } else {
            appendPart(text, "صادر " + Item.amount(row.spent), Palette.RED);
        }
        return text;
    }

    private void appendPart(SpannableStringBuilder text, String part, int color) {
        if (text.length() > 0) {
            text.append("   •   ");
        }
        int start = text.length();
        text.append(part);
        text.setSpan(new ForegroundColorSpan(color), start, text.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new StyleSpan(Typeface.BOLD), start, text.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private LinearLayout wrap(View content) {
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setPadding(0, dp(3), 0, dp(3));
        holder.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return holder;
    }

    private View dayView(Line line) {
        TextView view = new TextView(this);
        view.setText("يوم " + dateFormat.format(line.day.date)
                + "   •   " + line.day.rows.size() + " حركة");
        view.setTextColor(Palette.BLUE_INK);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        view.setTypeface(null, Typeface.BOLD);
        view.setBackground(Palette.solid(Palette.BLUE_TINT, dp(10)));
        view.setPadding(dp(12), dp(8), dp(12), dp(8));
        return wrap(view);
    }

    private View dayTotalView(Line line) {
        CashierBox.Day day = line.day;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Palette.bordered(Palette.FIELD, dp(12), Palette.LINE, dp(1)));
        card.setPadding(dp(12), dp(8), dp(12), dp(8));

        TextView title = new TextView(this);
        title.setText("إجمالي يوم " + dateFormat.format(day.date));
        title.setTextColor(Palette.BLUE_INK);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        title.setTypeface(null, Typeface.BOLD);
        card.addView(title);

        TextView detail = new TextView(this);
        detail.setText("وارد " + Item.amount(day.incoming)
                + "   •   صادر " + Item.amount(day.spent));
        detail.setTextColor(Palette.MUTED);
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        detail.setPadding(0, dp(4), 0, 0);
        card.addView(detail);

        double net = day.incoming - day.spent;
        TextView netView = new TextView(this);
        netView.setText("صافي اليوم: " + Item.amount(net) + " ج.م");
        netView.setTextColor(net < 0 ? Palette.RED : Palette.GREEN);
        netView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        netView.setTypeface(null, Typeface.BOLD);
        netView.setPadding(0, dp(3), 0, 0);
        card.addView(netView);

        return wrap(card);
    }

    private View reportTotalView(CashierBox.Report snapshot) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Palette.gradient(Palette.BLUE, Palette.BLUE_INK,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        card.setPadding(dp(14), dp(11), dp(14), dp(11));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("إجمالي التقرير");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        title.setTypeface(null, Typeface.BOLD);
        top.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView count = new TextView(this);
        count.setText(snapshot.count + " حركة");
        count.setTextColor(Palette.WHITE_70);
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        top.addView(count);
        card.addView(top);

        TextView net = new TextView(this);
        net.setText("صافي النثريات: " + Item.amount(snapshot.netBox) + " ج.م");
        net.setTextColor(Color.WHITE);
        net.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        net.setTypeface(null, Typeface.BOLD);
        net.setPadding(0, dp(5), 0, 0);
        card.addView(net);

        TextView detail = new TextView(this);
        detail.setText("وارد النثريات " + Item.amount(snapshot.incoming)
                + "  •  صادر النثريات " + Item.amount(snapshot.spent));
        detail.setTextColor(Palette.WHITE_70);
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        detail.setPadding(0, dp(4), 0, 0);
        card.addView(detail);

        return wrap(card);
    }

    private int badgeColor(CashierBox.Row row) {
        return isIncoming(row) ? Palette.GREEN : Palette.RED;
    }

    private int badgeBackground(CashierBox.Row row) {
        return isIncoming(row) ? Palette.GREEN_TINT : Palette.RED_TINT;
    }

    private class ListAdapter extends BaseAdapter {

        private List<Line> items = new ArrayList<Line>();

        void setRows(List<Line> newRows) {
            items = newRows;
            notifyDataSetChanged();
        }

        public int getCount() {
            return items.size();
        }

        public Object getItem(int position) {
            return items.get(position);
        }

        public long getItemId(int position) {
            return position;
        }

        public int getViewTypeCount() {
            return 4;
        }

        public int getItemViewType(int position) {
            return items.get(position).kind;
        }

        public View getView(int position, View convertView, ViewGroup parent) {
            Line line = items.get(position);
            if (line.kind == Line.DAY) {
                return dayView(line);
            }
            if (line.kind == Line.DAY_TOTAL) {
                return dayTotalView(line);
            }
            if (line.kind == Line.REPORT_TOTAL) {
                return reportTotalView(report);
            }
            return rowView(line, convertView);
        }
    }

    private View rowView(Line line, View convertView) {
        LinearLayout holder;
        if (convertView == null) {
            holder = new LinearLayout(this);
            holder.setOrientation(LinearLayout.VERTICAL);
            holder.setPadding(0, dp(3), 0, dp(3));

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Palette.bordered(Palette.CARD, dp(14), Palette.LINE, dp(1)));
            card.setPadding(dp(12), dp(9), dp(12), dp(9));
            holder.addView(card, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            card.addView(top);

            TextView title = new TextView(this);
            title.setId(2201);
            title.setTextColor(Palette.TEXT);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            title.setTypeface(null, Typeface.BOLD);
            title.setMaxLines(1);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            top.addView(title, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView badge = new TextView(this);
            badge.setId(2202);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setPadding(dp(8), dp(3), dp(8), dp(3));
            LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            badgeParams.setMarginStart(dp(8));
            top.addView(badge, badgeParams);

            TextView amounts = new TextView(this);
            amounts.setId(2203);
            amounts.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            amounts.setPadding(0, dp(4), 0, 0);
            card.addView(amounts);

            TextView meta = new TextView(this);
            meta.setId(2204);
            meta.setTextColor(Palette.MUTED);
            meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            meta.setPadding(0, dp(3), 0, 0);
            card.addView(meta);
        } else {
            holder = (LinearLayout) convertView;
        }

        CashierBox.Row row = line.row;
        TextView title = (TextView) holder.findViewById(2201);
        TextView badge = (TextView) holder.findViewById(2202);
        TextView amounts = (TextView) holder.findViewById(2203);
        TextView meta = (TextView) holder.findViewById(2204);

        title.setText(row.typeName + "  •  مستند " + row.documentNo);
        badge.setText(isIncoming(row) ? "وارد" : "صادر");
        badge.setTextColor(badgeColor(row));
        badge.setBackground(Palette.solid(badgeBackground(row), dp(8)));
        amounts.setText(amountsText(row));

        StringBuilder detail = new StringBuilder();
        detail.append(dateFormat.format(row.date));
        detail.append("  •  خزنة ").append(row.wsid);
        detail.append("  •  الموظف: ").append(row.employeeLabel());
        if (row.notes.length() > 0) {
            detail.append("  •  ").append(row.notes);
        }
        meta.setText(detail.toString());
        return holder;
    }
}
