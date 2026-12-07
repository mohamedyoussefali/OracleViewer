package com.micropos.qviewer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * "بيانات الاتصال": shows the Oracle connection this installation uses and
 * imports the encrypted per-customer file, so every customer points at his own
 * server without a separate APK build.
 *
 * The imported values live in this app's private preferences, which Android
 * keeps across app updates, so an update never sends a customer back to the
 * built-in defaults.
 */
public class ConnectionActivity extends Activity {

    /** File picker request code. */
    private static final int REQ_PICK = 2101;

    private TextView addressValue;
    private TextView userValue;
    private TextView passwordValue;
    private TextView sourceValue;
    private TextView statusText;
    private View statusDot;
    private TextView importButton;
    private TextView testButton;
    private TextView resetButton;

    private boolean busy;

    /** Connection captured right before an import, so a failed file can be undone. */
    private String previousHost;
    private String previousPort;
    private String previousSid;
    private String previousUser;
    private String previousPassword;
    private String previousSource;
    private String previousName;
    private byte[] previousFile;
    private boolean hasPrevious;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().setStatusBarColor(Palette.BLUE_INK);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        DbConfig.init(this);
        setContentView(buildScreen());
        refresh();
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

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body.setPadding(dp(14), dp(12), dp(14), dp(18));

        body.addView(buildStatusRow());
        body.addView(buildCurrentCard());
        body.addView(buildActions());
        body.addView(buildHelp());

        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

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
        mark.setText("\u2699");
        mark.setTextColor(Color.WHITE);
        mark.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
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
        title.setText("بيانات الاتصال");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText("اتصال هذا الجهاز بقاعدة بيانات العميل");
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

