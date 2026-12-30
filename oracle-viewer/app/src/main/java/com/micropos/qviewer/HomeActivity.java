package com.micropos.qviewer;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Home screen of the app: the Resala Tech mark and the one entry point the
 * lookup app needs — a button that opens the items inquiry screen.
 *
 * Every time the screen opens it also checks the stock and posts the
 * "كميات أقل من 10" notification when items are running out.
 */
public class HomeActivity extends Activity {

    private static final int REQ_NOTIFICATIONS = 201;
    private static final int REQ_YEAR = 202;
    /** The stock is re-read on a re-open only after this long, so returning
     *  from the lookup screen does not query Oracle again. */
    private static final long LOW_STOCK_STALE_MS = 60000;

    private List<Item> lowStock = new ArrayList<Item>();
    private TextView yearLabel;
    private TextView yearSub;
    private boolean loadingLowStock;
    private long lowStockLoadedAt;
    private int lowStockToken;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().setStatusBarColor(Palette.BLUE_INK);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        DbConfig.init(this);
        setContentView(buildScreen());
        askNotificationPermission();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!loadingLowStock && (lowStockLoadedAt == 0
                || System.currentTimeMillis() - lowStockLoadedAt > LOW_STOCK_STALE_MS)) {
            refreshLowStock();
        } else if (lowStockLoadedAt != 0) {
            // Opened again: bring the alert back up to date in the shade.
            LowStock.notify(this, lowStock);
        }
    }

    private void askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQ_NOTIFICATIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] granted) {
        if (code == REQ_NOTIFICATIONS && granted.length > 0
                && granted[0] == PackageManager.PERMISSION_GRANTED) {
            LowStock.notify(this, lowStock);
        }
    }

    /** Reads the stock in the background and posts the low-stock alert. */
    private void refreshLowStock() {
        loadingLowStock = true;
        final int token = ++lowStockToken;
        new Thread(new Runnable() {
            public void run() {
                List<Item> result;
                try {
                    result = LowStock.rows(OracleSource.load());
                } catch (Throwable error) {
                    result = LowStock.rows(DbConfig.supportsSnapshot()
                            ? Item.fromSnapshot(HomeActivity.this) : new ArrayList<Item>());
                }
                final List<Item> rows = result;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (token != lowStockToken) {
                            return;
                        }
                        loadingLowStock = false;
                        lowStock = rows;
                        lowStockLoadedAt = System.currentTimeMillis();
                        LowStock.notify(HomeActivity.this, lowStock);
                    }
                });
            }
        }).start();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private View buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Palette.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        // The menu grew past a short screen, so it scrolls instead of clipping.
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        content.addView(buildHero(), cardParams(dp(14), dp(14), dp(14), 0));
        content.addView(buildYearChip(), cardParams(dp(14), dp(10), dp(14), 0));
        content.addView(buildMenu(), cardParams(dp(14), dp(12), dp(14), 0));
        scroll.addView(content);

        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView footer = new TextView(this);
        footer.setText("رسالة تك  •  نظام إدارة المبيعات والمخزون");
        footer.setTextColor(Palette.MUTED);
        footer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(dp(16), dp(12), dp(16), dp(18));
        root.addView(footer);

        return root;
    }

    /** The active fiscal year, with the whole screen's data following it. */
    private View buildYearChip() {
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setBackground(Palette.bordered(Palette.CARD, dp(14), Palette.LINE, dp(1)));
        chip.setPadding(dp(14), dp(10), dp(14), dp(10));
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setContentDescription("تغيير السنة المالية");

        View dot = new View(this);
        dot.setBackground(Palette.solid(Palette.MAGENTA, dp(3)));
        chip.addView(dot, new LinearLayout.LayoutParams(dp(6), dp(6)));

        yearLabel = new TextView(this);
        yearLabel.setText("السنة المالية " + FiscalYears.label(DbConfig.active()));
        yearLabel.setTextColor(Palette.TEXT);
        yearLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        yearLabel.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        labelParams.setMarginStart(dp(8));
        chip.addView(yearLabel, labelParams);

        yearSub = new TextView(this);
        yearSub.setText(DbConfig.active() + "  \u2022  تغيير");
        yearSub.setTextColor(Palette.BLUE);
        yearSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        yearSub.setTypeface(null, Typeface.BOLD);
        chip.addView(yearSub);

        chip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivityForResult(new Intent(HomeActivity.this, FiscalYearActivity.class)
                        .putExtra(FiscalYearActivity.EXTRA_CHANGE, true), REQ_YEAR);
            }
        });
        return chip;
    }

    private void refreshYearChip() {
        if (yearLabel != null) {
            yearLabel.setText("السنة المالية " + FiscalYears.label(DbConfig.active()));
        }
        if (yearSub != null) {
            yearSub.setText(DbConfig.active() + "  \u2022  تغيير");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_YEAR || resultCode != RESULT_OK) {
            return;
        }
        DbConfig.init(this);
        refreshYearChip();
        // The alert belongs to the year that was open; read it again for the new one.
        lowStock.clear();
        lowStockLoadedAt = 0;
        refreshLowStock();
    }

    private LinearLayout.LayoutParams cardParams(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(left, top, right, bottom);
        return params;
    }

    private View buildHero() {
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setBackground(Palette.gradient(Palette.BLUE, Palette.BLUE_DEEP,
                GradientDrawable.Orientation.TL_BR, dp(24)));
        hero.setElevation(dp(3));
        hero.setPadding(dp(20), dp(28), dp(20), dp(26));

        ImageView logo = new ImageView(this);
        logo.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        logo.setBackground(Palette.solid(Color.WHITE, dp(22)));
        logo.setPadding(dp(10), dp(10), dp(10), dp(10));
        hero.addView(logo, new LinearLayout.LayoutParams(dp(92), dp(92)));

        TextView title = new TextView(this);
        title.setText("رسالة تك");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 25);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(14), 0, 0);
        hero.addView(title);

        View accent = new View(this);
        accent.setBackground(Palette.solid(Palette.MAGENTA, dp(2)));
        LinearLayout.LayoutParams accentParams = new LinearLayout.LayoutParams(dp(38), dp(3));
        accentParams.topMargin = dp(9);
        hero.addView(accent, accentParams);

        TextView sub = new TextView(this);
        sub.setText("نظام إدارة المبيعات والمخزون");
        sub.setTextColor(Palette.WHITE_70);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(9), 0, 0);
        hero.addView(sub);

        return hero;
    }

    private View buildMenu() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Palette.bordered(Palette.CARD, dp(20), Palette.LINE, dp(1)));
        card.setElevation(dp(2));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView button = new TextView(this);
        button.setText("استعلام الأصناف");
        button.setTextColor(Color.WHITE);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        button.setTypeface(null, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setBackground(Palette.gradient(Palette.BLUE, Palette.MAGENTA,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        button.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        button.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(HomeActivity.this, MainActivity.class));
            }
        });
        card.addView(button, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        View divider = new View(this);
        divider.setBackgroundColor(Palette.LINE);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        dividerParams.topMargin = dp(16);
        card.addView(divider, dividerParams);

        card.addView(infoRow(Palette.BLUE, "ابحث بكود أو باركود الصنف"));
        card.addView(infoRow(Palette.MAGENTA, "أو باسم الصنف أو المورد"));
        card.addView(infoRow(Palette.BLUE_INK, "وشاهد سعر البيع والكمية الحالية"));

        View secondDivider = new View(this);
        secondDivider.setBackgroundColor(Palette.LINE);
        LinearLayout.LayoutParams secondDividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        secondDividerParams.topMargin = dp(16);
        card.addView(secondDivider, secondDividerParams);

        TextView inquiry = new TextView(this);
        inquiry.setText("استعلام مورد");
        inquiry.setTextColor(Color.WHITE);
        inquiry.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        inquiry.setTypeface(null, Typeface.BOLD);
        inquiry.setGravity(Gravity.CENTER);
        inquiry.setBackground(Palette.gradient(Palette.MAGENTA, Palette.MAGENTA_DEEP,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        inquiry.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        inquiry.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(HomeActivity.this, SupplierInquiryActivity.class));
            }
        });
        LinearLayout.LayoutParams inquiryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        inquiryParams.topMargin = dp(16);
        card.addView(inquiry, inquiryParams);

        card.addView(infoRow(Palette.MAGENTA, "الموردون • صرف نقدية • كشف حساب • أذون صرف"));

        View fifthDivider = new View(this);
        fifthDivider.setBackgroundColor(Palette.LINE);
        LinearLayout.LayoutParams fifthDividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        fifthDividerParams.topMargin = dp(16);
        card.addView(fifthDivider, fifthDividerParams);

        TextView customerInquiry = new TextView(this);
        customerInquiry.setText("استعلام عميل");
        customerInquiry.setTextColor(Color.WHITE);
        customerInquiry.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        customerInquiry.setTypeface(null, Typeface.BOLD);
        customerInquiry.setGravity(Gravity.CENTER);
        customerInquiry.setBackground(Palette.gradient(Palette.BLUE, Palette.BLUE_INK,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        customerInquiry.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        customerInquiry.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(HomeActivity.this, CustomerInquiryActivity.class));
            }
        });
        LinearLayout.LayoutParams customerInquiryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        customerInquiryParams.topMargin = dp(16);
        card.addView(customerInquiry, customerInquiryParams);

        card.addView(infoRow(Palette.BLUE, "العملاء • وارد نقدية • كشف حساب • أذون وارد"));

        View treasuryDivider = new View(this);
        treasuryDivider.setBackgroundColor(Palette.LINE);
        LinearLayout.LayoutParams treasuryDividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        treasuryDividerParams.topMargin = dp(16);
        card.addView(treasuryDivider, treasuryDividerParams);

        TextView treasury = new TextView(this);
        treasury.setText("استعلام خزينة");
        treasury.setTextColor(Color.WHITE);
        treasury.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        treasury.setTypeface(null, Typeface.BOLD);
        treasury.setGravity(Gravity.CENTER);
        treasury.setBackground(Palette.gradient(Palette.BLUE_INK, Palette.BLUE,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        treasury.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        treasury.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(HomeActivity.this, TreasuryActivity.class));
            }
        });
        LinearLayout.LayoutParams treasuryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        treasuryParams.topMargin = dp(16);
        card.addView(treasury, treasuryParams);

        card.addView(infoRow(Palette.BLUE_INK, "إجمالي النقد في الصندوق • اختيار من خزنة إلى خزنة"));

        View chequesDivider = new View(this);
        chequesDivider.setBackgroundColor(Palette.LINE);
        LinearLayout.LayoutParams chequesDividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        chequesDividerParams.topMargin = dp(16);
        card.addView(chequesDivider, chequesDividerParams);

        TextView cheques = new TextView(this);
        cheques.setText("حافظة الشيكات");
        cheques.setTextColor(Color.WHITE);
        cheques.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        cheques.setTypeface(null, Typeface.BOLD);
        cheques.setGravity(Gravity.CENTER);
        cheques.setBackground(Palette.gradient(Palette.MAGENTA_DEEP, Palette.BLUE_INK,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        cheques.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        cheques.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(HomeActivity.this, ChequesActivity.class));
            }
        });
        LinearLayout.LayoutParams chequesParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        chequesParams.topMargin = dp(16);
        card.addView(cheques, chequesParams);

        card.addView(infoRow(Palette.MAGENTA_DEEP, "شيكات واردة من العملاء • صادرة للموردين • تقارير PDF"));

        View cashierDivider = new View(this);
        cashierDivider.setBackgroundColor(Palette.LINE);
        LinearLayout.LayoutParams cashierDividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        cashierDividerParams.topMargin = dp(16);
        card.addView(cashierDivider, cashierDividerParams);

        TextView cashierBox = new TextView(this);
        cashierBox.setText("صندوق الكاشير");
        cashierBox.setTextColor(Color.WHITE);
        cashierBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        cashierBox.setTypeface(null, Typeface.BOLD);
        cashierBox.setGravity(Gravity.CENTER);
        cashierBox.setBackground(Palette.gradient(Palette.BLUE_INK, Palette.MAGENTA_DEEP,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        cashierBox.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        cashierBox.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(HomeActivity.this, CashierBoxActivity.class));
            }
        });
        LinearLayout.LayoutParams cashierParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        cashierParams.topMargin = dp(16);
        card.addView(cashierBox, cashierParams);

        card.addView(infoRow(Palette.BLUE_INK, "من تاريخ إلى تاريخ • من خزنة إلى خزنة • من موظف إلى موظف"));

        View sundryDivider = new View(this);
        sundryDivider.setBackgroundColor(Palette.LINE);
        LinearLayout.LayoutParams sundryDividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        sundryDividerParams.topMargin = dp(16);
        card.addView(sundryDivider, sundryDividerParams);

        TextView sundry = new TextView(this);
        sundry.setText("وارد وصادر نثريات");
        sundry.setTextColor(Color.WHITE);
        sundry.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        sundry.setTypeface(null, Typeface.BOLD);
        sundry.setGravity(Gravity.CENTER);
        sundry.setBackground(Palette.gradient(Palette.MAGENTA_DEEP, Palette.BLUE_INK,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        sundry.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        sundry.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(HomeActivity.this, SundryActivity.class));
            }
        });
        LinearLayout.LayoutParams sundryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        sundryParams.topMargin = dp(16);
        card.addView(sundry, sundryParams);

        card.addView(infoRow(Palette.BLUE_INK, "استعلام من تاريخ إلى تاريخ • من خزنة إلى خزنة • طباعة في صفحة واحدة"));

        View reportsDivider = new View(this);
        reportsDivider.setBackgroundColor(Palette.LINE);
        LinearLayout.LayoutParams reportsDividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        reportsDividerParams.topMargin = dp(16);
        card.addView(reportsDivider, reportsDividerParams);

        TextView reports = new TextView(this);
        reports.setText("التقارير");
        reports.setTextColor(Color.WHITE);
        reports.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        reports.setTypeface(null, Typeface.BOLD);
        reports.setGravity(Gravity.CENTER);
        reports.setBackground(Palette.gradient(Palette.BLUE_INK, Palette.MAGENTA_DEEP,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        reports.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        reports.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Toast.makeText(HomeActivity.this, "تحت الإنشاء", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams reportsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        reportsParams.topMargin = dp(16);
        card.addView(reports, reportsParams);

        card.addView(infoRow(Palette.MAGENTA_DEEP, "قريبًا — تقارير متنوعة عن النشاط"));

        return card;
    }

    private View infoRow(int dotColor, String text) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, 0);

        View dot = new View(this);
        dot.setBackground(Palette.solid(dotColor, dp(3)));
        row.addView(dot, new LinearLayout.LayoutParams(dp(6), dp(6)));

        TextView label = new TextView(this);
        label.setText(text);
        label.setTextColor(Palette.MUTED);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        labelParams.setMarginStart(dp(8));
        row.addView(label, labelParams);

        return row;
    }
}
