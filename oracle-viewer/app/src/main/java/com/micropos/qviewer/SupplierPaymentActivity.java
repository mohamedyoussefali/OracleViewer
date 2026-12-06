package com.micropos.qviewer;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.InputMethodManager;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * "صرف نقدية للموردين": one cash payment on a supplier's account.
 *
 * The screen keeps the shop's document form: the document number is taken from
 * the table (next cash payment, type 5), the date defaults to today, the
 * supplier is chosen by code or by searching the name, then the amount and a
 * note. Saving writes one TRANSACTIONS row (see {@link SupplierPayment}) and
 * the supplier account gains the payment immediately.
 *
 * The same form edits an existing payment when it is opened with
 * {@link #EXTRA_DOCUMENT}: it starts from the saved values and saves with an
 * UPDATE instead of an INSERT.
 */
public class SupplierPaymentActivity extends Activity {

    private static final int REQ_PICK = 301;

    /** Set to a payment's document number to open the form in edit mode. */
    static final String EXTRA_DOCUMENT = "payment_document";
    /** The box that owns that document; defaults to this app's box. */
    static final String EXTRA_WSID = "payment_wsid";

    private TextView documentView;
    private TextView dateView;
    private EditText codeBox;
    private TextView supplierNameView;
    private EditText amountBox;
    private EditText notesBox;
    private TextView successView;
    private TextView status;
    private TextView statusDetail;
    private View statusDot;
    private TextView saveButton;

    private final List<Supplier> suppliers = new ArrayList<Supplier>();
    private Supplier selected;
    private Date date = new Date();
    private int documentNo;
    /** 0 for a new payment; the document number when editing an existing one. */
    private int editDocument;
    private int editWsid = SupplierPayment.WORKSTATION;
    private boolean loading;
    private boolean saving;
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
        getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        editDocument = getIntent().getIntExtra(EXTRA_DOCUMENT, 0);
        editWsid = getIntent().getIntExtra(EXTRA_WSID, SupplierPayment.WORKSTATION);

        setContentView(buildScreen());
        loadForm();
        if (editMode()) {
            loadVoucher();
        }
    }

    private boolean editMode() {
        return editDocument > 0;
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
        title.setText(editMode() ? "تعديل إذن صرف نقدية" : "صرف نقدية للموردين");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText(editMode()
                ? "إذن رقم " + editDocument + " — عدّل البيانات ثم احفظ"
                : "دفعة نقدية تُسجَّل على حساب المورد");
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

        TextView caption = new TextView(this);
        caption.setText("بيانات الصرف");
        caption.setTextColor(Palette.MUTED);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        caption.setTypeface(null, Typeface.BOLD);
        caption.setPadding(0, 0, 0, dp(10));
        card.addView(caption);

        documentView = readOnlyValue("—", Palette.TEXT, true);
        card.addView(formRow("رقم المستند", documentView));

        dateView = readOnlyValue(dateFormat.format(date), Palette.TEXT, false);
        dateView.setClickable(true);
        dateView.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickDate();
            }
        });
        card.addView(formRow("التاريخ", dateField()));

        codeBox = new EditText(this);
        codeBox.setSingleLine(true);
        codeBox.setInputType(InputType.TYPE_CLASS_NUMBER);
        codeBox.setFilters(new InputFilter[]{new InputFilter.LengthFilter(9)});
        codeBox.setHint("كود المورد");
        codeBox.setHintTextColor(Palette.MUTED);
        codeBox.setTextColor(Palette.TEXT);
        codeBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        codeBox.setTypeface(null, Typeface.BOLD);
        codeBox.setBackground(Palette.bordered(Palette.FIELD, dp(11), Palette.LINE, dp(1)));
        codeBox.setPadding(dp(12), dp(9), dp(12), dp(9));
        codeBox.setGravity(Gravity.CENTER_VERTICAL);
        codeBox.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                if (!bindingCode) {
                    resolveTypedCode();
                }
            }
        });
        card.addView(formRow("كود المورد", codeField()));

        supplierNameView = new TextView(this);
        supplierNameView.setText("لم يتم اختيار مورد");
        supplierNameView.setTextColor(Palette.MUTED);
        supplierNameView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        supplierNameView.setBackground(Palette.solid(Palette.FIELD, dp(11)));
        supplierNameView.setPadding(dp(12), dp(9), dp(12), dp(9));
        card.addView(formRow("اسم المورد", supplierNameView));

        amountBox = new EditText(this);
        amountBox.setSingleLine(true);
        amountBox.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        amountBox.setFilters(new InputFilter[]{new InputFilter.LengthFilter(12)});
        amountBox.setHint("0.00");
        amountBox.setHintTextColor(Palette.MUTED);
        amountBox.setTextColor(Palette.TEXT);
        amountBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        amountBox.setTypeface(null, Typeface.BOLD);
        amountBox.setBackground(Palette.bordered(Palette.FIELD, dp(11), Palette.LINE, dp(1)));
        amountBox.setPadding(dp(12), dp(9), dp(12), dp(9));
        amountBox.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                if (successView != null) {
                    successView.setVisibility(View.GONE);
                }
            }
        });
        card.addView(formRow("المبلغ", amountBox));

        notesBox = new EditText(this);
        notesBox.setSingleLine(false);
        notesBox.setMinLines(2);
        notesBox.setMaxLines(4);
        notesBox.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        notesBox.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(SupplierPayment.MAX_NOTES)});
        notesBox.setHint("ملاحظات على الدفعة (اختياري)");
        notesBox.setHintTextColor(Palette.MUTED);
        notesBox.setTextColor(Palette.TEXT);
        notesBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        notesBox.setBackground(Palette.bordered(Palette.FIELD, dp(11), Palette.LINE, dp(1)));
        notesBox.setPadding(dp(12), dp(9), dp(12), dp(9));
        notesBox.setGravity(Gravity.TOP);
        notesBox.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                if (successView != null) {
                    successView.setVisibility(View.GONE);
                }
            }
        });
        card.addView(formRow("ملاحظات", notesBox));

        successView = new TextView(this);
        successView.setTextColor(Palette.GREEN);
        successView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        successView.setTypeface(null, Typeface.BOLD);
        successView.setBackground(Palette.solid(Palette.GREEN_TINT, dp(11)));
        successView.setPadding(dp(12), dp(10), dp(12), dp(10));
        successView.setVisibility(View.GONE);
        LinearLayout.LayoutParams successParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        successParams.topMargin = dp(12);
        card.addView(successView, successParams);

        wrap.addView(card);
        return wrap;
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

    /** A box that shows a value without editing it. */
    private TextView readOnlyValue(String text, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        if (bold) {
            view.setTypeface(null, Typeface.BOLD);
        }
        view.setBackground(Palette.bordered(Palette.FIELD, dp(11), Palette.LINE, dp(1)));
        view.setPadding(dp(12), dp(9), dp(12), dp(9));
        return view;
    }

    /** Date field with the calendar button the shop's form shows next to it. */
    private LinearLayout dateField() {
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.HORIZONTAL);
        holder.setGravity(Gravity.CENTER_VERTICAL);

        TextView calendar = new TextView(this);
        calendar.setText("\uD83D\uDCC5");
        calendar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        calendar.setGravity(Gravity.CENTER);
        calendar.setBackground(Palette.solid(Palette.BLUE_TINT, dp(10)));
        calendar.setClickable(true);
        calendar.setContentDescription("اختيار التاريخ");
        calendar.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickDate();
            }
        });
        LinearLayout.LayoutParams calendarParams = new LinearLayout.LayoutParams(dp(42), dp(40));
        calendarParams.setMarginEnd(dp(6));
        holder.addView(calendar, calendarParams);

        holder.addView(dateView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return holder;
    }

    /** Supplier code box with the "…" button that opens the supplier search. */
    private LinearLayout codeField() {
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.HORIZONTAL);
        holder.setGravity(Gravity.CENTER_VERTICAL);

        holder.addView(codeBox, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView browse = new TextView(this);
        browse.setText("…");
        browse.setTextColor(Color.WHITE);
        browse.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        browse.setTypeface(null, Typeface.BOLD);
        browse.setGravity(Gravity.CENTER);
        browse.setBackground(Palette.gradient(Palette.BLUE, Palette.BLUE_DEEP,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(10)));
        browse.setClickable(true);
        browse.setContentDescription("البحث عن مورد بالاسم أو الكود");
        browse.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivityForResult(
                        new Intent(SupplierPaymentActivity.this, SupplierPickerActivity.class),
                        REQ_PICK);
            }
        });
        LinearLayout.LayoutParams browseParams = new LinearLayout.LayoutParams(dp(44), dp(40));
        browseParams.setMarginStart(dp(8));
        holder.addView(browse, browseParams);
        return holder;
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
        saveButton.setText(editMode() ? "حفظ التعديل" : "حفظ الصرف");
        saveButton.setTextColor(Color.WHITE);
        saveButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        saveButton.setTypeface(null, Typeface.BOLD);
        saveButton.setGravity(Gravity.CENTER);
        saveButton.setBackground(Palette.gradient(Palette.BLUE, Palette.MAGENTA,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        saveButton.setClickable(true);
        saveButton.setContentDescription(
                editMode() ? "حفظ تعديل إذن الصرف" : "حفظ صرف النقدية");
        saveButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                save();
            }
        });
        footer.addView(saveButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        return footer;
    }

    private void pickDate() {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date);
        DatePickerDialog dialog = new DatePickerDialog(this,
                new DatePickerDialog.OnDateSetListener() {
                    public void onDateSet(DatePicker view, int year, int month, int day) {
                        Calendar picked = Calendar.getInstance();
                        picked.set(year, month, day, 0, 0, 0);
                        picked.set(Calendar.MILLISECOND, 0);
                        date = picked.getTime();
                        dateView.setText(dateFormat.format(date));
                        successView.setVisibility(View.GONE);
                    }
                },
                calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH));
        dialog.show();
    }

    /** Reads the next document number and the supplier list from Oracle. */
    private void loadForm() {
        loading = true;
        loadError = null;
        applyStatus();

        new Thread(new Runnable() {
            public void run() {
                List<Supplier> loaded = null;
                int next = 0;
                Throwable failure = null;
                try {
                    loaded = SupplierPayment.suppliers();
                    next = SupplierPayment.nextDocumentNo();
                } catch (Throwable error) {
                    failure = error;
                }
                final List<Supplier> rows = loaded;
                final int number = next;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loading = false;
                        if (rows != null) {
                            suppliers.clear();
                            suppliers.addAll(rows);
                            documentNo = editMode() ? editDocument : number;
                            documentView.setText(String.valueOf(documentNo));
                            loadError = null;
                            resolveTypedCode();
                        } else {
                            loadError = OracleSource.describeError(error);
                        }
                        applyStatus();
                    }
                });
            }
        }).start();
    }

    /** Reads the payment being edited and fills the form with its values. */
    private void loadVoucher() {
        new Thread(new Runnable() {
            public void run() {
                SupplierPayment.Voucher loaded = null;
                Throwable failure = null;
                try {
                    loaded = SupplierPayment.voucher(editDocument, editWsid);
                } catch (Throwable error) {
                    failure = error;
                }
                final SupplierPayment.Voucher voucher = loaded;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (voucher != null) {
                            fill(voucher);
                            return;
                        }
                        Toast.makeText(SupplierPaymentActivity.this,
                                error != null
                                        ? "تعذر تحميل الإذن: "
                                        + SupplierPayment.describe(error)
                                        : "الإذن رقم " + editDocument + " غير موجود",
                                Toast.LENGTH_LONG).show();
                        finish();
                    }
                });
            }
        }).start();
    }

    private void fill(SupplierPayment.Voucher voucher) {
        date = voucher.date == null ? new Date() : voucher.date;
        dateView.setText(dateFormat.format(date));

        Supplier supplier = new Supplier(voucher.supplierCode, voucher.supplierName);
        for (Supplier row : suppliers) {
            if (row.code == voucher.supplierCode) {
                supplier = row;
                break;
            }
        }
        bindingCode = true;
        codeBox.setText(String.valueOf(voucher.supplierCode));
        codeBox.setSelection(codeBox.getText().length());
        bindingCode = false;
        setSupplier(voucher.supplierCode > 0 ? supplier : null,
                voucher.supplierCode > 0 ? null : "الإذن غير مرتبط بمورد");

        amountBox.setText(String.format(Locale.US, "%.2f", voucher.amount));
        notesBox.setText(voucher.notes);
        successView.setVisibility(View.GONE);
    }

    /** Re-reads only the document number, after a payment was saved. */
    private void refreshDocumentNo() {
        new Thread(new Runnable() {
            public void run() {
                try {
                    final int next = SupplierPayment.nextDocumentNo();
                    runOnUiThread(new Runnable() {
                        public void run() {
                            documentNo = next;
                            documentView.setText(String.valueOf(next));
                        }
                    });
                } catch (Throwable ignored) {
                    // the number is only a preview; the save itself reads it again
                }
            }
        }).start();
    }

    private void applyStatus() {
        if (saving) {
            status.setText("جارٍ حفظ الصرف في قاعدة البيانات …");
            status.setTextColor(Palette.BLUE);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else if (loadError != null) {
            status.setText("تعذر الاتصال بقاعدة البيانات — لا يمكن الحفظ");
            status.setTextColor(Palette.TEXT);
            statusDetail.setText(loadError);
            statusDetail.setVisibility(View.VISIBLE);
            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
        } else if (loading) {
            status.setText("جارٍ تحميل رقم المستند والموردين …");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else {
            status.setText(editMode()
                    ? "إذن رقم " + documentNo + "  •  جاهز لتعديل البيانات"
                    : "رقم المستند التالي " + documentNo + "  •  جاهز للحفظ");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
        }
    }

    private boolean bindingCode;

    /** A typed code selects its supplier; an unknown code clears the selection. */
    private void resolveTypedCode() {
        String raw = codeBox.getText().toString().trim();
        if (raw.length() == 0) {
            setSupplier(null, null);
            return;
        }
        int code;
        try {
            code = Integer.parseInt(raw);
        } catch (NumberFormatException error) {
            setSupplier(null, null);
            return;
        }
        if (selected != null && selected.code == code) {
            return;
        }
        for (Supplier supplier : suppliers) {
            if (supplier.code == code) {
                setSupplier(supplier, null);
                return;
            }
        }
        setSupplier(null, "لا يوجد مورد بهذا الكود");
    }

    private void setSupplier(Supplier supplier, String message) {
        selected = supplier;
        if (supplier != null) {
            supplierNameView.setText(supplier.name);
            supplierNameView.setTextColor(Palette.TEXT);
            supplierNameView.setTypeface(null, Typeface.BOLD);
        } else {
            supplierNameView.setText(message != null ? message
                    : (suppliers.isEmpty() && loading ? "جارٍ تحميل الموردين …"
                    : "لم يتم اختيار مورد"));
            supplierNameView.setTextColor(Palette.MUTED);
            supplierNameView.setTypeface(null, Typeface.NORMAL);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK || resultCode != RESULT_OK || data == null) {
            return;
        }
        int code = data.getIntExtra(SupplierPickerActivity.EXTRA_CODE, 0);
        String name = data.getStringExtra(SupplierPickerActivity.EXTRA_NAME);
        if (code <= 0) {
            return;
        }
        Supplier picked = new Supplier(code, name);
        for (Supplier supplier : suppliers) {
            if (supplier.code == code) {
                picked = supplier;
                break;
            }
        }
        bindingCode = true;
        codeBox.setText(String.valueOf(code));
        codeBox.setSelection(codeBox.getText().length());
        bindingCode = false;
        setSupplier(picked, null);
        successView.setVisibility(View.GONE);
    }

    private void save() {
        if (saving) {
            return;
        }
        hideKeyboard();
        if (loadError != null) {
            Toast.makeText(this, "لا يوجد اتصال بقاعدة البيانات", Toast.LENGTH_LONG).show();
            loadForm();
            return;
        }
        if (selected == null) {
            Toast.makeText(this, "اختر المورد بالكود أو من زر البحث (…)", Toast.LENGTH_LONG).show();
            codeBox.requestFocus();
            return;
        }
        double amount = parseAmount(amountBox.getText().toString());
        if (amount <= 0) {
            Toast.makeText(this, "أدخل مبلغًا صحيحًا أكبر من صفر", Toast.LENGTH_LONG).show();
            amountBox.requestFocus();
            return;
        }
        if (amount > SupplierPayment.MAX_AMOUNT) {
            Toast.makeText(this, "المبلغ أكبر من الحد المسموح به", Toast.LENGTH_LONG).show();
            amountBox.requestFocus();
            return;
        }

        final int supplierCode = selected.code;
        final String supplierName = selected.name;
        final double paid = Math.rint(amount * 100) / 100;
        final String notes = notesBox.getText().toString().trim();
        final Date paidOn = date;
        final boolean editing = editMode();
        final int editingDocument = editDocument;
        final int editingWsid = editWsid;

        saving = true;
        successView.setVisibility(View.GONE);
        applyStatus();

        new Thread(new Runnable() {
            public void run() {
                int document = 0;
                Throwable failure = null;
                boolean found = true;
                try {
                    if (editing) {
                        found = SupplierPayment.update(editingDocument, editingWsid,
                                supplierCode, paidOn, paid, notes);
                        document = editingDocument;
                    } else {
                        document = SupplierPayment.save(supplierCode, paidOn, paid, notes);
                    }
                } catch (Throwable error) {
                    failure = error;
                }
                final int saved = document;
                final Throwable error = failure;
                final boolean missing = !found;
                runOnUiThread(new Runnable() {
                    public void run() {
                        saving = false;
                        if (error != null) {
                            applyStatus();
                            status.setText(editing ? "لم يتم حفظ التعديل" : "لم يتم حفظ الصرف");
                            status.setTextColor(Palette.TEXT);
                            statusDetail.setText(SupplierPayment.describe(error));
                            statusDetail.setVisibility(View.VISIBLE);
                            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
                            Toast.makeText(SupplierPaymentActivity.this,
                                    "لم يتم الحفظ: " + SupplierPayment.describe(error),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (missing) {
                            Toast.makeText(SupplierPaymentActivity.this,
                                    "الإذن لم يعد موجودًا — حدّث القائمة",
                                    Toast.LENGTH_LONG).show();
                            finish();
                            return;
                        }
                        if (editing) {
                            Toast.makeText(SupplierPaymentActivity.this,
                                    "تم حفظ تعديل الإذن رقم " + saved
                                            + " للمورد «" + supplierName + "» بمبلغ "
                                            + Item.amount(paid) + " ج.م",
                                    Toast.LENGTH_LONG).show();
                            setResult(RESULT_OK);
                            finish();
                            return;
                        }
                        documentNo = saved + 1;
                        documentView.setText(String.valueOf(documentNo));
                        amountBox.setText("");
                        notesBox.setText("");
                        successView.setText("تم حفظ صرف نقدية رقم " + saved
                                + " للمورد «" + supplierName + "» بمبلغ "
                                + Item.amount(paid) + " ج.م على تاريخ "
                                + dateFormat.format(paidOn));
                        successView.setVisibility(View.VISIBLE);
                        applyStatus();
                        refreshDocumentNo();
                    }
                });
            }
        }).start();
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus == null) {
            return;
        }
        InputMethodManager keyboard =
                (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) {
            keyboard.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        }
    }

    /**
     * Reads a typed amount: Arabic-Indic and Persian digits are accepted, as are
     * the Arabic decimal separator and thousands separators.
     */
    static double parseAmount(String raw) {
        if (raw == null) {
            return 0d;
        }
        StringBuilder value = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch >= '\u0660' && ch <= '\u0669') {
                value.append((char) ('0' + (ch - '\u0660')));
            } else if (ch >= '\u06F0' && ch <= '\u06F9') {
                value.append((char) ('0' + (ch - '\u06F0')));
            } else if (ch == '\u066B' || ch == ',') {
                value.append('.');
            } else if (ch == '\u066C' || ch == ' ' || ch == '\u00A0' || ch == '\u200F') {
                // thousands separators and RTL marks carry no value
            } else {
                value.append(ch);
            }
        }
        try {
            double parsed = Double.parseDouble(value.toString());
            return Double.isNaN(parsed) || Double.isInfinite(parsed) ? 0d : parsed;
        } catch (NumberFormatException error) {
            return 0d;
        }
    }
}
