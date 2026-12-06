package com.micropos.qviewer;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Read-only item lookup: search by code/barcode, name, supplier, price or
 * quantity, and scan a barcode with the phone camera.
 *
 * Rows always come from the fixed Oracle connection (see {@link DbConfig});
 * the snapshot packaged from S2026.sql is only shown when the server cannot
 * be reached, so the app stays usable offline.
 */
public class MainActivity extends Activity {

    private static final int REQ_SCAN = 101;
    private static final int REQ_CAMERA = 102;

    /** The four totals shown on every item card: purchases, sales and their returns. */
    private static final String[] MOVEMENT_LABELS = {
            "إجمالي المشتريات", "إجمالي المبيعات",
            "مرتجع المشتريات", "مرتجع المبيعات"};
    private static final int[] MOVEMENT_LABEL_IDS = {2001, 2002, 2003, 2004};
    private static final int[] MOVEMENT_VALUE_IDS = {2101, 2102, 2103, 2104};
    /** Purchases in the logo blue, sales in the logo magenta, returns in their deep tones. */
    private static final int[] MOVEMENT_COLORS = {
            Palette.BLUE, Palette.MAGENTA, Palette.BLUE_DEEP, Palette.MAGENTA_DEEP};

    /** The screen re-reads Oracle on this interval so stock/price changes appear live. */
    private static final long AUTO_REFRESH_MS = 15000;

    private EditText searchBox;
    private TextView status;
    private TextView statusDetail;
    private View statusDot;
    private ListAdapter adapter;
    private ListView listView;
    private String pendingScanCode;

    private List<Item> rows = new ArrayList<Item>();
    private boolean live;
    private boolean loading;
    private boolean syncing;
    private String loadError;
    private long lastLoad;
    private int loadToken;

    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private final Runnable autoRefresh = new Runnable() {
        public void run() {
            if (!loading && !syncing) {
                reload(true);
            }
            refreshHandler.postDelayed(this, AUTO_REFRESH_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().setStatusBarColor(Palette.BLUE_INK);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);

        DbConfig.init(this);
        rows = snapshotRows();

        setContentView(buildScreen());
        runSearch("");
        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!loading && !syncing) {
            reload(live);
        }
        refreshHandler.removeCallbacks(autoRefresh);
        refreshHandler.postDelayed(autoRefresh, AUTO_REFRESH_MS);
    }

    @Override
    protected void onPause() {
        refreshHandler.removeCallbacks(autoRefresh);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        refreshHandler.removeCallbacks(autoRefresh);
        super.onDestroy();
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

        root.addView(buildSearchBar());
        root.addView(buildStatus());

        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setCacheColorHint(Color.TRANSPARENT);
        listView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        listView.setPadding(dp(12), dp(4), dp(12), dp(10));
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

        ImageView logo = new ImageView(this);
        logo.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        logo.setBackground(Palette.solid(Color.WHITE, dp(10)));
        logo.setPadding(dp(3), dp(3), dp(3), dp(3));
        line.addView(logo, new LinearLayout.LayoutParams(dp(36), dp(36)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titlesParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titlesParams.setMarginStart(dp(12));
        line.addView(titles, titlesParams);

        TextView title = new TextView(this);
        title.setText("استعلام الأصناف");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText("كود  •  اسم  •  مورد  •  سعر  •  كمية");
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

    /**
     * Translucent pill on the blue header that returns to the home screen:
     * an arrow pointing back (rightwards, as the layout is RTL) and its label.
     */
    private View buildBackButton() {
        LinearLayout back = new LinearLayout(this);
        back.setOrientation(LinearLayout.HORIZONTAL);
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setBackground(Palette.bordered(Palette.WHITE_15, dp(19), Palette.WHITE_35, dp(1)));
        back.setPadding(dp(13), 0, dp(13), 0);
        back.setClickable(true);
        back.setFocusable(true);
        back.setContentDescription("رجوع إلى الصفحة الرئيسية");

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
        back.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, android.view.MotionEvent event) {
                int action = event.getAction();
                if (action == android.view.MotionEvent.ACTION_DOWN) {
                    v.setAlpha(0.72f);
                } else if (action == android.view.MotionEvent.ACTION_UP
                        || action == android.view.MotionEvent.ACTION_CANCEL) {
                    v.setAlpha(1f);
                }
                return false;
            }
        });

        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        backParams.setMarginStart(dp(10));
        back.setLayoutParams(backParams);
        return back;
    }

