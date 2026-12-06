package com.micropos.qviewer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * "الموردون": the supplier book of the chosen fiscal year — every supplier with
 * its code, its آجل / نقدى kind, its opening مدين / دائن and the balance that
 * follows from them, plus a search box and edit / delete on each row.
 *
 * Adding and editing open {@link SupplierFormActivity}; deleting asks first and
 * removes the CUSTOMERS_VENDORS row, unless the supplier already has account
 * movements — then the statement would lose its ledger and the row is kept.
 */
public class SuppliersActivity extends Activity {

    private static final int REQ_FORM = 701;

    private EditText searchBox;
    private TextView status;
    private TextView statusDetail;
    private View statusDot;
    private Button retry;
    private ListAdapter adapter;

    private final List<SupplierBook.Entry> suppliers =
            new ArrayList<SupplierBook.Entry>();
    private final List<SupplierBook.Entry> visible =
            new ArrayList<SupplierBook.Entry>();
    private boolean loading;
    private boolean deleting;
    private String loadError;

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

        root.addView(buildSearchBar());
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

        root.addView(buildFooter());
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
        title.setText("الموردون");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText("أضف موردًا أو ابحث وعدّل واحذف");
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
        row.setPadding(dp(12), dp(10), dp(12), dp(6));

        searchBox = new EditText(this);
        searchBox.setSingleLine(true);
        searchBox.setHint("اسم المورد أو الكود أو التليفون");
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
        empty.setPadding(dp(24), dp(48), dp(24), dp(24));

        TextView title = new TextView(this);
        title.setText("لا يوجد مورد مطابق");
        title.setTextColor(Palette.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        empty.addView(title);

        TextView hint = new TextView(this);
        hint.setText("غيّر كلمة البحث، أو أضف موردًا جديدًا");
        hint.setTextColor(Palette.MUTED);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(6), 0, 0);
        empty.addView(hint);

