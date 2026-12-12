package com.micropos.qviewer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.DialogInterface;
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
 * "شيك وارد / شيك صادر": one cheque written on a customer or supplier account.
 *
 * The screen follows the shop's document form: the party is chosen by code or
 * by searching its name, then the cheque number, the bank, the dates and the
 * amount, and finally the state the shop tracks (under collection, collected,
 * returned, transferred). Saving writes one TRANSACTIONS row through
 * {@link ChequeBook}, so the account and its statement show the cheque at once.
 * The same form edits an existing cheque when it is opened with
 * {@link #EXTRA_DOCUMENT}; the direction of a saved cheque cannot change, so
 * the account keeps exactly one movement.
 */
public class ChequeFormActivity extends Activity {

    private static final int REQ_PICK = 401;

    /** Cheques.INCOMING or Cheques.OUTGOING for a new cheque. */
    static final String EXTRA_DIRECTION = "cheque_direction";
    /** The box that owns the document; defaults to this app's box. */
    static final String EXTRA_WSID = "cheque_wsid";
    /** The row's TRANS_TYPE; 0 when the form opens a new cheque. */
    static final String EXTRA_TYPE = "cheque_type";
    /** Set to a cheque's document number to open the form in edit mode. */
    static final String EXTRA_DOCUMENT = "cheque_document";

    /** A customer or supplier the cheque is written on. */
    private static final class Party {
        final int code;
        final String name;

        Party(int code, String name) {
            this.code = code;
            this.name = name == null ? "" : name.trim();
        }
    }

    private final List<Party> parties = new ArrayList<Party>();
    private final List<ChequeBook.Bank> banks = new ArrayList<ChequeBook.Bank>();

    private final TextView[] directionChips = new TextView[2];
    private final TextView[] stateChips = new TextView[ChequeState.STATES.length];

    private TextView documentView;
    private TextView partyNameView;
    private EditText codeBox;
    private EditText numberBox;
    private EditText ownerBox;
    private EditText amountBox;
    private EditText notesBox;
    private TextView bankView;
    private TextView dateView;
    private TextView dueView;
    private TextView successView;
    private TextView status;
    private TextView statusDetail;
    private View statusDot;
    private TextView saveButton;

    private Party selected;
    private ChequeBook.Bank bank;
    private Date date = new Date();
    private Date dueDate = new Date();
    private int direction = Cheques.INCOMING;
    private int state = ChequeState.PENDING;

    private int documentNo;
    private int editWsid = ChequeBook.WORKSTATION;
    private int editType;
    private int editDocument;
    private boolean bindingCode;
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

        direction = getIntent().getIntExtra(EXTRA_DIRECTION, Cheques.INCOMING);
        editDocument = getIntent().getIntExtra(EXTRA_DOCUMENT, 0);
        editType = getIntent().getIntExtra(EXTRA_TYPE, 0);
        editWsid = getIntent().getIntExtra(EXTRA_WSID, ChequeBook.WORKSTATION);
        if (editDocument > 0 && editType == ChequeBook.TYPE_OUTGOING) {
            direction = Cheques.OUTGOING;
        }

        setContentView(buildScreen());
        loadForm();
        if (editMode()) {
            loadDocument();
        }
    }

    private boolean editMode() {
        return editDocument > 0;
    }

    private boolean incoming() {
        return direction == Cheques.INCOMING;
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
        title.setText(editMode() ? "تعديل شيك"
                : (incoming() ? "شيك وارد من عميل" : "شيك صادر لمورد"));
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText(editMode()
                ? "إذن رقم " + editDocument + " — عدّل البيانات ثم احفظ"
                : "يُسجَّل على " + (incoming() ? "حساب العميل" : "حساب المورد"));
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
        caption.setText("بيانات الشيك");
        caption.setTextColor(Palette.MUTED);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        caption.setTypeface(null, Typeface.BOLD);
        caption.setPadding(0, 0, 0, dp(10));
        card.addView(caption);

        documentView = readOnlyValue(editMode() ? String.valueOf(editDocument) : "—",
                Palette.TEXT, true);
        card.addView(formRow("رقم المستند", documentView));

        card.addView(formRow("النوع", directionField()));

        codeBox = new EditText(this);
        codeBox.setSingleLine(true);
        codeBox.setInputType(InputType.TYPE_CLASS_NUMBER);
        codeBox.setFilters(new InputFilter[]{new InputFilter.LengthFilter(9)});
        codeBox.setHint(incoming() ? "كود العميل" : "كود المورد");
        codeBox.setHintTextColor(Palette.MUTED);
        codeBox.setTextColor(Palette.TEXT);
        codeBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        codeBox.setTypeface(null, Typeface.BOLD);
        codeBox.setBackground(Palette.bordered(Palette.FIELD, dp(11), Palette.LINE, dp(1)));
        codeBox.setPadding(dp(12), dp(9), dp(12), dp(9));
        codeBox.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                if (!bindingCode) {
                    resolveTypedCode();
                }
            }
        });
        card.addView(formRow(incoming() ? "كود العميل" : "كود المورد", codeField()));

        partyNameView = new TextView(this);
        partyNameView.setText("لم يتم اختيار الطرف");
        partyNameView.setTextColor(Palette.MUTED);
        partyNameView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        partyNameView.setBackground(Palette.solid(Palette.FIELD, dp(11)));
        partyNameView.setPadding(dp(12), dp(9), dp(12), dp(9));
        card.addView(formRow(incoming() ? "اسم العميل" : "اسم المورد", partyNameView));

        numberBox = new EditText(this);
        numberBox.setSingleLine(true);
        numberBox.setInputType(InputType.TYPE_CLASS_NUMBER);
        numberBox.setFilters(new InputFilter[]{new InputFilter.LengthFilter(9)});
        numberBox.setHint("رقم الشيك (اختياري)");
        numberBox.setHintTextColor(Palette.MUTED);
        numberBox.setTextColor(Palette.TEXT);
        numberBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        numberBox.setBackground(Palette.bordered(Palette.FIELD, dp(11), Palette.LINE, dp(1)));
        numberBox.setPadding(dp(12), dp(9), dp(12), dp(9));
        numberBox.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                hideSuccess();
            }
        });
        card.addView(formRow("رقم الشيك", numberBox));

        bankView = readOnlyValue("بدون بنك", Palette.MUTED, false);
        bankView.setClickable(true);
        bankView.setContentDescription("اختيار البنك");
        bankView.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickBank();
            }
        });
        card.addView(formRow("البنك", bankField()));

        ownerBox = new EditText(this);
        ownerBox.setSingleLine(true);
        ownerBox.setInputType(InputType.TYPE_CLASS_TEXT);
        ownerBox.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(ChequeBook.MAX_OWNER)});
        ownerBox.setHint("الاسم المكتوب على الشيك (اختياري)");
        ownerBox.setHintTextColor(Palette.MUTED);
        ownerBox.setTextColor(Palette.TEXT);
        ownerBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        ownerBox.setBackground(Palette.bordered(Palette.FIELD, dp(11), Palette.LINE, dp(1)));
        ownerBox.setPadding(dp(12), dp(9), dp(12), dp(9));
        card.addView(formRow("الأمر إلى", ownerBox));

        dateView = readOnlyValue(dateFormat.format(date), Palette.TEXT, false);
        dateView.setClickable(true);
        dateView.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickDate(false);
            }
        });
        card.addView(formRow("تاريخ التسجيل", dateField(dateView)));

        dueView = readOnlyValue(dateFormat.format(dueDate), Palette.TEXT, false);
        dueView.setClickable(true);
        dueView.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickDate(true);
            }
        });
        card.addView(formRow("تاريخ الاستحقاق", dateField(dueView)));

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
                hideSuccess();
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
                new InputFilter.LengthFilter(ChequeBook.MAX_NOTES)});
        notesBox.setHint("ملاحظات على الشيك (اختياري)");
        notesBox.setHintTextColor(Palette.MUTED);
        notesBox.setTextColor(Palette.TEXT);
        notesBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        notesBox.setBackground(Palette.bordered(Palette.FIELD, dp(11), Palette.LINE, dp(1)));
        notesBox.setPadding(dp(12), dp(9), dp(12), dp(9));
        notesBox.setGravity(Gravity.TOP);
        card.addView(formRow("ملاحظات", notesBox));

        card.addView(formRow("حالة الشيك", stateField()));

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

    private void hideSuccess() {
        if (successView != null) {
            successView.setVisibility(View.GONE);
        }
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

    /** The two directions; a saved cheque keeps the one it was booked with. */
    private LinearLayout directionField() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        String[] labels = {"وارد", "صادر"};
        int[] values = {Cheques.INCOMING, Cheques.OUTGOING};
        for (int i = 0; i < labels.length; i++) {
            final int value = values[i];
            TextView chip = new TextView(this);
            chip.setText(labels[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(0, dp(9), 0, dp(9));
            chip.setClickable(!editMode());
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (editMode() || direction == value) {
                        return;
                    }
                    direction = value;
                    styleDirections();
                    updatePartyLabels();
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) {
                params.setMarginStart(dp(8));
            }
            row.addView(chip, params);
            directionChips[i] = chip;
        }
        styleDirections();
        return row;
    }

    private void styleDirections() {
        for (int i = 0; i < directionChips.length; i++) {
            TextView chip = directionChips[i];
            if (chip == null) {
                continue;
            }
            boolean active = (i == 0) == incoming();
            chip.setTextColor(active ? Color.WHITE : Palette.MUTED);
            chip.setAlpha(editMode() && !active ? 0.5f : 1f);
            chip.setBackground(active
                    ? Palette.gradient(Palette.BLUE, Palette.BLUE_DEEP,
                    GradientDrawable.Orientation.LEFT_RIGHT, dp(11))
                    : Palette.bordered(Palette.FIELD, dp(11), Palette.LINE, dp(1)));
        }
    }

    /** The four states the shop tracks. */
    private LinearLayout stateField() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < ChequeState.STATES.length; i++) {
            final int value = ChequeState.STATES[i];
            TextView chip = new TextView(this);
            chip.setText(ChequeState.LABELS[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(0, dp(9), 0, dp(9));
            chip.setClickable(true);
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    state = value;
                    styleStates();
                    hideSuccess();
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) {
                params.setMarginStart(dp(6));
            }
            row.addView(chip, params);
            stateChips[i] = chip;
        }
        styleStates();
        return row;
    }

    private void styleStates() {
        for (int i = 0; i < stateChips.length; i++) {
            TextView chip = stateChips[i];
            if (chip == null) {
                continue;
            }
            int value = ChequeState.STATES[i];
            boolean active = value == state;
            chip.setTextColor(active ? Color.WHITE : Palette.MUTED);
            chip.setBackground(active
                    ? Palette.gradient(stateColor(value), Palette.BLUE_INK,
                    GradientDrawable.Orientation.LEFT_RIGHT, dp(11))
                    : Palette.bordered(Palette.FIELD, dp(11), Palette.LINE, dp(1)));
        }
    }

    private int stateColor(int value) {
        if (value == ChequeState.COLLECTED) {
            return Palette.GREEN;
        }
        if (value == ChequeState.RETURNED) {
            return Palette.RED;
        }
        if (value == ChequeState.TRANSFERRED) {
            return Palette.BLUE_INK;
        }
        return Palette.MAGENTA_DEEP;
    }

    /** Date field with the calendar button the shop's form shows next to it. */
    private LinearLayout dateField(View view) {
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.HORIZONTAL);
        holder.setGravity(Gravity.CENTER_VERTICAL);

        final boolean due = view == dueView;
        TextView calendar = new TextView(this);
        calendar.setText("\uD83D\uDCC5");
        calendar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        calendar.setGravity(Gravity.CENTER);
        calendar.setBackground(Palette.solid(Palette.BLUE_TINT, dp(10)));
        calendar.setClickable(true);
        calendar.setContentDescription("اختيار التاريخ");
        calendar.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickDate(due);
            }
        });
        LinearLayout.LayoutParams calendarParams = new LinearLayout.LayoutParams(dp(42), dp(40));
        calendarParams.setMarginEnd(dp(6));
        holder.addView(calendar, calendarParams);

        holder.addView(view, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return holder;
    }

    /** Party code box with the "…" button that opens the name search. */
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
        browse.setContentDescription(incoming()
                ? "البحث عن عميل بالاسم أو الكود" : "البحث عن مورد بالاسم أو الكود");
        browse.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Class<?> picker = incoming()
                        ? CustomerPickerActivity.class : SupplierPickerActivity.class;
                startActivityForResult(new Intent(ChequeFormActivity.this, picker), REQ_PICK);
            }
        });
        LinearLayout.LayoutParams browseParams = new LinearLayout.LayoutParams(dp(44), dp(40));
        browseParams.setMarginStart(dp(8));
        holder.addView(browse, browseParams);
        return holder;
    }

    private LinearLayout bankField() {
        LinearLayout holder = new LinearLayout(this);
        holder.setGravity(Gravity.CENTER_VERTICAL);
        holder.addView(bankView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
        saveButton.setText(editMode() ? "حفظ التعديل" : "حفظ الشيك");
        saveButton.setTextColor(Color.WHITE);
        saveButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        saveButton.setTypeface(null, Typeface.BOLD);
        saveButton.setGravity(Gravity.CENTER);
        saveButton.setBackground(Palette.gradient(Palette.BLUE, Palette.MAGENTA,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        saveButton.setClickable(true);
        saveButton.setContentDescription(editMode() ? "حفظ تعديل الشيك" : "حفظ الشيك");
        saveButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                save();
            }
        });
        footer.addView(saveButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        return footer;
    }

    private void pickDate(final boolean due) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(due ? dueDate : date);
        DatePickerDialog dialog = new DatePickerDialog(this,
                new DatePickerDialog.OnDateSetListener() {
                    public void onDateSet(DatePicker view, int year, int month, int day) {
                        Calendar picked = Calendar.getInstance();
                        picked.set(year, month, day, 0, 0, 0);
                        picked.set(Calendar.MILLISECOND, 0);
                        if (due) {
                            dueDate = picked.getTime();
                            dueView.setText(dateFormat.format(dueDate));
                        } else {
                            date = picked.getTime();
                            dateView.setText(dateFormat.format(date));
                        }
                        hideSuccess();
                    }
                },
                calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH));
        dialog.show();
    }

    private void pickBank() {
        if (banks.isEmpty()) {
            Toast.makeText(this, "لا توجد بنوك مسجَّلة في قاعدة البيانات", Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] names = new String[banks.size() + 1];
        names[0] = "بدون بنك";
        for (int i = 0; i < banks.size(); i++) {
            names[i + 1] = banks.get(i).name;
        }
        new AlertDialog.Builder(this)
                .setTitle("البنك")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            bank = null;
                            bankView.setText("بدون بنك");
                            bankView.setTextColor(Palette.MUTED);
                        } else {
                            bank = banks.get(which - 1);
                            bankView.setText(bank.name);
                            bankView.setTextColor(Palette.TEXT);
                            bankView.setTypeface(null, Typeface.BOLD);
                        }
                        hideSuccess();
                    }
                })
                .show();
    }

    /** Reads the banks, the party list and, in edit mode, the cheque itself. */
    private void loadForm() {
        loading = true;
        loadError = null;
        applyStatus();
        final boolean incoming = incoming();

        new Thread(new Runnable() {
            public void run() {
                List<Party> rows = null;
                List<ChequeBook.Bank> bankRows = null;
                int next = 0;
                Throwable failure = null;
                try {
                    if (incoming) {
                        for (Customer customer : CustomerPayment.customers()) {
                            if (rows == null) {
                                rows = new ArrayList<Party>();
                            }
                            rows.add(new Party(customer.code, customer.name));
                        }
                    } else {
                        for (Supplier supplier : SupplierPayment.suppliers()) {
                            if (rows == null) {
                                rows = new ArrayList<Party>();
                            }
                            rows.add(new Party(supplier.code, supplier.name));
                        }
                    }
                    if (rows == null) {
                        rows = new ArrayList<Party>();
                    }
                    bankRows = ChequeBook.banks();
                    next = ChequeBook.nextNumber(ChequeBook.typeOf(direction));
                } catch (Throwable error) {
                    failure = error;
                }
                final List<Party> loaded = rows;
                final List<ChequeBook.Bank> loadedBanks = bankRows;
                final int documentNumber = next;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loading = false;
                        if (error != null) {
                            loadError = OracleSource.describeError(error);
                            applyStatus();
                            return;
                        }
                        parties.clear();
                        parties.addAll(loaded);
                        banks.clear();
                        banks.addAll(loadedBanks);
                        if (!editMode()) {
                            documentNo = documentNumber;
                            documentView.setText(String.valueOf(documentNumber));
                        }
                        loadError = null;
                        resolveTypedCode();
                        applyStatus();
                    }
                });
            }
        }).start();
    }

    /** Reads the cheque being edited and fills the form with its values. */
    private void loadDocument() {
        new Thread(new Runnable() {
            public void run() {
                ChequeBook.Document loaded = null;
                Throwable failure = null;
                try {
                    loaded = ChequeBook.load(editWsid, editType, editDocument);
                } catch (Throwable error) {
                    failure = error;
                }
                final ChequeBook.Document document = loaded;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (document != null) {
                            fill(document);
                            return;
                        }
                        Toast.makeText(ChequeFormActivity.this,
                                error != null
                                        ? "تعذر تحميل الشيك: " + ChequeBook.describe(error)
                                        : "الشيك رقم " + editDocument + " غير موجود",
                                Toast.LENGTH_LONG).show();
                        finish();
                    }
                });
            }
        }).start();
    }

    private void fill(ChequeBook.Document document) {
        direction = document.direction;
        styleDirections();
        updatePartyLabels();

        if (document.partyCode > 0) {
            Party party = new Party(document.partyCode, document.partyName);
            bindingCode = true;
            codeBox.setText(String.valueOf(document.partyCode));
            codeBox.setSelection(codeBox.getText().length());
            bindingCode = false;
            setParty(party, null);
        } else {
            setParty(null, "الشيك غير مرتبط بحساب");
        }

        date = document.date == null ? new Date() : document.date;
        dateView.setText(dateFormat.format(date));
        dueDate = document.dueDate;
        dueView.setText(dueDate == null ? "بدون تاريخ" : dateFormat.format(dueDate));

        if (document.number > 0) {
            numberBox.setText(String.valueOf(document.number));
        }
        ownerBox.setText(document.orderTo);
        amountBox.setText(String.format(Locale.US, "%.2f", document.amount));
        notesBox.setText(document.notes);

        if (document.bankId > 0) {
            bank = new ChequeBook.Bank(document.bankId, document.bank);
            bankView.setText(document.bank);
            bankView.setTextColor(Palette.TEXT);
        } else {
            bank = null;
            bankView.setText("بدون بنك");
            bankView.setTextColor(Palette.MUTED);
        }

        // An old cheque keeps "no state" until the shop chooses one here.
        state = document.state;
        styleStates();

        documentNo = document.documentNo;
        documentView.setText(String.valueOf(document.documentNo));
        successView.setVisibility(View.GONE);
    }

    private void updatePartyLabels() {
        if (partyNameView != null) {
            partyNameView.setText("لم يتم اختيار الطرف");
            partyNameView.setTextColor(Palette.MUTED);
            partyNameView.setTypeface(null, Typeface.NORMAL);
        }
        selected = null;
        if (codeBox != null) {
            bindingCode = true;
            codeBox.setText("");
            codeBox.setHint(incoming() ? "كود العميل" : "كود المورد");
            bindingCode = false;
        }
        hideSuccess();
    }

    private void applyStatus() {
        if (saveButton != null) {
            boolean ready = !saving && loadError == null;
            saveButton.setAlpha(ready ? 1f : 0.6f);
        }
        if (saving) {
            status.setText("جارٍ حفظ الشيك في قاعدة البيانات …");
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
            status.setText("جارٍ تحميل البيانات …");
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

    /** A typed code selects its party; an unknown code clears the selection. */
    private void resolveTypedCode() {
        String raw = codeBox.getText().toString().trim();
        if (raw.length() == 0) {
            setParty(null, null);
            return;
        }
        int code;
        try {
            code = Integer.parseInt(raw);
        } catch (NumberFormatException error) {
            setParty(null, null);
            return;
        }
        if (selected != null && selected.code == code) {
            return;
        }
        for (Party party : parties) {
            if (party.code == code) {
                setParty(party, null);
                return;
            }
        }
        setParty(null, incoming() ? "لا يوجد عميل بهذا الكود" : "لا يوجد مورد بهذا الكود");
    }

    private void setParty(Party party, String message) {
        selected = party;
        if (party != null) {
            partyNameView.setText(party.name);
            partyNameView.setTextColor(Palette.TEXT);
            partyNameView.setTypeface(null, Typeface.BOLD);
        } else {
            partyNameView.setText(message != null ? message
                    : (parties.isEmpty() && loading ? "جارٍ تحميل الأسماء …"
                    : "لم يتم اختيار الطرف"));
            partyNameView.setTextColor(Palette.MUTED);
            partyNameView.setTypeface(null, Typeface.NORMAL);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK || resultCode != RESULT_OK || data == null) {
            return;
        }
        int code = data.getIntExtra(incoming()
                ? CustomerPickerActivity.EXTRA_CODE : SupplierPickerActivity.EXTRA_CODE, 0);
        String name = data.getStringExtra(incoming()
                ? CustomerPickerActivity.EXTRA_NAME : SupplierPickerActivity.EXTRA_NAME);
        if (code <= 0) {
            return;
        }
        Party picked = new Party(code, name);
        for (Party party : parties) {
            if (party.code == code) {
                picked = party;
                break;
            }
        }
        bindingCode = true;
        codeBox.setText(String.valueOf(code));
        codeBox.setSelection(codeBox.getText().length());
        bindingCode = false;
        setParty(picked, null);
        hideSuccess();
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
            Toast.makeText(this, "اختر " + (incoming() ? "العميل" : "المورد")
                    + " بالكود أو من زر البحث (…)", Toast.LENGTH_LONG).show();
            codeBox.requestFocus();
            return;
        }
        double amount = CustomerPaymentActivity.parseAmount(amountBox.getText().toString());
        amount = Math.rint(amount * 100) / 100;
        if (amount <= 0) {
            Toast.makeText(this, "أدخل مبلغًا صحيحًا أكبر من صفر", Toast.LENGTH_LONG).show();
            amountBox.requestFocus();
            return;
        }
        if (amount > ChequeBook.MAX_AMOUNT) {
            Toast.makeText(this, "المبلغ أكبر من الحد المسموح به", Toast.LENGTH_LONG).show();
            amountBox.requestFocus();
            return;
        }
        int number = 0;
        String numberText = numberBox.getText().toString().trim();
        if (numberText.length() > 0) {
            try {
                number = Integer.parseInt(numberText);
            } catch (NumberFormatException error) {
                number = 0;
            }
            if (number <= 0 || number > ChequeBook.MAX_NUMBER) {
                Toast.makeText(this, "أدخل رقم شيك صحيحًا أو اتركه فارغًا", Toast.LENGTH_LONG).show();
                numberBox.requestFocus();
                return;
            }
        }

        final int partyCode = selected.code;
        final String partyName = selected.name;
        final double saved = amount;
        final int chequeNumber = number;
        final int bankId = bank == null ? 0 : bank.id;
        final String owner = ownerBox.getText().toString();
        final String notes = notesBox.getText().toString();
        final Date registered = date;
        final Date due = dueDate;
        final int savedState = state;
        final int savedDirection = direction;

        saving = true;
        successView.setVisibility(View.GONE);
        applyStatus();

        new Thread(new Runnable() {
            public void run() {
                int document = 0;
                int wsid = editWsid;
                int type = editMode() ? editType : ChequeBook.typeOf(savedDirection);
                Throwable failure = null;
                boolean found = true;
                try {
                    if (editMode()) {
                        found = ChequeBook.update(editWsid, editType, editDocument,
                                partyCode, registered, saved, chequeNumber, due,
                                bankId, owner, notes);
                        document = editDocument;
                    } else {
                        document = ChequeBook.save(savedDirection, partyCode, registered,
                                saved, chequeNumber, due, bankId, owner, notes);
                        wsid = ChequeBook.WORKSTATION;
                    }
                    if (found) {
                        ChequeState.set(wsid, type, document, savedState);
                    }
                } catch (Throwable error) {
                    failure = error;
                }
                final int savedDocument = document;
                final Throwable error = failure;
                final boolean missing = !found;
                runOnUiThread(new Runnable() {
                    public void run() {
                        saving = false;
                        if (error != null) {
                            applyStatus();
                            status.setText(editMode() ? "لم يتم حفظ التعديل" : "لم يتم حفظ الشيك");
                            status.setTextColor(Palette.TEXT);
                            statusDetail.setText(ChequeBook.describe(error));
                            statusDetail.setVisibility(View.VISIBLE);
                            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
                            Toast.makeText(ChequeFormActivity.this,
                                    "لم يتم الحفظ: " + ChequeBook.describe(error),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (missing) {
                            Toast.makeText(ChequeFormActivity.this,
                                    "الشيك لم يعد موجودًا — حدّث القائمة",
                                    Toast.LENGTH_LONG).show();
                            setResult(RESULT_CANCELED);
                            finish();
                            return;
                        }
                        Toast.makeText(ChequeFormActivity.this,
                                (editMode() ? "تم حفظ تعديل الشيك رقم " : "تم حفظ الشيك رقم ")
                                        + savedDocument + " لـ «" + partyName + "» بمبلغ "
                                        + Item.amount(saved) + " ج.م — "
                                        + ChequeState.label(savedState),
                                Toast.LENGTH_LONG).show();
                        setResult(RESULT_OK);
                        finish();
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
