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
 * Renders a customer statement as a real A4 PDF: brand header, customer block,
 * totals, then the ledger with the balance after every movement.
 *
 * The same document is used for both actions on the statement screen — the
 * print framework writes it to the printer ({@link Adapter}), and the share
 * action saves it to the cache folder and sends it (WhatsApp and any other PDF
 * app) through {@link StatementFiles}.
 *
 * Every page has a fixed row height, so the page count can be worked out before
 * drawing; that is what lets the printer show "1 من 3" and honour a chosen page
 * range without rendering the document twice.
 */
final class CustomerStatementPdf {

    /** A4 at 72 dpi: the size a PDF page is measured in. */
    private static final int PAGE_W = 595;
    private static final int PAGE_H = 842;

    private static final float MARGIN = 28f;
    private static final float CONTENT_W = PAGE_W - MARGIN * 2f;

    private static final float HEADER_H = 96f;
    private static final float TABLE_TOP_FIRST = 244f;
    private static final float TABLE_HEAD_H = 26f;
    private static final float ROW_H = 20f;
    private static final float BODY_BOTTOM = 790f;

    /** The thinner band that repeats the title on every following page. */
    private static final float CONT_BAND_H = 62f;
    private static final float CONT_TABLE_TOP = 78f;

    private static final float TILE_H = 52f;
    private static final float TILE_GAP = 8f;

    private static final String[] COLS = {"البيان", "المستند", "التاريخ", "المبلغ", "الرصيد"};
    private static final float[] COL_W = {235f, 48f, 70f, 90f, 96f};

    private static final int WHITE = 0xFFFFFFFF;

    private CustomerStatementPdf() {
    }

    /** Rows on the first page: the cover takes the top of the sheet. */
    private static int rowsFirst() {
        return (int) ((BODY_BOTTOM - (TABLE_TOP_FIRST + TABLE_HEAD_H)) / ROW_H);
    }

    /** Rows on every later page. */
    private static int rowsNext() {
        return (int) ((BODY_BOTTOM - (CONT_TABLE_TOP + TABLE_HEAD_H)) / ROW_H);
    }

    /** The opening balance line (when there is one) followed by every movement. */
    static List<CustomerStatement.Entry> ledger(CustomerStatement.Statement statement) {
        List<CustomerStatement.Entry> rows = new ArrayList<CustomerStatement.Entry>();
        if (Math.abs(statement.opening) >= 0.005) {
            rows.add(new CustomerStatement.Entry(CustomerStatement.OPENING, 0, null,
                    statement.opening, "رصيد مرحَّل من قبل", statement.opening));
        }
        rows.addAll(statement.entries);
        return rows;
    }

