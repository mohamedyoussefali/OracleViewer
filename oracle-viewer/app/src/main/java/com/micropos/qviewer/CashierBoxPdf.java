package com.micropos.qviewer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Renders the "صندوق الكاشير" inquiry as a real A4 PDF, laid out like the
 * POS's own CashierBox report: brand header, the filters, the seven totals,
 * then one line per movement grouped by day with a subtotal after each day and
 * the report total at the end.
 *
 * The same document feeds the printer ({@link Adapter}) and the share action,
 * which saves it to the cache folder and sends it through {@link StatementFiles}.
 */
final class CashierBoxPdf {

    private static final int PAGE_W = 595;
    private static final int PAGE_H = 842;

    private static final float MARGIN = 28f;
    private static final float CONTENT_W = PAGE_W - MARGIN * 2f;

    private static final float HEADER_H = 74f;
    private static final float TILE_TOP = 126f;
    private static final float TILE_H = 38f;
    private static final float TILE_GAP = 6f;
    private static final float TILE_W = (CONTENT_W - TILE_GAP * 2f) / 3f;
    private static final float NET_BAR_TOP = TILE_TOP + 2f * (TILE_H + TILE_GAP);
    private static final float NET_BAR_H = 30f;
    private static final float TABLE_TOP_FIRST = NET_BAR_TOP + NET_BAR_H + 12f;
    private static final float TABLE_HEAD_H = 22f;
    private static final float BODY_BOTTOM = 790f;

    private static final float CONT_BAND_H = 52f;
    private static final float CONT_TABLE_TOP = 70f;

    private static final float ROW_H = 17f;
    private static final float DAY_H = 20f;
    private static final float DAY_TOTAL_H = 20f;
    private static final float GRAND_H = 26f;

    private static final int WHITE = 0xFFFFFFFF;

    private static final String[] COLS = {"التاريخ", "الكود", "النوع", "ملاحظات", "الموظف",
            "نقدي", "فيزا", "منصرف", "وارد", "خصم"};
    private static final float[] COL_W = {48f, 26f, 78f, 85f, 50f, 54f, 50f, 52f, 46f, 50f};

    private static final int ITEM_DAY = 0;
    private static final int ITEM_ROW = 1;
    private static final int ITEM_DAY_TOTAL = 2;
    private static final int ITEM_GRAND = 3;

    private CashierBoxPdf() {
    }

    private static final class SheetItem {
        final int kind;
        final CashierBox.Day day;
        final CashierBox.Row row;
        final float height;

        SheetItem(int kind, CashierBox.Day day, CashierBox.Row row, float height) {
            this.kind = kind;
            this.day = day;
            this.row = row;
            this.height = height;
        }
    }

    private static List<SheetItem> buildItems(CashierBox.Report report) {
        List<SheetItem> items = new ArrayList<SheetItem>();
        for (CashierBox.Day day : report.days) {
            items.add(new SheetItem(ITEM_DAY, day, null, DAY_H));
            for (CashierBox.Row row : day.rows) {
                items.add(new SheetItem(ITEM_ROW, day, row, ROW_H));
            }
            items.add(new SheetItem(ITEM_DAY_TOTAL, day, null, DAY_TOTAL_H));
        }
        if (!items.isEmpty()) {
            items.add(new SheetItem(ITEM_GRAND, null, null, GRAND_H));
        }
        return items;
    }

    /** Splits the items into pages: [startIndex, endIndex) per page. */
    private static List<int[]> paginate(List<SheetItem> items) {
        List<int[]> pages = new ArrayList<int[]>();
        int index = 0;
        do {
            boolean first = pages.isEmpty();
            float y = first ? TABLE_TOP_FIRST + TABLE_HEAD_H : CONT_TABLE_TOP + TABLE_HEAD_H;
            int start = index;
            while (index < items.size() && y + items.get(index).height <= BODY_BOTTOM) {
                y += items.get(index).height;
                index++;
            }
            if (index == start && index < items.size()) {
                index++;
            }
            pages.add(new int[]{start, index});
        } while (index < items.size());
        return pages;
    }

