package com.micropos.qviewer;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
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
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * "إضافة نثريات": one new وارد نثريات (type 8) or صرف نثريات (type 9)
 * movement, in the shape of the POS forms "وارد نثريات للخزينة" and
 * "صرف نثريات من الخزينة":
 *
 *   رقم المستند (next number for the type), التاريخ, الموظف, كود النثريات,
 *   #م رئيسي, المبلغ, ملاحظات, and the "فيزا (أخرى)" box.
 *
 * Saving writes one TRANSACTIONS row (see {@link SundryEntry}); the same
 * document number the POS will use next is shown and re-read after each save.
 *
 * The same form edits an existing movement when it is opened with
 * {@link #EXTRA_DOCUMENT} and {@link #EXTRA_WSID}: it starts from the saved
 * values and saves with {@link SundryEntry#update}.
 */
public class SundryFormActivity extends Activity {

    /** {@link SundryEntry#TYPE_IN} or {@link SundryEntry#TYPE_OUT}. */
    static final String EXTRA_TYPE = "sundry_type";
    /** Set to a movement's document number to open the form in edit mode. */
    static final String EXTRA_DOCUMENT = "sundry_document";
    /** The box that owns the movement being edited. */
    static final String EXTRA_WSID = "sundry_wsid";

    private static final int REQ_PICK_PAID = 401;
    private static final int REQ_PICK_PARENT = 402;

    private int type = SundryEntry.TYPE_OUT;
    /** 0 for a new movement; the document number when editing an existing one. */
    private int editDocument;
    private int editWsid = SundryEntry.WORKSTATION;

    private TextView documentView;
    private TextView dateView;
    private Spinner employeeSpinner;
    private EditText paidCodeBox;
    private TextView paidNameView;
    private EditText parentCodeBox;
    private TextView parentNameView;
    private EditText amountBox;
    private EditText notesBox;
    private CheckBox visaCheck;
    private TextView successView;
    private TextView status;
    private TextView statusDetail;
    private View statusDot;

    private final List<SundryEntry.Code> codes = new ArrayList<SundryEntry.Code>();
    private final List<CashierBox.Option> employees = new ArrayList<CashierBox.Option>();

    private Date date = CashierBox.startOfDay(new Date());
    private int documentNo;
    private boolean loading;
    private boolean saving;
    private String loadError;
    private boolean bindingPaid;
    private boolean bindingParent;

    private final SimpleDateFormat dateFormat =
            new SimpleDateFormat("dd/MM/yyyy", Locale.US);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().setStatusBarColor(Palette.BLUE_INK);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        type = getIntent().getIntExtra(EXTRA_TYPE, SundryEntry.TYPE_OUT);
        if (type != SundryEntry.TYPE_IN && type != SundryEntry.TYPE_OUT) {
            type = SundryEntry.TYPE_OUT;
        }
        editDocument = getIntent().getIntExtra(EXTRA_DOCUMENT, 0);
        editWsid = getIntent().getIntExtra(EXTRA_WSID, SundryEntry.WORKSTATION);
        if (editWsid <= 0) {
            editWsid = SundryEntry.WORKSTATION;
        }

        DbConfig.init(this);
        View screen = buildScreen();
        // Take the initial focus so the keyboard does not open by itself.
        screen.setFocusableInTouchMode(true);
        screen.requestFocus();
        setContentView(screen);
        loadForm();
    }

    private boolean isIncoming() {
        return type == SundryEntry.TYPE_IN;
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
        header.setPadding(dp(18), dp(14), dp(18), dp(13));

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
        if (editMode()) {
            title.setText(isIncoming() ? "تعديل وارد نثريات" : "تعديل صرف نثريات");
        } else {
            title.setText(isIncoming() ? "وارد نثريات للخزينة" : "صرف نثريات من الخزينة");
        }
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18.5f);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText(editMode()
                ? "مستند رقم " + editDocument + " — عدّل البيانات ثم احفظ  •  السنة المالية "
                + DbConfig.active()
                : "إضافة حركة نثريات  •  السنة المالية " + DbConfig.active());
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

    private View buildForm() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(12), dp(12), dp(12), dp(6));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Palette.bordered(Palette.CARD, dp(18), Palette.LINE, dp(1)));
        card.setElevation(dp(2));
        card.setPadding(dp(14), dp(14), dp(14), dp(14));

        TextView caption = new TextView(this);
        caption.setText(isIncoming() ? "بيانات وارد النثريات" : "بيانات صرف النثريات");
        caption.setTextColor(Palette.MUTED);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        caption.setTypeface(null, Typeface.BOLD);
        caption.setPadding(0, 0, 0, dp(10));
        card.addView(caption);

        documentView = readOnlyValue("—", Palette.TEXT, true);
        card.addView(formRow("رقم المستند", documentView));

        dateView = readOnlyValue(dateFormat.format(date), Palette.TEXT, true);
        dateView.setClickable(true);
        dateView.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickDate();
            }
        });
        card.addView(formRow("التاريخ", dateField()));

        employeeSpinner = new Spinner(this);
        employeeSpinner.setBackground(Palette.bordered(Palette.FIELD, dp(11), Palette.LINE, dp(1)));
        card.addView(formRow("الموظف", employeeSpinner));

        paidCodeBox = codeInput();
        paidCodeBox.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                if (!bindingPaid) {
                    resolveTypedCode(true);
                }
            }
        });
        paidNameView = codeName();
        paidNameView.setText("اختياري — اكتب الكود أو اضغط …");
        card.addView(formRow("كود النثريات",
                codeField(paidCodeBox, paidNameView, REQ_PICK_PAID, "البحث عن كود النثريات")));

        parentCodeBox = codeInput();
        parentCodeBox.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                if (!bindingParent) {
                    resolveTypedCode(false);
                }
            }
        });
        parentNameView = codeName();
        parentNameView.setText("اختياري — اكتب الكود أو اضغط …");
        card.addView(formRow("#م رئيسي",
                codeField(parentCodeBox, parentNameView, REQ_PICK_PARENT, "البحث عن م رئيسي")));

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
                new InputFilter.LengthFilter(SundryEntry.MAX_NOTES)});
        notesBox.setHint("ملاحظات على الحركة (اختياري)");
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

        LinearLayout visaColumn = new LinearLayout(this);
        visaColumn.setOrientation(LinearLayout.VERTICAL);
        visaCheck = new CheckBox(this);
        visaCheck.setText("فيزا (أخرى)");
        visaCheck.setTextColor(Palette.TEXT);
        visaCheck.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        visaCheck.setTypeface(null, Typeface.BOLD);
        visaCheck.setButtonTintList(ColorStateList.valueOf(Palette.BLUE));
        visaCheck.setPadding(dp(2), dp(2), dp(2), dp(2));
        visaCheck.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean checked) {
                if (successView != null) {
                    successView.setVisibility(View.GONE);
                }
            }
        });
        visaColumn.addView(visaCheck);
        TextView visaHint = new TextView(this);
        visaHint.setText("تُسجَّل الحركة على فيزا وليست نقدية في الخزينة");
        visaHint.setTextColor(Palette.MUTED);
        visaHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        visaHint.setPadding(dp(2), dp(1), dp(2), 0);
        visaColumn.addView(visaHint);
        card.addView(formRow("", visaColumn));

        successView = new TextView(this);
        successView.setTextColor(Palette.GREEN);
        successView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        successView.setTypeface(null, Typeface.BOLD);
        successView.setBackground(Palette.solid(Palette.GREEN_TINT, dp(11)));
        successView.setPadding(dp(12), dp(10), dp(12), dp(10));
        successView.setVisibility(View.GONE);
        card.addView(successView);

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

    private EditText codeInput() {
        EditText box = new EditText(this);
        box.setSingleLine(true);
        box.setInputType(InputType.TYPE_CLASS_NUMBER);
        box.setFilters(new InputFilter[]{new InputFilter.LengthFilter(9)});
        box.setHint("الكود");
        box.setHintTextColor(Palette.MUTED);
        box.setTextColor(Palette.TEXT);
        box.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        box.setTypeface(null, Typeface.BOLD);
        box.setBackground(Palette.bordered(Palette.FIELD, dp(11), Palette.LINE, dp(1)));
        box.setPadding(dp(12), dp(9), dp(12), dp(9));
        box.setGravity(Gravity.CENTER_VERTICAL);
        return box;
    }

    private TextView codeName() {
        TextView view = new TextView(this);
        view.setTextColor(Palette.MUTED);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        view.setPadding(dp(2), dp(4), dp(2), 0);
        return view;
    }

    /** Code box with the "…" button that opens the code list, plus the name under it. */
    private LinearLayout codeField(final EditText box, final TextView nameView,
                                   final int requestCode, final String description) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(box, new LinearLayout.LayoutParams(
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
        browse.setContentDescription(description);
        browse.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                hideKeyboard();
                startActivityForResult(
                        new Intent(SundryFormActivity.this, SundryCodePickerActivity.class),
                        requestCode);
            }
        });
        LinearLayout.LayoutParams browseParams = new LinearLayout.LayoutParams(dp(44), dp(40));
        browseParams.setMarginStart(dp(8));
        row.addView(browse, browseParams);

        column.addView(row);
        column.addView(nameView);
        return column;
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

        TextView saveButton = new TextView(this);
        saveButton.setText(editMode() ? "حفظ التعديلات"
                : (isIncoming() ? "حفظ وارد النثريات" : "حفظ صرف النثريات"));
        saveButton.setTextColor(Color.WHITE);
        saveButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        saveButton.setTypeface(null, Typeface.BOLD);
        saveButton.setGravity(Gravity.CENTER);
        saveButton.setBackground(Palette.gradient(Palette.BLUE, Palette.MAGENTA,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        saveButton.setClickable(true);
        saveButton.setContentDescription(editMode() ? "حفظ تعديل حركة النثريات"
                : (isIncoming() ? "حفظ وارد النثريات" : "حفظ صرف النثريات"));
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

    /** Reads the document number or the edited movement, the codes and the employees. */
    private void loadForm() {
        loading = true;
        loadError = null;
        applyStatus();
        setFormEnabled(false);

        new Thread(new Runnable() {
            public void run() {
                List<SundryEntry.Code> loadedCodes = null;
                List<CashierBox.Option> loadedEmployees = null;
                SundryEntry.Entry loadedEntry = null;
                int next = 0;
                Throwable failure = null;
                try {
                    loadedCodes = SundryEntry.codes();
                    loadedEmployees = CashierBox.employees();
                    if (editMode()) {
                        loadedEntry = SundryEntry.entry(type, editDocument, editWsid);
                    } else {
                        next = SundryEntry.nextDocumentNo(type);
                    }
                } catch (Throwable error) {
                    failure = error;
                }
                final List<SundryEntry.Code> codeRows = loadedCodes;
                final List<CashierBox.Option> empRows = loadedEmployees;
                final SundryEntry.Entry entry = loadedEntry;
                final int number = next;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loading = false;
                        if (codeRows != null && empRows != null) {
                            codes.clear();
                            codes.addAll(codeRows);
                            employees.clear();
                            employees.addAll(empRows);
                            bindEmployees();
                            loadError = null;
                            if (editMode()) {
                                if (entry == null) {
                                    Toast.makeText(SundryFormActivity.this,
                                            "الحركة رقم " + editDocument + " لم تعد موجودة",
                                            Toast.LENGTH_LONG).show();
                                    finish();
                                    return;
                                }
                                documentNo = editDocument;
                                documentView.setText(String.valueOf(documentNo));
                                fill(entry);
                            } else {
                                documentNo = number;
                                documentView.setText(String.valueOf(documentNo));
                                resolveTypedCode(true);
                                resolveTypedCode(false);
                            }
                            setFormEnabled(true);
                        } else {
                            loadError = OracleSource.describeError(error);
                        }
                        applyStatus();
                    }
                });
            }
        }).start();
    }

    /** Fills the form with the saved values of the movement being edited. */
    private void fill(SundryEntry.Entry entry) {
        date = entry.date == null ? CashierBox.startOfDay(new Date())
                : CashierBox.startOfDay(entry.date);
        dateView.setText(dateFormat.format(date));

        int position = 0;
        for (int i = 0; i < employees.size(); i++) {
            if (employees.get(i).id == entry.employeeId) {
                position = i + 1;
                break;
            }
        }
        if (employeeSpinner.getAdapter() != null
                && position < employeeSpinner.getAdapter().getCount()) {
            employeeSpinner.setSelection(position);
        }

        keepCode(entry.paidId, entry.paidName);
        keepCode(entry.parentId, entry.parentName);

        bindingPaid = true;
        paidCodeBox.setText(entry.paidId > 0 ? String.valueOf(entry.paidId) : "");
        bindingPaid = false;
        bindingParent = true;
        parentCodeBox.setText(entry.parentId > 0 ? String.valueOf(entry.parentId) : "");
        bindingParent = false;

        amountBox.setText(String.format(Locale.US, "%.2f", entry.amount));
        notesBox.setText(entry.notes);
        visaCheck.setChecked(entry.visaOther);
        successView.setVisibility(View.GONE);
        resolveTypedCode(true);
        resolveTypedCode(false);
    }

    /**
     * A stored code stays selectable even when PAIDOUT has no name for it or
     * the code list no longer shows it, so the movement can be saved unchanged.
     */
    private void keepCode(int id, String name) {
        if (id <= 0 || findCode(id) != null) {
            return;
        }
        codes.add(new SundryEntry.Code(id, name));
    }

    private void bindEmployees() {
        List<String> labels = new ArrayList<String>();
        labels.add("بدون موظف");
        for (CashierBox.Option option : employees) {
            labels.add(option.label);
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        employeeSpinner.setAdapter(adapter);
        employeeSpinner.setSelection(0);
    }

    private void setFormEnabled(boolean enabled) {
        amountBox.setEnabled(enabled);
        notesBox.setEnabled(enabled);
        paidCodeBox.setEnabled(enabled);
        parentCodeBox.setEnabled(enabled);
        employeeSpinner.setEnabled(enabled);
        visaCheck.setEnabled(enabled);
        dateView.setEnabled(enabled);
    }

    private void applyStatus() {
        if (saving) {
            status.setText(editMode() ? "جارٍ حفظ التعديل في قاعدة البيانات …"
                    : "جارٍ حفظ الحركة في قاعدة البيانات …");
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
            status.setText(editMode() ? "جارٍ تحميل بيانات الحركة والأكواد …"
                    : "جارٍ تحميل رقم المستند والأكواد …");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else if (editMode()) {
            status.setText("مستند رقم " + documentNo + "  •  جاهز لتعديل البيانات");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
        } else {
            status.setText("رقم المستند التالي " + documentNo + "  •  جاهز للحفظ");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
        }
    }

    /** Reads only the document number again, after a movement was saved. */
    private void refreshDocumentNo() {
        new Thread(new Runnable() {
            public void run() {
                try {
                    final int next = SundryEntry.nextDocumentNo(type);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (!saving) {
                                documentNo = next;
                                documentView.setText(String.valueOf(next));
                                applyStatus();
                            }
                        }
                    });
                } catch (Throwable ignored) {
                    // the number is only a preview; the save itself reads it again
                }
            }
        }).start();
    }

    private SundryEntry.Code findCode(int id) {
        for (SundryEntry.Code code : codes) {
            if (code.id == id) {
                return code;
            }
        }
        return null;
    }

    /** Resolves the typed code against the PAIDOUT list; clears the name if unknown. */
    private void resolveTypedCode(boolean paid) {
        EditText box = paid ? paidCodeBox : parentCodeBox;
        TextView nameView = paid ? paidNameView : parentNameView;
        String raw = box.getText().toString().trim();
        if (raw.length() == 0) {
            nameView.setText("اختياري — اكتب الكود أو اضغط …");
            nameView.setTextColor(Palette.MUTED);
            nameView.setTypeface(null, Typeface.NORMAL);
            return;
        }
        int id;
        try {
            id = Integer.parseInt(raw);
        } catch (NumberFormatException error) {
            nameView.setText("اكتب رقم الكود");
            nameView.setTextColor(Palette.MUTED);
            nameView.setTypeface(null, Typeface.NORMAL);
            return;
        }
        SundryEntry.Code code = findCode(id);
        if (code == null) {
            nameView.setText(codes.isEmpty() && loading
                    ? "جارٍ تحميل الأكواد …" : "لا يوجد كود بهذا الرقم");
            nameView.setTextColor(Palette.MUTED);
            nameView.setTypeface(null, Typeface.NORMAL);
        } else {
            nameView.setText(code.label());
            nameView.setTextColor(Palette.TEXT);
            nameView.setTypeface(null, Typeface.BOLD);
        }
    }

    /** The selected employee id, or 0 for "بدون موظف". */
    private int selectedEmployeeId() {
        int position = employeeSpinner == null ? 0 : employeeSpinner.getSelectedItemPosition();
        if (position <= 0 || position - 1 >= employees.size()) {
            return 0;
        }
        return employees.get(position - 1).id;
    }

    private int codeId(EditText box, boolean paid) {
        String raw = box.getText().toString().trim();
        if (raw.length() == 0) {
            return 0;
        }
        try {
            int id = Integer.parseInt(raw);
            return findCode(id) != null ? id : -1;
        } catch (NumberFormatException error) {
            return -1;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if ((requestCode != REQ_PICK_PAID && requestCode != REQ_PICK_PARENT)
                || resultCode != RESULT_OK || data == null) {
            return;
        }
        int id = data.getIntExtra(SundryCodePickerActivity.EXTRA_ID, 0);
        if (id <= 0) {
            return;
        }
        boolean paid = requestCode == REQ_PICK_PAID;
        EditText box = paid ? paidCodeBox : parentCodeBox;
        if (paid) {
            bindingPaid = true;
        } else {
            bindingParent = true;
        }
        box.setText(String.valueOf(id));
        box.setSelection(box.getText().length());
        if (paid) {
            bindingPaid = false;
        } else {
            bindingParent = false;
        }
        resolveTypedCode(paid);
        successView.setVisibility(View.GONE);
    }

    private void save() {
        if (saving) {
            return;
        }
        hideKeyboard();
        if (loading) {
            return;
        }
        if (loadError != null) {
            Toast.makeText(this, "لا يوجد اتصال بقاعدة البيانات", Toast.LENGTH_LONG).show();
            loadForm();
            return;
        }
        final int paidId = codeId(paidCodeBox, true);
        if (paidId < 0) {
            Toast.makeText(this, "كود النثريات غير موجود — اختره من زر البحث (…)",
                    Toast.LENGTH_LONG).show();
            paidCodeBox.requestFocus();
            return;
        }
        final int parentId = codeId(parentCodeBox, false);
        if (parentId < 0) {
            Toast.makeText(this, "#م رئيسي غير موجود — اختره من زر البحث (…)",
                    Toast.LENGTH_LONG).show();
            parentCodeBox.requestFocus();
            return;
        }
        double amount = CustomerPaymentActivity.parseAmount(amountBox.getText().toString());
        if (amount <= 0) {
            Toast.makeText(this, "أدخل مبلغًا صحيحًا أكبر من صفر", Toast.LENGTH_LONG).show();
            amountBox.requestFocus();
            return;
        }
        if (amount > SundryEntry.MAX_AMOUNT) {
            Toast.makeText(this, "المبلغ أكبر من الحد المسموح به", Toast.LENGTH_LONG).show();
            amountBox.requestFocus();
            return;
        }

        final int employeeId = selectedEmployeeId();
        final double value = Math.rint(amount * 100) / 100;
        final String notes = notesBox.getText().toString().trim();
        final Date paidOn = date;
        final boolean visaOther = visaCheck.isChecked();
        final int entryType = type;
        final boolean editing = editMode();
        final int editingDocument = editDocument;
        final int editingWsid = editWsid;

        saving = true;
        if (successView != null) {
            successView.setVisibility(View.GONE);
        }
        applyStatus();

        new Thread(new Runnable() {
            public void run() {
                int document = 0;
                Throwable failure = null;
                boolean found = true;
                try {
                    if (editing) {
                        found = SundryEntry.update(entryType, editingDocument, editingWsid,
                                paidOn, employeeId, paidId, parentId, value, notes, visaOther);
                        document = editingDocument;
                    } else {
                        document = SundryEntry.save(entryType, paidOn, employeeId, paidId,
                                parentId, value, notes, visaOther);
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
                            status.setText(editing ? "لم يتم حفظ التعديل" : "لم يتم حفظ الحركة");
                            status.setTextColor(Palette.TEXT);
                            statusDetail.setText(SundryEntry.describe(error));
                            statusDetail.setVisibility(View.VISIBLE);
                            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
                            Toast.makeText(SundryFormActivity.this,
                                    "لم يتم الحفظ: " + SundryEntry.describe(error),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (missing) {
                            Toast.makeText(SundryFormActivity.this,
                                    "الحركة لم تعد موجودة — حدّث القائمة",
                                    Toast.LENGTH_LONG).show();
                            finish();
                            return;
                        }
                        if (editing) {
                            Toast.makeText(SundryFormActivity.this,
                                    "تم حفظ تعديل " + (entryType == SundryEntry.TYPE_IN
                                            ? "وارد نثريات" : "صرف نثريات")
                                            + " رقم " + saved + " بمبلغ " + Item.amount(value)
                                            + " ج.م", Toast.LENGTH_LONG).show();
                            setResult(RESULT_OK);
                            finish();
                            return;
                        }
                        documentNo = saved + 1;
                        documentView.setText(String.valueOf(documentNo));
                        amountBox.setText("");
                        notesBox.setText("");
                        visaCheck.setChecked(false);
                        successView.setText("تم حفظ " + (entryType == SundryEntry.TYPE_IN
                                ? "وارد نثريات" : "صرف نثريات")
                                + " رقم " + saved + " بمبلغ " + Item.amount(value)
                                + " ج.م على تاريخ " + dateFormat.format(paidOn));
                        successView.setVisibility(View.VISIBLE);
                        setResult(RESULT_OK);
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
}
