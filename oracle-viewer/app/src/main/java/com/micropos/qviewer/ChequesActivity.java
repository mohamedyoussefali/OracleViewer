package com.micropos.qviewer;

import android.app.Activity;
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
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * "حافظة الشيكات": every cheque written on a customer or supplier account in
 * the open fiscal year — incoming from customers, outgoing to suppliers —
 * with the bank, the due date and a status worked out from that date.
 *
 * Search covers the cheque number, the party, the bank, the amount and the
 * date. The two actions print the whole portfolio or send it as a PDF, and the
 * rows keep the same order as the report: by due date.
 */
public class ChequesActivity extends Activity {

    private static final int FILTER_ALL = 0;
    private static final int FILTER_INCOMING = 1;
    private static final int FILTER_OUTGOING = 2;
    private static final int FILTER_LATE = 3;

    private static final String[] FILTER_LABELS =
            {"كل الشيكات", "وارد", "صادر", "متأخر"};

    private EditText searchBox;
    private TextView status;
    private TextView statusDetail;
    private View statusDot;
    private Button retry;
    private LinearLayout summary;
    private TextView incomingValue;
    private TextView outgoingValue;
    private TextView lateValue;
    private Button printButton;
    private Button shareButton;
    private ListAdapter adapter;
    private final TextView[] chips = new TextView[FILTER_LABELS.length];

    private Cheques.Portfolio portfolio;
    private final List<Cheques.Cheque> visible = new ArrayList<Cheques.Cheque>();
    private int filter = FILTER_ALL;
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

        root.addView(buildActions());
        root.addView(buildSearchBar());
        root.addView(buildFilters());
        root.addView(buildSummary());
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
        title.setText("حافظة الشيكات");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText("وارد من العملاء  •  صادر إلى الموردين  •  " + DbConfig.active());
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