    private View buildSearchBar() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(8));
        row.setBackgroundColor(Palette.BG);

        searchBox = new EditText(this);
        searchBox.setSingleLine(true);
        searchBox.setHint("كود / باركود أو اسم صنف أو مورد");
        searchBox.setHintTextColor(Palette.MUTED);
        searchBox.setTextColor(Palette.TEXT);
        searchBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        searchBox.setBackground(Palette.bordered(Palette.CARD, dp(12), Palette.LINE, dp(1)));
        searchBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                if (pendingScanCode == null) {
                    runSearch(s.toString());
                }
            }
        });
        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(searchBox, boxParams);

        Button scan = new Button(this);
        scan.setText("مسح باركود");
        scan.setAllCaps(false);
        scan.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        scan.setTypeface(null, Typeface.BOLD);
        scan.setTextColor(Color.WHITE);
        scan.setPadding(dp(14), 0, dp(14), 0);
        scan.setBackground(Palette.gradient(Palette.MAGENTA, Palette.MAGENTA_DEEP,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(12)));
        LinearLayout.LayoutParams scanParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        scanParams.setMarginStart(dp(8));
        scan.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startScan();
            }
        });
        row.addView(scan, scanParams);

        return row;
    }

    private View buildStatus() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(2), dp(16), dp(6));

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
        statusDetail.setPadding(0, dp(2), 0, 0);
        statusDetail.setVisibility(View.GONE);
        lines.addView(statusDetail);

        return row;
    }

    private View buildEmpty() {
        LinearLayout empty = new LinearLayout(this);
        empty.setOrientation(LinearLayout.VERTICAL);
        // Near the top, so the message stays visible above the keyboard.
        empty.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        empty.setPadding(dp(24), dp(56), dp(24), dp(24));

        TextView title = new TextView(this);
        title.setText("لا توجد نتائج مطابقة");
        title.setTextColor(Palette.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        empty.addView(title);

        TextView hint = new TextView(this);
        hint.setText("جرّب كودًا أو اسمًا آخر، أو امسح باركود الصنف");
        hint.setTextColor(Palette.MUTED);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(6), 0, 0);
        empty.addView(hint);

        return empty;
    }

    private void setDot(int color) {
        statusDot.setBackground(Palette.solid(color, dp(3)));
    }

    private void runSearch(String term) {
        List<Item> found = Item.search(rows, term);
        adapter.setRows(found);
        String count = String.format(Locale.US, "%d نتيجة", found.size());
        if (loadError != null) {
            String suffix = live ? "  •  آخر بيانات محفوظة"
                    : (DbConfig.supportsSnapshot()
                            ? "  •  نسخة محلية"
                            : "  •  لا توجد بيانات محفوظة لهذه السنة");
            status.setText(count + suffix);
            status.setTextColor(Palette.TEXT);
            statusDetail.setText("تعذر التحديث: " + loadError);
            statusDetail.setVisibility(View.VISIBLE);
            setDot(Palette.RED);
        } else if (live) {
            String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(lastLoad));
            status.setText(count + "  •  آخر تحديث " + time + "  •  تحديث تلقائي");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            setDot(Palette.GREEN);
        } else if (loading) {
            status.setText(count + "  •  جارٍ تحديث البيانات …");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            setDot(Palette.BLUE);
        } else {
            status.setText(count + "  •  نسخة محلية");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            setDot(Palette.MUTED);
        }
    }

    private void reload() {
        reload(false);
    }

    /**
     * Re-reads the items table.
     *
     * A silent reload is the automatic 15-second refresh: the list keeps the
     * current rows and timestamp until fresh data arrives, so scrolling and
     * typing are not interrupted. A loud reload is the first load / explicit
     * retry and clears the previous error message.
     */
    private void reload(boolean silent) {
        if (silent) {
            syncing = true;
        } else {
            loading = true;
            loadError = null;
        }
        final int token = ++loadToken;
        runSearch(searchBox.getText().toString());

        new Thread(new Runnable() {
            public void run() {
                try {
                    final List<Item> loaded = OracleSource.load();
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (token != loadToken) {
                                return;
                            }
                            rows = loaded;
                            live = true;
                            loading = false;
                            syncing = false;
                            loadError = null;
                            lastLoad = System.currentTimeMillis();
                            runSearch(searchBox.getText().toString());
                        }
                    });
                } catch (final Throwable error) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (token != loadToken) {
                                return;
                            }
                            loading = false;
                            syncing = false;
                            loadError = OracleSource.describeError(error);
                            if (!live || rows.isEmpty()) {
                                live = false;
                                rows = snapshotRows();
                            }
                            runSearch(searchBox.getText().toString());
                        }
                    });
                }
            }
        }).start();
    }

    /** The packaged rows belong to S2026 only; other years start empty offline. */
    private List<Item> snapshotRows() {
        return DbConfig.supportsSnapshot()
                ? Item.fromSnapshot(this) : new ArrayList<Item>();
    }

    private void startScan() {
        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
            return;
        }
        openScanner();
    }

    private void openScanner() {
        Intent intent = new Intent(this, ScanActivity.class);
        startActivityForResult(intent, REQ_SCAN);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] granted) {
        if (code == REQ_CAMERA) {
            if (granted.length > 0 && granted[0] == PackageManager.PERMISSION_GRANTED) {
                openScanner();
            } else {
                Toast.makeText(this, "بدون إذن الكاميرا لا يمكن قراءة الباركود",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_SCAN) {
            return;
        }
        if (resultCode != RESULT_OK || data == null) {
            return;
        }
        String code = data.getStringExtra(ScanActivity.EXTRA_CODE);
        if (code == null || code.length() == 0) {
            return;
        }
        pendingScanCode = code;
        searchBox.setText(code);
        searchBox.setSelection(code.length());
        pendingScanCode = null;
        runSearch(code);

        Item match = Item.byCode(rows, code);
        if (match == null) {
            Toast.makeText(this, "الكود " + code + " غير موجود في البيانات الحالية",
                    Toast.LENGTH_LONG).show();
        }
    }

    private class ListAdapter extends BaseAdapter {

        private List<Item> items = new ArrayList<Item>();

        void setRows(List<Item> newRows) {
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
            LinearLayout card;
            if (convertView == null) {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(0, dp(5), 0, dp(5));

                card = new LinearLayout(MainActivity.this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
                card.setElevation(dp(1));
                card.setPadding(dp(14), dp(12), dp(14), dp(12));
                row.addView(card, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                LinearLayout top = new LinearLayout(MainActivity.this);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);

                TextView name = new TextView(MainActivity.this);
                name.setId(1001);
                name.setTextColor(Palette.TEXT);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
                name.setTypeface(null, Typeface.BOLD);
                top.addView(name, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView state = new TextView(MainActivity.this);
                state.setId(1005);
                state.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                state.setTypeface(null, Typeface.BOLD);
                state.setGravity(Gravity.CENTER);
                state.setPadding(dp(8), dp(3), dp(8), dp(3));
                LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                stateParams.setMarginStart(dp(8));
                top.addView(state, stateParams);

                card.addView(top);

                TextView meta = new TextView(MainActivity.this);
                meta.setId(1002);
                meta.setTextColor(Palette.MUTED);
                meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                meta.setPadding(0, dp(4), 0, 0);
                card.addView(meta);

                LinearLayout metrics = new LinearLayout(MainActivity.this);
                metrics.setOrientation(LinearLayout.HORIZONTAL);
                metrics.setPadding(0, dp(10), 0, 0);

                LinearLayout priceTile = metricTile("سعر البيع", 1003);
                LinearLayout.LayoutParams priceParams = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                priceParams.setMarginEnd(dp(8));
                metrics.addView(priceTile, priceParams);

                metrics.addView(metricTile("الكمية الحالية", 1004),
                        new LinearLayout.LayoutParams(
                                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                card.addView(metrics);

                LinearLayout.LayoutParams gridParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                gridParams.topMargin = dp(8);
                card.addView(buildMovements(), gridParams);
            } else {
                row = (LinearLayout) convertView;
                card = (LinearLayout) row.getChildAt(0);
            }

            Item item = items.get(position);
            String code = "كود " + item.code;
            if (item.barcode.length() > 0 && !item.barcode.equals(item.code)) {
                code += "  •  باركود " + item.barcode;
            }
            code += "  •  " + (item.supplier.length() > 0 ? item.supplier : "بدون مورد");

            ((TextView) row.findViewById(1001)).setText(item.name);
            ((TextView) row.findViewById(1002)).setText(code);

            TextView state = (TextView) row.findViewById(1005);
            if (item.qty > 0) {
                state.setText("متوفر");
                state.setTextColor(Palette.GREEN);
                state.setBackground(Palette.solid(Palette.GREEN_TINT, dp(8)));
            } else {
                state.setText("غير متوفر");
                state.setTextColor(Palette.RED);
                state.setBackground(Palette.solid(Palette.RED_TINT, dp(8)));
            }

            TextView priceView = (TextView) row.findViewById(1003);
            if (item.price > 0) {
                priceView.setText(Item.amount(item.price) + " ج.م");
                priceView.setTextColor(Palette.GREEN);
            } else {
                priceView.setText("غير محدد");
                priceView.setTextColor(Palette.MUTED);
            }

            TextView qtyView = (TextView) row.findViewById(1004);
            qtyView.setText(Item.quantity(item.qty));
            qtyView.setTextColor(item.qty > 0 ? Palette.BLUE : Palette.RED);

            bindMovement(row, 0, item.purchased);
            bindMovement(row, 1, item.sold);
            bindMovement(row, 2, item.purchaseReturn);
            bindMovement(row, 3, item.salesReturn);
            return row;
        }
    }

    /** One labelled figure: small caption on top, the value underneath. */
    private LinearLayout metricTile(String label, int valueId) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setBackground(Palette.solid(Palette.FIELD, dp(12)));
        tile.setPadding(dp(10), dp(8), dp(10), dp(8));

        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setTextColor(Palette.MUTED);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tile.addView(caption);

        TextView value = new TextView(this);
        value.setId(valueId);
        value.setTextColor(Palette.TEXT);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        value.setTypeface(null, Typeface.BOLD);
        value.setPadding(0, dp(2), 0, 0);
        tile.addView(value);

        return tile;
    }

    /** Two rows of two cells: label, then the moved quantity in pieces (or a dash when never moved). */
    private LinearLayout buildMovements() {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setBackground(Palette.solid(Palette.FIELD, dp(12)));
        block.setPadding(dp(12), dp(9), dp(12), dp(10));

        TextView caption = new TextView(this);
        caption.setText("حركة الصنف");
        caption.setTextColor(Palette.MUTED);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        caption.setTypeface(null, Typeface.BOLD);
        caption.setPadding(0, 0, 0, dp(4));
        block.addView(caption);

        for (int row = 0; row < 2; row++) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            if (row > 0) {
                line.setPadding(0, dp(7), 0, 0);
            }
            for (int col = 0; col < 2; col++) {
                int index = row * 2 + col;
                line.addView(movementCell(MOVEMENT_LABELS[index],
                                MOVEMENT_LABEL_IDS[index], MOVEMENT_VALUE_IDS[index]),
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            block.addView(line);
        }
        return block;
    }

    private LinearLayout movementCell(String label, int labelId, int valueId) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(this);
        title.setId(labelId);
        title.setText(label);
        title.setTextColor(Palette.MUTED);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        cell.addView(title);

        TextView value = new TextView(this);
        value.setId(valueId);
        value.setTextColor(Palette.TEXT);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        value.setTypeface(null, Typeface.BOLD);
        value.setPadding(0, dp(2), 0, 0);
        cell.addView(value);

        return cell;
    }

    private void bindMovement(LinearLayout card, int index, Item.Movement movement) {
        TextView label = (TextView) card.findViewById(MOVEMENT_LABEL_IDS[index]);
        TextView value = (TextView) card.findViewById(MOVEMENT_VALUE_IDS[index]);
        String base = MOVEMENT_LABELS[index];
        label.setText(base);
        if (movement.isEmpty()) {
            value.setText("—");
            value.setTextColor(Palette.MUTED);
        } else {
            value.setText(Item.quantity(movement.qty) + " قطعة");
            value.setTextColor(MOVEMENT_COLORS[index]);
        }
    }
}
