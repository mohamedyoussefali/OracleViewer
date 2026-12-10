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
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * "كشف حساب العميل": the customer's whole account — opening balance,
 * purchases, purchase returns and cash payments — with the balance after every
 * movement, plus a search box and type filters for finding earlier payments.
 *
 * Opened from the home screen: the customer is chosen in
 * {@link CustomerPickerActivity} first.
 */
public class CustomerStatementActivity extends Activity {

    private static final int REQ_PICK = 401;

    static final String EXTRA_CODE = "customer_code";
    static final String EXTRA_NAME = "customer_name";

    private static final int FILTER_ALL = 0;
    private static final int FILTER_PAYMENTS = 1;
    private static final int FILTER_PURCHASES = 2;
    private static final int FILTER_RETURNS = 3;

    private static final String[] FILTER_LABELS = {"كل الحركات", "وارد نقدية", "المبيعات", "مرتجع مبيعات"};

    private int customerCode;
    private String customerName = "";

    private TextView subtitle;
    private EditText searchBox;
    private TextView status;
    private TextView statusDetail;
    private View statusDot;
    private Button retry;
    private LinearLayout summary;
    private TextView purchasesValue;
    private TextView returnsValue;
    private TextView paymentsValue;
    private TextView balanceValue;
    private TextView balanceNote;
    private ListAdapter adapter;
    private Button printButton;
    private Button shareButton;
    private final TextView[] chips = new TextView[FILTER_LABELS.length];

    private CustomerStatement.Statement statement;
    private final List<CustomerStatement.Entry> visible = new ArrayList<CustomerStatement.Entry>();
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

        customerCode = getIntent().getIntExtra(EXTRA_CODE, 0);
        String name = getIntent().getStringExtra(EXTRA_NAME);
        customerName = name == null ? "" : name;

        setContentView(buildScreen());

