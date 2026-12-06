package com.micropos.qviewer;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * The customer card of the POS: code, name, address, the two phones, e-mail,
 * notes, the opening مدين / دائن balances and the آجل / نقدى kind.
 *
 * The opening balances are the two columns the statement starts from
 * (CV_OPENCREDIT - CV_OPENDEBIT), so whatever is typed here is what the
 * customer account and its PDF begin with. The code stays fixed once the
 * customer exists, so its movements and offline key never move.
 */
public class CustomerFormActivity extends Activity {

    static final String EXTRA_CODE = "customer_code";

    // request code لاختيار kontakt من الهاتف
    private static final int REQ_PICK_CONTACT = 101;

    // request code للصلاحية لقراءة سجل الهاتف
    private static final int REQ_CONTACT_PERMISSION = 102;

    private int editCode;

    private EditText codeBox;
    private EditText nameBox;
    private EditText addressBox;
    private EditText phoneBox;
    private EditText phone2Box;
    private EditText emailBox;
    private EditText notesBox;
    private EditText debitBox;
    private EditText creditBox;
    private TextView creditChip;
    private TextView cashChip;

    private TextView status;
    private TextView statusDetail;
    private View statusDot;
    private TextView saveButton;

    private int kind = CustomerBook.KIND_CREDIT;
    private boolean loading;
    private boolean saving;
    private String loadError;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().setStatusBarColor(Palette.BLUE_INK);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        DbConfig.init(this);
        editCode = getIntent().getIntExtra(EXTRA_CODE, 0);
        setContentView(buildScreen());
        applyStatus();

