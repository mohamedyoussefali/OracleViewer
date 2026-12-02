package com.micropos.qviewer;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.InvertedLuminanceSource;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Reads one camera frame (NV21 luminance) into a barcode.
 *
 * A camera frame is 1080p, and binarizing all of it for every symbology costs
 * hundreds of milliseconds — longer than the user holds the label still. So the
 * frame is worked through the way a hardware scanner does:
 *
 * - First a hand-picked set of whole scan lines is swept across the frame
 *   (a few kilobytes, a few milliseconds). That reads any upright 1D barcode,
 *   which is what retail labels are.
 * - Lines are lines: a label held sideways is invisible to them, so every
 *   other frame is also swept quarter-turned.
 * - Only when the sweeps find nothing is the full region binarized, and the
 *   square symbologies (QR, Data Matrix, Aztec, PDF417) are tried every few
 *   frames, because those need a 2D detector rather than scan lines.
 *
 * The frame arrives landscape from the sensor; {@code rotation} is the display
 * rotation the camera already applies, so the sweeps run on an upright image.
 * Both polarities are tried: thermal labels are sometimes light-on-dark.
 */
final class BarcodeDecoder {

    /** Scan lines swept per pass; the barcode only has to cross one of them. */
    private static final int SCAN_LINES = 96;

    /** The full-image fallback ignores the outer margin, where no label is read. */
    private static final float ROI_RATIO = 0.86f;

    private static final int HYBRID = 0;
    private static final int GLOBAL = 1;

    /** Linear symbologies, read along scan lines. */
    private static final List<BarcodeFormat> LINEAR = Arrays.asList(
            BarcodeFormat.CODABAR, BarcodeFormat.CODE_39, BarcodeFormat.CODE_93,
            BarcodeFormat.CODE_128, BarcodeFormat.EAN_13, BarcodeFormat.EAN_8,
            BarcodeFormat.ITF, BarcodeFormat.RSS_14, BarcodeFormat.RSS_EXPANDED,
            BarcodeFormat.UPC_A, BarcodeFormat.UPC_E, BarcodeFormat.UPC_EAN_EXTENSION);

    /** Matrix and stacked symbologies, found by their own detectors. */
    private static final List<BarcodeFormat> MATRIX = Arrays.asList(
            BarcodeFormat.AZTEC, BarcodeFormat.DATA_MATRIX, BarcodeFormat.MAXICODE,
            BarcodeFormat.PDF_417, BarcodeFormat.QR_CODE);

    private final MultiFormatReader linearReader;
    private final MultiFormatReader matrixReader;
    private int frame;

    BarcodeDecoder() {
        linearReader = reader(LINEAR);
        matrixReader = reader(MATRIX);
    }

