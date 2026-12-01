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
 * Decodes one camera frame (NV21 luminance) into a barcode.
 *
 * Three things make the raw frame hard to read, and each is handled here:
 *
 * - The sensor delivers landscape frames while the app is portrait, so a
 *   barcode held upright inside the frame is turned a quarter circle. ZXing's
 *   planar source cannot rotate itself, so the guide area is decoded upright
 *   and then after an explicit 90-degree turn in both directions.
 * - Linear symbologies are read row by row, so the rotation matters; matrix
 *   codes (QR, Data Matrix, Aztec, PDF417, MaxiCode) are found at any angle and
 *   are decoded once per image instead of three times.
 * - A light-on-dark barcode is invisible to a normal binarizer, so the polarity
 *   alternates from frame to frame: every second frame is decoded inverted.
 *
 * Formats: every symbology ZXing can read is offered to the readers — EAN-8/13,
 * UPC-A/E and their add-ons, Code 39/93/128, ITF, Codabar, GS1 DataBar, QR,
 * Data Matrix, Aztec, PDF417 and MaxiCode.
 */
final class BarcodeDecoder {

    /** Decode the middle of the frame first: the barcode guide sits there. */
    private static final float CROP_RATIO = 0.86f;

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
    /** Frame counter: it decides which polarity this frame is tried in. */
    private int frame;

    BarcodeDecoder() {
        linearReader = reader(LINEAR);
        matrixReader = reader(MATRIX);
    }

    private static MultiFormatReader reader(List<BarcodeFormat> formats) {
        Map<DecodeHintType, Object> hints =
                new EnumMap<DecodeHintType, Object>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, formats);
        // TRY_HARDER scans far more rows of the image, which is what small and
        // low-contrast labels need.
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        MultiFormatReader reader = new MultiFormatReader();
        reader.setHints(hints);
        return reader;
    }

    /** Returns the first barcode found in the frame, or null when there is none yet. */
    Result decode(byte[] data, int width, int height) {
        if (data == null || width < 32 || height < 32) {
            return null;
        }
        boolean inverted = (frame++ & 1) == 1;

        int cropWidth = Math.max(16, (int) (width * CROP_RATIO));
        int cropHeight = Math.max(16, (int) (height * CROP_RATIO));
        int left = (width - cropWidth) / 2;
        int top = (height - cropHeight) / 2;

        LuminanceSource middle = planar(data, width, height, left, top, cropWidth, cropHeight);
        LuminanceSource whole = planar(data, width, height, 0, 0, width, height);

        Result result = read(matrixReader, middle, inverted);
        if (result == null) {
            result = read(matrixReader, whole, inverted);
        }
        if (result == null) {
            result = read(linearReader, middle, inverted);
        }
        if (result == null) {
            result = read(linearReader,
                    rotated(data, width, left, top, cropWidth, cropHeight, true), inverted);
        }
        if (result == null) {
            result = read(linearReader,
                    rotated(data, width, left, top, cropWidth, cropHeight, false), inverted);
        }
        // Last resort: a code that sits away from the guide still gets read.
        if (result == null) {
            result = read(linearReader, whole, inverted);
        }
        if (result == null) {
            result = read(linearReader, rotated(data, width, 0, 0, width, height, true), inverted);
        }
        if (result == null) {
            result = read(linearReader, rotated(data, width, 0, 0, width, height, false), inverted);
        }
        return result;
    }

    /**
     * One decode attempt in the given polarity. A second binarizer follows when
     * the first finds nothing: HybridBinarizer is fast and copes with uneven
     * lighting, GlobalHistogramBinarizer with low contrast.
     */
    private static Result read(MultiFormatReader reader, LuminanceSource source, boolean inverted) {
        if (source == null) {
            return null;
        }
        try {
            return reader.decodeWithState(bitmap(source, inverted, true));
        } catch (Exception notFound) {
            reader.reset();
        }
        try {
            return reader.decodeWithState(bitmap(source, inverted, false));
        } catch (Exception notFound) {
            reader.reset();
        }
        return null;
    }

    private static BinaryBitmap bitmap(LuminanceSource source, boolean inverted, boolean hybrid) {
        LuminanceSource target = inverted ? new InvertedLuminanceSource(source) : source;
        return hybrid
                ? new BinaryBitmap(new HybridBinarizer(target))
                : new BinaryBitmap(new GlobalHistogramBinarizer(target));
    }

    private static LuminanceSource planar(byte[] data, int dataWidth, int dataHeight,
                                          int left, int top, int width, int height) {
        if (left + width > dataWidth || top + height > dataHeight) {
            return null;
        }
        return new PlanarYUVLuminanceSource(
                data, dataWidth, dataHeight, left, top, width, height, false);
    }

    /**
     * Rotates the luminance plane of a frame region by 90 degrees.
     * ZXing's planar source cannot do this itself, and the camera buffer is
     * always landscape while the barcode is upright on a portrait screen.
     */
    private static LuminanceSource rotated(byte[] data, int dataWidth, int left, int top,
                                           int width, int height, boolean clockwise) {
        byte[] out = new byte[width * height];
        for (int y = 0; y < height; y++) {
            int row = (top + y) * dataWidth + left;
            for (int x = 0; x < width; x++) {
                int index = clockwise
                        ? x * height + (height - 1 - y)
                        : (width - 1 - x) * height + y;
                out[index] = data[row + x];
            }
        }
        // A 90-degree turn swaps the sides: the rotated image is height x width.
        return new PlanarYUVLuminanceSource(out, height, width, 0, 0, height, width, false);
    }
}
