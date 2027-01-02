package com.micropos.qviewer;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

/**
 * "بيانات الحركة": the read-only screen a movement notification opens. Shows
 * the movement header (type, document number, date, box, employee, party,
 * amount, cash / visa, status, notes) and the item lines stored in
 * TRANSACTION_DETAILS.
 *
 * The movement is identified by owner schema + TRANS_TYPE + TRANS_NO +
 * TRANS_WSID, passed by the notification.
 */
public class MovementDetailsActivity extends Activity {

    private TextView status;
    private TextView statusDetail;
    private View statusDot;
    private TextView retry;
    private LinearLayout content;
    private TextView subtitle;

    private String owner;
    private int type;
    private int documentNo;
    private int wsid;
    private String event;
    private String cachedName;
    private long cachedDate;
    private double cachedAmount;
    private String cachedNotes;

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
        owner = getIntent().getStringExtra(MovementAlert.EXTRA_OWNER);
        if (owner == null || owner.trim().length() == 0) {
            owner = DbConfig.active();
        }
        type = getIntent().getIntExtra(MovementAlert.EXTRA_TYPE, -1);
        documentNo = getIntent().getIntExtra(MovementAlert.EXTRA_DOC, 0);
        wsid = getIntent().getIntExtra(MovementAlert.EXTRA_WSID, 1);
        event = getIntent().getStringExtra(MovementAlert.EXTRA_EVENT);
        cachedName = getIntent().getStringExtra(MovementAlert.EXTRA_NAME);
        if (cachedName == null) cachedName = "";
        cachedDate = getIntent().getLongExtra(MovementAlert.EXTRA_DATE, 0L);
        cachedAmount = getIntent().getDoubleExtra(MovementAlert.EXTRA_AMOUNT, 0.0);
        cachedNotes = getIntent().getStringExtra(MovementAlert.EXTRA_NOTES);
        if (cachedNotes == null) cachedNotes = "";
        int notifId = getIntent().getIntExtra(MovementAlert.EXTRA_NOTIF_ID, 0);
        if (notifId > 0) {
            // Opened from the notification: this alert is done and must not come back.
            MovementAlert.markOpened(this, notifId);
        }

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

