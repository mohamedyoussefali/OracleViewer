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
 * Renders the "وارد وصادر نثريات" inquiry as an A4 PDF.
 *
 * The report is laid out to sit on one page: brand header, the filters, the
 * three totals (إجمالي وارد النثريات، إجمالي صادر النثريات، صافي النثريات), then
 * one line per movement and the report total. When a period has many rows the
 * row height shrinks a little to keep the whole report on one page; only a
 * period too long for that continues on a second page with a short header.
 *
 * The same document feeds the printer ({@link Adapter}) and the share action,
 * which saves it to the cache folder and sends it through {@link StatementFiles}.
 */
final class SundryPdf {

    private static final int PAGE_W = 595;
    private static final int PAGE_H = 842;

    private static final float MARGIN = 28f;
    private static final float CONTENT_W = PAGE_W - MARGIN * 2f;

    private static final float HEADER_H = 74f;
    private static final float TILE_TOP = 126f;
    private static final float TILE_H = 40f;
    private static final float TILE_GAP = 6f;
    private static final float TILE_W = (CONTENT_W - TILE_GAP * 2f) / 3f;
    private static final float TABLE_TOP_FIRST = TILE_TOP + TILE_H + 12f;
    private static final float TABLE_HEAD_H = 22f;
    private static final float BODY_BOTTOM = 790f;

    private static final float CONT_BAND_H = 52f;
    private static final float CONT_TABLE_TOP = 62f;

    private static final float ROW_H = 17f;
    private static final float MIN_ROW_H = 10f;
    private static final float GRAND_H = 26f;

    private static final int WHITE = 0xFFFFFFFF;

    private static final String[] COLS = {"م", "التاريخ", "الكود", "النوع", "ملاحظات",
            "الموظف", "وارد", "صادر"};
    private static final float[] COL_W = {22f, 48f, 26f, 78f, 150f, 60f, 77f, 78f};

    private SundryPdf() {
    }

    /** How the rows are split over the pages, and the row height they use. */
    private static final class Plan {
        final List<int[]> pages = new ArrayList<int[]>();
        float rowH = ROW_H;
    }

    private static Plan plan(CashierBox.Report report) {
        Plan plan = new Plan();
        int n = report.rows.size();
        if (n == 0) {
            plan.pages.add(new int[]{0, 0});
            return plan;
        }
        float firstBody = BODY_BOTTOM - (TABLE_TOP_FIRST + TABLE_HEAD_H);
        float contBody = BODY_BOTTOM - (CONT_TABLE_TOP + TABLE_HEAD_H);

        // Fits on one page with the normal row height?
        if (n * ROW_H + GRAND_H <= firstBody) {
            plan.pages.add(new int[]{0, n});
            return plan;
        }
        // Fits on one page when the rows are made a little shorter?
        float fit = (float) Math.floor((firstBody - GRAND_H) / n);
        if (fit >= MIN_ROW_H) {
            plan.rowH = Math.min(ROW_H, fit);
            plan.pages.add(new int[]{0, n});
            return plan;
        }
        // Very long period: fill the first page, then continue on further pages.
        plan.rowH = ROW_H;
        int firstCap = (int) Math.floor(firstBody / ROW_H);
        int start = 0;
        plan.pages.add(new int[]{0, Math.min(n, firstCap)});
        start = Math.min(n, firstCap);
        int contFull = (int) Math.floor(contBody / ROW_H);
        int contWithGrand = (int) Math.floor((contBody - GRAND_H) / ROW_H);
        while (start < n) {
            int remaining = n - start;
            int take;
            if (remaining <= contWithGrand) {
                take = remaining;
            } else if (remaining <= contFull) {
                take = Math.max(1, remaining - 1);
            } else {
                take = contFull;
            }
            plan.pages.add(new int[]{start, start + take});
            start += take;
        }
        return plan;
    }