        if (editMode()) {
            load();
        }
    }

    private boolean editMode() {
        return editCode > 0;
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

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.addView(buildForm());
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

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
        title.setText(editMode() ? "تعديل عميل" : "إضافة عميل");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText(editMode()
                ? "عميل بكود " + editCode + " — عدّل البيانات ثم احفظ"
                : "بيانات العميل ورصيده الافتتاحي");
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

    private View buildForm() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(12), dp(12), dp(12), dp(6));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Palette.bordered(Palette.CARD, dp(18), Palette.LINE, dp(1)));
        card.setElevation(dp(2));
        card.setPadding(dp(14), dp(14), dp(14), dp(16));

        card.addView(sectionCaption("بيانات العميل"));

        codeBox = field("كود العميل", InputType.TYPE_CLASS_NUMBER, 9, false);
        card.addView(formRow("كود العميل", codeField()));

        nameBox = field("اسم العميل", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, CustomerBook.MAX_NAME, false);
        card.addView(formRow("الاسم", nameBox));

        card.addView(contactPickerRow());

        addressBox = field("العنوان (اختياري)", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, CustomerBook.MAX_ADDRESS, false);
        card.addView(formRow("العنوان", addressBox));

        phoneBox = field("التليفون", InputType.TYPE_CLASS_PHONE, CustomerBook.MAX_PHONE, false);
        card.addView(formRow("التليفون", phoneBox));

        phone2Box = field("تليفون 2", InputType.TYPE_CLASS_PHONE, CustomerBook.MAX_PHONE, false);
        card.addView(formRow("تليفون 2", phone2Box));

        emailBox = field("E-Mail", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, CustomerBook.MAX_EMAIL, false);
        card.addView(formRow("E-Mail", emailBox));

        notesBox = field("ملاحظات على العميل (اختياري)", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE, CustomerBook.MAX_NOTES, true);
        card.addView(formRow("ملاحظات", notesBox));

        card.addView(divider());

        card.addView(sectionCaption("الرصيد الافتتاحي"));

        debitBox = field("0.00", InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_DECIMAL, 12, false);
        card.addView(formRow("رصيد مدين", debitBox));

        creditBox = field("0.00", InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_DECIMAL, 12, false);
        card.addView(formRow("رصيد دائن", creditBox));

        TextView hint = new TextView(this);
        hint.setText("المدين والدائن هما أول ما يبدأ منه كشف الحساب: الدائن يزيد مستحق العميل، والمدين يُخصم منه.");
        hint.setTextColor(Palette.MUTED);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        hint.setBackground(Palette.solid(Palette.FIELD, dp(10)));
        hint.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintParams.topMargin = dp(2);
        hintParams.bottomMargin = dp(10);
        card.addView(hint, hintParams);

        card.addView(sectionCaption("نوع التعامل"));
        card.addView(kindRow());

        wrap.addView(card);
        return wrap;
    }

    private TextView sectionCaption(String text) {
        TextView caption = new TextView(this);
        caption.setText(text);
        caption.setTextColor(Palette.MUTED);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        caption.setTypeface(null, Typeface.BOLD);
        caption.setPadding(0, 0, 0, dp(10));
        return caption;
    }

    private View divider() {
        View divider = new View(this);
        divider.setBackgroundColor(Palette.LINE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        params.topMargin = dp(4);
        params.bottomMargin = dp(14);
        divider.setLayoutParams(params);
        return divider;
    }

    /** One text field in the app's own field style. */
    private EditText field(String hint, int inputType, int maxLength, boolean multiline) {
        EditText box = new EditText(this);
        box.setHint(hint);
        box.setHintTextColor(Palette.MUTED);
        box.setTextColor(Palette.TEXT);
        box.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        box.setInputType(inputType);
        box.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLength)});
        box.setBackground(Palette.bordered(Palette.FIELD, dp(11), Palette.LINE, dp(1)));
        box.setPadding(dp(12), dp(9), dp(12), dp(9));
        if (multiline) {
            box.setSingleLine(false);
            box.setMinLines(2);
            box.setMaxLines(4);
            box.setGravity(Gravity.TOP);
        } else {
            box.setSingleLine(true);
            box.setGravity(Gravity.CENTER_VERTICAL);
        }
        box.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                if (statusDetail != null) {
                    statusDetail.setVisibility(View.GONE);
                }
            }
        });
        return box;
    }

    /** Label on the right, control filling the rest of the line. */
    private LinearLayout formRow(String label, View field) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.bottomMargin = dp(10);
        row.setLayoutParams(rowParams);

        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setTextColor(Palette.TEXT);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        caption.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.32f);
        captionParams.setMarginEnd(dp(8));
        row.addView(caption, captionParams);

        row.addView(field, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.68f));
        return row;
    }

    /** The code box with the "…" button that fills the first free code. */
    private LinearLayout codeField() {
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.HORIZONTAL);
        holder.setGravity(Gravity.CENTER_VERTICAL);

        holder.addView(codeBox, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView next = new TextView(this);
        next.setText("…");
        next.setTextColor(Color.WHITE);
        next.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        next.setTypeface(null, Typeface.BOLD);
        next.setGravity(Gravity.CENTER);
        next.setBackground(Palette.gradient(Palette.BLUE, Palette.BLUE_DEEP,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(10)));
        next.setClickable(true);
        next.setContentDescription("اقترح أول كود عميل متاح");
        next.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                suggestCode();
            }
        });
        LinearLayout.LayoutParams nextParams = new LinearLayout.LayoutParams(dp(44), dp(40));
        nextParams.setMarginStart(dp(8));
        holder.addView(next, nextParams);

        if (editMode()) {
            codeBox.setEnabled(false);
            codeBox.setTextColor(Palette.MUTED);
            next.setVisibility(View.GONE);
        }
        return holder;
    }

    /** آجل / نقدى, a pair of chips where exactly one is on. */
    private View kindRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        creditChip = chip("آجل");
        LinearLayout.LayoutParams creditParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        creditParams.setMarginEnd(dp(6));
        row.addView(creditChip, creditParams);

        cashChip = chip("نقدى");
        LinearLayout.LayoutParams cashParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cashParams.setMarginStart(dp(6));
        row.addView(cashChip, cashParams);

        creditChip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                kind = CustomerBook.KIND_CREDIT;
                applyKind();
            }
        });
        cashChip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                kind = CustomerBook.KIND_CASH;
                applyKind();
            }
        });

        applyKind();
        return row;
    }

    private TextView chip(String label) {
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        chip.setTypeface(null, Typeface.BOLD);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(0, dp(10), 0, dp(10));
        chip.setClickable(true);
        chip.setContentDescription(label);
        return chip;
    }

    private void applyKind() {
        boolean credit = kind == CustomerBook.KIND_CREDIT;
        if (creditChip != null) {
            if (credit) {
                creditChip.setTextColor(Color.WHITE);
                creditChip.setBackground(Palette.gradient(Palette.BLUE, Palette.BLUE_DEEP,
                        GradientDrawable.Orientation.LEFT_RIGHT, dp(11)));
                creditChip.setContentDescription("آجل — مفعّل");
            } else {
                creditChip.setTextColor(Palette.MUTED);
                creditChip.setBackground(Palette.bordered(Palette.FIELD, dp(11),
                        Palette.LINE, dp(1)));
                creditChip.setContentDescription("آجل");
            }
        }
        if (cashChip != null) {
            if (credit) {
                cashChip.setTextColor(Palette.MUTED);
                cashChip.setBackground(Palette.bordered(Palette.FIELD, dp(11),
                        Palette.LINE, dp(1)));
                cashChip.setContentDescription("نقدى");
            } else {
                cashChip.setTextColor(Color.WHITE);
                cashChip.setBackground(Palette.gradient(Palette.MAGENTA, Palette.MAGENTA_DEEP,
                        GradientDrawable.Orientation.LEFT_RIGHT, dp(11)));
                cashChip.setContentDescription("نقدى — مفعّل");
            }
        }
    }

    private View buildFooter() {
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setBackgroundColor(Palette.CARD);
        footer.setElevation(dp(8));
        footer.setPadding(dp(12), dp(8), dp(12), dp(12));

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(dp(4), 0, dp(4), dp(8));

        statusDot = new View(this);
        statusDot.setBackground(Palette.solid(Palette.MUTED, dp(3)));
        statusRow.addView(statusDot, new LinearLayout.LayoutParams(dp(6), dp(6)));

        LinearLayout lines = new LinearLayout(this);
        lines.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams linesParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        linesParams.setMarginStart(dp(6));
        statusRow.addView(lines, linesParams);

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
        footer.addView(statusRow);

        saveButton = new TextView(this);
        saveButton.setText(editMode() ? "حفظ التعديل" : "حفظ العميل");
        saveButton.setTextColor(Color.WHITE);
        saveButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        saveButton.setTypeface(null, Typeface.BOLD);
        saveButton.setGravity(Gravity.CENTER);
        saveButton.setBackground(Palette.gradient(Palette.BLUE, Palette.MAGENTA,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        saveButton.setClickable(true);
        saveButton.setContentDescription(editMode() ? "حفظ تعديل العميل" : "حفظ العميل");
        saveButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                save();
            }
        });
        footer.addView(saveButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        return footer;
    }

    /** Row with the "bring from contacts" button under the name field. */
    private View contactPickerRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.bottomMargin = dp(10);
        row.setLayoutParams(rowParams);

        TextView spacer = new TextView(this);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 0.32f));

        TextView pick = new TextView(this);
        pick.setText("📇 جلب الاسم والرقم من سجل الهاتف");
        pick.setTextColor(Palette.BLUE);
        pick.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        pick.setTypeface(null, Typeface.BOLD);
        pick.setGravity(Gravity.CENTER);
        pick.setPadding(dp(10), dp(9), dp(10), dp(9));
        pick.setBackground(Palette.bordered(Palette.FIELD, dp(11), Palette.LINE, dp(1)));
        pick.setClickable(true);
        pick.setContentDescription("اختيار اسم العميل ورقمه من سجل الهاتف");
        pick.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickFromContacts();
            }
        });

        row.addView(pick, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.68f));
        return row;
    }

    private void applyStatus() {
        if (status == null) {
            return;
        }
        if (saving) {
            status.setText("جارٍ حفظ العميل في قاعدة البيانات …");
            status.setTextColor(Palette.BLUE);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else if (loadError != null) {
            status.setText("تعذر تحميل بيانات العميل");
            status.setTextColor(Palette.TEXT);
            statusDetail.setText(loadError);
            statusDetail.setVisibility(View.VISIBLE);
            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
        } else if (loading) {
            status.setText("جارٍ تحميل بيانات العميل …");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else {
            status.setText(editMode()
                    ? "الكود " + editCode + " ثابت، ويمكن تعديل بقية البيانات"
                    : "أدخل الكود والاسم على الأقل ثم احفظ");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
        }
    }

    /** Reads the customer being edited and fills every field with its values. */
    private void load() {
        loading = true;
        loadError = null;
        applyStatus();

        new Thread(new Runnable() {
            public void run() {
                CustomerBook.Entry loaded = null;
                Throwable failure = null;
                try {
                    loaded = CustomerBook.get(editCode);
                } catch (Throwable error) {
                    failure = error;
                }
                final CustomerBook.Entry entry = loaded;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loading = false;
                        if (entry == null) {
                            loadError = error != null
                                    ? CustomerBook.describe(error)
                                    : "العميل غير موجود";
                            applyStatus();
                            Toast.makeText(CustomerFormActivity.this,
                                    error != null
                                            ? "تعذر تحميل العميل: " + CustomerBook.describe(error)
                                            : "العميل بكود " + editCode + " غير موجود",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        fill(entry);
                        applyStatus();
                    }
                });
            }
        }).start();
    }

    private void fill(CustomerBook.Entry entry) {
        codeBox.setText(String.valueOf(entry.code));
        nameBox.setText(entry.name);
        addressBox.setText(entry.address);
        phoneBox.setText(entry.phone);
        phone2Box.setText(entry.phone2);
        emailBox.setText(entry.email);
        notesBox.setText(entry.notes);
        debitBox.setText(entry.debit == 0d ? "" : Item.money(entry.debit));
        creditBox.setText(entry.credit == 0d ? "" : Item.money(entry.credit));
        kind = entry.kind == CustomerBook.KIND_CASH
                ? CustomerBook.KIND_CASH : CustomerBook.KIND_CREDIT;
        applyKind();
    }

    /** Puts the first free code in the box, so a new customer needs no guessing. */
    private void suggestCode() {
        if (editMode()) {
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                Integer next = null;
                try {
                    next = CustomerBook.nextCode();
                } catch (Throwable ignored) {
                    // the code can still be typed by hand
                }
                final Integer code = next;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (code == null) {
                            Toast.makeText(CustomerFormActivity.this,
                                    "تعذر قراءة الكود التالي من قاعدة البيانات",
                                            Toast.LENGTH_LONG).show();
                            return;
                        }
                        codeBox.setText(String.valueOf(code));
                        codeBox.setSelection(codeBox.getText().length());
                    }
                });
            }
        }).start();
    }

    /** Pick a contact from the phone book and fill name and phone fields. */
    private void pickFromContacts() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && checkSelfPermission(Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS},
                    REQ_CONTACT_PERMISSION);
            return;
        }
        launchContactPicker();
    }

    /** Launch the contacts picker intent (phone-only). */
    private void launchContactPicker() {
        Intent pick = new Intent(Intent.ACTION_PICK,
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
        pick.setType(ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE);
        try {
            startActivityForResult(pick, REQ_PICK_CONTACT);
        } catch (Exception error) {
            Toast.makeText(this, "لا يوجد تطبيق لسجل الهاتف", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_CONTACT_PERMISSION) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                launchContactPicker();
            } else {
                Toast.makeText(this, "الصلاحية مطلوبة لقراءة الأسماء والأرقام", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK_CONTACT || resultCode != RESULT_OK || data == null) {
            return;
        }
        Uri uri = data.getData();
        if (uri == null) {
            return;
        }
        String name = "";
        String phone = "";
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(uri, new String[]{                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                name = cursor.getString(0);
                phone = cursor.getString(1);
            }
        } catch (Exception error) {
            // fall through to the toast below
        } finally {
            if (cursor != null) cursor.close();
        }
        if ((name == null || name.trim().length() == 0)
                && (phone == null || phone.trim().length() == 0)) {
            Toast.makeText(this, "تعذر قراءة بيانات جهة الاتصال", Toast.LENGTH_LONG).show();
            return;
        }
        if (name != null && name.trim().length() > 0) {
            nameBox.setText(name.trim());
            nameBox.setSelection(nameBox.getText().length());
        }
        if (phone != null && phone.trim().length() > 0) {
            phoneBox.setText(phone.trim());
            phoneBox.setSelection(phoneBox.getText().length());
        }
        Toast.makeText(this, "تم جلب الاسم والرقم من سجل الهاتف", Toast.LENGTH_SHORT).show();
    }

    private void save() {
        if (saving || loading) {
            return;
        }
        final String codeText = codeBox.getText().toString().trim();
        final String name = nameBox.getText().toString().trim();
        final String address = addressBox.getText().toString().trim();
        final String phone = phoneBox.getText().toString().trim();
        final String phone2 = phone2Box.getText().toString().trim();
        final String email = emailBox.getText().toString().trim();
        final String notes = notesBox.getText().toString().trim();
        final double debit = CustomerBook.parseMoney(debitBox.getText().toString());
        final double credit = CustomerBook.parseMoney(creditBox.getText().toString());

        int code = editCode;
        if (!editMode()) {
            try {
                code = Integer.parseInt(codeText);
            } catch (NumberFormatException error) {
                code = 0;
            }
            if (code <= 0) {
                warn("أدخل كود العميل أولًا (رقم أكبر من صفر)");
                codeBox.requestFocus();
                return;
            }
        }
        if (name.length() == 0) {
            warn("اسم العميل مطلوب");
            nameBox.requestFocus();
            return;
        }
        if (debit > CustomerBook.MAX_AMOUNT || credit > CustomerBook.MAX_AMOUNT) {
            warn("المبلغ أكبر من المسموح (99,999,999.99)");
            return;
        }

        final int customerCode = code;
        saving = true;
        applyStatus();

        new Thread(new Runnable() {
            public void run() {
                Throwable failure = null;
                boolean saved = true;
                try {
                    if (editMode()) {
                        saved = CustomerBook.update(customerCode, name, phone, phone2,
                                email, address, notes, debit, credit, kind);
                    } else {
                        CustomerBook.create(customerCode, name, phone, phone2,
                                email, address, notes, debit, credit, kind);
                    }
                } catch (Throwable error) {
                    failure = error;
                }
                final Throwable error = failure;
                final boolean done = saved;
                runOnUiThread(new Runnable() {
                    public void run() {
                        saving = false;
                        if (error != null) {
                            applyStatus();
                            warn("لم يتم الحفظ: " + CustomerBook.describe(error));
                            return;
                        }
                        if (!done) {
                            applyStatus();
                            warn("العميل لم يعد موجودًا — ارجع وحدّث القائمة");
                            return;
                        }
                        Toast.makeText(CustomerFormActivity.this,
                                editMode()
                                        ? "تم تعديل بيانات العميل"
                                        : "تمت إضافة العميل «" + name + "»",
                                Toast.LENGTH_LONG).show();
                        setResult(RESULT_OK, new Intent());
                        finish();
                    }
                });
            }
        }).start();
    }

    /** Shows a refusal in the footer and as a toast, without leaving the form. */
    private void warn(String message) {
        status.setText("لم يتم الحفظ");
        status.setTextColor(Palette.TEXT);
        statusDetail.setText(message);
        statusDetail.setVisibility(View.VISIBLE);
        statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