        if (customerCode <= 0) {
            pickCustomer();
        } else {
            loadStatement();
        }
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** No customer given (entry from the home screen): choose one first. */
    private void pickCustomer() {
        searchBox.setEnabled(false);
        startActivityForResult(
                new Intent(this, CustomerPickerActivity.class), REQ_PICK);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK) {
            return;
        }
        if (resultCode != RESULT_OK || data == null
                || data.getIntExtra(CustomerPickerActivity.EXTRA_CODE, 0) <= 0) {
            finish();
            return;
        }
        customerCode = data.getIntExtra(CustomerPickerActivity.EXTRA_CODE, 0);
        String name = data.getStringExtra(CustomerPickerActivity.EXTRA_NAME);
        customerName = name == null ? "" : name;
        searchBox.setEnabled(true);
        if (subtitle != null) {
            subtitle.setText(accountLine());
        }
        loadStatement();
    }

    private String accountLine() {
        if (customerCode <= 0) {
            return "اختر عميلًا لعرض حسابه";
        }
        String label = customerName.length() > 0 ? customerName : "عميل بدون اسم";
        return label + "  •  كود " + customerCode;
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
        title.setText("كشف حساب العميل");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        subtitle = new TextView(this);
        subtitle.setText(accountLine());
        subtitle.setMaxLines(1);
        subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        subtitle.setTextColor(Palette.WHITE_70);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        subtitle.setPadding(0, dp(3), 0, 0);
        titles.addView(subtitle);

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

    /** Print the account, or send it as a PDF (WhatsApp and any other app). */
    private View buildActions() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(12), dp(8), dp(12), dp(2));

        printButton = actionButton("طباعة كشف الحساب", Palette.BLUE);
        printButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                printStatement();
            }
        });
        LinearLayout.LayoutParams printParams = new LinearLayout.LayoutParams(
                0, dp(40), 1f);
        printParams.setMarginEnd(dp(8));
        row.addView(printButton, printParams);

        shareButton = actionButton("إرسال PDF (واتساب)", Palette.MAGENTA_DEEP);
        shareButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                shareStatement();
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

    private void printStatement() {
        if (statement == null) {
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
        manager.print(CustomerStatementPdf.jobName(statement, year),
                new CustomerStatementPdf.Adapter(this, statement, year), attributes);
    }

    private void shareStatement() {
        if (statement == null) {
            return;
        }
        final CustomerStatement.Statement snapshot = statement;
        final String year = DbConfig.active();
        toast("جارٍ تجهيز ملف PDF …");
        new Thread(new Runnable() {
            public void run() {
                File file = null;
                String failure = null;
                try {
                    file = CustomerStatementPdf.save(CustomerStatementActivity.this, snapshot, year);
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

    /** Hands the PDF to the share sheet, where WhatsApp is the usual choice. */
    private void sendPdf(File file, CustomerStatement.Statement snapshot) {
        Uri uri = StatementFiles.uriFor(file);
        String name = CustomerStatementPdf.displayName(snapshot);

        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("application/pdf");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_SUBJECT, "كشف حساب " + name);
        send.putExtra(Intent.EXTRA_TEXT, "كشف حساب العميل " + name
                + " (كود " + snapshot.code + ")  •  السنة المالية " + DbConfig.active()
                + "\nالرصيد المستحق: " + Item.amount(snapshot.balance()) + " ج.م");
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        try {
            startActivity(Intent.createChooser(send, "إرسال كشف الحساب"));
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
        searchBox.setHint("بحث في الحركات: رقم المستند أو ملاحظة أو مبلغ");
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

        purchasesValue = summaryValue();
        returnsValue = summaryValue();
        paymentsValue = summaryValue();

        tiles.addView(summaryTile("المبيعات", purchasesValue), weightParamsWithEnd());
        tiles.addView(summaryTile("مرتجع مبيعات", returnsValue), weightParamsWithEnd());
        tiles.addView(summaryTile("وارد نقدية", paymentsValue), weightParams());
        summary.addView(tiles);

        LinearLayout balanceBlock = new LinearLayout(this);
        balanceBlock.setOrientation(LinearLayout.VERTICAL);
        balanceBlock.setBackground(Palette.solid(Palette.BLUE_TINT, dp(12)));
        balanceBlock.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams blockParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blockParams.topMargin = dp(10);
        summary.addView(balanceBlock, blockParams);

        TextView balanceCaption = new TextView(this);
        balanceCaption.setText("الرصيد المستحق على العميل");
        balanceCaption.setTextColor(Palette.MUTED);
        balanceCaption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        balanceBlock.addView(balanceCaption);

        balanceValue = new TextView(this);
        balanceValue.setTextColor(Palette.BLUE_INK);
        balanceValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        balanceValue.setTypeface(null, Typeface.BOLD);
        balanceValue.setPadding(0, dp(2), 0, 0);
        balanceBlock.addView(balanceValue);

        balanceNote = new TextView(this);
        balanceNote.setTextColor(Palette.MUTED);
        balanceNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        balanceNote.setPadding(0, dp(2), 0, 0);
        balanceBlock.addView(balanceNote);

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

    private TextView summaryValue() {
        TextView value = new TextView(this);
        value.setTextColor(Palette.TEXT);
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
                loadStatement();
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
        title.setText("لا توجد حركات مطابقة");
        title.setTextColor(Palette.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        empty.addView(title);

        TextView hint = new TextView(this);
        hint.setText("غيّر البحث أو الفلتر، أو اضغط «إعادة المحاولة» لو لم تُحمَّل البيانات");
        hint.setTextColor(Palette.MUTED);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(6), 0, 0);
        empty.addView(hint);

        return empty;
    }

    private void loadStatement() {
        if (customerCode <= 0) {
            return;
        }
        loading = true;
        loadError = null;
        retry.setVisibility(View.GONE);
        applyRows();

        new Thread(new Runnable() {
            public void run() {
                CustomerStatement.Statement loaded = null;
                Throwable failure = null;
                try {
                    loaded = CustomerStatement.load(customerCode);
                } catch (Throwable error) {
                    failure = error;
                }
                final CustomerStatement.Statement result = loaded;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loading = false;
                        if (result != null) {
                            statement = result;
                            if (result.name != null && result.name.length() > 0) {
                                customerName = result.name;
                                subtitle.setText(accountLine());
                            }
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
        String term = searchBox == null ? "" : searchBox.getText().toString().trim().toLowerCase(Locale.US);

        if (statement != null) {
            if (filter == FILTER_ALL && Math.abs(statement.opening) >= 0.005) {
                visible.add(new CustomerStatement.Entry(CustomerStatement.OPENING, 0,
                        null, statement.opening, "رصيد مرحَّل من قبل", statement.opening));
            }
            for (CustomerStatement.Entry entry : statement.entries) {
                if (!matchesFilter(entry) || !matchesTerm(entry, term)) {
                    continue;
                }
                visible.add(entry);
            }

            summary.setVisibility(View.VISIBLE);
            purchasesValue.setText(Item.amount(statement.purchases));
            returnsValue.setText(Item.amount(statement.returns));
            paymentsValue.setText(Item.amount(statement.payments));

            double balance = statement.balance();
            balanceValue.setText(Item.amount(balance) + " ج.م");
            if (balance > 0.005) {
                balanceNote.setText("مستحق على العميل");
                balanceValue.setTextColor(Palette.RED);
            } else if (balance < -0.005) {
                balanceNote.setText("مدفوع مقدمًا للعميل — لا مستحقات عليه");
                balanceValue.setTextColor(Palette.GREEN);
            } else {
                balanceNote.setText("الحساب مسدَّد بالكامل");
                balanceValue.setTextColor(Palette.BLUE_INK);
            }
        } else {
            summary.setVisibility(View.GONE);
        }

        adapter.setRows(visible);

        if (loadError != null) {
            status.setText("تعذر تحميل كشف الحساب");
            status.setTextColor(Palette.TEXT);
            statusDetail.setText(loadError);
            statusDetail.setVisibility(View.VISIBLE);
            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
            retry.setVisibility(View.VISIBLE);
        } else if (loading) {
            status.setText("جارٍ تحميل كشف الحساب …");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else if (statement != null) {
            status.setText(String.format(Locale.US, "%d حركة  •  آخر تحديث %s",
                    visible.size(),
                    new SimpleDateFormat("HH:mm", Locale.US).format(new Date())));
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
        } else {
            status.setText("اختر عميلًا لعرض كشف حسابه");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.MUTED, dp(3)));
        }

        boolean ready = statement != null;
        if (printButton != null) {
            printButton.setEnabled(ready);
            printButton.setAlpha(ready ? 1f : 0.45f);
        }
        if (shareButton != null) {
            shareButton.setEnabled(ready);
            shareButton.setAlpha(ready ? 1f : 0.45f);
        }
    }

    private boolean matchesFilter(CustomerStatement.Entry entry) {
        if (filter == FILTER_PAYMENTS) {
            return entry.isPayment();
        }
        if (filter == FILTER_PURCHASES) {
            return entry.isPurchase();
        }
        if (filter == FILTER_RETURNS) {
            return entry.isPurchaseReturn();
        }
        return true;
    }

    private boolean matchesTerm(CustomerStatement.Entry entry, String term) {
        if (term.length() == 0) {
            return true;
        }
        if (String.valueOf(entry.documentNo).contains(term)) {
            return true;
        }
        if (entry.notes.toLowerCase(Locale.US).contains(term)) {
            return true;
        }
        if (entry.date != null && dateFormat.format(entry.date).contains(term)) {
            return true;
        }
        if (Item.money(entry.amount).contains(term)) {
            return true;
        }
        if (entry.hasCheque() && entry.chequeLine().contains(term)) {
            return true;
        }
        return entry.label().toLowerCase(Locale.US).contains(term);
    }

    private class ListAdapter extends BaseAdapter {

        private List<CustomerStatement.Entry> items = new ArrayList<CustomerStatement.Entry>();

        void setRows(List<CustomerStatement.Entry> newRows) {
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
            LinearLayout row;
            if (convertView == null) {
                row = new LinearLayout(CustomerStatementActivity.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(12), dp(4), dp(12), dp(4));
                row.setBackground(Palette.bordered(Palette.CARD, dp(14), Palette.LINE, dp(1)));

                LinearLayout top = new LinearLayout(CustomerStatementActivity.this);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);
                top.setPadding(dp(12), dp(10), dp(12), 0);
                row.addView(top);

                TextView label = new TextView(CustomerStatementActivity.this);
                label.setId(5001);
                label.setTextColor(Palette.TEXT);
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                label.setTypeface(null, Typeface.BOLD);
                top.addView(label, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView amount = new TextView(CustomerStatementActivity.this);
                amount.setId(5002);
                amount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                amount.setTypeface(null, Typeface.BOLD);
                top.addView(amount);

                TextView meta = new TextView(CustomerStatementActivity.this);
                meta.setId(5003);
                meta.setTextColor(Palette.MUTED);
                meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                meta.setPadding(dp(12), dp(3), dp(12), dp(8));
                row.addView(meta);

                TextView running = new TextView(CustomerStatementActivity.this);
                running.setId(5004);
                running.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
                running.setBackground(Palette.solid(Palette.FIELD, 0));
                running.setPadding(dp(12), dp(6), dp(12), dp(7));
                row.addView(running);
            } else {
                row = (LinearLayout) convertView;
            }

            CustomerStatement.Entry entry = items.get(position);
            TextView label = (TextView) row.findViewById(5001);
            TextView amount = (TextView) row.findViewById(5002);
            TextView meta = (TextView) row.findViewById(5003);
            TextView running = (TextView) row.findViewById(5004);

            label.setText(entry.label());
            amount.setText(Item.amount(entry.amount) + " ج.م");

            if (entry.type == CustomerStatement.OPENING) {
                label.setTextColor(Palette.BLUE_INK);
                amount.setTextColor(Palette.BLUE_INK);
                meta.setText(entry.notes);
                running.setTextColor(Palette.MUTED);
            } else if (entry.isPurchase()) {
                label.setTextColor(Palette.TEXT);
                amount.setTextColor(Palette.RED);
                meta.setText("مستند " + entry.documentNo + "  •  "
                        + dateFormat.format(entry.date)
                        + (entry.notes.length() > 0 ? "  •  " + entry.notes : ""));
                running.setTextColor(Palette.RED);
            } else {
                label.setTextColor(entry.isPayment() ? Palette.MAGENTA_DEEP : Palette.BLUE);
                amount.setTextColor(Palette.GREEN);
                String detail = "مستند " + entry.documentNo + "  •  "
                        + dateFormat.format(entry.date);
                if (entry.hasCheque()) {
                    detail += "\n" + entry.chequeLine();
                }
                if (entry.notes.length() > 0) {
                    detail += "  •  " + entry.notes;
                }
                meta.setText(detail);
                running.setTextColor(Palette.GREEN);
            }

            running.setText((entry.type == CustomerStatement.OPENING
                    ? "الرصيد الافتتاحي: " : "الرصيد بعد الحركة: ")
                    + Item.amount(entry.balance) + " ج.م");
            return row;
        }
    }
}