        return empty;
    }

    private View buildFooter() {
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setBackgroundColor(Palette.CARD);
        footer.setElevation(dp(8));
        footer.setPadding(dp(12), dp(10), dp(12), dp(12));

        TextView add = new TextView(this);
        add.setText("+  إضافة مورد");
        add.setTextColor(Color.WHITE);
        add.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        add.setTypeface(null, Typeface.BOLD);
        add.setGravity(Gravity.CENTER);
        add.setBackground(Palette.gradient(Palette.BLUE, Palette.MAGENTA,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        add.setClickable(true);
        add.setContentDescription("إضافة مورد جديد");
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivityForResult(
                        new Intent(SuppliersActivity.this, SupplierFormActivity.class), REQ_FORM);
            }
        });
        footer.addView(add, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        return footer;
    }

    private void reload() {
        loading = true;
        loadError = null;
        retry.setVisibility(View.GONE);
        applyRows();

        new Thread(new Runnable() {
            public void run() {
                List<SupplierBook.Entry> loaded = null;
                Throwable failure = null;
                try {
                    loaded = SupplierBook.list();
                } catch (Throwable error) {
                    failure = error;
                }
                final List<SupplierBook.Entry> rows = loaded;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loading = false;
                        if (rows != null) {
                            suppliers.clear();
                            suppliers.addAll(rows);
                            loadError = null;
                        } else {
                            loadError = SupplierBook.describe(error);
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
        for (SupplierBook.Entry supplier : suppliers) {
            if (supplier.matches(term)) {
                visible.add(supplier);
            }
        }
        adapter.setRows(visible);

        if (loadError != null) {
            status.setText("تعذر تحميل الموردين");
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
        } else if (deleting) {
            status.setText("جارٍ حذف المورد …");
            status.setTextColor(Palette.BLUE);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else {
            status.setText(String.format(Locale.US, "%d مورد من %d",
                    visible.size(), suppliers.size()));
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
        }
    }

    private void edit(SupplierBook.Entry supplier) {
        startActivityForResult(new Intent(this, SupplierFormActivity.class)
                .putExtra(SupplierFormActivity.EXTRA_CODE, supplier.code), REQ_FORM);
    }

    private void confirmDelete(final SupplierBook.Entry supplier) {
        String note = supplier.movements > 0
                ? "\nهذا المورد له " + supplier.movements + " حركة على حسابه، ولا يمكن حذفه."
                : "\nسيُحذف من قائمة الموردين نهائيًا.";
        new AlertDialog.Builder(this)
                .setTitle("حذف المورد")
                .setMessage("حذف المورد «" + supplier.name + "» بكود " + supplier.code + "؟" + note)
                .setPositiveButton("حذف", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        delete(supplier);
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void delete(final SupplierBook.Entry supplier) {
        if (deleting) {
            return;
        }
        deleting = true;
        applyRows();

        new Thread(new Runnable() {
            public void run() {
                int result = SupplierBook.REMOVE_MISSING;
                Throwable failure = null;
                try {
                    result = SupplierBook.remove(supplier.code);
                } catch (Throwable error) {
                    failure = error;
                }
                final int outcome = result;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        deleting = false;
                        if (error != null) {
                            applyRows();
                            Toast.makeText(SuppliersActivity.this,
                                    "لم يتم الحذف: " + SupplierBook.describe(error),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (outcome == SupplierBook.REMOVE_IN_USE) {
                            applyRows();
                            Toast.makeText(SuppliersActivity.this,
                                    "المورد له حركات على حسابه — لا يمكن حذفه",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (outcome != SupplierBook.REMOVE_OK) {
                            Toast.makeText(SuppliersActivity.this,
                                    "المورد لم يعد موجودًا — حدّث القائمة",
                                    Toast.LENGTH_LONG).show();
                            reload();
                            return;
                        }
                        Toast.makeText(SuppliersActivity.this,
                                "تم حذف المورد «" + supplier.name + "»",
                                Toast.LENGTH_LONG).show();
                        reload();
                    }
                });
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FORM && resultCode == RESULT_OK) {
            reload();
        }
    }

    /** Opens the phone dialer on the supplier's number; the call stays the user's choice. */
    private void dial(String raw) {
        String number = dialNumber(raw);
        if (number.length() == 0) {
            Toast.makeText(this, "لا يوجد رقم تليفون لهذا المورد", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + number)));
        } catch (Exception error) {
            Toast.makeText(this, "تعذر فتح شاشة الاتصال", Toast.LENGTH_LONG).show();
        }
    }

    /** Opens the supplier's chat in WhatsApp, on the phone that has it installed. */
    private void sendWhatsapp(String raw) {
        String number = whatsappNumber(raw);
        if (number.length() < 8) {
            Toast.makeText(this, "رقم التليفون غير صالح لواتساب", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://wa.me/" + number)));
        } catch (Exception error) {
            Toast.makeText(this, "تعذر فتح واتساب — تأكد من تثبيت التطبيق",
                    Toast.LENGTH_LONG).show();
        }
    }

    /** Digits only for the dialer, keeping a typed leading +. */
    private static String dialNumber(String raw) {
        String number = digits(raw);
        if (number.length() == 0) {
            return "";
        }
        String text = raw == null ? "" : raw.trim();
        return text.startsWith("+") ? "+" + number : number;
    }

    /**
     * The number WhatsApp expects: digits with the country code. A local
     * Egyptian number (0 followed by 10 digits, or 10 digits) becomes 20…,
     * and a typed 00 prefix is dropped.
     */
    private static String whatsappNumber(String raw) {
        String number = digits(raw);
        if (number.startsWith("00")) {
            number = number.substring(2);
        }
        if (number.length() == 0) {
            return "";
        }
        if (number.startsWith("20")) {
            return number;
        }
        if (number.startsWith("0")) {
            return "20" + number.substring(1);
        }
        if (number.length() == 10) {
            return "20" + number;
        }
        return number;
    }

    /** Every digit of the value, with Arabic-Indic digits folded to 0-9. */
    private static String digits(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch >= '0' && ch <= '9') {
                out.append(ch);
            } else if (ch >= '\u0660' && ch <= '\u0669') {
                out.append((char) ('0' + (ch - '\u0660')));
            } else if (ch >= '\u06F0' && ch <= '\u06F9') {
                out.append((char) ('0' + (ch - '\u06F0')));
            }
        }
        return out.toString();
    }

    private class ListAdapter extends BaseAdapter {

        private List<SupplierBook.Entry> items = new ArrayList<SupplierBook.Entry>();

        void setRows(List<SupplierBook.Entry> newRows) {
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
                holder = new LinearLayout(SuppliersActivity.this);
                holder.setOrientation(LinearLayout.VERTICAL);
                holder.setPadding(0, dp(4), 0, dp(4));

                LinearLayout card = new LinearLayout(SuppliersActivity.this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
                card.setElevation(dp(1));
                card.setPadding(dp(14), dp(11), dp(14), dp(10));
                holder.addView(card, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

                LinearLayout top = new LinearLayout(SuppliersActivity.this);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);
                card.addView(top);

                TextView name = new TextView(SuppliersActivity.this);
                name.setId(7001);
                name.setTextColor(Palette.TEXT);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                name.setTypeface(null, Typeface.BOLD);
                top.addView(name, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView balance = new TextView(SuppliersActivity.this);
                balance.setId(7002);
                balance.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                balance.setTypeface(null, Typeface.BOLD);
                balance.setGravity(Gravity.CENTER);
                top.addView(balance, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                TextView meta = new TextView(SuppliersActivity.this);
                meta.setId(7003);
                meta.setTextColor(Palette.MUTED);
                meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                meta.setPadding(0, dp(5), 0, 0);
                card.addView(meta);

                TextView opening = new TextView(SuppliersActivity.this);
                opening.setId(7004);
                opening.setTextColor(Palette.MUTED);
                opening.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                opening.setPadding(0, dp(3), 0, 0);
                card.addView(opening);

                TextView contact = new TextView(SuppliersActivity.this);
                contact.setId(7005);
                contact.setTextColor(Palette.MUTED);
                contact.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                contact.setPadding(0, dp(3), 0, dp(8));
                card.addView(contact);

                LinearLayout reach = new LinearLayout(SuppliersActivity.this);
                reach.setId(7008);
                reach.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams reachParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                reachParams.bottomMargin = dp(6);
                card.addView(reach, reachParams);

                TextView call = new TextView(SuppliersActivity.this);
                call.setId(7009);
                call.setText("اتصال");
                call.setTextColor(Palette.GREEN);
                call.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                call.setTypeface(null, Typeface.BOLD);
                call.setGravity(Gravity.CENTER);
                call.setBackground(Palette.bordered(Palette.GREEN_TINT, dp(10),
                        Palette.GREEN, dp(1)));
                call.setPadding(0, dp(8), 0, dp(8));
                call.setClickable(true);
                call.setContentDescription("الاتصال بالمورد");
                LinearLayout.LayoutParams callParams = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                callParams.setMarginEnd(dp(8));
                reach.addView(call, callParams);

                TextView whatsapp = new TextView(SuppliersActivity.this);
                whatsapp.setId(7010);
                whatsapp.setText("واتساب");
                whatsapp.setTextColor(Palette.GREEN);
                whatsapp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                whatsapp.setTypeface(null, Typeface.BOLD);
                whatsapp.setGravity(Gravity.CENTER);
                whatsapp.setBackground(Palette.bordered(Palette.GREEN_TINT, dp(10),
                        Palette.GREEN, dp(1)));
                whatsapp.setPadding(0, dp(8), 0, dp(8));
                whatsapp.setClickable(true);
                whatsapp.setContentDescription("إرسال واتساب للمورد");
                reach.addView(whatsapp, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                LinearLayout actions = new LinearLayout(SuppliersActivity.this);
                actions.setOrientation(LinearLayout.HORIZONTAL);
                card.addView(actions);

                TextView edit = new TextView(SuppliersActivity.this);
                edit.setId(7006);
                edit.setText("تعديل");
                edit.setTextColor(Palette.BLUE);
                edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                edit.setTypeface(null, Typeface.BOLD);
                edit.setGravity(Gravity.CENTER);
                edit.setBackground(Palette.bordered(Palette.BLUE_TINT, dp(10),
                        Palette.BLUE, dp(1)));
                edit.setPadding(0, dp(8), 0, dp(8));
                edit.setClickable(true);
                LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                editParams.setMarginEnd(dp(8));
                actions.addView(edit, editParams);

                TextView remove = new TextView(SuppliersActivity.this);
                remove.setId(7007);
                remove.setText("حذف");
                remove.setTextColor(Palette.RED);
                remove.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                remove.setTypeface(null, Typeface.BOLD);
                remove.setGravity(Gravity.CENTER);
                remove.setBackground(Palette.bordered(Palette.RED_TINT, dp(10),
                        Palette.RED, dp(1)));
                remove.setPadding(0, dp(8), 0, dp(8));
                remove.setClickable(true);
                actions.addView(remove, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            } else {
                holder = (LinearLayout) convertView;
            }

            final SupplierBook.Entry supplier = items.get(position);
            TextView name = (TextView) holder.findViewById(7001);
            TextView balance = (TextView) holder.findViewById(7002);
            TextView meta = (TextView) holder.findViewById(7003);
            TextView opening = (TextView) holder.findViewById(7004);
            TextView contact = (TextView) holder.findViewById(7005);
            TextView edit = (TextView) holder.findViewById(7006);
            TextView remove = (TextView) holder.findViewById(7007);
            LinearLayout reach = (LinearLayout) holder.findViewById(7008);
            TextView call = (TextView) holder.findViewById(7009);
            TextView whatsapp = (TextView) holder.findViewById(7010);

            name.setText(supplier.name);
            meta.setText("كود " + supplier.code + "  \u2022  " + supplier.kindLabel()
                    + "  \u2022  " + supplier.movements + " حركة");

            int tint;
            int color;
            if (supplier.balance > 0.004) {
                tint = Palette.GREEN_TINT;
                color = Palette.GREEN;
            } else if (supplier.balance < -0.004) {
                tint = Palette.RED_TINT;
                color = Palette.RED;
            } else {
                tint = Palette.BLUE_TINT;
                color = Palette.MUTED;
            }
            balance.setText(Item.amount(supplier.balance) + " ج.م");
            balance.setTextColor(color);
            balance.setBackground(Palette.solid(tint, dp(9)));
            balance.setPadding(dp(9), dp(4), dp(9), dp(4));

            StringBuilder openingText = new StringBuilder();
            if (Math.abs(supplier.debit) >= 0.005) {
                openingText.append("مدين ").append(Item.amount(supplier.debit)).append(" ج.م");
            }
            if (Math.abs(supplier.credit) >= 0.005) {
                if (openingText.length() > 0) {
                    openingText.append("  \u2022  ");
                }
                openingText.append("دائن ").append(Item.amount(supplier.credit)).append(" ج.م");
            }
            opening.setText(openingText.length() > 0
                    ? "الرصيد الافتتاحي: " + openingText
                    : "لا يوجد رصيد افتتاحي");

            StringBuilder contactText = new StringBuilder();
            if (supplier.phone.length() > 0) {
                contactText.append(supplier.phone);
            }
            if (supplier.address.length() > 0) {
                if (contactText.length() > 0) {
                    contactText.append("  \u2022  ");
                }
                contactText.append(supplier.address);
            }
            contact.setText(contactText);
            contact.setVisibility(contactText.length() > 0 ? View.VISIBLE : View.GONE);

            final String reachable = supplier.phone.length() > 0
                    ? supplier.phone : supplier.phone2;
            boolean hasNumber = reachable.trim().length() > 0;
            reach.setVisibility(hasNumber ? View.VISIBLE : View.GONE);
            if (hasNumber) {
                call.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        dial(reachable);
                    }
                });
                whatsapp.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        sendWhatsapp(reachable);
                    }
                });
            }

            edit.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    edit(supplier);
                }
            });
            remove.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    confirmDelete(supplier);
                }
            });
            holder.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    edit(supplier);
                }
            });
            return holder;
        }
    }
}
