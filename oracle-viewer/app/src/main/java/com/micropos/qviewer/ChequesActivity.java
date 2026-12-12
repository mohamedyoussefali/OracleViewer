package com.micropos.qviewer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintManager;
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
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * "حافظة الشيكات": every cheque written on a customer or supplier account in
 * the open fiscal year — incoming from customers, outgoing to suppliers —
 * with the bank, the due date and a status worked out from that date.
 *
 * Search covers the cheque number, the party, the bank, the amount and the
 * date. The two actions print the whole portfolio or send it as a PDF, and the
 * rows keep the same order as the report: by due date.
 */
public class ChequesActivity extends Activity {

    private static final int FILTER_ALL = 0;
    private static final int FILTER_INCOMING = 1;
    private static final int FILTER_OUTGOING = 2;
    private static final int FILTER_LATE = 3;

    private static final String[] FILTER_LABELS =
            {"كل الشيكات", "وارد", "صادر", "متأخر"};

    /** No state filter: every cheque, whatever its state is. */
    private static final int STATE_ALL = -2;

    private static final String[] STATE_LABELS =
            {"كل الحالات", "تحت التحصيل", "محصل", "مرتد", "محول", "غير محددة"};

    private static final int[] STATE_VALUES = {STATE_ALL, ChequeState.PENDING,
            ChequeState.COLLECTED, ChequeState.RETURNED, ChequeState.TRANSFERRED,
            ChequeState.UNSET};

    /** The form returns RESULT_OK when a cheque was saved or changed. */
    private static final int REQ_FORM = 402;
    /** The party picker returns the account a cheque is transferred to. */
    private static final int REQ_TRANSFER = 403;

    private EditText searchBox;
    private TextView status;
    private TextView statusDetail;
    private View statusDot;
    private Button retry;
    private LinearLayout summary;
    private TextView incomingValue;
    private TextView outgoingValue;
    private TextView lateValue;
    private TextView pendingValue;
    private Button printButton;
    private Button shareButton;
    private Button newIncomingButton;
    private Button newOutgoingButton;
    private ListAdapter adapter;
    private final TextView[] chips = new TextView[FILTER_LABELS.length];
    private final TextView[] stateChips = new TextView[STATE_LABELS.length];

    private Cheques.Portfolio portfolio;
    private final List<Cheques.Cheque> visible = new ArrayList<Cheques.Cheque>();
    private int filter = FILTER_ALL;
    private int stateFilter = STATE_ALL;
    private boolean loading;
    private String loadError;
    /** The cheque waiting for the party it is transferred to. */
    private Cheques.Cheque transferring;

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

        root.addView(buildChequeActions());
        root.addView(buildActions());
        root.addView(buildSearchBar());
        root.addView(buildFilters());
        root.addView(buildHint());
        root.addView(buildSummary());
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
        title.setText("حافظة الشيكات");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText("وارد من العملاء  •  صادر إلى الموردين  •  " + DbConfig.active());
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