    private View buildActions() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(12), dp(8), dp(12), dp(2));

        printButton = actionButton("طباعة الحافظة", Palette.BLUE);
        printButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                printPortfolio();
            }
        });
        LinearLayout.LayoutParams printParams = new LinearLayout.LayoutParams(0, dp(40), 1f);
        printParams.setMarginEnd(dp(8));
        row.addView(printButton, printParams);

        shareButton = actionButton("إرسال PDF (واتساب)", Palette.MAGENTA_DEEP);
        shareButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                sharePortfolio();
            }
        });
        row.addView(shareButton, new LinearLayout.LayoutParams(0, dp(40), 1f));
        return row;
    }

    private Button actionButton(String label, int color) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        button.setTextColor(color);
        button.setTypeface(null, Typeface.BOLD);
        button.setBackground(Palette.bordered(Palette.CARD, dp(12), Palette.LINE, dp(1)));
        button.setPadding(dp(6), 0, dp(6), 0);
        button.setEnabled(false);
        button.setAlpha(0.45f);
        return button;
    }

    private void printPortfolio() {
        if (portfolio == null) {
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
        manager.print(ChequeReportPdf.jobName(year),
                new ChequeReportPdf.Adapter(this, portfolio, year), attributes);
    }

    private void sharePortfolio() {
        if (portfolio == null) {
            return;
        }
        final Cheques.Portfolio snapshot = portfolio;
        final String year = DbConfig.active();
        toast("جارٍ تجهيز ملف PDF …");
        new Thread(new Runnable() {
            public void run() {
                File file = null;
                String failure = null;
                try {
                    file = ChequeReportPdf.save(ChequesActivity.this, snapshot, year);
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
                        sendPdf(saved, snapshot, year);
                    }
                });
            }
        }).start();
    }

    private void sendPdf(File file, Cheques.Portfolio snapshot, String year) {
        Uri uri = StatementFiles.uriFor(file);

        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("application/pdf");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_SUBJECT, "حافظة الشيكات " + year);
        send.putExtra(Intent.EXTRA_TEXT, "حافظة الشيكات  •  السنة المالية " + year
                + "\nوارد: " + Item.amount(snapshot.incoming) + " ج.م"
                + "  •  صادر: " + Item.amount(snapshot.outgoing) + " ج.م"
                + "  •  متأخر: " + Item.amount(snapshot.late) + " ج.م");
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        try {
            startActivity(Intent.createChooser(send, "إرسال حافظة الشيكات"));
        } catch (Throwable error) {
            toast("لا يوجد تطبيق على الجهاز يمكنه إرسال PDF");
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private View buildSearchBar() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(6));

        searchBox = new EditText(this);
        searchBox.setSingleLine(true);
        searchBox.setHint("رقم الشيك أو العميل أو المورد أو البنك");
        searchBox.setHintTextColor(Palette.MUTED);
        searchBox.setTextColor(Palette.TEXT);
        searchBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        searchBox.setBackground(Palette.bordered(Palette.CARD, dp(12), Palette.LINE, dp(1)));
        searchBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        searchBox.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                applyRows();
            }
        });
        row.addView(searchBox, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private View buildFilters() {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(dp(12), 0, dp(12), dp(6));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        for (int i = 0; i < FILTER_LABELS.length; i++) {
            final int index = i;
            TextView chip = new TextView(this);
            chip.setText(FILTER_LABELS[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(14), dp(8), dp(14), dp(8));
            chip.setClickable(true);
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    filter = index;
                    styleChips();
                    applyRows();
                }
            });
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chipParams.setMarginEnd(dp(8));
            row.addView(chip, chipParams);
            chips[i] = chip;
        }
        scroll.addView(row);
        styleChips();
        return scroll;
    }

    private void styleChips() {
        for (int i = 0; i < chips.length; i++) {
            TextView chip = chips[i];
            if (chip == null) {
                continue;
            }
            boolean active = i == filter;
            chip.setTextColor(active ? Color.WHITE : Palette.MUTED);
            chip.setBackground(active
                    ? Palette.gradient(Palette.BLUE, Palette.MAGENTA,
                    GradientDrawable.Orientation.LEFT_RIGHT, dp(14))
                    : Palette.bordered(Palette.CARD, dp(14), Palette.LINE, dp(1)));
        }
    }

    private View buildSummary() {
        summary = new LinearLayout(this);
        summary.setOrientation(LinearLayout.VERTICAL);
        summary.setBackground(Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
        summary.setElevation(dp(1));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(12), dp(2), dp(12), dp(8));
        summary.setLayoutParams(params);
        summary.setPadding(dp(12), dp(12), dp(12), dp(12));
        summary.setVisibility(View.GONE);

        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);

        incomingValue = summaryValue(Palette.GREEN);
        outgoingValue = summaryValue(Palette.RED);
        lateValue = summaryValue(Palette.MAGENTA_DEEP);

        tiles.addView(summaryTile("إجمالي الوارد", incomingValue), weightParamsWithEnd());
        tiles.addView(summaryTile("إجمالي الصادر", outgoingValue), weightParamsWithEnd());
        tiles.addView(summaryTile("متأخرة", lateValue), weightParams());
        summary.addView(tiles);
        return summary;
    }

    private LinearLayout.LayoutParams weightParams() {
        return new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private LinearLayout.LayoutParams weightParamsWithEnd() {
        LinearLayout.LayoutParams params = weightParams();
        params.setMarginEnd(dp(8));
        return params;
    }

    private TextView summaryValue(int color) {
        TextView value = new TextView(this);
        value.setTextColor(color);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        value.setTypeface(null, Typeface.BOLD);
        value.setPadding(0, dp(2), 0, 0);
        return value;
    }

    private LinearLayout summaryTile(String label, TextView value) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setBackground(Palette.solid(Palette.FIELD, dp(12)));
        tile.setPadding(dp(10), dp(8), dp(10), dp(8));

        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setTextColor(Palette.MUTED);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tile.addView(caption);
        tile.addView(value);
        return tile;
    }

    private View buildStatus() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), 0, dp(16), dp(6));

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
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        status.setMaxLines(1);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        lines.addView(status);

        statusDetail = new TextView(this);
        statusDetail.setTextColor(Palette.RED);
        statusDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        statusDetail.setMaxLines(2);
        statusDetail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        statusDetail.setVisibility(View.GONE);
        lines.addView(statusDetail);

        retry = new Button(this);
        retry.setText("إعادة المحاولة");
        retry.setAllCaps(false);
        retry.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        retry.setTextColor(Color.WHITE);
        retry.setBackground(Palette.solid(Palette.RED, dp(10)));
        retry.setPadding(dp(12), 0, dp(12), 0);
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                reload();
            }
        });
        LinearLayout.LayoutParams retryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        retryParams.setMarginStart(dp(8));
        row.addView(retry, retryParams);

        return row;
    }

    private View buildEmpty() {
        LinearLayout empty = new LinearLayout(this);
        empty.setOrientation(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        empty.setPadding(dp(24), dp(40), dp(24), dp(24));

        TextView title = new TextView(this);
        title.setText("لا توجد شيكات مطابقة");
        title.setTextColor(Palette.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        empty.addView(title);

        TextView hint = new TextView(this);
        hint.setText("غيّر البحث أو الفلتر، أو تأكد من السنة المالية المفتوحة");
        hint.setTextColor(Palette.MUTED);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(6), 0, 0);
        empty.addView(hint);

        return empty;
    }

    private void reload() {
        loading = true;
        loadError = null;
        retry.setVisibility(View.GONE);
        applyRows();

        new Thread(new Runnable() {
            public void run() {
                Cheques.Portfolio loaded = null;
                Throwable failure = null;
                try {
                    loaded = Cheques.load();
                } catch (Throwable error) {
                    failure = error;
                }
                final Cheques.Portfolio result = loaded;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loading = false;
                        if (result != null) {
                            portfolio = result;
                            loadError = null;
                        } else {
                            loadError = OracleSource.describeError(error);
                        }
                        applyRows();
                    }
                });
            }
        }).start();
    }

    private void applyRows() {
        visible.clear();
        String term = searchBox == null ? "" : searchBox.getText().toString();

        if (portfolio != null) {
            for (Cheques.Cheque cheque : portfolio.cheques) {
                if (!matchesFilter(cheque) || !cheque.matches(term)) {
                    continue;
                }
                visible.add(cheque);
            }

            summary.setVisibility(View.VISIBLE);
            incomingValue.setText(Item.amount(portfolio.incoming));
            outgoingValue.setText(Item.amount(portfolio.outgoing));
            lateValue.setText(Item.amount(portfolio.late));
        } else {
            summary.setVisibility(View.GONE);
        }

        adapter.setRows(visible);

        if (loadError != null) {
            status.setText("تعذر تحميل حافظة الشيكات");
            status.setTextColor(Palette.TEXT);
            statusDetail.setText(loadError);
            statusDetail.setVisibility(View.VISIBLE);
            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
            retry.setVisibility(View.VISIBLE);
        } else if (loading) {
            status.setText("جارٍ تحميل الشيكات …");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else if (portfolio != null) {
            double total = 0d;
            for (Cheques.Cheque cheque : visible) {
                total += cheque.amount;
            }
            status.setText(String.format(Locale.US, "%d شيك  •  الإجمالي %s ج.م",
                    visible.size(), Item.amount(total)));
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
        } else {
            status.setText("جارٍ تجهيز الحافظة …");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.MUTED, dp(3)));
        }

        boolean ready = portfolio != null;
        if (printButton != null) {
            printButton.setEnabled(ready);
            printButton.setAlpha(ready ? 1f : 0.45f);
        }
        if (shareButton != null) {
            shareButton.setEnabled(ready);
            shareButton.setAlpha(ready ? 1f : 0.45f);
        }
    }

    private boolean matchesFilter(Cheques.Cheque cheque) {
        if (filter == FILTER_INCOMING) {
            return cheque.isIncoming();
        }
        if (filter == FILTER_OUTGOING) {
            return !cheque.isIncoming();
        }
        if (filter == FILTER_LATE) {
            return cheque.isLate();
        }
        return true;
    }

    private int statusBackground(int status) {
        if (status == Cheques.LATE) {
            return Palette.RED_TINT;
        }
        if (status == Cheques.SOON) {
            return Palette.MAGENTA_TINT;
        }
        if (status == Cheques.NO_DATE) {
            return Palette.FIELD;
        }
        return Palette.GREEN_TINT;
    }

    private int statusColor(int status) {
        if (status == Cheques.LATE) {
            return Palette.RED;
        }
        if (status == Cheques.SOON) {
            return Palette.MAGENTA_DEEP;
        }
        if (status == Cheques.NO_DATE) {
            return Palette.MUTED;
        }
        return Palette.GREEN;
    }

    private class ListAdapter extends BaseAdapter {

        private List<Cheques.Cheque> items = new ArrayList<Cheques.Cheque>();

        void setRows(List<Cheques.Cheque> newRows) {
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

        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout holder;
            if (convertView == null) {
                holder = new LinearLayout(ChequesActivity.this);
                holder.setOrientation(LinearLayout.VERTICAL);
                holder.setPadding(0, dp(4), 0, dp(4));

                LinearLayout card = new LinearLayout(ChequesActivity.this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
                card.setElevation(dp(1));
                card.setPadding(dp(14), dp(11), dp(14), dp(10));
                holder.addView(card, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

                LinearLayout top = new LinearLayout(ChequesActivity.this);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);
                card.addView(top);

                TextView number = new TextView(ChequesActivity.this);
                number.setId(7001);
                number.setTextColor(Palette.TEXT);
                number.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                number.setTypeface(null, Typeface.BOLD);
                top.addView(number, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView amount = new TextView(ChequesActivity.this);
                amount.setId(7002);
                amount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                amount.setTypeface(null, Typeface.BOLD);
                top.addView(amount);

                TextView party = new TextView(ChequesActivity.this);
                party.setId(7003);
                party.setTextColor(Palette.TEXT);
                party.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                party.setPadding(0, dp(5), 0, 0);
                card.addView(party);

                LinearLayout metaRow = new LinearLayout(ChequesActivity.this);
                metaRow.setOrientation(LinearLayout.HORIZONTAL);
                metaRow.setGravity(Gravity.CENTER_VERTICAL);
                metaRow.setPadding(0, dp(5), 0, 0);
                card.addView(metaRow);

                TextView meta = new TextView(ChequesActivity.this);
                meta.setId(7004);
                meta.setTextColor(Palette.MUTED);
                meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                meta.setMaxLines(2);
                metaRow.addView(meta, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView state = new TextView(ChequesActivity.this);
                state.setId(7005);
                state.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
                state.setTypeface(null, Typeface.BOLD);
                state.setPadding(dp(10), dp(4), dp(10), dp(4));
                LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                stateParams.setMarginStart(dp(8));
                metaRow.addView(state, stateParams);
            } else {
                holder = (LinearLayout) convertView;
            }

            Cheques.Cheque cheque = items.get(position);
            TextView number = (TextView) holder.findViewById(7001);
            TextView amount = (TextView) holder.findViewById(7002);
            TextView party = (TextView) holder.findViewById(7003);
            TextView meta = (TextView) holder.findViewById(7004);
            TextView state = (TextView) holder.findViewById(7005);

            number.setText("شيك رقم " + cheque.numberLabel());
            amount.setText(Item.amount(cheque.amount) + " ج.م");
            amount.setTextColor(cheque.isIncoming() ? Palette.GREEN : Palette.RED);
            party.setText(cheque.partyCaption() + ": "
                    + (cheque.party.length() > 0 ? cheque.party : "بدون اسم"));

            StringBuilder detail = new StringBuilder();
            detail.append("البنك: ").append(cheque.bank.length() > 0 ? cheque.bank : "—");
            detail.append("  •  الاستحقاق: ");
            detail.append(cheque.dueDate == null ? "—" : dateFormat.format(cheque.dueDate));
            detail.append("  •  مستند ").append(cheque.documentNo);
            if (cheque.orderTo.length() > 0) {
                detail.append("  •  ").append(cheque.orderTo);
            }
            meta.setText(detail.toString());

            state.setText(cheque.statusLabel());
            state.setTextColor(statusColor(cheque.status));
            state.setBackground(Palette.solid(statusBackground(cheque.status), dp(9)));
            return holder;
        }
    }
}
