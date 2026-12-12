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
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Renders the cheque portfolio as a real A4 PDF: brand header, the three
 * totals, then one line per cheque with its direction, bank, due date, status
 * and amount.
 *
 * The same document feeds the printer ({@link Adapter}) and the share action,
 * which saves it to the cache folder and sends it through {@link StatementFiles}.
 */
final class ChequeReportPdf {

    private static final int PAGE_W = 595;
    private static final int PAGE_H = 842;

    private static final float MARGIN = 28f;
    private static final float CONTENT_W = PAGE_W - MARGIN * 2f;

    private static final float HEADER_H = 96f;
    private static final float TABLE_TOP_FIRST = 226f;
    private static final float TABLE_HEAD_H = 26f;
    private static final float ROW_H = 20f;
    private static final float BODY_BOTTOM = 790f;

    private static final float CONT_BAND_H = 62f;
    private static final float CONT_TABLE_TOP = 78f;

    private static final float TILE_H = 52f;
    private static final float TILE_GAP = 8f;

    private static final String[] COLS =
            {"الطرف", "النوع", "الشيك", "البنك", "الاستحقاق", "الحالة", "المبلغ"};
    private static final float[] COL_W = {146f, 40f, 52f, 106f, 62f, 56f, 77f};

    private static final int WHITE = 0xFFFFFFFF;

    private ChequeReportPdf() {
    }

    private static int rowsFirst() {
        return (int) ((BODY_BOTTOM - (TABLE_TOP_FIRST + TABLE_HEAD_H)) / ROW_H);
    }

    private static int rowsNext() {
        return (int) ((BODY_BOTTOM - (CONT_TABLE_TOP + TABLE_HEAD_H)) / ROW_H);
    }

    static int pageCount(Cheques.Portfolio portfolio) {
        int rows = portfolio.cheques.size();
        if (rows <= rowsFirst()) {
            return 1;
        }
        return 1 + (rows - rowsFirst() + rowsNext() - 1) / rowsNext();
    }

    private static int rowOffset(int page) {
        return page == 0 ? 0 : rowsFirst() + (page - 1) * rowsNext();
    }

    private static int rowCapacity(int page) {
        return page == 0 ? rowsFirst() : rowsNext();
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

    static PdfDocument render(Context context, Cheques.Portfolio portfolio,
                              String year, boolean[] pages) {
        List<Cheques.Cheque> rows = portfolio.cheques;
        int total = pageCount(portfolio);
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

            float tableTop;
            if (page == 0) {
                drawCover(canvas, portfolio, year, ink);
                tableTop = TABLE_TOP_FIRST;
            } else {
                drawContinuation(canvas, year, ink);
                tableTop = CONT_TABLE_TOP;
            }

            drawTableHead(canvas, tableTop, ink);
            float y = tableTop + TABLE_HEAD_H;
            int offset = rowOffset(page);
            int end = Math.min(rows.size(), offset + rowCapacity(page));
            for (int i = offset; i < end; i++) {
                drawRow(canvas, rows.get(i), y, ink, (i - offset) % 2 == 1);
                y += ROW_H;
            }
            if (rows.isEmpty() && page == 0) {
                ink.set(10, false, Palette.MUTED);
                right(canvas, "لا توجد شيكات مسجَّلة في هذه السنة المالية.",
                        PAGE_W - MARGIN, y + 20, ink.text);
            }

            drawFooter(canvas, page + 1, total, year, ink);
            document.finishPage(sheet);
        }
        return document;
    }