        root.addView(buildStatus());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        content.setPadding(dp(12), dp(10), dp(12), dp(18));
        scroll.addView(content, new ScrollView.LayoutParams(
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
        title.setText("بيانات الحركة");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        titles.addView(title);

        subtitle = new TextView(this);
        subtitle.setText("مستند رقم " + documentNo + "  •  السنة المالية "
                + DbConfig.owner(owner));
        subtitle.setMaxLines(1);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        subtitle.setTextColor(Palette.WHITE_70);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        subtitle.setPadding(0, dp(3), 0, 0);
        titles.addView(subtitle);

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

    private View buildStatus() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(8), dp(16), dp(2));

        statusDot = new View(this);
        statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));
        row.addView(statusDot, new LinearLayout.LayoutParams(dp(6), dp(6)));

        LinearLayout lines = new LinearLayout(this);
        lines.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams linesParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        linesParams.setMarginStart(dp(6));
        row.addView(lines, linesParams);

        status = new TextView(this);
        status.setText("جارٍ تحميل بيانات الحركة …");
        status.setTextColor(Palette.MUTED);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        status.setMaxLines(2);
        status.setEllipsize(TextUtils.TruncateAt.END);
        lines.addView(status);

        statusDetail = new TextView(this);
        statusDetail.setTextColor(Palette.RED);
        statusDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        statusDetail.setMaxLines(3);
        statusDetail.setEllipsize(TextUtils.TruncateAt.END);
        statusDetail.setVisibility(View.GONE);
        lines.addView(statusDetail);

        retry = new TextView(this);
        retry.setText("إعادة المحاولة");
        retry.setTextColor(Color.WHITE);
        retry.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        retry.setTypeface(null, Typeface.BOLD);
        retry.setGravity(Gravity.CENTER);
        retry.setBackground(Palette.solid(Palette.RED, dp(10)));
        retry.setPadding(dp(10), 0, dp(10), 0);
        retry.setClickable(true);
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                load();
            }
        });
        LinearLayout.LayoutParams retryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        retryParams.setMarginStart(dp(8));
        row.addView(retry, retryParams);

        return row;
    }

    private void load() {
        content.removeAllViews();
        retry.setVisibility(View.GONE);
        status.setText("جارٍ تحميل بيانات الحركة …");
        status.setTextColor(Palette.MUTED);
        statusDetail.setVisibility(View.GONE);
        statusDot.setBackground(Palette.solid(Palette.BLUE, dp(3)));

        final String wantedOwner = owner;
        final int wantedType = type;
        final int wantedDoc = documentNo;
        final int wantedWsid = wsid;
        new Thread(new Runnable() {
            public void run() {
                MovementDetails.Movement loaded = null;
                Throwable failure = null;
                try {
                    loaded = MovementDetails.load(wantedOwner, wantedType,
                            wantedDoc, wantedWsid);
                } catch (Throwable error) {
                    failure = error;
                }
                final MovementDetails.Movement movement = loaded;
                final Throwable error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (error != null) {
                            status.setText("تعذر تحميل بيانات الحركة");
                            status.setTextColor(Palette.TEXT);
                            statusDetail.setText(OracleSource.describeError(error));
                            statusDetail.setVisibility(View.VISIBLE);
                            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
                            retry.setVisibility(View.VISIBLE);
                            return;
                        }
                        if (movement == null) {
                            if (MovementAlert.EVENT_DELETE.equals(event)) {
                                showDeleted();
                                return;
                            }
                            status.setText("الحركة غير موجودة");
                            status.setTextColor(Palette.TEXT);
                            statusDetail.setText("ربما حُذفت الحركة من الكاشير بعد وصول التنبيه.");
                            statusDetail.setVisibility(View.VISIBLE);
                            statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));
                            return;
                        }
                        show(movement);
                    }
                });
            }
        }).start();
    }

    private void show(MovementDetails.Movement m) {
        status.setText("نوع الحركة: " + m.typeName + "  •  مستند رقم " + m.documentNo
                + (MovementAlert.EVENT_EDIT.equals(event) ? "  •  معدّلة" : ""));
        status.setTextColor(Palette.MUTED);
        statusDetail.setVisibility(View.GONE);
        status.setVisibility(View.VISIBLE);
        statusDot.setBackground(Palette.solid(Palette.GREEN, dp(3)));

        content.removeAllViews();

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Palette.bordered(Palette.CARD, dp(18), Palette.LINE, dp(1)));
        card.setElevation(dp(2));
        card.setPadding(dp(14), dp(14), dp(14), dp(14));

        TextView caption = new TextView(this);
        caption.setText("بيانات الحركة");
        caption.setTextColor(Palette.MUTED);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        caption.setTypeface(null, Typeface.BOLD);
        caption.setPadding(0, 0, 0, dp(10));
        card.addView(caption);

        card.addView(fieldRow("نوع الحركة", m.typeName));
        card.addView(fieldRow("رقم المستند", String.valueOf(m.documentNo)));
        card.addView(fieldRow("التاريخ", m.date == null ? "—" : dateFormat.format(m.date)));
        card.addView(fieldRow("الخزنة", "خزنة " + m.wsid));
        card.addView(fieldRow("الموظف", m.employee.length() > 0 ? m.employee : "—"));
        card.addView(fieldRow("الطرف", m.party.length() > 0 ? m.party : "—"));
        card.addView(fieldRow("المبلغ", Item.amount(m.amount) + " ج.م"));
        if (m.cash > 0.005 || m.visa > 0.005) {
            card.addView(fieldRow("نقدي / فيزا",
                    Item.amount(m.cash) + " ج.م  /  " + Item.amount(m.visa) + " ج.م"));
        }
        card.addView(fieldRow("الحالة",
                m.posted ? "مرحّلة في الكاشير" : "غير مرحّلة"));
        card.addView(fieldRow("ملاحظات", m.notes.length() > 0 ? m.notes : "—"));

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        content.addView(card, cardParams);

        LinearLayout itemsCard = new LinearLayout(this);
        itemsCard.setOrientation(LinearLayout.VERTICAL);
        itemsCard.setBackground(Palette.bordered(Palette.CARD, dp(18), Palette.LINE, dp(1)));
        itemsCard.setElevation(dp(2));
        itemsCard.setPadding(dp(14), dp(14), dp(14), dp(14));

        TextView itemsCaption = new TextView(this);
        itemsCaption.setText("أصناف الحركة (" + m.lines.size() + ")");
        itemsCaption.setTextColor(Palette.MUTED);
        itemsCaption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        itemsCaption.setTypeface(null, Typeface.BOLD);
        itemsCaption.setPadding(0, 0, 0, dp(8));
        itemsCard.addView(itemsCaption);

        if (m.lines.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("لا توجد أصناف مسجلة على هذه الحركة");
            empty.setTextColor(Palette.MUTED);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            itemsCard.addView(empty);
        } else {
            List<MovementDetails.Line> lines = m.lines;
            for (int i = 0; i < lines.size(); i++) {
                MovementDetails.Line line = lines.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(0, dp(6), 0, dp(6));

                TextView name = new TextView(this);
                name.setText(line.label());
                name.setTextColor(Palette.TEXT);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                name.setTypeface(null, Typeface.BOLD);
                row.addView(name);

                StringBuilder detail = new StringBuilder();
                detail.append("الكمية: ").append(Item.quantity(line.qty));
                if (line.unitPrice > 0.005) {
                    detail.append("  •  السعر: ").append(Item.amount(line.unitPrice)).append(" ج.م");
                }
                if (line.total > 0.005) {
                    detail.append("  •  الإجمالي: ").append(Item.amount(line.total)).append(" ج.م");
                }
                TextView sub = new TextView(this);
                sub.setText(detail.toString());
                sub.setTextColor(Palette.MUTED);
                sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                sub.setPadding(0, dp(2), 0, 0);
                row.addView(sub);

                itemsCard.addView(row);

                if (i < lines.size() - 1) {
                    View divider = new View(this);
                    divider.setBackgroundColor(Palette.LINE);
                    itemsCard.addView(divider, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
                }
            }
        }

        LinearLayout.LayoutParams itemsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        itemsParams.topMargin = dp(12);
        content.addView(itemsCard, itemsParams);
    }

    /** A deleted movement: show the last values known before the delete. */
    private void showDeleted() {
        status.setText("الحركة محذوفة من قاعدة البيانات");
        status.setTextColor(Palette.TEXT);
        statusDetail.setText("هذه آخر بيانات معروفة عن الحركة قبل حذفها.");
        statusDetail.setVisibility(View.VISIBLE);
        status.setVisibility(View.VISIBLE);
        statusDot.setBackground(Palette.solid(Palette.RED, dp(3)));

        content.removeAllViews();

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Palette.bordered(Palette.CARD, dp(18), Palette.LINE, dp(1)));
        card.setElevation(dp(2));
        card.setPadding(dp(14), dp(14), dp(14), dp(14));

        TextView caption = new TextView(this);
        caption.setText("بيانات الحركة قبل الحذف");
        caption.setTextColor(Palette.MUTED);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        caption.setTypeface(null, Typeface.BOLD);
        caption.setPadding(0, 0, 0, dp(10));
        card.addView(caption);

        card.addView(fieldRow("نوع الحركة", cachedName.length() > 0 ? cachedName : "—"));
        card.addView(fieldRow("رقم المستند", String.valueOf(documentNo)));
        card.addView(fieldRow("الخزنة", "خزنة " + wsid));
        card.addView(fieldRow("التاريخ",
                cachedDate > 0L ? dateFormat.format(new java.util.Date(cachedDate)) : "—"));
        card.addView(fieldRow("المبلغ", Item.amount(cachedAmount) + " ج.م"));
        card.addView(fieldRow("ملاحظات", cachedNotes.length() > 0 ? cachedNotes : "—"));

        content.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** Label on the right, value filling the rest of the line. */
    private LinearLayout fieldRow(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.bottomMargin = dp(8);
        row.setLayoutParams(rowParams);

        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setTextColor(Palette.MUTED);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        caption.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.34f);
        captionParams.setMarginEnd(dp(8));
        row.addView(caption, captionParams);

        TextView text = new TextView(this);
        text.setText(value);
        text.setTextColor(Palette.TEXT);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        text.setTypeface(null, Typeface.BOLD);
        text.setBackground(Palette.solid(Palette.FIELD, dp(10)));
        text.setPadding(dp(10), dp(7), dp(10), dp(7));
        row.addView(text, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.66f));
        return row;
    }
}
