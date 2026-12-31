package com.micropos.qviewer;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;



/**
 * First screen of the app: every fiscal year (Oracle schema) found on the
 * server, read automatically, with the last used one preselected.
 *
 * Opened as the launcher it continues to {@link HomeActivity}; opened with
 * {@link #EXTRA_CHANGE} from the home screen it only returns the new choice.
 */
public class FiscalYearActivity extends Activity {

    /** Set when the screen is opened from Home to switch the active year. */
    public static final String EXTRA_CHANGE = "change_year";

    /** Connection settings screen; the year list is re-read when it closes. */
    private static final int REQ_CONNECTION = 41;

    private final List<FiscalYears.Year> years = new ArrayList<FiscalYears.Year>();

    private LinearLayout listBox;
    private TextView status;
    /** Header line: the active customer/branch, or the generic sentence. */
    private TextView headerNote;
    private TextView enterButton;
    private String selected;
    private String lastUsed;
    private boolean hasChosen;
    private String loadError;
    private boolean loading;
    private boolean changeMode;
    private int loadToken;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().setStatusBarColor(Palette.BLUE_INK);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        DbConfig.init(this);
        lastUsed = DbConfig.active();
        hasChosen = DbConfig.hasChosen(this);
        changeMode = getIntent().getBooleanExtra(EXTRA_CHANGE, false);

        setContentView(buildScreen());
        load();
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

        status = new TextView(this);
        status.setTextColor(Palette.MUTED);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        status.setPadding(dp(18), dp(12), dp(18), dp(4));
        root.addView(status);

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(true);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        listBox.setPadding(dp(14), dp(6), dp(14), dp(14));
        scroll.addView(listBox, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
        title.setText("اختر السنة المالية");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText(connectionNote());
        sub.setMaxLines(1);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sub.setTextColor(Palette.WHITE_70);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        sub.setPadding(0, dp(3), 0, 0);
        titles.addView(sub);
        headerNote = sub;

        if (changeMode) {
            line.addView(buildBackButton());
        }

        header.addView(line);
        return header;
    }

