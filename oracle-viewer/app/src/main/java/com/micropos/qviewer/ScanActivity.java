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

import com.google.zxing.Result;

import java.util.List;

/**
 * Live barcode scanner: camera preview + ZXing decode loop.
 * Returns the first decoded code through {@link #EXTRA_CODE}.
 *
 * The frame itself is handled by {@link BarcodeDecoder}: it offers every
 * symbology ZXing can read, in both polarities, upright and quarter-turned
 * either way — so a barcode is read whatever its size, shape or colour.
 */
public class ScanActivity extends Activity implements SurfaceHolder.Callback, Camera.PreviewCallback {

    public static final String EXTRA_CODE = "code";
    public static final String EXTRA_FORMAT = "format";

    private static final int REQ_CAMERA = 201;
    private static final int FOCUS_INTERVAL_MS = 1200;
    private static final int MAX_PREVIEW_SIDE = 1920;

    private SurfaceView preview;
    private Camera camera;
    private TextView hint;
    private TextView torchButton;
    private BarcodeDecoder decoder;

    private Thread worker;
    private final Object lock = new Object();
    private byte[] pendingFrame;
    private byte[] frameBuffer;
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
    private int frameRotation = 90;
    private boolean torch;
    private boolean autoFocusMode;
    private long lastSceneCheck;
    private int darkFrames;
    private boolean autoTorchTried;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Palette.BLUE_INK);

        decoder = new BarcodeDecoder();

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
        bar.setBackgroundColor(0xE60B1060);
        bar.setPadding(dp(16), dp(14), dp(16), dp(18));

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
        torchButton.setTextColor(Color.WHITE);
        torchButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        torchButton.setTypeface(null, android.graphics.Typeface.BOLD);
        torchButton.setGravity(Gravity.CENTER);
        torchButton.setPadding(dp(24), dp(10), dp(24), dp(10));
        torchButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toggleTorch();
            }
        });
        LinearLayout.LayoutParams torchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        torchParams.setMarginEnd(dp(10));
        buttons.addView(torchButton, torchParams);

        TextView cancel = new TextView(this);
        cancel.setText("إلغاء");
        cancel.setTextColor(Color.WHITE);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        cancel.setTypeface(null, android.graphics.Typeface.BOLD);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(24), dp(10), dp(24), dp(10));
        cancel.setBackground(Palette.gradient(Palette.MAGENTA, Palette.MAGENTA_DEEP,
                GradientDrawable.Orientation.LEFT_RIGHT, dp(24)));
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                setResult(RESULT_CANCELED);
                finish();
            }
        });
        buttons.addView(cancel);

        bar.addView(buttons);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.VERTICAL);
        topBar.setBackground(Palette.gradient(0xF21830E0, 0xF2111CA8,
                GradientDrawable.Orientation.LEFT_RIGHT, 0));
        topBar.setPadding(dp(18), dp(16), dp(18), dp(14));

        TextView topTitle = new TextView(this);
        topTitle.setText("مسح باركود");
        topTitle.setTextColor(Color.WHITE);
        topTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        topTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        topBar.addView(topTitle);

        TextView topSub = new TextView(this);
        topSub.setText("وجّه الكاميرا نحو الباركود داخل الإطار");
        topSub.setTextColor(Palette.WHITE_70);
        topSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        topSub.setPadding(0, dp(3), 0, 0);
        topBar.addView(topSub);

        FrameLayout.LayoutParams topParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topParams.gravity = Gravity.TOP;
        root.addView(topBar, topParams);

        applyTorchStyle();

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
            applyDisplayOrientation();
        }
    }

    public void surfaceDestroyed(SurfaceHolder holder) {
        releaseCamera();
    }

    /**
     * Turns the sensor frame upright for the current screen rotation. The sensor
     * orientation is a property of the phone (90 on most, 0 on some tablets), so
     * the rotation is computed instead of assuming a portrait phone.
     */
    private void applyDisplayOrientation() {
        if (camera == null) {
            return;
        }
        try {
            Camera.CameraInfo info = new Camera.CameraInfo();
            Camera.getCameraInfo(0, info);
            int degrees;
            switch (getWindowManager().getDefaultDisplay().getRotation()) {
                case android.view.Surface.ROTATION_90:
                    degrees = 90;
                    break;
                case android.view.Surface.ROTATION_180:
                    degrees = 180;
                    break;
                case android.view.Surface.ROTATION_270:
                    degrees = 270;
                    break;
                default:
                    degrees = 0;
                    break;
            }
            int rotation;
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) {
                rotation = (360 - (info.orientation + degrees) % 360) % 360;
            } else {
                rotation = (info.orientation - degrees + 360) % 360;
            }
            camera.setDisplayOrientation(rotation);
            // The decoder needs the same turn: its scan lines must cross the bars.
            frameRotation = rotation;
        } catch (Exception ignored) {
            // a driver that refuses the value keeps its own preview orientation
        }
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
            Camera.Size best = pickSize(parameters.getSupportedPreviewSizes(), MAX_PREVIEW_SIDE);
            if (best != null) {
                parameters.setPreviewSize(best.width, best.height);
            }
            try {
                parameters.setPreviewFormat(ImageFormat.NV21);
            } catch (Exception ignored) {
                // NV21 is the default on Android; keep whatever the driver reports
            }
            applyFocusMode(parameters);
            try {
                camera.setParameters(parameters);
            } catch (RuntimeException rejected) {
                // Drivers that refuse the size/format/focus combination would
                // otherwise leave the scanner on a black screen: open plainly.
                parameters = camera.getParameters();
                best = pickSize(parameters.getSupportedPreviewSizes(), 1280);
                if (best != null) {
                    parameters.setPreviewSize(best.width, best.height);
                }
                camera.setParameters(parameters);
            }
            Camera.Size applied = camera.getParameters().getPreviewSize();
            previewWidth = applied.width;
            previewHeight = applied.height;
            applyDisplayOrientation();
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

    /**
     * Watches how much light the sensor gets. A label in a dim corner, or a
     * lens that sees nothing at all, is the one failure no decoder can fix, so
     * the screen says which of the two it is and lights the flash by itself.
     */
    private void checkScene(byte[] data) {
        long now = System.currentTimeMillis();
        if (now - lastSceneCheck < 800) {
            return;
        }
        lastSceneCheck = now;

        int pixels = frameWidth > 0 && frameHeight > 0 ? frameWidth * frameHeight : data.length;
        int step = Math.max(1, pixels / 3000);
        long sum = 0;
        int samples = 0;
        for (int i = 0; i < pixels && i < data.length; i += step) {
            sum += data[i] & 0xFF;
            samples++;
        }
        int mean = (int) (sum / Math.max(1, samples));

        if (mean >= 25) {
            darkFrames = 0;
            return;
        }
        darkFrames++;
        if (!torch && !autoTorchTried && hasFlash()) {
            autoTorchTried = true;
            toggleTorch();
            hint.setText("الإضاءة ضعيفة — شغّلت الفلاش");
        } else if (darkFrames >= 4 && darkFrames % 4 == 0) {
            hint.setText("الكاميرا لا ترى شيئًا — وجّهها نحو اللابل ونظّف العدسة");
        }
    }

    private boolean hasFlash() {
        if (camera == null) {
            return false;
        }
        try {
            List<String> modes = camera.getParameters().getSupportedFlashModes();
            return modes != null && (modes.contains(Camera.Parameters.FLASH_MODE_TORCH)
                    || modes.contains(Camera.Parameters.FLASH_MODE_ON));
        } catch (Exception ignored) {
            return false;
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
            applyTorchStyle();
        } catch (Exception ignored) {
            // setting flash mode during a preview restart is harmless to ignore
        }
    }

    /** The torch pill: lit magenta while the flash is on, outlined while off. */
    private void applyTorchStyle() {
        torchButton.setText(torch ? "إطفاء" : "إضاءة");
        torchButton.setBackground(torch
                ? Palette.solid(Palette.MAGENTA, dp(24))
                : Palette.bordered(0x1FFFFFFF, dp(24), 0x66FFFFFF, dp(1)));
    }

    private Camera.Size pickSize(List<Camera.Size> sizes, int maxSide) {
        if (sizes == null || sizes.isEmpty()) {
            return null;
        }
        Camera.Size chosen = null;
        for (Camera.Size size : sizes) {
            if (size.width <= maxSide && size.height <= maxSide) {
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
        checkScene(data);
        synchronized (lock) {
            if (busy || pendingFrame != null) {
                return;
            }
            if (frameWidth <= 0 || frameHeight <= 0) {
                Camera.Size size = cam.getParameters().getPreviewSize();
                frameWidth = size.width;
                frameHeight = size.height;
            }
            // Reuse one buffer instead of copying the frame (up to 3 MB) every
            // call: the allocations were enough to make the scanner stutter on
            // garbage collection. The worker never reads it while busy is set.
            if (frameBuffer == null || frameBuffer.length != data.length) {
                frameBuffer = new byte[data.length];
            }
            System.arraycopy(data, 0, frameBuffer, 0, data.length);
            busy = true;
            pendingFrame = frameBuffer;
            lock.notifyAll();
        }
    }

    private void decode(byte[] data, int width, int height) {
        try {
            Result result = decoder.decode(data, width, height, frameRotation);
            if (result != null) {
                deliver(result);
            }
        } catch (Throwable ignored) {
            // frame too small or not decodable yet: keep scanning
        }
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
