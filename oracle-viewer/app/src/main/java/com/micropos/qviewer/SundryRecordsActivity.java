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
 * "سجلات النثريات": every وارد نثريات (type 8) and صرف نثريات (type 9)
 * movement, newest first, with a search box and an edit / delete action on each
 * row — the same shape as "أذون وارد النقدية".
 *
 * The search matches the type, the document number, the date, the employee,
 * the نثريات code and #م رئيسي (code or name), the box, the amount, the note
 * and "فيزا". Editing opens {@link SundryFormActivity} in its edit mode with
 * the row's type, number and box; deleting asks first and then removes the
 * TRANSACTIONS row so the box loses that movement. A movement the POS has
 * posted is refused by its trigger and the message is shown.
 */
public class SundryRecordsActivity extends Activity {

    private static final int REQ_EDIT = 2601;

    private EditText searchBox;
    private TextView status;
    private TextView statusDetail;
    private View statusDot;
    private Button retry;
    private ListAdapter adapter;

    private final List<SundryEntry.Entry> entries = new ArrayList<SundryEntry.Entry>();
    private final List<SundryEntry.Entry> visible = new ArrayList<SundryEntry.Entry>();
    private boolean loading;
    private boolean deleting;
    private String loadError;
    private boolean changed;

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
        title.setText("سجلات النثريات");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText("بحث وتعديل وحذف حركات الوارد والصرف  •  " + DbConfig.active());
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

