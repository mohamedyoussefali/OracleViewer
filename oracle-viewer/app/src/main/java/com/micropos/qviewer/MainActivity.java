package com.micropos.qviewer;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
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

    private static final int NAVY = 0xFF0A2540;
    private static final int NAVY_DARK = 0xFF071B2E;
    private static final int GREEN = 0xFF137A4B;
    private static final int TEXT = 0xFF1B2733;
    private static final int MUTED = 0xFF6B7A8C;
    private static final int LINE = 0xFFE2E8F0;
    private static final int BG = 0xFFF4F6F9;

    private static final int REQ_SCAN = 101;
    private static final int REQ_CAMERA = 102;

    /** The four totals shown on every item card: purchases, sales and their returns. */
    private static final String[] MOVEMENT_LABELS = {
            "إجمالي المشتريات", "إجمالي المبيعات",
            "مرتجع المشتريات", "مرتجع المبيعات"};
    private static final int[] MOVEMENT_LABEL_IDS = {2001, 2002, 2003, 2004};
    private static final int[] MOVEMENT_VALUE_IDS = {2101, 2102, 2103, 2104};

    /** The screen re-reads Oracle on this interval so stock/price changes appear live. */
    private static final long AUTO_REFRESH_MS = 15000;

    private EditText searchBox;
    private TextView status;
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
        getWindow().setStatusBarColor(NAVY_DARK);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);

        rows = Item.fromSnapshot(this);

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
        root.setBackgroundColor(BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        root.addView(buildHeader());
        root.addView(buildSearchBar());
        root.addView(buildStatus());

        listView = new ListView(this);
        listView.setDivider(new android.graphics.drawable.ColorDrawable(LINE));
        listView.setDividerHeight(dp(1));
        listView.setCacheColorHint(Color.TRANSPARENT);
        adapter = new ListAdapter();
        listView.setAdapter(adapter);
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        return root;
    }

    private View buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackground(box(NAVY, 0, NAVY));
        header.setPadding(dp(18), dp(16), dp(18), dp(16));

        TextView title = new TextView(this);
        title.setText("استعلام الأصناف");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        header.addView(title);

        TextView sub = new TextView(this);
        sub.setText("كود / باركود الصنف  •  الاسم  •  المورد  •  سعر البيع  •  الكمية الآن");
        sub.setTextColor(0xB3FFFFFF);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        sub.setPadding(0, dp(4), 0, 0);
        header.addView(sub);

        return header;
    }

    private View buildSearchBar() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        row.setBackgroundColor(Color.WHITE);

        searchBox = new EditText(this);
        searchBox.setSingleLine(true);
        searchBox.setHint("اكتب كود/باركود أو اسم صنف أو مورد أو سعر أو كمية");
        searchBox.setHintTextColor(MUTED);
        searchBox.setTextColor(TEXT);
        searchBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        searchBox.setBackground(box(0xFFF1F4F8, dp(10), 0xFFE2E8F0));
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
        scan.setText("مسح");
        scan.setAllCaps(false);
        scan.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        scan.setTextColor(Color.WHITE);
        scan.setBackground(box(NAVY, dp(10), 0));
        LinearLayout.LayoutParams scanParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        scanParams.setMargins(dp(8), 0, 0, 0);
        scan.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startScan();
            }
        });
        row.addView(scan, scanParams);

        return row;
    }

    private View buildStatus() {
        status = new TextView(this);
        status.setTextColor(MUTED);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        status.setPadding(dp(16), dp(6), dp(16), dp(6));
        status.setBackgroundColor(Color.WHITE);
        return status;
    }

    private GradientDrawable box(int fill, int radius, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        if (radius > 0) {
            shape.setCornerRadius(radius);
        }
        if (stroke != 0) {
            shape.setStroke(dp(1), stroke);
        }
        return shape;
    }

    private void runSearch(String term) {
        List<Item> found = Item.search(rows, term);
        adapter.setRows(found);
        String count = String.format(Locale.US, "%d نتيجة", found.size());
        if (loadError != null) {
            status.setText(count + "  •  تعذر التحديث: " + loadError
                    + (live ? "  •  آخر بيانات محفوظة" : "  •  نسخة محلية"));
            status.setTextColor(0xFFB3261E);
        } else if (live) {
            String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(lastLoad));
            status.setText(count + "  •  آخر تحديث " + time + "  •  تحديث تلقائي");
            status.setTextColor(MUTED);
        } else if (loading) {
            status.setText(count + "  •  جارٍ تحديث البيانات …");
            status.setTextColor(MUTED);
        } else {
            status.setText(count + "  •  نسخة محلية");
            status.setTextColor(MUTED);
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
                                rows = Item.fromSnapshot(MainActivity.this);
                            }
                            runSearch(searchBox.getText().toString());
                        }
                    });
                }
            }
        }).start();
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
            LinearLayout card;
            if (convertView == null) {
                card = new LinearLayout(MainActivity.this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackgroundColor(Color.WHITE);
                card.setPadding(dp(16), dp(10), dp(16), dp(10));

                TextView name = new TextView(MainActivity.this);
                name.setId(1001);
                name.setTextColor(TEXT);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                name.setTypeface(null, android.graphics.Typeface.BOLD);
                card.addView(name);

                TextView meta = new TextView(MainActivity.this);
                meta.setId(1002);
                meta.setTextColor(MUTED);
                meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                meta.setPadding(0, dp(3), 0, 0);
                card.addView(meta);

                LinearLayout bottom = new LinearLayout(MainActivity.this);
                bottom.setOrientation(LinearLayout.HORIZONTAL);
                bottom.setPadding(0, dp(6), 0, 0);

                TextView price = new TextView(MainActivity.this);
                price.setId(1003);
                price.setTextColor(GREEN);
                price.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                price.setTypeface(null, android.graphics.Typeface.BOLD);
                bottom.addView(price, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView qty = new TextView(MainActivity.this);
                qty.setId(1004);
                qty.setTextColor(NAVY);
                qty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                qty.setTypeface(null, android.graphics.Typeface.BOLD);
                qty.setGravity(Gravity.LEFT);
                bottom.addView(qty);

                card.addView(bottom);

                LinearLayout.LayoutParams gridParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                gridParams.topMargin = dp(8);
                card.addView(buildMovements(), gridParams);
            } else {
                card = (LinearLayout) convertView;
            }

            Item item = items.get(position);
            String code = "الكود: " + item.code;
            if (item.barcode.length() > 0 && !item.barcode.equals(item.code)) {
                code += "  •  باركود: " + item.barcode;
            }
            ((TextView) card.findViewById(1001)).setText(item.name);
            ((TextView) card.findViewById(1002)).setText(
                    code + "  •  المورد: " + (item.supplier.length() > 0 ? item.supplier : "—"));
            TextView priceView = (TextView) card.findViewById(1003);
            if (item.price > 0) {
                priceView.setText("سعر البيع: " + Item.money(item.price) + " ج.م");
                priceView.setTextColor(GREEN);
            } else {
                priceView.setText("سعر البيع: غير محدد");
                priceView.setTextColor(MUTED);
            }
            TextView qtyView = (TextView) card.findViewById(1004);
            qtyView.setText("الكمية: " + Item.quantity(item.qty));
            qtyView.setTextColor(item.qty > 0 ? NAVY : 0xFFB3261E);

            bindMovement(card, 0, item.purchased);
            bindMovement(card, 1, item.sold);
            bindMovement(card, 2, item.purchaseReturn);
            bindMovement(card, 3, item.salesReturn);
            return card;
        }
    }

    /** Two rows of two cells: label, then the value in pounds (or a dash when never moved). */
    private LinearLayout buildMovements() {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setBackgroundColor(BG);
        grid.setPadding(dp(10), dp(8), dp(10), dp(8));

        String[] labels = MOVEMENT_LABELS;
        for (int row = 0; row < 2; row++) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            if (row > 0) {
                line.setPadding(0, dp(6), 0, 0);
            }
            for (int col = 0; col < 2; col++) {
                int index = row * 2 + col;
                line.addView(movementCell(labels[index],
                                MOVEMENT_LABEL_IDS[index], MOVEMENT_VALUE_IDS[index]),
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            grid.addView(line);
        }
        return grid;
    }

    private LinearLayout movementCell(String label, int labelId, int valueId) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(this);
        title.setId(labelId);
        title.setText(label);
        title.setTextColor(MUTED);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        cell.addView(title);

        TextView value = new TextView(this);
        value.setId(valueId);
        value.setTextColor(TEXT);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        value.setTypeface(null, android.graphics.Typeface.BOLD);
        value.setPadding(0, dp(2), 0, 0);
        cell.addView(value);

        return cell;
    }

    private void bindMovement(LinearLayout card, int index, Item.Movement movement) {
        TextView label = (TextView) card.findViewById(MOVEMENT_LABEL_IDS[index]);
        TextView value = (TextView) card.findViewById(MOVEMENT_VALUE_IDS[index]);
        String base = MOVEMENT_LABELS[index];
        if (movement.isEmpty()) {
            label.setText(base);
            value.setText("—");
            value.setTextColor(MUTED);
        } else {
            label.setText(base + " • " + Item.quantity(movement.qty) + " قطعة");
            value.setText(Item.amount(movement.value) + " ج.م");
            value.setTextColor(TEXT);
        }
    }
}
