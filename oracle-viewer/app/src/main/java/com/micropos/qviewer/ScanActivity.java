package com.micropos.qviewer;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Live barcode scanner: camera preview + ZXing decode loop.
 * Returns the first decoded code through {@link #EXTRA_CODE}.
 *
 * The preview is portrait while the camera sensor delivers landscape frames, so
 * a barcode in front of the phone is rotated 90 degrees inside the frame.
 * ZXing's PlanarYUVLuminanceSource cannot rotate itself (isRotateSupported()
 * is false), so every frame is decoded upright and again after an explicit
 * 90-degree rotation in both directions. Without that rotation a normal 1D
 * barcode could never be decoded.
 */
public class ScanActivity extends Activity implements SurfaceHolder.Callback, Camera.PreviewCallback {

    public static final String EXTRA_CODE = "code";
    public static final String EXTRA_FORMAT = "format";

    private static final int REQ_CAMERA = 201;
    private static final int FOCUS_INTERVAL_MS = 1200;
    private static final int MAX_PREVIEW_SIDE = 1280;
    /** Decode the middle of the frame: the barcode guide sits there. */
    private static final float CROP_RATIO = 0.86f;

    private SurfaceView preview;
    private Camera camera;
    private TextView hint;
    private TextView torchButton;
    private MultiFormatReader reader;

    private Thread worker;
    private final Object lock = new Object();
    private byte[] pendingFrame;
    private int frameWidth;
    private int frameHeight;
    private boolean busy;
    private boolean stopped;
    private boolean delivered;

    private final Handler focusHandler = new Handler(Looper.getMainLooper());
    private final Runnable focusTick = new Runnable() {
        public void run() {
            triggerAutoFocus();
            focusHandler.postDelayed(this, FOCUS_INTERVAL_MS);
        }
    };