    private static void drawCover(Canvas canvas, Cheques.Portfolio portfolio,
                                  String year, Ink ink) {
        ink.fill.setShader(new LinearGradient(0, 0, PAGE_W, 0,
                Palette.BLUE, Palette.BLUE_DEEP, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, PAGE_W, HEADER_H, ink.fill);
        ink.fill.setShader(null);

        ink.fill.setColor(Palette.MAGENTA);
        canvas.drawRect(0, HEADER_H, PAGE_W, HEADER_H + 3f, ink.fill);

        ink.set(21, true, WHITE);
        right(canvas, "حافظة الشيكات", PAGE_W - MARGIN, 44, ink.text);
        ink.set(9, false, Palette.WHITE_70);
        right(canvas, "وارد وصادر  •  تطبيق رسالة تك", PAGE_W - MARGIN, 62, ink.text);

        ink.set(8.5f, false, Palette.WHITE_70);
        left(canvas, "السنة المالية", MARGIN, 40, ink.text);
        ink.set(13, true, WHITE);
        left(canvas, year, MARGIN, 58, ink.text);

        ink.set(8.5f, false, Palette.MUTED);
        left(canvas, "تاريخ الطباعة  " + stamp(), MARGIN, 124, ink.text);
        right(canvas, "عدد الشيكات: " + portfolio.cheques.size(),
                PAGE_W - MARGIN, 124, ink.text);
        left(canvas, "جميع المبالغ بالجنيه المصري", MARGIN, 142, ink.text);
        right(canvas, "مرتَّبة حسب تاريخ الاستحقاق", PAGE_W - MARGIN, 142, ink.text);

        ink.fill.setColor(Palette.LINE);
        canvas.drawRect(MARGIN, 154, PAGE_W - MARGIN, 154.8f, ink.fill);

        float top = 166f;
        float tileW = (CONTENT_W - TILE_GAP * 2f) / 3f;
        float x = PAGE_W - MARGIN;

        tile(canvas, x, top, tileW, "إجمالي الوارد",
                Item.amount(portfolio.incoming) + "  (" + portfolio.countIncoming() + ")",
                Palette.GREEN, true, ink);
        x -= tileW + TILE_GAP;
        tile(canvas, x, top, tileW, "إجمالي الصادر",
                Item.amount(portfolio.outgoing) + "  (" + portfolio.countOutgoing() + ")",
                Palette.RED, false, ink);
        x -= tileW + TILE_GAP;
        tile(canvas, x, top, tileW, "شيكات متأخرة",
                Item.amount(portfolio.late) + "  (" + portfolio.countLate() + ")",
                Palette.MAGENTA_DEEP, false, ink);
    }

    private static void drawContinuation(Canvas canvas, String year, Ink ink) {
        ink.fill.setColor(Palette.BLUE);
        canvas.drawRect(0, 0, PAGE_W, CONT_BAND_H, ink.fill);
        ink.fill.setColor(Palette.MAGENTA);
        canvas.drawRect(0, CONT_BAND_H, PAGE_W, CONT_BAND_H + 2.5f, ink.fill);

        ink.set(12, true, WHITE);
        right(canvas, "حافظة الشيكات  —  وارد وصادر", PAGE_W - MARGIN, 34, ink.text);
        ink.set(8.5f, false, Palette.WHITE_70);
        right(canvas, "السنة المالية " + year, PAGE_W - MARGIN, 50, ink.text);
    }

    private static void tile(Canvas canvas, float rightEdge, float top, float width,
                             String caption, String value, int valueColor,
                             boolean accent, Ink ink) {
        float left = rightEdge - width;
        ink.fill.setColor(accent ? Palette.BLUE_TINT : Palette.FIELD);
        canvas.drawRoundRect(new RectF(left, top, rightEdge, top + TILE_H), 8, 8, ink.fill);

        ink.set(8, false, accent ? Palette.BLUE_INK : Palette.MUTED);
        right(canvas, fit(ink.text, caption, width - 16f), rightEdge - 8, top + 19, ink.text);
        ink.set(11.5f, true, valueColor);
        right(canvas, fit(ink.text, value, width - 16f), rightEdge - 8, top + 40, ink.text);
    }

    private static void drawTableHead(Canvas canvas, float top, Ink ink) {
        ink.fill.setColor(Palette.BLUE_TINT);
        canvas.drawRoundRect(new RectF(MARGIN, top, PAGE_W - MARGIN, top + TABLE_HEAD_H),
                6, 6, ink.fill);

        float colRight = PAGE_W - MARGIN;
        ink.set(8.5f, true, Palette.BLUE_INK);
        for (int i = 0; i < COLS.length; i++) {
            right(canvas, COLS[i], colRight - 6, top + 17, ink.text);
            colRight -= COL_W[i];
        }
    }

    private static void drawRow(Canvas canvas, Cheques.Cheque cheque, float top,
                                Ink ink, boolean alternate) {
        if (alternate) {
            ink.fill.setColor(Palette.FIELD);
            canvas.drawRect(MARGIN, top, PAGE_W - MARGIN, top + ROW_H, ink.fill);
        }
        float baseline = top + ROW_H * 0.5f + 3.2f;
        float colRight = PAGE_W - MARGIN;

        String party = cheque.party.length() > 0 ? cheque.party : "بدون اسم";
        ink.set(8.5f, true, Palette.TEXT);
        right(canvas, fit(ink.text, party, COL_W[0] - 12f), colRight - 6, baseline, ink.text);
        colRight -= COL_W[0];

        ink.set(8.5f, false, cheque.isIncoming() ? Palette.GREEN : Palette.RED);
        right(canvas, cheque.directionLabel(), colRight - 6, baseline, ink.text);
        colRight -= COL_W[1];

        ink.set(8.5f, false, Palette.MUTED);
        right(canvas, cheque.numberLabel(), colRight - 6, baseline, ink.text);
        colRight -= COL_W[2];

        ink.set(8.5f, false, Palette.MUTED);
        right(canvas, fit(ink.text, cheque.bank.length() > 0 ? cheque.bank : "—",
                COL_W[3] - 12f), colRight - 6, baseline, ink.text);
        colRight -= COL_W[3];

        ink.set(8.5f, false, Palette.MUTED);
        right(canvas, cheque.dueDate == null ? "—" : dayOf(cheque.dueDate),
                colRight - 6, baseline, ink.text);
        colRight -= COL_W[4];

        ink.set(8.5f, true, stateColor(cheque.state));
        right(canvas, fit(ink.text, cheque.stateLabel(), COL_W[5] - 8f),
                colRight - 6, baseline, ink.text);
        colRight -= COL_W[5];

        ink.set(9.5f, true, cheque.isIncoming() ? Palette.GREEN : Palette.RED);
        right(canvas, Item.amount(cheque.amount), colRight - 6, baseline, ink.text);
    }

    private static int stateColor(int state) {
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

    private static void drawFooter(Canvas canvas, int page, int total, String year, Ink ink) {
        ink.fill.setColor(Palette.LINE);
        canvas.drawRect(MARGIN, 800, PAGE_W - MARGIN, 800.7f, ink.fill);
        ink.set(8, false, Palette.MUTED);
        right(canvas, "تطبيق رسالة تك  •  " + year, PAGE_W - MARGIN, 812, ink.text);
        left(canvas, "صفحة " + page + " من " + total, MARGIN, 812, ink.text);
    }

    private static String stamp() {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(new Date());
    }

    private static String dayOf(Date date) {
        return new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(date);
    }

    static String fileName(String year) {
        String time = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date());
        return "cheques-" + year + "-" + time + ".pdf";
    }

    static String jobName(String year) {
        return "حافظة الشيكات - " + year;
    }

    /** Writes the whole report into the cache folder for sharing. */
    static File save(Context context, Cheques.Portfolio portfolio, String year)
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
        PdfDocument document = render(context, portfolio, year, null);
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
        private final Cheques.Portfolio portfolio;
        private final String year;
        private final int pages;

        Adapter(Context context, Cheques.Portfolio portfolio, String year) {
            this.context = context;
            this.portfolio = portfolio;
            this.year = year;
            this.pages = pageCount(portfolio);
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
                document = render(context, portfolio, year, mask(pageRanges, pages));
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
