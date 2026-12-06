package com.micropos.qviewer;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Supplier picker for the cash-payment screen: the whole supplier list with a
 * search box that matches the supplier name or its code (CV_ID), so a payment
 * can be addressed either way. Picking a row returns the code and the name.
 */
public class SupplierPickerActivity extends Activity {

    static final String EXTRA_CODE = "supplier_code";
    static final String EXTRA_NAME = "supplier_name";

    private EditText searchBox;
    private TextView status;
    private TextView statusDetail;
    private View statusDot;
    private Button retry;
    private ListAdapter adapter;

    private List<Supplier> suppliers = new ArrayList<Supplier>();
    private boolean loading;
    private String loadError;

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

        root.addView(buildSearchBar());
        root.addView(buildStatus());

        ListView listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setCacheColorHint(Color.TRANSPARENT);
        listView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        listView.setPadding(dp(12), dp(4), dp(12), dp(10));
        listView.setClipToPadding(false);
        adapter = new ListAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
                Supplier supplier = (Supplier) adapter.getItem(position);
                Intent result = new Intent();
                result.putExtra(EXTRA_CODE, supplier.code);
                result.putExtra(EXTRA_NAME, supplier.name);
                setResult(RESULT_OK, result);
                finish();
            }
        });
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
        mark.setText("…");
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
        title.setText("اختيار المورد");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText("ابحث باسم المورد أو بكوده");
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

    private View buildSearchBar() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(8));
        row.setBackgroundColor(Palette.BG);

        searchBox = new EditText(this);
        searchBox.setSingleLine(true);
        searchBox.setHint("اسم المورد أو الكود");
        searchBox.setHintTextColor(Palette.MUTED);
        searchBox.setTextColor(Palette.TEXT);
        searchBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        searchBox.setBackground(Palette.bordered(Palette.CARD, dp(12), Palette.LINE, dp(1)));
        searchBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        searchBox.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                applyFilter(s.toString());
            }
        });
        row.addView(searchBox, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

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
        empty.setPadding(dp(24), dp(56), dp(24), dp(24));

        TextView title = new TextView(this);
        title.setText("لا يوجد مورد مطابق");
        title.setTextColor(Palette.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        empty.addView(title);

        TextView hint = new TextView(this);
        hint.setText("جرّب اسمًا أو كودًا آخر");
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
        applyFilter(searchBox.getText().toString());

        new Thread(new Runnable() {
            public void run() {
                try {
                    final List<Supplier> loaded = SupplierPayment.suppliers();
                    runOnUiThread(new Runnable() {
                        public void run() {
                            suppliers = loaded;
                            loading = false;
                            loadError = null;
                            applyFilter(searchBox.getText().toString());
                        }
                    });
                } catch (final Throwable error) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            loading = false;
                            loadError = OracleSource.describeError(error);
                            applyFilter(searchBox.getText().toString());
                        }
                    });
                }
            }
        }).start();
    }

    private void applyFilter(String term) {
        List<Supplier> found = new ArrayList<Supplier>();
        for (Supplier supplier : suppliers) {
            if (supplier.matches(term)) {
                found.add(supplier);
            }
        }
        adapter.setRows(found);

        if (loadError != null) {
            status.setText("تعذر تحميل الموردين من قاعدة البيانات");
            status.setTextColor(Palette.TEXT);
            statusDetail.setText(loadError);
            statusDetail.setVisibility(View.VISIBLE);
            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
            retry.setVisibility(View.VISIBLE);
        } else if (loading) {
            status.setText("جارٍ تحميل الموردين …");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else {
            status.setText(String.format(Locale.US, "%d مورد", found.size()));
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
        }
    }

    private class ListAdapter extends BaseAdapter {

        private List<Supplier> items = new ArrayList<Supplier>();

        void setRows(List<Supplier> newRows) {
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
                row = new LinearLayout(SupplierPickerActivity.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(0, dp(5), 0, dp(5));

                LinearLayout card = new LinearLayout(SupplierPickerActivity.this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
                card.setElevation(dp(1));
                card.setPadding(dp(14), dp(11), dp(14), dp(11));
                row.addView(card, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                TextView name = new TextView(SupplierPickerActivity.this);
                name.setId(4001);
                name.setTextColor(Palette.TEXT);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                name.setTypeface(null, Typeface.BOLD);
                card.addView(name);

                TextView code = new TextView(SupplierPickerActivity.this);
                code.setId(4002);
                code.setTextColor(Palette.MUTED);
                code.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                code.setPadding(0, dp(3), 0, 0);
                card.addView(code);
            } else {
                row = (LinearLayout) convertView;
            }

            Supplier supplier = items.get(position);
            ((TextView) row.findViewById(4001)).setText(supplier.name);
            ((TextView) row.findViewById(4002)).setText("كود المورد " + supplier.code);
            return row;
        }
    }
}