    private SurfaceHolder surfaceHolder;
    private int previewWidth;
    private int previewHeight;
    private boolean torch;
    private boolean autoFocusMode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.BLACK);

        reader = new MultiFormatReader();
        Map<DecodeHintType, Object> hints = new EnumMap<DecodeHintType, Object>(DecodeHintType.class);
        List<BarcodeFormat> formats = new ArrayList<BarcodeFormat>();
        formats.add(BarcodeFormat.EAN_13);
        formats.add(BarcodeFormat.EAN_8);
        formats.add(BarcodeFormat.UPC_A);
        formats.add(BarcodeFormat.UPC_E);
        formats.add(BarcodeFormat.CODE_128);
        formats.add(BarcodeFormat.CODE_39);
        formats.add(BarcodeFormat.CODE_93);
        formats.add(BarcodeFormat.ITF);
        formats.add(BarcodeFormat.CODABAR);
        formats.add(BarcodeFormat.QR_CODE);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, formats);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        reader.setHints(hints);

        setContentView(buildScreen());

        if (!hasCameraPermission()) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
        }
    }

    private boolean hasCameraPermission() {
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private FrameLayout buildScreen() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        preview = new PreviewSurface(this);
        preview.getHolder().addCallback(this);
        FrameLayout.LayoutParams previewParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        previewParams.gravity = Gravity.CENTER;
        root.addView(preview, previewParams);

        View frame = new View(this);
        GradientDrawable frameShape = new GradientDrawable();
        frameShape.setColor(0x00000000);
        frameShape.setCornerRadius(dp(12));
        frameShape.setStroke(dp(2), 0xCCFFFFFF);
        frame.setBackground(frameShape);
        FrameLayout.LayoutParams frameParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0);
        frameParams.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.82f);
        frameParams.height = (int) (getResources().getDisplayMetrics().heightPixels * 0.28f);
        frameParams.gravity = Gravity.CENTER;
        root.addView(frame, frameParams);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(0xCC000000);
        bar.setPadding(dp(16), dp(12), dp(16), dp(16));

        hint = new TextView(this);
        hint.setText("ضع الباركود داخل الإطار وثبّت الموبايل لحظة");
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        hint.setGravity(Gravity.CENTER);
        bar.addView(hint);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER);
        buttons.setPadding(0, dp(10), 0, 0);

        torchButton = new TextView(this);
        torchButton.setText("إضاءة");
        torchButton.setTextColor(0xFF7FD4FF);
        torchButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        torchButton.setGravity(Gravity.CENTER);
        torchButton.setPadding(dp(12), dp(8), dp(12), dp(8));
        torchButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toggleTorch();
            }
        });
        buttons.addView(torchButton);

        TextView cancel = new TextView(this);
        cancel.setText("إلغاء");
        cancel.setTextColor(0xFFFFB4A9);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(12), dp(8), dp(12), dp(8));
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                setResult(RESULT_CANCELED);
                finish();
            }
        });
        buttons.addView(cancel);

        bar.addView(buttons);

        FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barParams.gravity = Gravity.BOTTOM;
        root.addView(bar, barParams);

        return root;
    }

    /** Keeps the preview in the camera's aspect ratio instead of stretching it. */
    private class PreviewSurface extends SurfaceView {
        PreviewSurface(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int height = MeasureSpec.getSize(heightSpec);
            if (previewWidth > 0 && previewHeight > 0) {
                // The sensor frame is landscape; rotating it for display swaps the sides.
                float ratio = previewWidth / (float) previewHeight;
                int wanted = Math.round(width * ratio);
                if (wanted <= height) {
                    height = wanted;
                } else {
                    width = Math.round(height / ratio);
                }
            }
            setMeasuredDimension(width, height);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] granted) {
        if (code != REQ_CAMERA) {
            return;
        }
        if (granted.length > 0 && granted[0] == PackageManager.PERMISSION_GRANTED) {
            // The surface already exists, so the callback will not fire again.
            openCamera(surfaceHolder);
        } else {
            hint.setText("إذن الكاميرا مرفوض — فعّله من إعدادات التطبيق");
        }
    }

    public void surfaceCreated(SurfaceHolder holder) {
        surfaceHolder = holder;
        openCamera(holder);
    }

    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        surfaceHolder = holder;
        if (camera != null) {
            try {
                camera.setDisplayOrientation(90);
            } catch (Exception ignored) {
                // some drivers reject it after startPreview; the default still works
            }
        }
    }

    public void surfaceDestroyed(SurfaceHolder holder) {
        releaseCamera();
    }

    private void openCamera(SurfaceHolder holder) {
        if (camera != null || holder == null || !hasCameraPermission()) {
            return;
        }
        try {
            camera = Camera.open();
            if (camera == null) {
                hint.setText("تعذر فتح الكاميرا — أغلق التطبيقات التي تستخدمها وحاول مرة أخرى");
                return;
            }
            Camera.Parameters parameters = camera.getParameters();
            Camera.Size best = pickSize(parameters.getSupportedPreviewSizes());
            if (best != null) {
                parameters.setPreviewSize(best.width, best.height);
                previewWidth = best.width;
                previewHeight = best.height;
            }
            try {
                parameters.setPreviewFormat(ImageFormat.NV21);
            } catch (Exception ignored) {
                // NV21 is the default on Android; keep whatever the driver reports
            }
            applyFocusMode(parameters);
            camera.setParameters(parameters);
            camera.setDisplayOrientation(90);
            camera.setPreviewDisplay(holder);
            camera.startPreview();
            camera.setPreviewCallback(this);
            preview.requestLayout();
        } catch (Exception error) {
            hint.setText("تعذر فتح الكاميرا: " + error.getClass().getSimpleName());
            releaseCamera();
            return;
        }
        startWorker();
        focusHandler.removeCallbacks(focusTick);
        focusHandler.postDelayed(focusTick, 800);
    }

    /**
     * Continuous autofocus where the phone supports it, otherwise a periodic
     * autoFocus() call from the focus ticker. A blurry preview is the second
     * most common reason a barcode never decodes.
     */
    private void applyFocusMode(Camera.Parameters parameters) {
        autoFocusMode = false;
        List<String> modes = null;
        try {
            modes = parameters.getSupportedFocusModes();
        } catch (Exception ignored) {
            // driver without focus support
        }
        if (modes == null) {
            return;
        }
        if (modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
            parameters.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
        } else if (modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO)) {
            parameters.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);
        } else if (modes.contains(Camera.Parameters.FOCUS_MODE_MACRO)) {
            parameters.setFocusMode(Camera.Parameters.FOCUS_MODE_MACRO);
            autoFocusMode = true;
        } else if (modes.contains(Camera.Parameters.FOCUS_MODE_AUTO)) {
            parameters.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
            autoFocusMode = true;
        }
    }

    private void triggerAutoFocus() {
        if (camera == null || !autoFocusMode) {
            return;
        }
        try {
            camera.autoFocus(null);
        } catch (Exception ignored) {
            // focus can fail while the preview restarts; the next tick retries
        }
    }

    private void toggleTorch() {
        if (camera == null) {
            return;
        }
        try {
            Camera.Parameters parameters = camera.getParameters();
            List<String> modes = parameters.getSupportedFlashModes();
            if (modes == null || (!modes.contains(Camera.Parameters.FLASH_MODE_TORCH)
                    && !modes.contains(Camera.Parameters.FLASH_MODE_ON))) {
                hint.setText("الفلاش غير متاح على هذا الجهاز");
                return;
            }
            torch = !torch;
            if (torch) {
                parameters.setFlashMode(modes.contains(Camera.Parameters.FLASH_MODE_TORCH)
                        ? Camera.Parameters.FLASH_MODE_TORCH
                        : Camera.Parameters.FLASH_MODE_ON);
            } else {
                parameters.setFlashMode(Camera.Parameters.FLASH_MODE_OFF);
            }
            camera.setParameters(parameters);
            torchButton.setText(torch ? "إطفاء" : "إضاءة");
        } catch (Exception ignored) {
            // setting flash mode during a preview restart is harmless to ignore
        }
    }

    private Camera.Size pickSize(List<Camera.Size> sizes) {
        if (sizes == null || sizes.isEmpty()) {
            return null;
        }
        Camera.Size chosen = null;
        for (Camera.Size size : sizes) {
            if (size.width <= MAX_PREVIEW_SIDE && size.height <= MAX_PREVIEW_SIDE) {
                if (chosen == null || size.width * size.height > chosen.width * chosen.height) {
                    chosen = size;
                }
            }
        }
        return chosen != null ? chosen : sizes.get(0);
    }

    private void startWorker() {
        stopped = false;
        delivered = false;
        busy = false;
        pendingFrame = null;
        worker = new Thread(new Runnable() {
            public void run() {
                while (true) {
                    byte[] frame;
                    int width;
                    int height;
                    synchronized (lock) {
                        while (pendingFrame == null && !stopped) {
                            try {
                                lock.wait(300);
                            } catch (InterruptedException ignored) {
                                return;
                            }
                        }
                        if (stopped) {
                            return;
                        }
                        frame = pendingFrame;
                        width = frameWidth;
                        height = frameHeight;
                        pendingFrame = null;
                    }
                    decode(frame, width, height);
                    synchronized (lock) {
                        busy = false;
                    }
                    if (delivered) {
                        return;
                    }
                }
            }
        }, "barcode-decoder");
        worker.setDaemon(true);
        worker.start();
    }

    public void onPreviewFrame(byte[] data, Camera cam) {
        if (data == null || delivered || cam == null || stopped) {
            return;
        }
        synchronized (lock) {
            if (busy || pendingFrame != null) {
                return;
            }
            if (frameWidth <= 0 || frameHeight <= 0) {
                Camera.Size size = cam.getParameters().getPreviewSize();
                frameWidth = size.width;
                frameHeight = size.height;
            }
            busy = true;
            pendingFrame = Arrays.copyOf(data, data.length);
            lock.notifyAll();
        }
    }

    private void decode(byte[] data, int width, int height) {
        try {
            int cropWidth = Math.max(16, (int) (width * CROP_RATIO));
            int cropHeight = Math.max(16, (int) (height * CROP_RATIO));
            int left = (width - cropWidth) / 2;
            int top = (height - cropHeight) / 2;

            Result result = tryDecode(new PlanarYUVLuminanceSource(
                    data, width, height, left, top, cropWidth, cropHeight, false));
            if (result == null) {
                result = tryDecode(rotated(data, width, left, top, cropWidth, cropHeight, true));
            }
            if (result == null) {
                result = tryDecode(rotated(data, width, left, top, cropWidth, cropHeight, false));
            }
            if (result == null) {
                // Last resort: the whole frame, in case the barcode is off-centre.
                result = tryDecode(new PlanarYUVLuminanceSource(
                        data, width, height, 0, 0, width, height, false));
            }
            if (result != null) {
                deliver(result);
            }
        } catch (Throwable ignored) {
            // frame too small or not decodable yet: keep scanning
        }
    }

    private Result tryDecode(LuminanceSource source) {
        try {
            return reader.decodeWithState(new BinaryBitmap(new HybridBinarizer(source)));
        } catch (Exception notFound) {
            reader.reset();
            return null;
        }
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

    private void deliver(final Result result) {
        if (delivered) {
            return;
        }
        delivered = true;
        synchronized (lock) {
            stopped = true;
            lock.notifyAll();
        }
        focusHandler.removeCallbacks(focusTick);
        runOnUiThread(new Runnable() {
            public void run() {
                if (hint != null) {
                    hint.setText("تم قراءة: " + result.getText());
                }
                android.content.Intent data = new android.content.Intent();
                data.putExtra(EXTRA_CODE, result.getText());
                data.putExtra(EXTRA_FORMAT, result.getBarcodeFormat() == null
                        ? "" : result.getBarcodeFormat().toString());
                setResult(RESULT_OK, data);
                finish();
            }
        });
    }

    private void releaseCamera() {
        synchronized (lock) {
            stopped = true;
            lock.notifyAll();
        }
        focusHandler.removeCallbacks(focusTick);
        if (camera != null) {
            try {
                camera.setPreviewCallback(null);
                if (torch) {
                    Camera.Parameters parameters = camera.getParameters();
                    parameters.setFlashMode(Camera.Parameters.FLASH_MODE_OFF);
                    camera.setParameters(parameters);
                    torch = false;
                }
            } catch (Exception ignored) {
                // camera is already going away
            }
            try {
                camera.stopPreview();
            } catch (Exception ignored) {
                // preview may not have started
            }
            try {
                camera.release();
            } catch (Exception ignored) {
                // releasing twice is harmless
            }
            camera = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (camera == null && surfaceHolder != null) {
            openCamera(surfaceHolder);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        releaseCamera();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        releaseCamera();
    }
}