    static int pageCount(CashierBox.Report report) {
        return plan(report).pages.size();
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
        Plan plan = plan(report);
        List<int[]> sheets = plan.pages;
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
                drawRow(canvas, report.rows.get(i), i + 1, y, plan.rowH,
                        (i - range[0]) % 2 == 1, ink);
                y += plan.rowH;
            }
            boolean last = page == total - 1;
            if (last && !report.rows.isEmpty()) {
                drawGrand(canvas, report, y, ink);
                y += GRAND_H;
            }
            if (report.rows.isEmpty() && page == 0) {
                ink.set(10, false, Palette.MUTED);
                right(canvas, "لا توجد حركة نثريات في هذه الفترة.",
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
        right(canvas, "تقرير وارد وصادر النثريات", PAGE_W - MARGIN, 34, ink.text);
        ink.set(8.5f, false, Palette.WHITE_70);
        right(canvas, "وارد وصادر النثريات  •  السنة المالية " + year,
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
        tile(canvas, x, TILE_TOP, "إجمالي وارد النثريات", Item.amount(report.incoming),
                Palette.GREEN, false, ink);
        x -= TILE_W + TILE_GAP;
        tile(canvas, x, TILE_TOP, "إجمالي صادر النثريات", Item.amount(report.spent),
                Palette.RED, false, ink);
        x -= TILE_W + TILE_GAP;
        tile(canvas, x, TILE_TOP, "صافي النثريات", Item.amount(report.netBox),
                report.netBox < 0 ? Palette.RED : Palette.GREEN, true, ink);
    }

    private static void drawContinuation(Canvas canvas, CashierBox.Report report,
                                         String year, Ink ink) {
        ink.fill.setColor(Palette.BLUE);
        canvas.drawRect(0, 0, PAGE_W, CONT_BAND_H, ink.fill);
        ink.fill.setColor(Palette.MAGENTA);
        canvas.drawRect(0, CONT_BAND_H, PAGE_W, CONT_BAND_H + 2.5f, ink.fill);

        ink.set(12, true, WHITE);
        right(canvas, "تقرير وارد وصادر النثريات", PAGE_W - MARGIN, 26, ink.text);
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
        right(canvas, fit(ink.text, caption, TILE_W - 16f), rightEdge - 8, top + 15, ink.text);
        ink.set(11, true, valueColor);
        right(canvas, fit(ink.text, value + " ج.م", TILE_W - 16f), rightEdge - 8, top + 32,
                ink.text);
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

    private static void drawRow(Canvas canvas, CashierBox.Row row, int serial, float top,
                                float rowH, boolean alternate, Ink ink) {
        if (alternate) {
            ink.fill.setColor(Palette.FIELD);
            canvas.drawRect(MARGIN, top, PAGE_W - MARGIN, top + rowH, ink.fill);
        }
        float size = Math.max(5.2f, 7.5f * rowH / ROW_H);
        float baseline = top + rowH * 0.5f + size * 0.36f;

        ink.set(size, false, Palette.MUTED);
        right(canvas, String.valueOf(serial), columnRight(0), baseline, ink.text);
        right(canvas, dayOf(row.date), columnRight(1), baseline, ink.text);
        right(canvas, String.valueOf(row.documentNo), columnRight(2), baseline, ink.text);

        boolean isIn = row.kind == CashierBox.OTHER_IN;
        ink.set(size, true, isIn ? Palette.GREEN : Palette.RED);
        right(canvas, fit(ink.text, row.typeName, COL_W[3] - 6f), columnRight(3), baseline,
                ink.text);

        ink.set(size, false, Palette.MUTED);
        right(canvas, fit(ink.text, row.notes.length() > 0 ? row.notes : "—",
                COL_W[4] - 6f), columnRight(4), baseline, ink.text);
        right(canvas, fit(ink.text, row.employeeLabel(), COL_W[5] - 6f),
                columnRight(5), baseline, ink.text);

        ink.set(size, true, row.incoming > 0.005 ? Palette.GREEN : Palette.MUTED);
        right(canvas, money(row.incoming), columnRight(6), baseline, ink.text);
        ink.set(size, true, row.spent > 0.005 ? Palette.RED : Palette.MUTED);
        right(canvas, money(row.spent), columnRight(7), baseline, ink.text);
    }

    private static void drawGrand(Canvas canvas, CashierBox.Report report, float top, Ink ink) {
        ink.fill.setColor(Palette.BLUE);
        canvas.drawRoundRect(new RectF(MARGIN, top + 2, PAGE_W - MARGIN, top + GRAND_H - 1),
                6, 6, ink.fill);

        float baseline = top + GRAND_H * 0.5f + 3.4f;
        ink.set(9.5f, true, WHITE);
        right(canvas, "إجمالي التقرير", PAGE_W - MARGIN - 8, baseline, ink.text);
        ink.set(8.5f, true, WHITE);
        right(canvas, money(report.incoming), columnRight(6), baseline, ink.text);
        right(canvas, money(report.spent), columnRight(7), baseline, ink.text);

        // The net figure sits in the free space of the label columns, clear of
        // the two amount columns on the left.
        ink.set(9, true, WHITE);
        left(canvas, "صافي النثريات " + Item.amount(report.netBox) + " ج.م",
                MARGIN + COL_W[6] + COL_W[7] + 8, baseline, ink.text);
    }

    private static void drawFooter(Canvas canvas, int page, int total, String year, Ink ink) {
        ink.fill.setColor(Palette.LINE);
        canvas.drawRect(MARGIN, 800, PAGE_W - MARGIN, 800.7f, ink.fill);
        ink.set(8, false, Palette.MUTED);
        right(canvas, "تطبيق رسالة تك  •  وارد وصادر النثريات  •  " + year,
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
        return "sundry-" + year + "-" + time + ".pdf";
    }

    static String jobName(String year) {
        return "وارد وصادر النثريات - " + year;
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