    /** The two add actions: a cheque from a customer, a cheque to a supplier. */
    private View buildChequeActions() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(12), dp(8), dp(12), 0);

        newIncomingButton = new Button(this);
        newIncomingButton.setText("+ شيك وارد");
        newIncomingButton.setAllCaps(false);
        newIncomingButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        newIncomingButton.setTextColor(Color.WHITE);
        newIncomingButton.setTypeface(null, Typeface.BOLD);
        newIncomingButton.setBackground(Palette.gradient(Palette.BLUE, Palette.BLUE_DEEP,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(12)));
        newIncomingButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openNew(Cheques.INCOMING);
            }
        });
        LinearLayout.LayoutParams incomingParams =
                new LinearLayout.LayoutParams(0, dp(42), 1f);
        incomingParams.setMarginEnd(dp(8));
        row.addView(newIncomingButton, incomingParams);

        newOutgoingButton = new Button(this);
        newOutgoingButton.setText("+ شيك صادر");
        newOutgoingButton.setAllCaps(false);
        newOutgoingButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        newOutgoingButton.setTextColor(Color.WHITE);
        newOutgoingButton.setTypeface(null, Typeface.BOLD);
        newOutgoingButton.setBackground(Palette.gradient(Palette.MAGENTA_DEEP, Palette.BLUE_INK,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(12)));
        newOutgoingButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openNew(Cheques.OUTGOING);
            }
        });
        row.addView(newOutgoingButton, new LinearLayout.LayoutParams(0, dp(42), 1f));
        return row;
    }

    private void openNew(int direction) {
        startActivityForResult(new Intent(this, ChequeFormActivity.class)
                .putExtra(ChequeFormActivity.EXTRA_DIRECTION, direction), REQ_FORM);
    }

    private void openEdit(Cheques.Cheque cheque) {
        if (ChequeLink.of(cheque.wsid, cheque.type, cheque.documentNo) != null) {
            toast("هذا الشيك محوَّل — ألغِ التحويل أولًا حتى يمكن تعديله");
            return;
        }
        startActivityForResult(new Intent(this, ChequeFormActivity.class)
                .putExtra(ChequeFormActivity.EXTRA_WSID, cheque.wsid)
                .putExtra(ChequeFormActivity.EXTRA_TYPE, cheque.type)
                .putExtra(ChequeFormActivity.EXTRA_DOCUMENT, cheque.documentNo), REQ_FORM);
    }

    /** Asks before a cheque is removed from the books. */
    private void confirmDelete(final Cheques.Cheque cheque) {
        int[] other = ChequeLink.of(cheque.wsid, cheque.type, cheque.documentNo);
        String message = "حذف الشيك رقم " + cheque.numberLabel() + " بمبلغ "
                + Item.amount(cheque.amount) + " ج.م؟\n"
                + (cheque.isIncoming() ? "سيُخصم من حساب العميل «" : "سيُخصم من حساب المورد «")
                + cheque.party + "» ويختفي من الحافظة."
                + (other == null ? "" : "\nوسيُحذف معه الشيك المقابل على الحساب الآخر.");
        new AlertDialog.Builder(this)
                .setTitle("حذف الشيك")
                .setMessage(message)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("حذف", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        deleteCheque(cheque);
                    }
                })
                .show();
    }

    /** The actions of a long press: edit, transfer, cancel the transfer, delete. */
    private void showMenu(final Cheques.Cheque cheque) {
        final boolean canTransfer = cheque.state == ChequeState.PENDING
                || cheque.state == ChequeState.UNSET;
        final boolean linked = ChequeLink.of(cheque.wsid, cheque.type, cheque.documentNo) != null;
        final ArrayList<String> items = new ArrayList<String>();
        final String edit = "تعديل الشيك";
        final String move = cheque.isIncoming() ? "تحويل إلى مورد" : "تحويل إلى عميل";
        final String undo = "إلغاء التحويل";
        final String remove = "حذف الشيك";
        items.add(edit);
        if (canTransfer) {
            items.add(move);
        }
        if (linked) {
            items.add(undo);
        }
        items.add(remove);

        new AlertDialog.Builder(this)
                .setTitle("شيك رقم " + cheque.numberLabel() + "  •  "
                        + Item.amount(cheque.amount) + " ج.م")
                .setItems(items.toArray(new String[items.size()]),
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog, int which) {
                                String chosen = items.get(which);
                                if (chosen.equals(edit)) {
                                    openEdit(cheque);
                                } else if (chosen.equals(remove)) {
                                    confirmDelete(cheque);
                                } else if (chosen.equals(undo)) {
                                    confirmCancelTransfer(cheque);
                                } else {
                                    startTransfer(cheque);
                                }
                            }
                        })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /** Opens the customers or suppliers list for the account the cheque goes to. */
    private void startTransfer(Cheques.Cheque cheque) {
        transferring = cheque;
        Class<?> picker = cheque.isIncoming()
                ? SupplierPickerActivity.class : CustomerPickerActivity.class;
        startActivityForResult(new Intent(this, picker), REQ_TRANSFER);
    }

    /**
     * Explains the two movements before one cheque is endorsed to another
     * account, because it changes two accounts at once.
     */
    private void confirmTransfer(final Cheques.Cheque cheque, final int code, final String name) {
        final String target = cheque.isIncoming() ? "المورد" : "العميل";
        final String source = cheque.isIncoming() ? "العميل" : "المورد";
        String message = "تحويل الشيك رقم " + cheque.numberLabel() + " بمبلغ "
                + Item.amount(cheque.amount) + " ج.م من حساب " + source + " «" + cheque.party
                + "» إلى حساب " + target + " «" + name + "»؟\n\n"
                + "سيُسجَّل شيك " + (cheque.isIncoming() ? "صادر على حساب المورد" : "وارد على حساب العميل")
                + " بنفس المبلغ والتاريخ والرقم. حركة " + source
                + " تبقى كما هي. هذا حسابان، والشيك واحد.";
        new AlertDialog.Builder(this)
                .setTitle("تحويل الشيك")
                .setMessage(message)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("تحويل", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        runTransfer(cheque, code);
                    }
                })
                .show();
    }

    private void runTransfer(final Cheques.Cheque cheque, final int code) {
        toast("جارٍ تحويل الشيك …");
        new Thread(new Runnable() {
            public void run() {
                int saved = 0;
                Throwable failure = null;
                try {
                    saved = ChequeBook.transfer(cheque.wsid, cheque.type,
                            cheque.documentNo, code);
                } catch (Throwable error) {
                    failure = error;
                }
                final int document = saved;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (error != null) {
                            toast("لم يتم التحويل: " + ChequeBook.describe(error));
                            return;
                        }
                        toast("تم التحويل — حركة رقم " + document + " على الحساب الآخر");
                        reload();
                    }
                });
            }
        }).start();
    }

    private void confirmCancelTransfer(final Cheques.Cheque cheque) {
        new AlertDialog.Builder(this)
                .setTitle("إلغاء التحويل")
                .setMessage("إلغاء تحويل الشيك رقم " + cheque.numberLabel() + "؟\n"
                        + "سيُحذف الشيك المقابل من الحساب الآخر، ويعود هذا الشيك «تحت التحصيل».")
                .setNegativeButton("رجوع", null)
                .setPositiveButton("إلغاء التحويل", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        runCancelTransfer(cheque);
                    }
                })
                .show();
    }

    private void runCancelTransfer(final Cheques.Cheque cheque) {
        toast("جارٍ إلغاء التحويل …");
        new Thread(new Runnable() {
            public void run() {
                boolean done = false;
                Throwable failure = null;
                try {
                    done = ChequeBook.cancelTransfer(cheque.wsid, cheque.type, cheque.documentNo);
                } catch (Throwable error) {
                    failure = error;
                }
                final boolean removed = done;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (error != null) {
                            toast("لم يتم الإلغاء: " + ChequeBook.describe(error));
                            return;
                        }
                        toast(removed ? "تم إلغاء التحويل" : "لا توجد حركة مقابلة");
                        reload();
                    }
                });
            }
        }).start();
    }

    private void deleteCheque(final Cheques.Cheque cheque) {
        toast("جارٍ حذف الشيك …");
        new Thread(new Runnable() {
            public void run() {
                Throwable failure = null;
                boolean removed = false;
                int[] other = ChequeLink.of(cheque.wsid, cheque.type, cheque.documentNo);
                try {
                    removed = ChequeBook.delete(cheque.wsid, cheque.type, cheque.documentNo);
                    if (removed) {
                        ChequeState.clear(cheque.wsid, cheque.type, cheque.documentNo);
                        ChequeLink.clear(cheque.wsid, cheque.type, cheque.documentNo);
                    }
                    if (removed && other != null) {
                        ChequeBook.delete(other[0], other[1], other[2]);
                        ChequeState.clear(other[0], other[1], other[2]);
                        ChequeLink.clear(other[0], other[1], other[2]);
                    }
                } catch (Throwable error) {
                    failure = error;
                }
                final boolean gone = removed;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (error != null) {
                            toast("لم يتم الحذف: " + ChequeBook.describe(error));
                            return;
                        }
                        if (!gone) {
                            toast("الشيك لم يعد موجودًا");
                        } else {
                            toast("تم حذف الشيك رقم " + cheque.numberLabel());
                        }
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
            return;
        }
        if (requestCode == REQ_TRANSFER && resultCode == RESULT_OK && data != null
                && transferring != null) {
            boolean toSupplier = transferring.isIncoming();
            int code = data.getIntExtra(toSupplier
                    ? SupplierPickerActivity.EXTRA_CODE : CustomerPickerActivity.EXTRA_CODE, 0);
            String name = data.getStringExtra(toSupplier
                    ? SupplierPickerActivity.EXTRA_NAME : CustomerPickerActivity.EXTRA_NAME);
            if (code > 0) {
                confirmTransfer(transferring, code, name == null ? "" : name);
            }
        }
    }

    private View buildActions() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(12), dp(8), dp(12), dp(2));

        printButton = actionButton("طباعة الحافظة", Palette.BLUE);
        printButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                printPortfolio();
            }
        });
        LinearLayout.LayoutParams printParams = new LinearLayout.LayoutParams(0, dp(40), 1f);
        printParams.setMarginEnd(dp(8));
        row.addView(printButton, printParams);

        shareButton = actionButton("إرسال PDF (واتساب)", Palette.MAGENTA_DEEP);
        shareButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                sharePortfolio();
            }
        });
        row.addView(shareButton, new LinearLayout.LayoutParams(0, dp(40), 1f));
        return row;
    }

    private Button actionButton(String label, int color) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        button.setTextColor(color);
        button.setTypeface(null, Typeface.BOLD);
        button.setBackground(Palette.bordered(Palette.CARD, dp(12), Palette.LINE, dp(1)));
        button.setPadding(dp(6), 0, dp(6), 0);
        button.setEnabled(false);
        button.setAlpha(0.45f);
        return button;
    }

    private void printPortfolio() {
        if (portfolio == null) {
            return;
        }
        PrintManager manager = (PrintManager) getSystemService(Context.PRINT_SERVICE);
        if (manager == null) {
            toast("خدمة الطباعة غير متاحة على هذا الجهاز");
            return;
        }
        PrintAttributes attributes = new PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .build();
        String year = DbConfig.active();
        manager.print(ChequeReportPdf.jobName(year),
                new ChequeReportPdf.Adapter(this, portfolio, year), attributes);
    }

    private void sharePortfolio() {
        if (portfolio == null) {
            return;
        }
        final Cheques.Portfolio snapshot = portfolio;
        final String year = DbConfig.active();
        toast("جارٍ تجهيز ملف PDF …");
        new Thread(new Runnable() {
            public void run() {
                File file = null;
                String failure = null;
                try {
                    file = ChequeReportPdf.save(ChequesActivity.this, snapshot, year);
                } catch (Throwable error) {
                    failure = OracleSource.describeError(error);
                }
                final File saved = file;
                final String problem = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (saved == null) {
                            toast("تعذر إنشاء ملف PDF: " + problem);
                            return;
                        }
                        sendPdf(saved, snapshot, year);
                    }
                });
            }
        }).start();
    }

    private void sendPdf(File file, Cheques.Portfolio snapshot, String year) {
        Uri uri = StatementFiles.uriFor(file);

        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("application/pdf");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_SUBJECT, "حافظة الشيكات " + year);
        send.putExtra(Intent.EXTRA_TEXT, "حافظة الشيكات  •  السنة المالية " + year
                + "\nوارد: " + Item.amount(snapshot.incoming) + " ج.م"
                + "  •  صادر: " + Item.amount(snapshot.outgoing) + " ج.م"
                + "  •  متأخر: " + Item.amount(snapshot.late) + " ج.م");
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        try {
            startActivity(Intent.createChooser(send, "إرسال حافظة الشيكات"));
        } catch (Throwable error) {
            toast("لا يوجد تطبيق على الجهاز يمكنه إرسال PDF");
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    /** Tells the user where edit, transfer and delete live. */
    private View buildHint() {
        TextView hint = new TextView(this);
        hint.setText("اضغط على الشيك لتعديله  •  زر \u22ee يفتح التحويل والحذف");
        hint.setTextColor(Palette.MUTED);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        hint.setGravity(Gravity.CENTER_VERTICAL);
        hint.setPadding(dp(16), dp(6), dp(16), 0);
        return hint;
    }

    private View buildSearchBar() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(6));

        searchBox = new EditText(this);
        searchBox.setSingleLine(true);
        searchBox.setHint("رقم الشيك أو العميل أو المورد أو البنك");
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

    private View buildFilters() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        HorizontalScrollView directionScroll = new HorizontalScrollView(this);
        directionScroll.setHorizontalScrollBarEnabled(false);
        directionScroll.setClipToPadding(false);
        directionScroll.setPadding(dp(12), 0, dp(12), dp(6));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        for (int i = 0; i < FILTER_LABELS.length; i++) {
            final int index = i;
            TextView chip = new TextView(this);
            chip.setText(FILTER_LABELS[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(14), dp(8), dp(14), dp(8));
            chip.setClickable(true);
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    filter = index;
                    styleChips();
                    applyRows();
                }
            });
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chipParams.setMarginEnd(dp(8));
            row.addView(chip, chipParams);
            chips[i] = chip;
        }
        directionScroll.addView(row);
        wrap.addView(directionScroll);

        HorizontalScrollView stateScroll = new HorizontalScrollView(this);
        stateScroll.setHorizontalScrollBarEnabled(false);
        stateScroll.setClipToPadding(false);
        stateScroll.setPadding(dp(12), 0, dp(12), dp(6));

        LinearLayout stateRow = new LinearLayout(this);
        stateRow.setOrientation(LinearLayout.HORIZONTAL);
        stateRow.setGravity(Gravity.CENTER_VERTICAL);

        for (int i = 0; i < STATE_LABELS.length; i++) {
            final int index = i;
            TextView chip = new TextView(this);
            chip.setText(STATE_LABELS[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(12), dp(7), dp(12), dp(7));
            chip.setClickable(true);
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    stateFilter = STATE_VALUES[index];
                    styleStateChips();
                    applyRows();
                }
            });
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chipParams.setMarginEnd(dp(7));
            stateRow.addView(chip, chipParams);
            stateChips[i] = chip;
        }
        stateScroll.addView(stateRow);
        wrap.addView(stateScroll);

        styleChips();
        styleStateChips();
        return wrap;
    }

    private void styleStateChips() {
        for (int i = 0; i < stateChips.length; i++) {
            TextView chip = stateChips[i];
            if (chip == null) {
                continue;
            }
            boolean active = STATE_VALUES[i] == stateFilter;
            chip.setTextColor(active ? Color.WHITE : Palette.MUTED);
            chip.setBackground(active
                    ? Palette.gradient(Palette.BLUE_INK, Palette.MAGENTA_DEEP,
                    GradientDrawable.Orientation.LEFT_RIGHT, dp(13))
                    : Palette.bordered(Palette.CARD, dp(13), Palette.LINE, dp(1)));
        }
    }

    private void styleChips() {
        for (int i = 0; i < chips.length; i++) {
            TextView chip = chips[i];
            if (chip == null) {
                continue;
            }
            boolean active = i == filter;
            chip.setTextColor(active ? Color.WHITE : Palette.MUTED);
            chip.setBackground(active
                    ? Palette.gradient(Palette.BLUE, Palette.MAGENTA,
                    GradientDrawable.Orientation.LEFT_RIGHT, dp(14))
                    : Palette.bordered(Palette.CARD, dp(14), Palette.LINE, dp(1)));
        }
    }

    private View buildSummary() {
        summary = new LinearLayout(this);
        summary.setOrientation(LinearLayout.VERTICAL);
        summary.setBackground(Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
        summary.setElevation(dp(1));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(12), dp(2), dp(12), dp(8));
        summary.setLayoutParams(params);
        summary.setPadding(dp(12), dp(12), dp(12), dp(12));
        summary.setVisibility(View.GONE);

        LinearLayout firstRow = new LinearLayout(this);
        firstRow.setOrientation(LinearLayout.HORIZONTAL);

        incomingValue = summaryValue(Palette.GREEN);
        outgoingValue = summaryValue(Palette.RED);
        firstRow.addView(summaryTile("وارد من العملاء", incomingValue), weightParamsWithEnd());
        firstRow.addView(summaryTile("صادر للموردين", outgoingValue), weightParams());
        summary.addView(firstRow);

        LinearLayout secondRow = new LinearLayout(this);
        secondRow.setOrientation(LinearLayout.HORIZONTAL);

        pendingValue = summaryValue(Palette.MAGENTA_DEEP);
        lateValue = summaryValue(Palette.BLUE_INK);
        secondRow.addView(summaryTile("تحت التحصيل", pendingValue), weightParamsWithEnd());
        secondRow.addView(summaryTile("متأخرة", lateValue), weightParams());
        LinearLayout.LayoutParams secondParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        secondParams.topMargin = dp(8);
        summary.addView(secondRow, secondParams);
        return summary;
    }

    private LinearLayout.LayoutParams weightParams() {
        return new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private LinearLayout.LayoutParams weightParamsWithEnd() {
        LinearLayout.LayoutParams params = weightParams();
        params.setMarginEnd(dp(8));
        return params;
    }

    private TextView summaryValue(int color) {
        TextView value = new TextView(this);
        value.setTextColor(color);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        value.setTypeface(null, Typeface.BOLD);
        value.setPadding(0, dp(2), 0, 0);
        return value;
    }

    private LinearLayout summaryTile(String label, TextView value) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setBackground(Palette.solid(Palette.FIELD, dp(12)));
        tile.setPadding(dp(10), dp(8), dp(10), dp(8));

        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setTextColor(Palette.MUTED);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tile.addView(caption);
        tile.addView(value);
        return tile;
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
        empty.setPadding(dp(24), dp(40), dp(24), dp(24));

        TextView title = new TextView(this);
        title.setText("لا توجد شيكات مطابقة");
        title.setTextColor(Palette.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        empty.addView(title);

        TextView hint = new TextView(this);
        hint.setText("غيّر البحث أو الفلتر، أو تأكد من السنة المالية المفتوحة");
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
                Cheques.Portfolio loaded = null;
                Throwable failure = null;
                try {
                    loaded = Cheques.load();
                } catch (Throwable error) {
                    failure = error;
                }
                final Cheques.Portfolio result = loaded;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loading = false;
                        if (result != null) {
                            portfolio = result;
                            loadError = null;
                        } else {
                            loadError = OracleSource.describeError(error);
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

        if (portfolio != null) {
            double pending = 0d;
            int[] counts = new int[STATE_LABELS.length];
            for (Cheques.Cheque cheque : portfolio.cheques) {
                int index = stateIndex(cheque.state);
                if (index >= 0) {
                    counts[index]++;
                }
                if (cheque.state == ChequeState.PENDING) {
                    pending += cheque.amount;
                }
                if (!matchesFilter(cheque) || !matchesState(cheque) || !cheque.matches(term)) {
                    continue;
                }
                visible.add(cheque);
            }

            summary.setVisibility(View.VISIBLE);
            incomingValue.setText(Item.amount(portfolio.incoming));
            outgoingValue.setText(Item.amount(portfolio.outgoing));
            pendingValue.setText(Item.amount(pending));
            lateValue.setText(Item.amount(portfolio.late));

            updateStateChipTexts(counts);
        } else {
            summary.setVisibility(View.GONE);
        }

        adapter.setRows(visible);

        if (loadError != null) {
            status.setText("تعذر تحميل حافظة الشيكات");
            status.setTextColor(Palette.TEXT);
            statusDetail.setText(loadError);
            statusDetail.setVisibility(View.VISIBLE);
            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
            retry.setVisibility(View.VISIBLE);
        } else if (loading) {
            status.setText("جارٍ تحميل الشيكات …");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else if (portfolio != null) {
            double in = 0d;
            double out = 0d;
            for (Cheques.Cheque cheque : visible) {
                if (cheque.isIncoming()) {
                    in += cheque.amount;
                } else {
                    out += cheque.amount;
                }
            }
            status.setText(String.format(Locale.US,
                    "%d شيك  •  وارد %s  •  صادر %s ج.م",
                    visible.size(), Item.amount(in), Item.amount(out)));
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
        } else {
            status.setText("جارٍ تجهيز الحافظة …");
            status.setTextColor(Palette.MUTED);
            statusDetail.setVisibility(View.GONE);
            statusDot.setBackground(Palette.solid(Palette.MUTED, dp(3)));
        }

        boolean ready = portfolio != null;
        if (printButton != null) {
            printButton.setEnabled(ready);
            printButton.setAlpha(ready ? 1f : 0.45f);
        }
        if (shareButton != null) {
            shareButton.setEnabled(ready);
            shareButton.setAlpha(ready ? 1f : 0.45f);
        }
    }

    /** Where a state sits in STATE_VALUES, or after the "all" entry. */
    private int stateIndex(int state) {
        for (int i = 1; i < STATE_VALUES.length; i++) {
            if (STATE_VALUES[i] == state) {
                return i;
            }
        }
        return -1;
    }

    /** The number of cheques in each state, written on the filter chips. */
    private void updateStateChipTexts(int[] counts) {
        for (int i = 0; i < stateChips.length; i++) {
            TextView chip = stateChips[i];
            if (chip == null) {
                continue;
            }
            int count = i == 0 ? 0 : counts[i];
            chip.setText(count > 0
                    ? STATE_LABELS[i] + " " + count : STATE_LABELS[i]);
        }
    }

    private boolean matchesState(Cheques.Cheque cheque) {
        return stateFilter == STATE_ALL || cheque.state == stateFilter;
    }

    private boolean matchesFilter(Cheques.Cheque cheque) {
        if (filter == FILTER_INCOMING) {
            return cheque.isIncoming();
        }
        if (filter == FILTER_OUTGOING) {
            return !cheque.isIncoming();
        }
        if (filter == FILTER_LATE) {
            return cheque.isLate();
        }
        return true;
    }

    private int stateBackground(int state) {
        if (state == ChequeState.COLLECTED) {
            return Palette.GREEN_TINT;
        }
        if (state == ChequeState.RETURNED) {
            return Palette.RED_TINT;
        }
        if (state == ChequeState.TRANSFERRED) {
            return Palette.BLUE_TINT;
        }
        if (state == ChequeState.PENDING) {
            return Palette.MAGENTA_TINT;
        }
        return Palette.FIELD;
    }

    private int stateColor(int state) {
        if (state == ChequeState.COLLECTED) {
            return Palette.GREEN;
        }
        if (state == ChequeState.RETURNED) {
            return Palette.RED;
        }
        if (state == ChequeState.TRANSFERRED) {
            return Palette.BLUE_INK;
        }
        if (state == ChequeState.PENDING) {
            return Palette.MAGENTA_DEEP;
        }
        return Palette.MUTED;
    }

    private class ListAdapter extends BaseAdapter {

        private List<Cheques.Cheque> items = new ArrayList<Cheques.Cheque>();

        void setRows(List<Cheques.Cheque> newRows) {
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
                holder = new LinearLayout(ChequesActivity.this);
                holder.setOrientation(LinearLayout.VERTICAL);
                holder.setPadding(0, dp(4), 0, dp(4));

                LinearLayout card = new LinearLayout(ChequesActivity.this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
                card.setElevation(dp(1));
                card.setPadding(dp(14), dp(11), dp(14), dp(10));
                holder.addView(card, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

                LinearLayout top = new LinearLayout(ChequesActivity.this);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);
                card.addView(top);

                TextView number = new TextView(ChequesActivity.this);
                number.setId(7001);
                number.setTextColor(Palette.TEXT);
                number.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                number.setTypeface(null, Typeface.BOLD);
                top.addView(number, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView amount = new TextView(ChequesActivity.this);
                amount.setId(7002);
                amount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                amount.setTypeface(null, Typeface.BOLD);
                top.addView(amount);

                // A visible menu button, so edit, transfer and delete are easy to find.
                TextView more = new TextView(ChequesActivity.this);
                more.setId(7006);
                more.setText("\u22ee");
                more.setTextColor(Palette.MUTED);
                more.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
                more.setTypeface(null, Typeface.BOLD);
                more.setGravity(Gravity.CENTER);
                more.setContentDescription("خيارات الشيك");
                more.setBackground(Palette.solid(Palette.FIELD, dp(10)));
                LinearLayout.LayoutParams moreParams = new LinearLayout.LayoutParams(dp(30), dp(30));
                moreParams.setMarginStart(dp(8));
                top.addView(more, moreParams);

                TextView party = new TextView(ChequesActivity.this);
                party.setId(7003);
                party.setTextColor(Palette.TEXT);
                party.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                party.setPadding(0, dp(5), 0, 0);
                card.addView(party);

                LinearLayout metaRow = new LinearLayout(ChequesActivity.this);
                metaRow.setOrientation(LinearLayout.HORIZONTAL);
                metaRow.setGravity(Gravity.CENTER_VERTICAL);
                metaRow.setPadding(0, dp(5), 0, 0);
                card.addView(metaRow);

                TextView meta = new TextView(ChequesActivity.this);
                meta.setId(7004);
                meta.setTextColor(Palette.MUTED);
                meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                meta.setMaxLines(2);
                metaRow.addView(meta, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView state = new TextView(ChequesActivity.this);
                state.setId(7005);
                state.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
                state.setTypeface(null, Typeface.BOLD);
                state.setPadding(dp(10), dp(4), dp(10), dp(4));
                LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                stateParams.setMarginStart(dp(8));
                metaRow.addView(state, stateParams);
            } else {
                holder = (LinearLayout) convertView;
            }

            Cheques.Cheque cheque = items.get(position);
            TextView number = (TextView) holder.findViewById(7001);
            TextView amount = (TextView) holder.findViewById(7002);
            TextView party = (TextView) holder.findViewById(7003);
            TextView meta = (TextView) holder.findViewById(7004);
            TextView state = (TextView) holder.findViewById(7005);

            number.setText("شيك رقم " + cheque.numberLabel());
            amount.setText(Item.amount(cheque.amount) + " ج.م");
            amount.setTextColor(cheque.isIncoming() ? Palette.GREEN : Palette.RED);
            party.setText(cheque.partyCaption() + ": "
                    + (cheque.party.length() > 0 ? cheque.party : "بدون اسم"));

            StringBuilder detail = new StringBuilder();
            detail.append("البنك: ").append(cheque.bank.length() > 0 ? cheque.bank : "—");
            detail.append("  •  الاستحقاق: ");
            detail.append(cheque.dueDate == null ? "—" : dateFormat.format(cheque.dueDate));
            detail.append("  •  مستند ").append(cheque.documentNo);
            if (cheque.orderTo.length() > 0) {
                detail.append("  •  ").append(cheque.orderTo);
            }
            if (cheque.isLate()) {
                detail.append("  •  متأخر");
            }
            meta.setText(detail.toString());

            state.setText(cheque.stateLabel());
            state.setTextColor(stateColor(cheque.state));
            state.setBackground(Palette.solid(stateBackground(cheque.state), dp(9)));

            final Cheques.Cheque tapped = cheque;
            holder.findViewById(7006).setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    showMenu(tapped);
                }
            });
            holder.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    openEdit(tapped);
                }
            });
            holder.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    showMenu(tapped);
                    return true;
                }
            });
            return holder;
        }
    }
}
