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
import java.util.List;
import java.util.Locale;

/**
 * "أذون وارد النقدية": every cash payment already saved on a customer's
 * account, newest first, with a search box and an edit / delete action on each
 * row.
 *
 * The search matches the document number, the customer (name or code), the
 * amount, the date and the note. Editing opens the payment form in its edit
 * mode ({@link CustomerPaymentActivity}); deleting asks first and then removes
 * the TRANSACTIONS row, so the customer account loses that payment.
 */
public class CustomerReceiptsActivity extends Activity {

    private static final int REQ_EDIT = 501;

    private EditText searchBox;
    private TextView status;
    private TextView statusDetail;
    private View statusDot;
    private Button retry;
    private ListAdapter adapter;

    private final List<CustomerPayment.Voucher> vouchers =
            new ArrayList<CustomerPayment.Voucher>();
    private final List<CustomerPayment.Voucher> visible =
            new ArrayList<CustomerPayment.Voucher>();
    private boolean loading;
    private boolean deleting;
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
        title.setText("أذون وارد النقدية");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText("ابحث عن الإذن وعدّله أو احذفه");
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
        searchBox.setHint("رقم المستند أو العميل أو المبلغ أو التاريخ");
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
        title.setText("لا توجد أذون صرف مطابقة");
        title.setTextColor(Palette.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        empty.addView(title);

        TextView hint = new TextView(this);
        hint.setText("غيّر كلمة البحث، أو أضف إذن صرف جديدًا من الشاشة الرئيسية");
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
                List<CustomerPayment.Voucher> loaded = null;
                Throwable failure = null;
                try {
                    loaded = CustomerPayment.vouchers();
                } catch (Throwable error) {
                    failure = error;
                }
                final List<CustomerPayment.Voucher> rows = loaded;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loading = false;
                        if (rows != null) {
                            vouchers.clear();
                            vouchers.addAll(rows);
                            loadError = null;
                        } else {
                            loadError = CustomerPayment.describe(error);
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
        double total = 0d;
        for (CustomerPayment.Voucher voucher : vouchers) {
            if (voucher.matches(term)) {
                visible.add(voucher);
                total += voucher.amount;
            }
        }
        adapter.setRows(visible);

        if (loadError != null) {
            status.setText("تعذر تحميل أذون الصرف");
            status.setTextColor(Palette.TEXT);
            statusDetail.setText(loadError);
            statusDetail.setVisibility(View.VISIBLE);
            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
            retry.setVisibility(View.VISIBLE);
        } else if (loading) {
            status.setText("جارٍ تحميل أذون الصرف …");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else if (deleting) {
            status.setText("جارٍ حذف الإذن …");
            status.setTextColor(Palette.BLUE);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else {
            status.setText(String.format(Locale.US, "%d إذن صرف  •  الإجمالي %s ج.م",
                    visible.size(), Item.amount(total)));
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
        }
    }

    private void edit(CustomerPayment.Voucher voucher) {
        Intent intent = new Intent(this, CustomerPaymentActivity.class);
        intent.putExtra(CustomerPaymentActivity.EXTRA_DOCUMENT, voucher.documentNo);
        intent.putExtra(CustomerPaymentActivity.EXTRA_WSID, voucher.wsid);
        startActivityForResult(intent, REQ_EDIT);
    }

    private void confirmDelete(final CustomerPayment.Voucher voucher) {
        String customer = voucher.customerName.length() > 0
                ? voucher.customerName : "عميل بدون اسم";
        new AlertDialog.Builder(this)
                .setTitle("حذف إذن الصرف")
                .setMessage("حذف الإذن رقم " + voucher.documentNo + " بمبلغ "
                        + Item.amount(voucher.amount) + " ج.م للعميل «" + customer
                        + "»؟\nسيُخصم من حساب العميل ولا يمكن الرجوع.")
                .setPositiveButton("حذف", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        delete(voucher);
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void delete(final CustomerPayment.Voucher voucher) {
        if (deleting) {
            return;
        }
        deleting = true;
        applyRows();

        new Thread(new Runnable() {
            public void run() {
                boolean removed = false;
                Throwable failure = null;
                try {
                    removed = CustomerPayment.delete(voucher.documentNo, voucher.wsid);
                } catch (Throwable error) {
                    failure = error;
                }
                final boolean done = removed;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        deleting = false;
                        if (error != null) {
                            applyRows();
                            status.setText("لم يتم حذف الإذن");
                            status.setTextColor(Palette.TEXT);
                            statusDetail.setText(CustomerPayment.describe(error));
                            statusDetail.setVisibility(View.VISIBLE);
                            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
                            Toast.makeText(CustomerReceiptsActivity.this,
                                    "لم يتم الحذف: " + CustomerPayment.describe(error),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (!done) {
                            Toast.makeText(CustomerReceiptsActivity.this,
                                    "الإذن لم يعد موجودًا — حدّث القائمة",
                                    Toast.LENGTH_LONG).show();
                            reload();
                            return;
                        }
                        Toast.makeText(CustomerReceiptsActivity.this,
                                "تم حذف الإذن رقم " + voucher.documentNo,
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
        if (requestCode != REQ_EDIT) {
            return;
        }
        if (resultCode == RESULT_OK) {
            Toast.makeText(this, "تم تحديث الإذن", Toast.LENGTH_SHORT).show();
            reload();
        }
    }

    private class ListAdapter extends BaseAdapter {

        private List<CustomerPayment.Voucher> items =
                new ArrayList<CustomerPayment.Voucher>();

        void setRows(List<CustomerPayment.Voucher> newRows) {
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
                holder = new LinearLayout(CustomerReceiptsActivity.this);
                holder.setOrientation(LinearLayout.VERTICAL);
                holder.setPadding(0, dp(4), 0, dp(4));

                LinearLayout card = new LinearLayout(CustomerReceiptsActivity.this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
                card.setElevation(dp(1));
                card.setPadding(dp(14), dp(11), dp(14), dp(10));
                holder.addView(card, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

                LinearLayout top = new LinearLayout(CustomerReceiptsActivity.this);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);
                card.addView(top);

                TextView number = new TextView(CustomerReceiptsActivity.this);
                number.setId(6001);
                number.setTextColor(Palette.TEXT);
                number.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                number.setTypeface(null, Typeface.BOLD);
                top.addView(number, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView amount = new TextView(CustomerReceiptsActivity.this);
                amount.setId(6002);
                amount.setTextColor(Palette.GREEN);
                amount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                amount.setTypeface(null, Typeface.BOLD);
                top.addView(amount);

                TextView customer = new TextView(CustomerReceiptsActivity.this);
                customer.setId(6003);
                customer.setTextColor(Palette.TEXT);
                customer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                customer.setPadding(0, dp(5), 0, 0);
                card.addView(customer);

                TextView meta = new TextView(CustomerReceiptsActivity.this);
                meta.setId(6004);
                meta.setTextColor(Palette.MUTED);
                meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                meta.setPadding(0, dp(3), 0, dp(8));
                card.addView(meta);

                LinearLayout actions = new LinearLayout(CustomerReceiptsActivity.this);
                actions.setOrientation(LinearLayout.HORIZONTAL);
                card.addView(actions);

                TextView edit = new TextView(CustomerReceiptsActivity.this);
                edit.setId(6005);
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

                TextView remove = new TextView(CustomerReceiptsActivity.this);
                remove.setId(6006);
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

            final CustomerPayment.Voucher voucher = items.get(position);
            TextView number = (TextView) holder.findViewById(6001);
            TextView amount = (TextView) holder.findViewById(6002);
            TextView customer = (TextView) holder.findViewById(6003);
            TextView meta = (TextView) holder.findViewById(6004);
            TextView edit = (TextView) holder.findViewById(6005);
            TextView remove = (TextView) holder.findViewById(6006);

            number.setText("إذن وارد نقدية " + voucher.documentNo);
            amount.setText(Item.amount(voucher.amount) + " ج.م");
            customer.setText("العميل: " + (voucher.customerName.length() > 0
                    ? voucher.customerName : "بدون اسم")
                    + "  •  كود " + voucher.customerCode);
            meta.setText((voucher.date == null ? "" : dateFormat.format(voucher.date))
                    + (voucher.notes.length() > 0 ? "  •  " + voucher.notes : ""));

            edit.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    edit(voucher);
                }
            });
            remove.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    confirmDelete(voucher);
                }
            });
            holder.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    edit(voucher);
                }
            });
            return holder;
        }
    }
}