    private View buildStatusRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(2), dp(4), dp(10));

        statusDot = new View(this);
        statusDot.setBackground(Palette.solid(Palette.MUTED, dp(3)));
        row.addView(statusDot, new LinearLayout.LayoutParams(dp(6), dp(6)));

        statusText = new TextView(this);
        statusText.setTextColor(Palette.MUTED);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        statusText.setText("جاهز.");
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textParams.setMarginStart(dp(7));
        row.addView(statusText, textParams);

        return row;
    }

    private View buildCurrentCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
        card.setElevation(dp(1));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("الاتصال الحالي");
        title.setTextColor(Palette.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(null, Typeface.BOLD);
        titleRow.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        sourceValue = new TextView(this);
        sourceValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        sourceValue.setTypeface(null, Typeface.BOLD);
        sourceValue.setGravity(Gravity.CENTER);
        sourceValue.setPadding(dp(8), dp(3), dp(8), dp(3));
        titleRow.addView(sourceValue);

        card.addView(titleRow);

        LinearLayout lines = new LinearLayout(this);
        lines.setOrientation(LinearLayout.VERTICAL);
        lines.setPadding(0, dp(10), 0, 0);

        addressValue = detailLine(lines, "السيرفر");
        userValue = detailLine(lines, "المستخدم");
        passwordValue = detailLine(lines, "كلمة المرور");
        card.addView(lines);

        TextView note = new TextView(this);
        note.setText("السنة المالية تُختار من شاشة الدخول وتُقرأ من نفس السيرفر.");
        note.setTextColor(Palette.MUTED);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        note.setPadding(0, dp(10), 0, 0);
        card.addView(note);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(14);
        card.setLayoutParams(params);
        return card;
    }

    /** One "label ..... value" line inside the connection card. */
    private TextView detailLine(LinearLayout parent, String label) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(3), 0, dp(3));

        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setTextColor(Palette.MUTED);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        row.addView(caption, new LinearLayout.LayoutParams(
                dp(96), ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView value = new TextView(this);
        value.setTextColor(Palette.TEXT);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        value.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        value.setTextDirection(View.TEXT_DIRECTION_LTR);
        value.setMaxLines(1);
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(value, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        parent.addView(row);
        return value;
    }

    private View buildActions() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        importButton = new TextView(this);
        importButton.setText("تحميل بيانات الاتصال");
        importButton.setTextColor(Color.WHITE);
        importButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        importButton.setTypeface(null, Typeface.BOLD);
        importButton.setGravity(Gravity.CENTER);
        importButton.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        importButton.setBackground(Palette.gradient(Palette.BLUE, Palette.MAGENTA,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        importButton.setClickable(true);
        importButton.setFocusable(true);
        importButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!busy) {
                    pickFile();
                }
            }
        });
        box.addView(importButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = dp(10);

        testButton = ghostButton("اختبار الاتصال", Palette.BLUE, new View.OnClickListener() {
            public void onClick(View v) {
                if (!busy) {
                    verify("جارٍ اختبار الاتصال بالسيرفر …");
                }
            }
        });
        LinearLayout.LayoutParams testParams = new LinearLayout.LayoutParams(
                0, dp(48), 1f);
        testParams.setMarginEnd(dp(5));
        row.addView(testButton, testParams);

        resetButton = ghostButton("استعادة الافتراضي", Palette.RED, new View.OnClickListener() {
            public void onClick(View v) {
                if (!busy) {
                    confirmReset();
                }
            }
        });
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(
                0, dp(48), 1f);
        resetParams.setMarginStart(dp(5));
        row.addView(resetButton, resetParams);

        box.addView(row, rowParams);
        return box;
    }

    private TextView ghostButton(String text, int color, View.OnClickListener click) {
        TextView button = new TextView(this);
        button.setText(text);
        button.setTextColor(color);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        button.setTypeface(null, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setBackground(Palette.bordered(Palette.CARD, dp(12), Palette.LINE, dp(1)));
        button.setClickable(true);
        button.setFocusable(true);
        button.setOnClickListener(click);
        return button;
    }

    private View buildHelp() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Palette.solid(Palette.BLUE_TINT, dp(14)));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));

        TextView title = new TextView(this);
        title.setText("كيف يعمل ملف الاتصال؟");
        title.setTextColor(Palette.BLUE_INK);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        title.setTypeface(null, Typeface.BOLD);
        card.addView(title);

        TextView body = new TextView(this);
        body.setText("ملف الاتصال يخص هذا العميل فقط ويُقرأ مرة واحدة عند تحميله،"
                + " ثم تُحفظ بياناته داخل التطبيق على هذا الجهاز."
                + " أي تحديث لاحق للتطبيق لا يغيّر الاتصال.");
        body.setTextColor(Palette.MUTED);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        body.setLineSpacing(dp(2), 1f);
        body.setPadding(0, dp(6), 0, 0);
        card.addView(body);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(14);
        card.setLayoutParams(params);
        return card;
    }

    /** Repaints the card from the stored connection. */
    private void refresh() {
        addressValue.setText(DbConfig.address());
        userValue.setText(DbConfig.user());
        passwordValue.setText(mask(DbConfig.password()));

        if (DbConfig.hasCustom(this)) {
            String name = DbConfig.sourceName(this);
            String when = date(DbConfig.sourceAt(this));
            sourceValue.setText(name.length() > 0 ? "ملف: " + name : "ملف مستورد");
            sourceValue.setTextColor(Palette.GREEN);
            sourceValue.setContentDescription(when);
        } else {
            sourceValue.setText("القيم الافتراضية");
            sourceValue.setTextColor(Palette.MUTED);
        }
    }

    private static String mask(String password) {
        return password == null || password.length() == 0 ? "\u2014" : "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022";
    }

    private static String date(long millis) {
        if (millis <= 0) {
            return "";
        }
        return new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(new Date(millis));
    }

    private void pickFile() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("*/*");
        try {
            startActivityForResult(pick, REQ_PICK);
        } catch (Throwable error) {
            showProblem("تعذر فتح ملفات الهاتف", "لا يوجد تطبيق على الجهاز يسمح باختيار الملفات.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK || resultCode != RESULT_OK) {
            return;
        }
        if (data == null || data.getData() == null) {
            showProblem("لم يتم اختيار ملف", "اختر ملف الاتصال من التنزيلات أو من محادثة واتساب.");
            return;
        }
        importFile(data.getData());
    }

    /** Reads, decrypts and validates the chosen file before offering to apply it. */
    private void importFile(final Uri uri) {
        setBusy(true, "جارٍ قراءة ملف الاتصال …");

        new Thread(new Runnable() {
            public void run() {
                byte[] raw = null;
                ConnectionProfile profile = null;
                String failure = null;
                try {
                    raw = readAll(uri);
                    profile = ConnectionProfile.read(raw);
                } catch (ConnectionProfile.ProfileException error) {
                    failure = error.getMessage();
                } catch (Throwable error) {
                    failure = "تعذر قراءة الملف المحدد. جرّب اختياره من «التنزيلات» مرة أخرى.";
                }

                final byte[] bytes = raw;
                final ConnectionProfile result = profile;
                final String message = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        setBusy(false, null);
                        if (result == null) {
                            showProblem("تعذر استخدام الملف", message);
                            return;
                        }
                        confirmImport(result, bytes);
                    }
                });
            }
        }).start();
    }

    private void confirmImport(final ConnectionProfile profile, final byte[] raw) {
        String body = "العميل: " + profile.customer + "\n"
                + "السيرفر: " + profile.host + ":" + profile.port + ":" + profile.sid + "\n"
                + "المستخدم: " + profile.user + "\n"
                + (profile.issued.length() == 0 ? "" : "تاريخ الملف: " + profile.issued + "\n")
                + (profile.year.length() == 0 ? "" : "السنة المالية: " + profile.year + "\n")
                + "\nسيُستبدل اتصال هذا الجهاز بالبيانات الواردة في الملف.";

        new AlertDialog.Builder(this)
                .setTitle("تأكيد بيانات الاتصال")
                .setMessage(body)
                .setPositiveButton("تطبيق", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        applyProfile(profile, raw);
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void applyProfile(ConnectionProfile profile, byte[] raw) {
        rememberCurrent();
        DbConfig.apply(this, profile.host, profile.port, profile.sid, profile.user,
                profile.password, DbConfig.SOURCE_FILE, profile.customer);

        // A brand-new installation may preselect the year written in the file.
        if (!DbConfig.hasChosen(this) && profile.year.length() > 0) {
            try {
                DbConfig.setActive(this, profile.year);
            } catch (IllegalArgumentException ignored) {
                // the file's year is a hint only
            }
        }

        storeCopy(raw);
        refresh();
        setResult(RESULT_OK);
        verify("تم حفظ بيانات الاتصال. جارٍ اختبار الاتصال …");
    }

    /** Runs a real query on a worker thread with the values currently stored. */
    private void verify(String intro) {
        setBusy(true, intro);

        new Thread(new Runnable() {
            public void run() {
                String failure = null;
                try {
                    FiscalYears.list();
                } catch (Throwable error) {
                    failure = FiscalYears.describeError(error);
                }

                final String message = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        setBusy(false, null);
                        if (message == null) {
                            showStatus(Boolean.TRUE,
                                    "الاتصال بالسيرفر ناجح — البيانات محفوظة على هذا الجهاز.");
                        } else {
                            showStatus(Boolean.FALSE, "لم ينجح الاتصال بالبيانات الحالية.");
                            offerRevert(message);
                        }
                    }
                });
            }
        }).start();
    }

    private void offerRevert(String message) {
        new AlertDialog.Builder(this)
                .setTitle("لم ينجح الاتصال")
                .setMessage(message + "\n\nالبيانات الجديدة محفوظة بالفعل. تأكد أن الهاتف متصل"
                        + " بشبكة السيرفر، أو ارجع إلى الاتصال السابق.")
                .setPositiveButton("إبقاء البيانات", null)
                .setNegativeButton("تراجع", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        revert();
                    }
                })
                .show();
    }

    private void confirmReset() {
        new AlertDialog.Builder(this)
                .setTitle("استعادة الافتراضي")
                .setMessage("سيُلغى ملف الاتصال المستورد على هذا الجهاز وتعود القيم الافتراضية"
                        + " المدمجة في التطبيق. يمكنك تحميل الملف مرة أخرى في أي وقت.")
                .setPositiveButton("استعادة", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        reset();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void reset() {
        rememberCurrent();
        DbConfig.reset(this);
        removeCopy();
        refresh();
        setResult(RESULT_OK);
        showStatus(Boolean.TRUE, "تم استعادة القيم الافتراضية.");
    }

    private void rememberCurrent() {
        previousHost = DbConfig.host();
        previousPort = DbConfig.port();
        previousSid = DbConfig.sid();
        previousUser = DbConfig.user();
        previousPassword = DbConfig.password();
        previousSource = DbConfig.source(this);
        previousName = DbConfig.sourceName(this);
        previousFile = readCopy();
        hasPrevious = true;
    }

    private void revert() {
        if (!hasPrevious) {
            return;
        }
        DbConfig.apply(this, previousHost, previousPort, previousSid, previousUser,
                previousPassword, previousSource, previousName);
        if (previousFile != null) {
            storeCopy(previousFile);
        } else {
            removeCopy();
        }
        hasPrevious = false;
        refresh();
        setResult(RESULT_OK);
        showStatus(Boolean.TRUE, "تم التراجع إلى بيانات الاتصال السابقة.");
    }

    private void setBusy(boolean value, String message) {
        busy = value;
        float alpha = value ? 0.5f : 1f;
        importButton.setEnabled(!value);
        testButton.setEnabled(!value);
        resetButton.setEnabled(!value);
        importButton.setAlpha(alpha);
        testButton.setAlpha(alpha);
        resetButton.setAlpha(alpha);
        if (message != null) {
            showStatus(null, message);
        }
    }

    private void showStatus(Boolean ok, String message) {
        statusText.setText(message);
        if (ok == null) {
            statusText.setTextColor(Palette.MUTED);
            statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        } else if (ok.booleanValue()) {
            statusText.setTextColor(Palette.GREEN);
            statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));
        } else {
            statusText.setTextColor(Palette.RED);
            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
        }
    }

    private void showProblem(String title, String message) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message == null || message.length() == 0 ? "حدث خطأ غير متوقع." : message)
                .setPositiveButton("حسنًا", null)
                .show();
    }

    private byte[] readAll(Uri uri) throws Exception {
        InputStream input = getContentResolver().openInputStream(uri);
        if (input == null) {
            throw new IllegalStateException("empty");
        }
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int total = 0;
            int read;
            while ((read = input.read(chunk)) != -1) {
                total += read;
                if (total > ConnectionProfile.MAX_BYTES) {
                    throw new ConnectionProfile.ProfileException(
                            "حجم الملف أكبر من الحد المسموح (64 كيلوبايت).");
                }
                buffer.write(chunk, 0, read);
            }
            return buffer.toByteArray();
        } finally {
            try {
                input.close();
            } catch (Exception ignored) {
                // nothing to recover here
            }
        }
    }

    /** Keeps the imported file next to the app's private data for reference. */
    private void storeCopy(byte[] raw) {
        if (raw == null || raw.length == 0) {
            return;
        }
        FileOutputStream output = null;
        try {
            File dir = new File(getFilesDir(), "conn");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            output = new FileOutputStream(new File(dir, "current.qvc"));
            output.write(raw);
            output.flush();
        } catch (Exception ignored) {
            // the connection itself is already saved in preferences
        } finally {
            if (output != null) {
                try {
                    output.close();
                } catch (Exception ignored) {
                    // nothing to recover here
                }
            }
        }
    }

    private byte[] readCopy() {
        File file = new File(new File(getFilesDir(), "conn"), "current.qvc");
        if (!file.exists()) {
            return null;
        }
        InputStream input = null;
        try {
            input = new java.io.FileInputStream(file);
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = input.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
            }
            return buffer.toByteArray();
        } catch (Exception error) {
            return null;
        } finally {
            if (input != null) {
                try {
                    input.close();
                } catch (Exception ignored) {
                    // nothing to recover here
                }
            }
        }
    }

    private void removeCopy() {
        File dir = new File(getFilesDir(), "conn");
        File file = new File(dir, "current.qvc");
        if (file.exists()) {
            file.delete();
        }
    }
}