    /** Translucent pill that drops the change and returns to Home untouched. */
    private View buildBackButton() {
        LinearLayout back = new LinearLayout(this);
        back.setOrientation(LinearLayout.HORIZONTAL);
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setBackground(Palette.bordered(Palette.WHITE_15, dp(19), Palette.WHITE_35, dp(1)));
        back.setPadding(dp(13), 0, dp(13), 0);
        back.setClickable(true);
        back.setFocusable(true);
        back.setContentDescription("رجوع بدون تغيير السنة");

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
                setResult(RESULT_CANCELED);
                finish();
            }
        });

        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        backParams.setMarginStart(dp(10));
        back.setLayoutParams(backParams);
        return back;
    }

    private View buildFooter() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(Palette.BG);
        bar.setPadding(dp(14), dp(6), dp(14), dp(14));

        enterButton = new TextView(this);
        enterButton.setText("دخول");
        enterButton.setTextColor(Color.WHITE);
        enterButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        enterButton.setTypeface(null, Typeface.BOLD);
        enterButton.setGravity(Gravity.CENTER);
        enterButton.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        enterButton.setBackground(Palette.gradient(Palette.BLUE, Palette.MAGENTA,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(14)));
        enterButton.setClickable(true);
        enterButton.setFocusable(true);
        enterButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openSelected();
            }
        });
        bar.addView(enterButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));

        TextView refresh = new TextView(this);
        refresh.setText("تحديث القائمة");
        refresh.setTextColor(Palette.BLUE);
        refresh.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        refresh.setTypeface(null, Typeface.BOLD);
        refresh.setGravity(Gravity.CENTER);
        refresh.setPadding(0, dp(10), 0, 0);
        refresh.setClickable(true);
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!loading) {
                    load();
                }
            }
        });
        bar.addView(refresh);

        TextView checkUpdate = new TextView(this);
        checkUpdate.setText("فحص التحديث");
        checkUpdate.setTextColor(Palette.BLUE);
        checkUpdate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        checkUpdate.setTypeface(null, Typeface.BOLD);
        checkUpdate.setGravity(Gravity.CENTER);
        checkUpdate.setPadding(0, dp(10), 0, 0);
        checkUpdate.setClickable(true);
        checkUpdate.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                com.micropos.qviewer.update.UpdateManager.checkForUpdate(
                        FiscalYearActivity.this, true);
            }
        });
        bar.addView(checkUpdate);

        TextView connection = new TextView(this);
        connection.setText("بيانات الاتصال");
        connection.setTextColor(Palette.MUTED);
        connection.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        connection.setGravity(Gravity.CENTER);
        connection.setPadding(0, dp(8), 0, 0);
        connection.setClickable(true);
        connection.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openConnection();
            }
        });
        bar.addView(connection);

        return bar;
    }

    private void load() {
        loading = true;
        loadError = null;
        updateStatus();
        final int token = ++loadToken;

        new Thread(new Runnable() {
            public void run() {
                List<FiscalYears.Year> loaded = null;
                String failure = null;
                try {
                    loaded = FiscalYears.list();
                } catch (Throwable error) {
                    failure = FiscalYears.describeError(error);
                }
                final List<FiscalYears.Year> result = loaded;
                final String error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (token != loadToken) {
                            return;
                        }
                        loading = false;
                        loadError = error;
                        years.clear();
                        if (result != null) {
                            years.addAll(result);
                        }
                        selected = null;
                        if (!years.isEmpty()) {
                            selected = pickDefault();
                        }
                        render();
                    }
                });
            }
        }).start();
    }

    /** The last used year when it still exists, otherwise the newest one. */
    private String pickDefault() {
        for (FiscalYears.Year year : years) {
            if (year.schema.equals(lastUsed)) {
                return year.schema;
            }
        }
        return years.get(0).schema;
    }

    private void updateStatus() {
        if (loading) {
            status.setText("جارٍ قراءة السنوات المالية من السيرفر …");
            status.setTextColor(Palette.MUTED);
            return;
        }
        if (loadError != null) {
            status.setText("تعذر قراءة السنوات المالية");
            status.setTextColor(Palette.RED);
            return;
        }
        if (years.isEmpty()) {
            status.setText("لا توجد سنوات مالية");
            status.setTextColor(Palette.RED);
            return;
        }
        int count = years.size();
        status.setText(String.format(Locale.US, "%d مخطط متاح  •  اختر السنة ثم اضغط دخول", count));
        status.setTextColor(Palette.MUTED);
    }

    private void render() {
        if (listBox == null) {
            return;
        }
        listBox.removeAllViews();
        updateStatus();
        updateEnterButton();

        if (loadError != null) {
            listBox.addView(messageCard("\u26A0", "تعذر الاتصال بالسيرفر",
                    loadError + "\nتأكد من الشبكة ثم أعد المحاولة.", true));
            return;
        }
        if (years.isEmpty()) {
            listBox.addView(messageCard("\u2139", "لا توجد سنوات مالية بعد",
                    "أنشئ السنة المالية من برنامج الكاشير، ثم اضغط «تحديث القائمة» لتظهر هنا تلقائيًا.",
                    false));
            return;
        }
        for (FiscalYears.Year year : years) {
            listBox.addView(yearCard(year));
        }

        TextView hint = new TextView(this);
        hint.setText("تُقرأ القائمة تلقائيًا من قاعدة البيانات، وأي سنة جديدة ستظهر هنا دون تحديث التطبيق.");
        hint.setTextColor(Palette.MUTED);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(8), dp(10), dp(8), dp(4));
        listBox.addView(hint);
    }

    private void updateEnterButton() {
        if (enterButton == null) {
            return;
        }
        boolean ready = selected != null && !loading;
        enterButton.setEnabled(ready);
        enterButton.setAlpha(ready ? 1f : 0.5f);
    }

    private View yearCard(final FiscalYears.Year year) {
        boolean active = year.schema.equals(selected);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(active
                ? Palette.bordered(Palette.MAGENTA_TINT, dp(16), Palette.MAGENTA, dp(2))
                : Palette.bordered(Palette.CARD, dp(16), Palette.LINE, dp(1)));
        card.setElevation(dp(1));
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                selected = year.schema;
                render();
            }
        });

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = dp(10);
        card.setLayoutParams(cardParams);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        top.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout titleLine = new LinearLayout(this);
        titleLine.setOrientation(LinearLayout.HORIZONTAL);
        titleLine.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText(year.title());
        title.setTextColor(active ? Palette.MAGENTA_DEEP : Palette.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, year.legacy() ? 17 : 22);
        title.setTypeface(null, Typeface.BOLD);
        titleLine.addView(title);

        if (year.prefix.length() > 0) {
            TextView prefix = new TextView(this);
            prefix.setText(year.prefix);
            prefix.setTextColor(Palette.BLUE);
            prefix.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            prefix.setTypeface(null, Typeface.BOLD);
            prefix.setGravity(Gravity.CENTER);
            prefix.setBackground(Palette.solid(Palette.BLUE_TINT, dp(8)));
            prefix.setPadding(dp(8), dp(2), dp(8), dp(2));
            LinearLayout.LayoutParams prefixParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            prefixParams.setMarginStart(dp(8));
            titleLine.addView(prefix, prefixParams);
        }
        texts.addView(titleLine);

        TextView subtitle = new TextView(this);
        subtitle.setText(year.subtitle());
        subtitle.setTextColor(Palette.MUTED);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        subtitle.setPadding(0, dp(3), 0, 0);
        texts.addView(subtitle);

        TextView counts = new TextView(this);
        counts.setText(describeCounts(year));
        counts.setTextColor(Palette.BLUE_INK);
        counts.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        counts.setPadding(0, dp(6), 0, 0);
        texts.addView(counts);

        if (hasChosen && year.schema.equals(lastUsed)) {
            TextView badge = new TextView(this);
            badge.setText("آخر استخدام");
            badge.setTextColor(Palette.GREEN);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(Palette.solid(Palette.GREEN_TINT, dp(8)));
            badge.setPadding(dp(8), dp(3), dp(8), dp(3));
            LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            badgeParams.setMarginStart(dp(8));
            top.addView(badge, badgeParams);
        }

        TextView check = new TextView(this);
        check.setText(active ? "\u2713" : "\u25CB");
        check.setTextColor(active ? Palette.MAGENTA : Palette.LINE);
        check.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        check.setTypeface(null, Typeface.BOLD);
        check.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams checkParams = new LinearLayout.LayoutParams(dp(28), dp(28));
        checkParams.setMarginStart(dp(8));
        top.addView(check, checkParams);

        card.addView(top);
        return card;
    }

    private String describeCounts(FiscalYears.Year year) {
        String items = year.items < 0
                ? "الأصناف: \u2014" : String.format(Locale.US, "الأصناف: %d", year.items);
        String transactions = year.transactions < 0
                ? "الحركات: \u2014" : String.format(Locale.US, "الحركات: %d", year.transactions);
        return items + "   \u2022   " + transactions;
    }

    /** A rounded card used for the empty and error states. */
    private View messageCard(String icon, String title, String body, boolean retry) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(20), dp(24), dp(20), dp(22));
        card.setBackground(Palette.bordered(Palette.CARD, dp(18), Palette.LINE, dp(1)));

        TextView mark = new TextView(this);
        mark.setText(icon);
        mark.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        mark.setGravity(Gravity.CENTER);
        card.addView(mark);

        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextColor(Palette.TEXT);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(0, dp(8), 0, 0);
        card.addView(heading);

        TextView text = new TextView(this);
        text.setText(body);
        text.setTextColor(Palette.MUTED);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        text.setGravity(Gravity.CENTER);
        text.setPadding(0, dp(6), 0, 0);
        card.addView(text);

        if (retry) {
            TextView again = new TextView(this);
            again.setText("إعادة المحاولة");
            again.setTextColor(Color.WHITE);
            again.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            again.setTypeface(null, Typeface.BOLD);
            again.setGravity(Gravity.CENTER);
            again.setBackground(Palette.gradient(Palette.BLUE, Palette.BLUE_DEEP,
                    GradientDrawable.Orientation.LEFT_RIGHT, dp(12)));
            again.setPadding(dp(24), dp(11), dp(24), dp(11));
            again.setClickable(true);
            again.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    load();
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = dp(14);
            card.addView(again, params);

            TextView settings = new TextView(this);
            settings.setText("بيانات الاتصال");
            settings.setTextColor(Palette.BLUE);
            settings.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            settings.setTypeface(null, Typeface.BOLD);
            settings.setGravity(Gravity.CENTER);
            settings.setPadding(dp(20), dp(12), dp(20), dp(4));
            settings.setClickable(true);
            settings.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    openConnection();
                }
            });
            card.addView(settings);
        }

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = dp(10);
        card.setLayoutParams(cardParams);
        return card;
    }

    private void openConnection() {
        startActivityForResult(new Intent(this, ConnectionActivity.class), REQ_CONNECTION);
    }

    /** "العميل • الفرع" of the active connection, or the generic subtitle. */
    private String connectionNote() {
        String label = DbConfig.label(this);
        return label.length() == 0 ? "كل سنة مالية تُقرأ من مخططها المستقل" : label;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_CONNECTION) {
            DbConfig.init(this);
            lastUsed = DbConfig.active();
            hasChosen = DbConfig.hasChosen(this);
            if (headerNote != null) {
                headerNote.setText(connectionNote());
            }
            load();
        }
    }

    private void openSelected() {
        if (selected == null) {
            return;
        }
        DbConfig.setActive(this, selected);
        if (changeMode) {
            setResult(RESULT_OK);
            finish();
            return;
        }
        startActivity(new Intent(this, HomeActivity.class));
        finish();
    }
}
