package com.micropos.qviewer;

import android.graphics.drawable.GradientDrawable;

/**
 * Colours for every screen, taken from the Resala Tech logo: royal blue
 * #1830E0 and magenta #E018B0 on top of neutral ink-and-paper surfaces.
 */
final class Palette {

    /** Logo blue and its deeper tones for gradients and dark text. */
    static final int BLUE = 0xFF1830E0;
    static final int BLUE_DEEP = 0xFF111CA8;
    static final int BLUE_INK = 0xFF0B1060;

    /** Logo magenta and its deeper tone. */
    static final int MAGENTA = 0xFFE018B0;
    static final int MAGENTA_DEEP = 0xFFB71290;

    /** Surfaces. */
    static final int BG = 0xFFF3F4FB;
    static final int CARD = 0xFFFFFFFF;
    static final int LINE = 0xFFE3E6F3;
    static final int FIELD = 0xFFF5F6FC;

    /** Soft tints of the brand colours, for badges and highlight blocks. */
    static final int BLUE_TINT = 0xFFEDF0FF;
    static final int MAGENTA_TINT = 0xFFFCEAF6;
    static final int GREEN_TINT = 0xFFE7F7F0;
    static final int RED_TINT = 0xFFFDECEF;

    /** Text. */
    static final int TEXT = 0xFF141A33;
    static final int MUTED = 0xFF6B7291;
    static final int WHITE_70 = 0xB3FFFFFF;
    /** Translucent whites, for controls sitting on the blue header. */
    static final int WHITE_35 = 0x59FFFFFF;
    static final int WHITE_15 = 0x26FFFFFF;

    /** Status colours: in stock, out of stock. */
    static final int GREEN = 0xFF0C8F60;
    static final int RED = 0xFFD32B4E;

    private Palette() {
    }

    /** Flat rounded background. */
    static GradientDrawable solid(int fill, int radiusPx) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        if (radiusPx > 0) {
            shape.setCornerRadius(radiusPx);
        }
        return shape;
    }

    /** Rounded background with a hairline border. */
    static GradientDrawable bordered(int fill, int radiusPx, int stroke, int strokePx) {
        GradientDrawable shape = solid(fill, radiusPx);
        shape.setStroke(strokePx, stroke);
        return shape;
    }

    /** Rounded two-colour gradient. */
    static GradientDrawable gradient(int from, int to, GradientDrawable.Orientation direction, int radiusPx) {
        GradientDrawable shape = new GradientDrawable(direction, new int[]{from, to});
        if (radiusPx > 0) {
            shape.setCornerRadius(radiusPx);
        }
        return shape;
    }
}
