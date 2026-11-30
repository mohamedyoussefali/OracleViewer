package com.micropos.qviewer;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Oracle connection settings (host/port/service, schema, user, password). */
public class SettingsActivity extends Activity {

    private static final int NAVY = 0xFF0A2540;
    private static final int TEXT = 0xFF1B2733;
    private static final int MUTED = 0xFF6B7A8C;
    private static final int LINE = 0xFFE2E8F0;
    private static final int BG = 0xFFF4F6F9;
    private static final int GREEN = 0xFF137A4B;

    private EditText hostField;
    private EditText portField;
    private EditText serviceField;
    private EditText schemaField;
    private EditText userField;
    private EditText passwordField;
    private TextView status;
    private Button testButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setStatusBarColor(0xFF071B2E);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        DbConfig cfg = DbConfig.load(this);
        setContentView(buildScreen(cfg));
        fill(cfg);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable box(int fill, int radius, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        if (radius > 0) {
            shape.setCornerRadius(radius);
        }
        if (stroke != 0) {
            shape.setStroke(dp(1), stroke);
        }
        return shape;
    }

    private View buildScreen(DbConfig cfg) {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackground(box(NAVY, 0, NAVY));
        header.setPadding(dp(18), dp(16), dp(18), dp(16));

        TextView title = new TextView(this);
        title.setText("اتصال قاعدة البيانات");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        header.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Oracle — قراءة فقط (استعلام الأصناف)");
        sub.setTextColor(0xB3FFFFFF);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        sub.setPadding(0, dp(4), 0, 0);
        header.addView(sub);
        root.addView(header);

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setBackgroundColor(Color.WHITE);
        form.setPadding(dp(16), dp(14), dp(16), dp(14));

        hostField = field(form, "السيرفر (IP أو الاسم)", "192.168.1.10", InputType.TYPE_CLASS_TEXT);
        portField = field(form, "المنفذ", "1521", InputType.TYPE_CLASS_NUMBER);
        serviceField = field(form, "اسم الخدمة / SID", "XE", InputType.TYPE_CLASS_TEXT);
        schemaField = field(form, "اسم المخطط (Schema)", "S2026", InputType.TYPE_CLASS_TEXT);
        userField = field(form, "المستخدم", "", InputType.TYPE_CLASS_TEXT);
        passwordField = field(form, "كلمة المرور", "", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(form);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(dp(16), dp(12), dp(16), dp(8));

        testButton = new Button(this);
        testButton.setText("اختبار الاتصال");
        testButton.setAllCaps(false);
        testButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        testButton.setTextColor(NAVY);
        testButton.setBackground(box(0xFFFFFFFF, dp(10), NAVY));
        actions.addView(testButton, new LinearLayout.LayoutParams(
                0, dp(46), 1f));

        Button save = new Button(this);
        save.setText("حفظ");
        save.setAllCaps(false);
        save.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        save.setTextColor(Color.WHITE);
        save.setBackground(box(GREEN, dp(10), 0));
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(0, dp(46), 1f);
        saveParams.setMargins(dp(8), 0, 0, 0);
        actions.addView(save, saveParams);
        root.addView(actions);

        status = new TextView(this);
        status.setTextColor(MUTED);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        status.setPadding(dp(18), dp(4), dp(18), dp(10));
        status.setText("اتركه فارغًا لاستخدام النسخة المحلية من S2026.sql.");
        root.addView(status);

        TextView note = new TextView(this);
        note.setText("المستخدم المقترح للقراءة فقط: صلاحية SELECT على جداول ITEMS و ITEMS_SIZES و CUSTOMERS_VENDORS.");
        note.setTextColor(MUTED);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        note.setPadding(dp(18), dp(0), dp(18), dp(20));
        root.addView(note);

        testButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startTest();
            }
        });
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                saveAndClose();
            }
        });

        return scroll;
    }

    private EditText field(LinearLayout parent, String label, String hint, int inputType) {
        TextView title = new TextView(this);
        title.setText(label);
        title.setTextColor(TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        title.setPadding(0, dp(8), 0, dp(3));
        parent.addView(title);

        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(hint);
        input.setHintTextColor(MUTED);
        input.setTextColor(TEXT);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        input.setInputType(inputType);
        input.setBackground(box(0xFFF1F4F8, dp(9), LINE));
        input.setPadding(dp(12), dp(8), dp(12), dp(8));
        input.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return input;
    }

    private void fill(DbConfig cfg) {
        hostField.setText(cfg.host);
        portField.setText(cfg.port);
        serviceField.setText(cfg.service);
        schemaField.setText(cfg.schema);
        userField.setText(cfg.user);
        passwordField.setText(cfg.password);
    }

    private DbConfig read() {
        DbConfig cfg = new DbConfig();
        cfg.host = hostField.getText().toString().trim();
        cfg.port = portField.getText().toString().trim();
        cfg.service = serviceField.getText().toString().trim();
        cfg.schema = schemaField.getText().toString().trim();
        cfg.user = userField.getText().toString().trim();
        cfg.password = passwordField.getText().toString();
        return cfg;
    }

    private void saveAndClose() {
        DbConfig cfg = read();
        if (!cfg.isComplete()) {
            status.setTextColor(0xFFB3261E);
            status.setText("أدخل السيرفر والمنفذ والخدمة والمستخدم على الأقل.");
            return;
        }
        cfg.save(this);
        Toast.makeText(this, "تم حفظ إعدادات الاتصال", Toast.LENGTH_SHORT).show();
        finish();
    }

    private void startTest() {
        final DbConfig cfg = read();
        if (!cfg.isComplete()) {
            status.setTextColor(0xFFB3261E);
            status.setText("أدخل السيرفر والمنفذ والخدمة والمستخدم أولًا.");
            return;
        }
        testButton.setEnabled(false);
        status.setTextColor(MUTED);
        status.setText("جارٍ الاتصال بـ " + cfg.describe() + " …");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final int count = OracleSource.load(cfg, 200).size();
                    runOnUiThread(new Runnable() {
                        public void run() {
                            testButton.setEnabled(true);
                            status.setTextColor(GREEN);
                            status.setText("تم الاتصال بنجاح — قرأنا " + count + " صنفًا.");
                        }
                    });
                } catch (final Throwable error) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            testButton.setEnabled(true);
                            status.setTextColor(0xFFB3261E);
                            status.setText("فشل الاتصال: " + OracleSource.describeError(error));
                        }
                    });
                }
            }
        }).start();
    }
}