    private View buildSearchBar() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(6));

        searchBox = new EditText(this);
        searchBox.setSingleLine(true);
        searchBox.setHint("رقم المستند أو التاريخ أو الكود أو الاسم أو المبلغ أو الملاحظات");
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
        status.setMaxLines(2);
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
        retry.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        retry.setTextColor(Color.WHITE);
        retry.setBackground(Palette.solid(Palette.RED, dp(10)));
        retry.setPadding(dp(10), 0, dp(10), 0);
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                reload();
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
        empty.setPadding(dp(24), dp(40), dp(24), dp(24));

        TextView title = new TextView(this);
        title.setText("لا توجد حركات نثريات مطابقة");
        title.setTextColor(Palette.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        empty.addView(title);

        TextView hint = new TextView(this);
        hint.setText("غيّر كلمة البحث، أو أضف حركة جديدة من شاشة وارد وصادر نثريات");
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
                List<SundryEntry.Entry> loaded = null;
                Throwable failure = null;
                try {
                    loaded = SundryEntry.entries();
                } catch (Throwable error) {
                    failure = error;
                }
                final List<SundryEntry.Entry> rows = loaded;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loading = false;
                        if (rows != null) {
                            entries.clear();
                            entries.addAll(rows);
                            loadError = null;
                        } else {
                            loadError = SundryEntry.describe(error);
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
        double incoming = 0d;
        double spent = 0d;
        for (SundryEntry.Entry entry : entries) {
            if (entry.matches(term)) {
                visible.add(entry);
                if (entry.isIncoming()) {
                    incoming += entry.amount;
                } else {
                    spent += entry.amount;
                }
            }
        }
        adapter.setRows(visible);

        if (loadError != null) {
            status.setText("تعذر تحميل سجلات النثريات");
            status.setTextColor(Palette.TEXT);
            statusDetail.setText(loadError);
            statusDetail.setVisibility(View.VISIBLE);
            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
            retry.setVisibility(View.VISIBLE);
        } else if (loading) {
            status.setText("جارٍ تحميل سجلات النثريات …");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else if (deleting) {
            status.setText("جارٍ حذف الحركة …");
            status.setTextColor(Palette.BLUE);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else {
            status.setText(String.format(Locale.US,
                    "%d حركة  •  وارد %s  •  صادر %s  •  الصافي %s ج.م",
                    visible.size(), Item.amount(incoming), Item.amount(spent),
                    Item.amount(incoming - spent)));
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
        }
    }

    private void edit(SundryEntry.Entry entry) {
        Intent intent = new Intent(this, SundryFormActivity.class);
        intent.putExtra(SundryFormActivity.EXTRA_TYPE, entry.type);
        intent.putExtra(SundryFormActivity.EXTRA_DOCUMENT, entry.documentNo);
        intent.putExtra(SundryFormActivity.EXTRA_WSID, entry.wsid);
        startActivityForResult(intent, REQ_EDIT);
    }

    private void confirmDelete(final SundryEntry.Entry entry) {
        String when = entry.date == null ? "" : " بتاريخ " + dateFormat.format(entry.date);
        new AlertDialog.Builder(this)
                .setTitle("حذف حركة نثريات")
                .setMessage("حذف «" + entry.typeLabel() + "» رقم " + entry.documentNo
                        + " بمبلغ " + Item.amount(entry.amount) + " ج.م" + when + "؟"
                        + "\nسيُلغى أثر الحركة في الخزنة ولا يمكن الرجوع.")
                .setPositiveButton("حذف", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        delete(entry);
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void delete(final SundryEntry.Entry entry) {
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
                    removed = SundryEntry.delete(entry.type, entry.documentNo, entry.wsid);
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
                            status.setText("لم يتم حذف الحركة");
                            status.setTextColor(Palette.TEXT);
                            statusDetail.setText(SundryEntry.describe(error));
                            statusDetail.setVisibility(View.VISIBLE);
                            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
                            Toast.makeText(SundryRecordsActivity.this,
                                    "لم يتم الحذف: " + SundryEntry.describe(error),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (!done) {
                            Toast.makeText(SundryRecordsActivity.this,
                                    "الحركة لم تعد موجودة — حدّث القائمة",
                                    Toast.LENGTH_LONG).show();
                            reload();
                            return;
                        }
                        changed = true;
                        setResult(RESULT_OK);
                        Toast.makeText(SundryRecordsActivity.this,
                                "تم حذف «" + entry.typeLabel() + "» رقم " + entry.documentNo,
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
            changed = true;
            setResult(RESULT_OK);
            Toast.makeText(this, "تم تحديث الحركة", Toast.LENGTH_SHORT).show();
            reload();
        }
    }

    private class ListAdapter extends BaseAdapter {

        private List<SundryEntry.Entry> items = new ArrayList<SundryEntry.Entry>();

        void setRows(List<SundryEntry.Entry> newRows) {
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
                holder = new LinearLayout(SundryRecordsActivity.this);
                holder.setOrientation(LinearLayout.VERTICAL);
                holder.setPadding(0, dp(4), 0, dp(4));

                LinearLayout card = new LinearLayout(SundryRecordsActivity.this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
                card.setElevation(dp(1));
                card.setPadding(dp(14), dp(11), dp(14), dp(10));
                holder.addView(card, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

                LinearLayout top = new LinearLayout(SundryRecordsActivity.this);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);
                card.addView(top);

                TextView title = new TextView(SundryRecordsActivity.this);
                title.setId(6101);
                title.setTextColor(Palette.TEXT);
                title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                title.setTypeface(null, Typeface.BOLD);
                title.setMaxLines(1);
                title.setEllipsize(android.text.TextUtils.TruncateAt.END);
                top.addView(title, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView amount = new TextView(SundryRecordsActivity.this);
                amount.setId(6102);
                amount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                amount.setTypeface(null, Typeface.BOLD);
                LinearLayout.LayoutParams amountParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                amountParams.setMarginStart(dp(8));
                top.addView(amount, amountParams);

                TextView when = new TextView(SundryRecordsActivity.this);
                when.setId(6103);
                when.setTextColor(Palette.TEXT);
                when.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                when.setPadding(0, dp(5), 0, 0);
                card.addView(when);

                TextView codes = new TextView(SundryRecordsActivity.this);
                codes.setId(6104);
                codes.setTextColor(Palette.MUTED);
                codes.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                codes.setPadding(0, dp(3), 0, 0);
                card.addView(codes);

                TextView notes = new TextView(SundryRecordsActivity.this);
                notes.setId(6105);
                notes.setTextColor(Palette.MUTED);
                notes.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                notes.setPadding(0, dp(3), 0, 0);
                card.addView(notes);

                LinearLayout actions = new LinearLayout(SundryRecordsActivity.this);
                actions.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                actionsParams.topMargin = dp(8);
                card.addView(actions, actionsParams);

                TextView edit = new TextView(SundryRecordsActivity.this);
                edit.setId(6106);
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

                TextView remove = new TextView(SundryRecordsActivity.this);
                remove.setId(6107);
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

            final SundryEntry.Entry entry = items.get(position);
            TextView title = (TextView) holder.findViewById(6101);
            TextView amount = (TextView) holder.findViewById(6102);
            TextView when = (TextView) holder.findViewById(6103);
            TextView codes = (TextView) holder.findViewById(6104);
            TextView notes = (TextView) holder.findViewById(6105);
            TextView edit = (TextView) holder.findViewById(6106);
            TextView remove = (TextView) holder.findViewById(6107);

            int color = entry.isIncoming() ? Palette.GREEN : Palette.RED;
            title.setText(entry.typeLabel() + "  •  مستند " + entry.documentNo);
            amount.setText(Item.amount(entry.amount) + " ج.م");
            amount.setTextColor(color);
            when.setText("التاريخ: " + (entry.date == null ? "—" : dateFormat.format(entry.date))
                    + "  •  الموظف: " + entry.employeeLabel());

            StringBuilder codeText = new StringBuilder();
            codeText.append("كود النثريات: ").append(entry.paidLabel());
            codeText.append("  •  #م رئيسي: ").append(entry.parentLabel());
            codeText.append("  •  خزنة ").append(entry.wsid);
            if (entry.visaOther) {
                codeText.append("  •  فيزا (أخرى)");
            }
            codes.setText(codeText.toString());

            if (entry.notes.length() > 0) {
                notes.setText("ملاحظات: " + entry.notes);
                notes.setVisibility(View.VISIBLE);
            } else {
                notes.setVisibility(View.GONE);
            }

            edit.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    edit(entry);
                }
            });
            remove.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    confirmDelete(entry);
                }
            });
            holder.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    edit(entry);
                }
            });
            return holder;
        }
    }
}