    private static MultiFormatReader reader(List<BarcodeFormat> formats) {
        Map<DecodeHintType, Object> hints =
                new EnumMap<DecodeHintType, Object>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, formats);
        // TRY_HARDER sweeps more scan lines and accepts smaller, softer codes.
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        MultiFormatReader reader = new MultiFormatReader();
        reader.setHints(hints);
        return reader;
    }

    /**
     * Returns the first barcode found in the frame, or null when there is none.
     *
     * @param rotation degrees the camera rotates the sensor frame for display
     */
    Result decode(byte[] data, int width, int height, int rotation) {
        if (data == null || width < 32 || height < 32) {
            return null;
        }
        frame++;

        int turn = ((rotation % 360) + 360) % 360;
        boolean quarter = turn == 90 || turn == 270;
        byte[] upright = quarter ? rotateY(data, width, height, turn) : data;
        int uprightWidth = quarter ? height : width;
        int uprightHeight = quarter ? width : height;

        // Fast path: sweep scan lines, dark-on-light first, then the inverse.
        Result result = sweep(upright, uprightWidth, uprightHeight, HYBRID, false);
        if (result == null) {
            result = sweep(upright, uprightWidth, uprightHeight, HYBRID, true);
        }
        if (result == null) {
            result = sweep(upright, uprightWidth, uprightHeight, GLOBAL, false);
        }

        // The label may be held sideways: turn the frame a quarter circle.
        if (result == null && frame % 2 == 0) {
            byte[] sideways = rotateY(upright, uprightWidth, uprightHeight, 90);
            result = sweep(sideways, uprightHeight, uprightWidth, HYBRID, false);
            if (result == null) {
                result = sweep(sideways, uprightHeight, uprightWidth, HYBRID, true);
            }
        }

        // Recall pass for small, blurred or faint codes: binarize the whole area.
        if (result == null && frame % 3 == 1) {
            LuminanceSource region = region(upright, uprightWidth, uprightHeight);
            result = read(linearReader, region, false, HYBRID);
            if (result == null) {
                result = read(linearReader, region, true, HYBRID);
            }
            if (result == null) {
                result = read(linearReader, region, false, GLOBAL);
            }
        }

        // Square codes need their own detector, and are rarer than labels.
        if (result == null && frame % 5 == 2) {
            result = read(matrixReader, region(upright, uprightWidth, uprightHeight),
                    false, HYBRID);
        }
        return result;
    }

    /** One scan-line pass over an upright luminance frame. */
    private Result sweep(byte[] data, int width, int height, int binarizer, boolean inverted) {
        int step = Math.max(1, height / SCAN_LINES);
        int count = (height + step - 1) / step;
        byte[] strip = new byte[width * count];
        int offset = 0;
        for (int y = 0; y < height; y += step) {
            System.arraycopy(data, y * width, strip, offset, width);
            offset += width;
        }
        return read(linearReader, planar(strip, width, count, 0, 0, width, count),
                inverted, binarizer);
    }

    private static Result read(MultiFormatReader reader, LuminanceSource source,
                               boolean inverted, int binarizer) {
        if (source == null) {
            return null;
        }
        LuminanceSource target = inverted ? new InvertedLuminanceSource(source) : source;
        BinaryBitmap bitmap = new BinaryBitmap(binarizer == GLOBAL
                ? new GlobalHistogramBinarizer(target) : new HybridBinarizer(target));
        try {
            return reader.decodeWithState(bitmap);
        } catch (Exception notFound) {
            // no code in this image; also covers a malformed frame, which must
            // not stop the scan loop
            reader.reset();
        }
        return null;
    }

    private static LuminanceSource region(byte[] data, int width, int height) {
        int regionWidth = Math.max(32, (int) (width * ROI_RATIO));
        int regionHeight = Math.max(32, (int) (height * ROI_RATIO));
        return planar(data, width, height,
                (width - regionWidth) / 2, (height - regionHeight) / 2,
                regionWidth, regionHeight);
    }

    private static LuminanceSource planar(byte[] data, int dataWidth, int dataHeight,
                                          int left, int top, int width, int height) {
        if (left < 0 || top < 0 || left + width > dataWidth || top + height > dataHeight) {
            return null;
        }
        return new PlanarYUVLuminanceSource(
                data, dataWidth, dataHeight, left, top, width, height, false);
    }

    /**
     * Rotates the luminance plane by a quarter turn. ZXing's planar source
     * cannot rotate itself and the sensor buffer is always landscape.
     */
    private static byte[] rotateY(byte[] data, int width, int height, int degrees) {
        byte[] out = new byte[width * height];
        if (degrees == 180) {
            for (int y = 0; y < height; y++) {
                int row = y * width;
                int target = (height - 1 - y) * width;
                for (int x = 0; x < width; x++) {
                    out[target + width - 1 - x] = data[row + x];
                }
            }
        } else if (degrees == 90) {
            for (int y = 0; y < height; y++) {
                int row = y * width;
                for (int x = 0; x < width; x++) {
                    out[x * height + height - 1 - y] = data[row + x];
                }
            }
        } else {
            for (int y = 0; y < height; y++) {
                int row = y * width;
                for (int x = 0; x < width; x++) {
                    out[(width - 1 - x) * height + y] = data[row + x];
                }
            }
        }
        return out;
    }
}
