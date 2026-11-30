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
 * Rows come from Oracle (ITEMS + ITEMS_SIZES + CUSTOMERS_VENDORS) as soon as a
 * connection is configured; until then the packaged snapshot of S2026.sql is
 * used so the app still works offline.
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

    private EditText searchBox;
    private TextView status;
    private ListAdapter adapter;
    private ListView listView;
    private String pendingScanCode;

    private DbConfig config;
    private String configKey;
    private List<Item> rows = new ArrayList<Item>();
    private boolean live;
    private String loadError;
    private long lastLoad;
    private int loadToken;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().setStatusBarColor(NAVY_DARK);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);

        config = DbConfig.load(this);
        configKey = config.toString();
        rows = Item.fromSnapshot(this);

        setContentView(buildScreen());
        runSearch("");
        if (config.isComplete()) {
            reload();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        DbConfig current = DbConfig.load(this);
        if (!current.toString().equals(configKey)) {
            config = current;
            configKey = current.toString();
            reload();
        }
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
        header.setPadding(dp(18), dp(14), dp(14), dp(14));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("استعلام الأصناف");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        top.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView settings = new TextView(this);
        settings.setText("الاتصال");
        settings.setTextColor(Color.WHITE);
        settings.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        settings.setGravity(Gravity.CENTER);
        settings.setPadding(dp(12), dp(7), dp(12), dp(7));
        settings.setBackground(box(0x1FFFFFFF, dp(16), 0x55FFFFFF));
        settings.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        top.addView(settings);
        header.addView(top);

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
        if (live) {
            String time = new SimpleDateFormat("HH:mm", Locale.US).format(new Date(lastLoad));
            status.setText(count + "  •  أوراكل " + config.describe() + "  •  " + time);
        } else if (loadError != null) {
            status.setText(count + "  •  تعذر الاتصال: " + loadError + "  •  نسخة محلية");
        } else if (config.isComplete()) {
            status.setText(count + "  •  جارٍ الاتصال بأوراكل " + config.describe() + " …");
        } else {
            status.setText(count + "  •  نسخة محلية من S2026.sql  •  اضغط «الاتصال» للربط بأوراكل");
        }
        status.setTextColor(loadError != null && !live ? 0xFFB3261E : MUTED);
    }

    private void reload() {
        loadError = null;
        final DbConfig cfg = config.copy();
        final int token = ++loadToken;

        if (!cfg.isComplete()) {
            rows = Item.fromSnapshot(this);
            live = false;
            runSearch(searchBox.getText().toString());
            return;
        }

        status.setTextColor(MUTED);
        status.setText("جارٍ الاتصال بأوراكل " + cfg.describe() + " …");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final List<Item> loaded = OracleSource.load(cfg);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (token != loadToken) {
                                return;
                            }
                            rows = loaded;
                            live = true;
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
                            live = false;
                            loadError = OracleSource.describeError(error);
                            if (rows.isEmpty()) {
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
            ((TextView) card.findViewById(1003)).setText(
                    "سعر البيع: " + Item.money(item.price) + " ج.م");
            TextView qtyView = (TextView) card.findViewById(1004);
            qtyView.setText("الكمية: " + Item.quantity(item.qty));
            qtyView.setTextColor(item.qty > 0 ? NAVY : 0xFFB3261E);
            return card;
        }
    }
}