    static int pageCount(CustomerStatement.Statement statement) {
        int rows = ledger(statement).size();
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

    static PdfDocument render(Context context, CustomerStatement.Statement statement,
                              String year, boolean[] pages) {
        List<CustomerStatement.Entry> rows = ledger(statement);
        int total = pageCount(statement);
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
                drawCover(canvas, statement, year, ink);
                tableTop = TABLE_TOP_FIRST;
            } else {
                drawContinuation(canvas, statement, year, ink);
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
                right(canvas, "لا توجد حركات مسجَّلة على حساب هذا العميل.",
                        PAGE_W - MARGIN, y + 20, ink.text);
            }

            drawFooter(canvas, page + 1, total, year, ink);
            document.finishPage(sheet);
        }
        return document;
    }

    private static void drawCover(Canvas canvas, CustomerStatement.Statement statement,
                                  String year, Ink ink) {
        ink.fill.setShader(new LinearGradient(0, 0, PAGE_W, 0,
                Palette.BLUE, Palette.BLUE_DEEP, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, PAGE_W, HEADER_H, ink.fill);
        ink.fill.setShader(null);

        ink.fill.setColor(Palette.MAGENTA);
        canvas.drawRect(0, HEADER_H, PAGE_W, HEADER_H + 3f, ink.fill);

        ink.set(21, true, WHITE);
        right(canvas, "كشف حساب عميل", PAGE_W - MARGIN, 44, ink.text);
        ink.set(9, false, Palette.WHITE_70);
        right(canvas, "تطبيق رسالة تك  •  إدارة المخزون والحسابات",
                PAGE_W - MARGIN, 62, ink.text);

        ink.set(8.5f, false, Palette.WHITE_70);
        left(canvas, "السنة المالية", MARGIN, 40, ink.text);
        ink.set(13, true, WHITE);
        left(canvas, year, MARGIN, 58, ink.text);

        ink.set(16, true, Palette.TEXT);
        right(canvas, fit(ink.text, displayName(statement), CONTENT_W - 180f),
                PAGE_W - MARGIN, 124, ink.text);

        ink.set(10, false, Palette.MUTED);
        right(canvas, "كود العميل  " + statement.code, PAGE_W - MARGIN, 142, ink.text);

        ink.set(8.5f, false, Palette.MUTED);
        left(canvas, "تاريخ الطباعة  " + stamp(), MARGIN, 124, ink.text);
        left(canvas, "جميع المبالغ بالجنيه المصري", MARGIN, 142, ink.text);

        ink.fill.setColor(Palette.LINE);
        canvas.drawRect(MARGIN, 154, PAGE_W - MARGIN, 154.8f, ink.fill);

        float top = 166f;
        float tileW = (CONTENT_W - TILE_GAP * 3f) / 4f;
        double balance = statement.balance();
        float x = PAGE_W - MARGIN;

        tile(canvas, x, top, tileW, "الرصيد المستحق على العميل",
                Item.amount(balance), balanceColor(balance), true, ink);
        x -= tileW + TILE_GAP;
        tile(canvas, x, top, tileW, "المبيعات",
                Item.amount(statement.purchases), Palette.RED, false, ink);
        x -= tileW + TILE_GAP;
        tile(canvas, x, top, tileW, "مرتجع مبيعات",
                Item.amount(statement.returns), Palette.GREEN, false, ink);
        x -= tileW + TILE_GAP;
        tile(canvas, x, top, tileW, "وارد نقدية",
                Item.amount(statement.payments), Palette.GREEN, false, ink);

        ink.set(8.5f, false, Palette.MUTED);
        left(canvas, "عدد الحركات: " + statement.entries.size(), MARGIN, 238, ink.text);
        right(canvas, balanceNote(balance), PAGE_W - MARGIN, 238, ink.text);
    }

    private static void drawContinuation(Canvas canvas, CustomerStatement.Statement statement,
                                         String year, Ink ink) {
        ink.fill.setColor(Palette.BLUE);
        canvas.drawRect(0, 0, PAGE_W, CONT_BAND_H, ink.fill);
        ink.fill.setColor(Palette.MAGENTA);
        canvas.drawRect(0, CONT_BAND_H, PAGE_W, CONT_BAND_H + 2.5f, ink.fill);

        ink.set(12, true, WHITE);
        right(canvas, "كشف حساب عميل  —  " + displayName(statement),
                PAGE_W - MARGIN, 34, ink.text);
        ink.set(8.5f, false, Palette.WHITE_70);
        right(canvas, "كود " + statement.code + "  •  السنة المالية " + year,
                PAGE_W - MARGIN, 50, ink.text);
    }

    private static void tile(Canvas canvas, float rightEdge, float top, float width,
                             String caption, String value, int valueColor,
                             boolean accent, Ink ink) {
        float left = rightEdge - width;
        ink.fill.setColor(accent ? Palette.BLUE_TINT : Palette.FIELD);
        canvas.drawRoundRect(new RectF(left, top, rightEdge, top + TILE_H), 8, 8, ink.fill);

        ink.set(8, false, accent ? Palette.BLUE_INK : Palette.MUTED);
        right(canvas, fit(ink.text, caption, width - 16f), rightEdge - 8, top + 19, ink.text);
        ink.set(13, true, valueColor);
        right(canvas, fit(ink.text, value, width - 16f), rightEdge - 8, top + 40, ink.text);
    }

    private static void drawTableHead(Canvas canvas, float top, Ink ink) {
        ink.fill.setColor(Palette.BLUE_TINT);
        canvas.drawRoundRect(new RectF(MARGIN, top, PAGE_W - MARGIN, top + TABLE_HEAD_H),
                6, 6, ink.fill);

        float colRight = PAGE_W - MARGIN;
        ink.set(9, true, Palette.BLUE_INK);
        for (int i = 0; i < COLS.length; i++) {
            right(canvas, COLS[i], colRight - 8, top + 17, ink.text);
            colRight -= COL_W[i];
        }
    }

    private static void drawRow(Canvas canvas, CustomerStatement.Entry entry, float top,
                                Ink ink, boolean alternate) {
        if (alternate) {
            ink.fill.setColor(Palette.FIELD);
            canvas.drawRect(MARGIN, top, PAGE_W - MARGIN, top + ROW_H, ink.fill);
        }
        boolean opening = entry.type == CustomerStatement.OPENING;
        float baseline = top + ROW_H * 0.5f + 3.2f;
        float colRight = PAGE_W - MARGIN;

        String label = entry.label();
        if (entry.hasCheque()) {
            label += "  —  " + entry.chequeLine();
        }
        if (!opening && entry.notes.length() > 0) {
            label += "  —  " + entry.notes;
        }
        ink.set(8.8f, opening, opening ? Palette.BLUE_INK : Palette.TEXT);
        right(canvas, fit(ink.text, label, COL_W[0] - 16f), colRight - 8, baseline, ink.text);
        colRight -= COL_W[0];

        ink.set(8.8f, false, Palette.MUTED);
        right(canvas, opening ? "—" : String.valueOf(entry.documentNo),
                colRight - 8, baseline, ink.text);
        colRight -= COL_W[1];

        ink.set(8.8f, false, Palette.MUTED);
        right(canvas, entry.date == null ? "—" : dayOf(entry.date),
                colRight - 8, baseline, ink.text);
        colRight -= COL_W[2];

        ink.set(9.5f, true, opening ? Palette.BLUE_INK
                : entry.isPurchase() ? Palette.RED : Palette.GREEN);
        right(canvas, Item.amount(entry.amount), colRight - 8, baseline, ink.text);
        colRight -= COL_W[3];

        ink.set(9.5f, true, balanceColor(entry.balance));
        right(canvas, Item.amount(entry.balance), colRight - 8, baseline, ink.text);
    }

    private static void drawFooter(Canvas canvas, int page, int total, String year, Ink ink) {
        ink.fill.setColor(Palette.LINE);
        canvas.drawRect(MARGIN, 800, PAGE_W - MARGIN, 800.7f, ink.fill);
        ink.set(8, false, Palette.MUTED);
        right(canvas, "تطبيق رسالة تك  •  " + year, PAGE_W - MARGIN, 812, ink.text);
        left(canvas, "صفحة " + page + " من " + total, MARGIN, 812, ink.text);
    }

    private static int balanceColor(double balance) {
        if (balance > 0.005) {
            return Palette.RED;
        }
        if (balance < -0.005) {
            return Palette.GREEN;
        }
        return Palette.BLUE_INK;
    }

    private static String balanceNote(double balance) {
        if (balance > 0.005) {
            return "الحساب مستحق على العميل";
        }
        if (balance < -0.005) {
            return "مدفوع مقدمًا للعميل";
        }
        return "الحساب مسدَّد بالكامل";
    }

    static String displayName(CustomerStatement.Statement statement) {
        return statement.name != null && statement.name.trim().length() > 0
                ? statement.name.trim() : "عميل بدون اسم";
    }

    static String fileName(CustomerStatement.Statement statement, String year) {
        String time = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date());
        return "statement-" + year + "-" + statement.code + "-" + time + ".pdf";
    }

    static String jobName(CustomerStatement.Statement statement, String year) {
        return "كشف حساب " + displayName(statement) + " - " + year;
    }

    private static String stamp() {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(new Date());
    }

    private static String dayOf(Date date) {
        return new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(date);
    }

    /** Writes the whole statement into the cache folder for sharing. */
    static File save(Context context, CustomerStatement.Statement statement, String year)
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

        File target = new File(dir, fileName(statement, year));
        PdfDocument document = render(context, statement, year, null);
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
        private final CustomerStatement.Statement statement;
        private final String year;
        private final int pages;

        Adapter(Context context, CustomerStatement.Statement statement, String year) {
            this.context = context;
            this.statement = statement;
            this.year = year;
            this.pages = pageCount(statement);
        }

        @Override
        public void onLayout(PrintAttributes oldAttributes, PrintAttributes newAttributes,
                             CancellationSignal cancel, LayoutResultCallback callback,
                             Bundle extras) {
            if (cancel != null && cancel.isCanceled()) {
                callback.onLayoutCancelled();
                return;
            }
            PrintDocumentInfo info = new PrintDocumentInfo.Builder(fileName(statement, year))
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
                document = render(context, statement, year, mask(pageRanges, pages));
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