    static int pageCount(CashierBox.Report report) {
        return paginate(buildItems(report)).size();
    }

    /** Turns the printer's page ranges into a simple "draw this page" table. */
    static boolean[] mask(PageRange[] ranges, int count) {
        boolean[] flags = new boolean[count];
        if (ranges == null || ranges.length == 0) {
            for (int i = 0; i < count; i++) {
                flags[i] = true;
            }
        } else {
            for (PageRange range : ranges) {
                int from = Math.max(0, range.getStart());
                int to = Math.min(count - 1, range.getEnd());
                for (int page = from; page <= to; page++) {
                    flags[page] = true;
                }
            }
        }
        boolean any = false;
        for (boolean flag : flags) {
            if (flag) {
                any = true;
                break;
            }
        }
        if (!any && count > 0) {
            flags[0] = true;
        }
        return flags;
    }

    static PdfDocument render(Context context, CashierBox.Report report, String year,
                              boolean[] pages) {
        List<SheetItem> items = buildItems(report);
        List<int[]> sheets = paginate(items);
        int total = sheets.size();
        PdfDocument document = new PdfDocument();
        Ink ink = new Ink();

        for (int page = 0; page < total; page++) {
            if (pages != null && (page >= pages.length || !pages[page])) {
                continue;
            }
            PdfDocument.PageInfo info =
                    new PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, page + 1).create();
            PdfDocument.Page sheet = document.startPage(info);
            Canvas canvas = sheet.getCanvas();

            float y;
            if (page == 0) {
                drawCover(canvas, report, year, ink);
                y = TABLE_TOP_FIRST;
            } else {
                drawContinuation(canvas, report, year, ink);
                y = CONT_TABLE_TOP;
            }
            drawTableHead(canvas, y, ink);
            y += TABLE_HEAD_H;

            int[] range = sheets.get(page);
            for (int i = range[0]; i < range[1]; i++) {
                SheetItem item = items.get(i);
                if (item.kind == ITEM_DAY) {
                    drawDay(canvas, item.day, y, ink);
                } else if (item.kind == ITEM_ROW) {
                    drawRow(canvas, item.row, y, ink, (i - range[0]) % 2 == 1);
                } else if (item.kind == ITEM_DAY_TOTAL) {
                    drawDayTotal(canvas, item.day, y, ink);
                } else {
                    drawGrand(canvas, report, y, ink);
                }
                y += item.height;
            }
            if (items.isEmpty() && page == 0) {
                ink.set(10, false, Palette.MUTED);
                right(canvas, "لا توجد حركة نقدية في هذه الفترة.",
                        PAGE_W - MARGIN, y + 22, ink.text);
            }

            drawFooter(canvas, page + 1, total, year, ink);
            document.finishPage(sheet);
        }
        return document;
    }

    private static void drawCover(Canvas canvas, CashierBox.Report report,
                                  String year, Ink ink) {
        ink.fill.setShader(new LinearGradient(0, 0, PAGE_W, 0,
                Palette.BLUE, Palette.BLUE_DEEP, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, PAGE_W, HEADER_H, ink.fill);
        ink.fill.setShader(null);

        ink.fill.setColor(Palette.MAGENTA);
        canvas.drawRect(0, HEADER_H, PAGE_W, HEADER_H + 3f, ink.fill);

        ink.set(18, true, WHITE);
        right(canvas, "تقرير صندوق الكاشير", PAGE_W - MARGIN, 34, ink.text);
        ink.set(8.5f, false, Palette.WHITE_70);
        right(canvas, "حركة النقدية بالكاشير  •  السنة المالية " + year,
                PAGE_W - MARGIN, 51, ink.text);

        ink.set(11, true, WHITE);
        left(canvas, "رسالة تك", MARGIN, 32, ink.text);
        ink.set(7.5f, false, Palette.WHITE_70);
        left(canvas, "تاريخ الطباعة " + stamp(), MARGIN, 47, ink.text);

        ink.set(9.5f, true, Palette.TEXT);
        right(canvas, "من تاريخ " + report.fromDateLabel + "  إلى تاريخ " + report.toDateLabel,
                PAGE_W - MARGIN, 94, ink.text);
        ink.set(8.5f, false, Palette.MUTED);
        right(canvas, report.boxLabel + "  •  " + report.employeeLabel,
                PAGE_W - MARGIN, 109, ink.text);
        left(canvas, "عدد الحركات: " + report.count, MARGIN, 94, ink.text);

        float x = PAGE_W - MARGIN;
        tile(canvas, x, TILE_TOP, "إجمالي المبيعات", Item.amount(report.sales),
                Palette.BLUE_INK, true, ink);
        x -= TILE_W + TILE_GAP;
        tile(canvas, x, TILE_TOP, "إجمالي النقدي", Item.amount(report.cash),
                Palette.GREEN, false, ink);
        x -= TILE_W + TILE_GAP;
        tile(canvas, x, TILE_TOP, "إجمالي نقدي فيزا", Item.amount(report.visa),
                Palette.BLUE, false, ink);

        float top2 = TILE_TOP + TILE_H + TILE_GAP;
        x = PAGE_W - MARGIN;
        tile(canvas, x, top2, "إجمالي المنصرف", Item.amount(report.spent),
                Palette.RED, false, ink);
        x -= TILE_W + TILE_GAP;
        tile(canvas, x, top2, "إجمالي الخصم", Item.amount(report.discount),
                Palette.MAGENTA_DEEP, false, ink);
        x -= TILE_W + TILE_GAP;
        tile(canvas, x, top2, "إجمالي الوارد", Item.amount(report.incoming),
                Palette.GREEN, false, ink);

        ink.fill.setColor(report.netBox < 0 ? Palette.RED_TINT : Palette.BLUE_TINT);
        canvas.drawRoundRect(new RectF(MARGIN, NET_BAR_TOP, PAGE_W - MARGIN,
                NET_BAR_TOP + NET_BAR_H), 8, 8, ink.fill);
        ink.set(11, true, Palette.BLUE_INK);
        right(canvas, "إجمالي صافي الصندوق", PAGE_W - MARGIN - 12, NET_BAR_TOP + 19.5f, ink.text);
        ink.set(14, true, report.netBox < 0 ? Palette.RED : Palette.GREEN);
        left(canvas, Item.amount(report.netBox) + " ج.م", MARGIN + 12, NET_BAR_TOP + 20.5f,
                ink.text);
    }

    private static void drawContinuation(Canvas canvas, CashierBox.Report report,
                                         String year, Ink ink) {
        ink.fill.setColor(Palette.BLUE);
        canvas.drawRect(0, 0, PAGE_W, CONT_BAND_H, ink.fill);
        ink.fill.setColor(Palette.MAGENTA);
        canvas.drawRect(0, CONT_BAND_H, PAGE_W, CONT_BAND_H + 2.5f, ink.fill);

        ink.set(12, true, WHITE);
        right(canvas, "تقرير صندوق الكاشير", PAGE_W - MARGIN, 26, ink.text);
        ink.set(8, false, Palette.WHITE_70);
        right(canvas, "من " + report.fromDateLabel + " إلى " + report.toDateLabel
                        + "  •  " + report.boxLabel + "  •  " + report.employeeLabel
                        + "  •  " + year,
                PAGE_W - MARGIN, 41, ink.text);
    }

    private static void tile(Canvas canvas, float rightEdge, float top, String caption,
                             String value, int valueColor, boolean accent, Ink ink) {
        float left = rightEdge - TILE_W;
        ink.fill.setColor(accent ? Palette.BLUE_TINT : Palette.FIELD);
        canvas.drawRoundRect(new RectF(left, top, rightEdge, top + TILE_H), 8, 8, ink.fill);

        ink.set(8, false, accent ? Palette.BLUE_INK : Palette.MUTED);
        right(canvas, fit(ink.text, caption, TILE_W - 16f), rightEdge - 8, top + 14, ink.text);
        ink.set(10.5f, true, valueColor);
        right(canvas, fit(ink.text, value, TILE_W - 16f), rightEdge - 8, top + 30, ink.text);
    }

    private static void drawTableHead(Canvas canvas, float top, Ink ink) {
        ink.fill.setColor(Palette.BLUE_TINT);
        canvas.drawRoundRect(new RectF(MARGIN, top, PAGE_W - MARGIN, top + TABLE_HEAD_H),
                6, 6, ink.fill);

        float colRight = PAGE_W - MARGIN;
        ink.set(8, true, Palette.BLUE_INK);
        for (int i = 0; i < COLS.length; i++) {
            right(canvas, COLS[i], colRight - 3, top + 15, ink.text);
            colRight -= COL_W[i];
        }
    }

    private static void drawDay(Canvas canvas, CashierBox.Day day, float top, Ink ink) {
        ink.fill.setColor(Palette.BLUE_TINT);
        canvas.drawRoundRect(new RectF(MARGIN, top + 2, PAGE_W - MARGIN, top + DAY_H - 1),
                5, 5, ink.fill);
        ink.set(8.5f, true, Palette.BLUE_INK);
        right(canvas, "يوم " + dayOf(day.date) + "   •   " + day.rows.size() + " حركة",
                PAGE_W - MARGIN - 6, top + 14, ink.text);
        ink.set(8, false, Palette.MUTED);
        left(canvas, "آجل " + Item.amount(day.credit), MARGIN + 6, top + 14, ink.text);
    }

    private static void drawRow(Canvas canvas, CashierBox.Row row, float top,
                                Ink ink, boolean alternate) {
        if (alternate) {
            ink.fill.setColor(Palette.FIELD);
            canvas.drawRect(MARGIN, top, PAGE_W - MARGIN, top + ROW_H, ink.fill);
        }
        float baseline = top + ROW_H * 0.5f + 2.8f;

        ink.set(7.5f, false, Palette.MUTED);
        right(canvas, dayOf(row.date), columnRight(0), baseline, ink.text);

        ink.set(7.5f, false, Palette.MUTED);
        right(canvas, String.valueOf(row.documentNo), columnRight(1), baseline, ink.text);

        ink.set(7.5f, true, Palette.TEXT);
        right(canvas, fit(ink.text, row.typeName, COL_W[2] - 6f), columnRight(2), baseline, ink.text);

        ink.set(7.2f, false, Palette.MUTED);
        right(canvas, fit(ink.text, row.notes.length() > 0 ? row.notes : "—",
                COL_W[3] - 6f), columnRight(3), baseline, ink.text);

        ink.set(7.5f, false, Palette.MUTED);
        right(canvas, fit(ink.text, row.employeeLabel(), COL_W[4] - 6f),
                columnRight(4), baseline, ink.text);

        ink.set(7.5f, false, signedColor(row.cash, Palette.GREEN));
        right(canvas, money(row.cash), columnRight(5), baseline, ink.text);

        ink.set(7.5f, false, signedColor(row.visa, Palette.BLUE));
        right(canvas, money(row.visa), columnRight(6), baseline, ink.text);

        ink.set(7.5f, false, row.spent > 0.005 ? Palette.RED : Palette.MUTED);
        right(canvas, money(row.spent), columnRight(7), baseline, ink.text);

        ink.set(7.5f, false, row.incoming > 0.005 ? Palette.GREEN : Palette.MUTED);
        right(canvas, money(row.incoming), columnRight(8), baseline, ink.text);

        ink.set(7.5f, false, row.discount > 0.005 ? Palette.MAGENTA_DEEP : Palette.MUTED);
        right(canvas, money(row.discount), columnRight(9), baseline, ink.text);
    }

    private static void drawDayTotal(Canvas canvas, CashierBox.Day day, float top, Ink ink) {
        ink.fill.setColor(Palette.FIELD);
        canvas.drawRect(MARGIN, top, PAGE_W - MARGIN, top + DAY_TOTAL_H, ink.fill);
        ink.fill.setColor(Palette.LINE);
        canvas.drawRect(MARGIN, top, PAGE_W - MARGIN, top + 0.7f, ink.fill);
        canvas.drawRect(MARGIN, top + DAY_TOTAL_H - 0.7f, PAGE_W - MARGIN, top + DAY_TOTAL_H,
                ink.fill);

        float baseline = top + DAY_TOTAL_H * 0.5f + 3f;
        ink.set(8.5f, true, Palette.BLUE_INK);
        right(canvas, "إجمالي يوم " + dayOf(day.date), PAGE_W - MARGIN - 6, baseline, ink.text);

        ink.set(8.5f, true, Palette.TEXT);
        right(canvas, money(day.cash), columnRight(5), baseline, ink.text);
        right(canvas, money(day.visa), columnRight(6), baseline, ink.text);
        right(canvas, money(day.spent), columnRight(7), baseline, ink.text);
        right(canvas, money(day.incoming), columnRight(8), baseline, ink.text);
        right(canvas, money(day.discount), columnRight(9), baseline, ink.text);

        ink.set(8, true, Palette.GREEN);
        left(canvas, "صافي اليوم " + Item.amount(day.netBox()) + " ج.م", MARGIN + 6, baseline, ink.text);
    }

    private static void drawGrand(Canvas canvas, CashierBox.Report report, float top, Ink ink) {
        ink.fill.setColor(Palette.BLUE);
        canvas.drawRoundRect(new RectF(MARGIN, top + 2, PAGE_W - MARGIN, top + GRAND_H - 1),
                6, 6, ink.fill);

        float baseline = top + GRAND_H * 0.5f + 3.4f;
        ink.set(9.5f, true, WHITE);
        right(canvas, "إجمالي التقرير", PAGE_W - MARGIN - 8, baseline, ink.text);
        ink.set(8.5f, true, WHITE);
        right(canvas, money(report.cash), columnRight(5), baseline, ink.text);
        right(canvas, money(report.visa), columnRight(6), baseline, ink.text);
        right(canvas, money(report.spent), columnRight(7), baseline, ink.text);
        right(canvas, money(report.incoming), columnRight(8), baseline, ink.text);
        right(canvas, money(report.discount), columnRight(9), baseline, ink.text);

        // The net figure sits in the free space of the label columns, clear of
        // the amount columns on the left.
        ink.set(9, true, WHITE);
        float amountCols = COL_W[5] + COL_W[6] + COL_W[7] + COL_W[8] + COL_W[9];
        left(canvas, fit(ink.text, "صافي الصندوق " + Item.amount(report.netBox) + " ج.م",
                        CONTENT_W - amountCols - 100f),
                MARGIN + amountCols + 8, baseline, ink.text);
    }

    private static void drawFooter(Canvas canvas, int page, int total, String year, Ink ink) {
        ink.fill.setColor(Palette.LINE);
        canvas.drawRect(MARGIN, 800, PAGE_W - MARGIN, 800.7f, ink.fill);
        ink.set(8, false, Palette.MUTED);
        right(canvas, "تطبيق رسالة تك  •  صندوق الكاشير  •  " + year,
                PAGE_W - MARGIN, 812, ink.text);
        left(canvas, "صفحة " + page + " من " + total, MARGIN, 812, ink.text);
    }

    /** The right edge of a column's text, counting from the right of the page. */
    private static float columnRight(int index) {
        float right = PAGE_W - MARGIN;
        for (int i = 0; i < index; i++) {
            right -= COL_W[i];
        }
        return right - 3f;
    }

    private static int signedColor(double value, int positive) {
        if (value < -0.005) {
            return Palette.RED;
        }
        if (value > 0.005) {
            return positive;
        }
        return Palette.MUTED;
    }

    private static String money(double value) {
        if (Math.abs(value) < 0.005) {
            return "0.00";
        }
        return String.format(Locale.US, "%.2f", value);
    }

    private static String stamp() {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(new Date());
    }

    private static String dayOf(Date date) {
        return new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(date);
    }

    static String fileName(String year) {
        String time = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date());
        return "cashier-box-" + year + "-" + time + ".pdf";
    }

    static String jobName(String year) {
        return "صندوق الكاشير - " + year;
    }

    /** Writes the whole report into the cache folder for sharing. */
    static File save(Context context, CashierBox.Report report, String year)
            throws IOException {
        File dir = new File(context.getCacheDir(), "statements");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("تعذر تجهيز مجلد الملفات المؤقتة");
        }
        File[] old = dir.listFiles();
        if (old != null) {
            for (File file : old) {
                if (file.isFile()) {
                    file.delete();
                }
            }
        }

        File target = new File(dir, fileName(year));
        PdfDocument document = render(context, report, year, null);
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(target);
            document.writeTo(out);
            out.flush();
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (IOException ignored) {
                    // nothing useful to do while closing a cache file
                }
            }
            document.close();
        }
        return target;
    }

    private static void right(Canvas canvas, String value, float x, float y, Paint paint) {
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(value, x, y, paint);
    }

    private static void left(Canvas canvas, String value, float x, float y, Paint paint) {
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(value, x, y, paint);
    }

    /** Shortens a line with an ellipsis so it never overflows its column. */
    private static String fit(Paint paint, String value, float width) {
        if (value == null) {
            return "";
        }
        if (paint.measureText(value) <= width) {
            return value;
        }
        String ellipsis = "…";
        int end = value.length();
        while (end > 0 && paint.measureText(value.substring(0, end) + ellipsis) > width) {
            end--;
        }
        return value.substring(0, end) + ellipsis;
    }

    /** The two paints every drawing call shares, plus the two typefaces. */
    private static final class Ink {
        final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
        final Typeface boldFace = Typeface.create("sans-serif", Typeface.BOLD);

        Ink() {
            text.setTextAlign(Paint.Align.RIGHT);
        }

        void set(float size, boolean bold, int color) {
            text.setTextSize(size);
            text.setTypeface(bold ? boldFace : regular);
            text.setColor(color);
        }
    }

    /** Feeds the same PDF to the Android print framework. */
    static final class Adapter extends PrintDocumentAdapter {

        private final Context context;
        private final CashierBox.Report report;
        private final String year;
        private final int pages;

        Adapter(Context context, CashierBox.Report report, String year) {
            this.context = context;
            this.report = report;
            this.year = year;
            this.pages = pageCount(report);
        }

        @Override
        public void onLayout(PrintAttributes oldAttributes, PrintAttributes newAttributes,
                             CancellationSignal cancel, LayoutResultCallback callback,
                             Bundle extras) {
            if (cancel != null && cancel.isCanceled()) {
                callback.onLayoutCancelled();
                return;
            }
            PrintDocumentInfo info = new PrintDocumentInfo.Builder(fileName(year))
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(pages)
                    .build();
            callback.onLayoutFinished(info, true);
        }

        @Override
        public void onWrite(PageRange[] pageRanges, ParcelFileDescriptor destination,
                            CancellationSignal cancel, WriteResultCallback callback) {
            PdfDocument document = null;
            FileOutputStream out = null;
            try {
                document = render(context, report, year, mask(pageRanges, pages));
                out = new FileOutputStream(destination.getFileDescriptor());
                document.writeTo(out);
                out.flush();
                callback.onWriteFinished(pageRanges);
            } catch (Throwable error) {
                String message = error.getMessage();
                callback.onWriteFailed(message == null ? error.toString() : message);
            } finally {
                if (out != null) {
                    try {
                        out.close();
                    } catch (IOException ignored) {
                        // the printer owns the descriptor
                    }
                }
                if (document != null) {
                    document.close();
                }
                try {
                    destination.close();
                } catch (IOException ignored) {
                    // already closed by the stream above
                }
            }
        }
    }
}
