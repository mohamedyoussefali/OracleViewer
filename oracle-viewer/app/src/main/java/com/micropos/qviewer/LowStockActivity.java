package com.micropos.qviewer;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The list behind the "كميات أقل من 10" notification: every item whose stock
 * is below {@link LowStock#THRESHOLD}, the emptiest first.
 *
 * Rows are read exactly like the lookup screen (Oracle, then the packaged
 * snapshot when the server cannot be reached).
 */
public class LowStockActivity extends Activity {

    private TextView status;
    private TextView statusDetail;
    private View statusDot;
    private ListAdapter adapter;
    private List<Item> rows = new ArrayList<Item>();

    private boolean live;
    private boolean loading;
    private String loadError;
    private long lastLoad;
    private int loadToken;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().setStatusBarColor(Palette.BLUE_INK);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        DbConfig.init(this);
        rows = LowStock.rows(DbConfig.supportsSnapshot()
                ? Item.fromSnapshot(this) : new ArrayList<Item>());

        setContentView(buildScreen());
        applyRows();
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

        root.addView(buildStatus());

        ListView listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setCacheColorHint(Color.TRANSPARENT);
        listView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        listView.setPadding(dp(12), dp(4), dp(12), dp(12));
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

        TextView markGlyph = new TextView(this);
        markGlyph.setText("!");
        markGlyph.setTextColor(Color.WHITE);
        markGlyph.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        markGlyph.setTypeface(null, Typeface.BOLD);
        markGlyph.setGravity(Gravity.CENTER);
        markGlyph.setBackground(Palette.solid(Palette.WHITE_15, dp(10)));
        line.addView(markGlyph, new LinearLayout.LayoutParams(dp(36), dp(36)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titlesParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titlesParams.setMarginStart(dp(12));
        line.addView(titles, titlesParams);

        TextView title = new TextView(this);
        title.setText("كميات أقل من 10");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText("أصناف كميتها في المخزون أقل من 10");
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

    /** Translucent pill on the blue header that closes this screen. */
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

    private View buildStatus() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(10), dp(16), dp(6));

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
        empty.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        empty.setPadding(dp(24), dp(56), dp(24), dp(24));

        TextView title = new TextView(this);
        title.setText("لا توجد أصناف كميتها أقل من 10");
        title.setTextColor(Palette.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        empty.addView(title);

        TextView hint = new TextView(this);
        hint.setText("ستظهر هنا تلقائيًا عند انخفاض كمية أي صنف");
        hint.setTextColor(Palette.MUTED);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(6), 0, 0);
        empty.addView(hint);

        return empty;
    }

    private void applyRows() {
        adapter.setRows(rows);
        String count = LowStock.summary(rows.size());
        if (rows.isEmpty()) {
            count = "لا توجد أصناف أقل من 10";
        }
        if (loadError != null) {
            status.setText(count + (live ? "  •  آخر بيانات محفوظة" : "  •  نسخة محلية"));
            status.setTextColor(Palette.TEXT);
            statusDetail.setText("تعذر التحديث: " + loadError);
            statusDetail.setVisibility(View.VISIBLE);
            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
        } else if (live) {
            String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(lastLoad));
            status.setText(count + "  •  آخر تحديث " + time);
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
        } else if (loading) {
            status.setText(count + "  •  جارٍ تحديث البيانات …");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else {
            status.setText(count + "  •  نسخة محلية");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.MUTED, dp(3)));
        }
    }

    private void reload() {
        loading = true;
        loadError = null;
        applyRows();

        final int token = ++loadToken;
        new Thread(new Runnable() {
            public void run() {
                try {
                    final List<Item> loaded = LowStock.rows(OracleSource.load());
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (token != loadToken) {
                                return;
                            }
                            rows = loaded;
                            live = true;
                            loading = false;
                            loadError = null;
                            lastLoad = System.currentTimeMillis();
                            applyRows();
                        }
                    });
                } catch (final Throwable error) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (token != loadToken) {
                                return;
                            }
                            loading = false;
                            loadError = OracleSource.describeError(error);
                            if (!live) {
                                rows = LowStock.rows(DbConfig.supportsSnapshot()
                                        ? Item.fromSnapshot(LowStockActivity.this)
                                        : new ArrayList<Item>());
                            }
                            applyRows();
                        }
                    });
                }
            }
        }).start();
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
                row = new LinearLayout(LowStockActivity.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(0, dp(5), 0, dp(5));

                card = new LinearLayout(LowStockActivity.this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
                card.setElevation(dp(1));
                card.setPadding(dp(14), dp(12), dp(14), dp(12));
                row.addView(card, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                LinearLayout top = new LinearLayout(LowStockActivity.this);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);

                TextView name = new TextView(LowStockActivity.this);
                name.setId(3001);
                name.setTextColor(Palette.TEXT);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
                name.setTypeface(null, Typeface.BOLD);
                top.addView(name, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView qty = new TextView(LowStockActivity.this);
                qty.setId(3002);
                qty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                qty.setTypeface(null, Typeface.BOLD);
                qty.setGravity(Gravity.CENTER);
                qty.setPadding(dp(10), dp(4), dp(10), dp(4));
                LinearLayout.LayoutParams qtyParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                qtyParams.setMarginStart(dp(8));
                top.addView(qty, qtyParams);

                card.addView(top);

                TextView meta = new TextView(LowStockActivity.this);
                meta.setId(3003);
                meta.setTextColor(Palette.MUTED);
                meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                meta.setPadding(0, dp(4), 0, 0);
                card.addView(meta);

                LinearLayout metrics = new LinearLayout(LowStockActivity.this);
                metrics.setOrientation(LinearLayout.HORIZONTAL);
                metrics.setPadding(0, dp(10), 0, 0);

                LinearLayout priceTile = tile("سعر البيع", 3004);
                LinearLayout.LayoutParams priceParams = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                priceParams.setMarginEnd(dp(8));
                metrics.addView(priceTile, priceParams);

                metrics.addView(tile("الكمية الحالية", 3005),
                        new LinearLayout.LayoutParams(
                                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                card.addView(metrics);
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

            ((TextView) row.findViewById(3001)).setText(item.name);
            ((TextView) row.findViewById(3003)).setText(code);

            TextView qtyChip = (TextView) row.findViewById(3002);
            qtyChip.setText("الكمية " + Item.quantity(item.qty));
            if (item.qty <= 0) {
                qtyChip.setTextColor(Palette.RED);
                qtyChip.setBackground(Palette.solid(Palette.RED_TINT, dp(9)));
            } else {
                qtyChip.setTextColor(Palette.MAGENTA);
                qtyChip.setBackground(Palette.solid(Palette.MAGENTA_TINT, dp(9)));
            }

            TextView price = (TextView) row.findViewById(3004);
            if (item.price > 0) {
                price.setText(Item.amount(item.price) + " ج.م");
                price.setTextColor(Palette.GREEN);
            } else {
                price.setText("غير محدد");
                price.setTextColor(Palette.MUTED);
            }

            TextView qtyValue = (TextView) row.findViewById(3005);
            qtyValue.setText(Item.quantity(item.qty) + " قطعة");
            qtyValue.setTextColor(item.qty <= 0 ? Palette.RED : Palette.MAGENTA);

            return row;
        }
    }

    /** One labelled figure: small caption on top, the value underneath. */
    private LinearLayout tile(String label, int valueId) {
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
}
