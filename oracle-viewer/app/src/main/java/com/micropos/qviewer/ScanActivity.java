package com.micropos.qviewer;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.Camera;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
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
 */
public class ScanActivity extends Activity implements SurfaceHolder.Callback, Camera.PreviewCallback {

    public static final String EXTRA_CODE = "code";
    public static final String EXTRA_FORMAT = "format";

    private static final int REQ_CAMERA = 201;

    private SurfaceView preview;
    private Camera camera;
    private TextView hint;
    private MultiFormatReader reader;

    private Thread worker;
    private final Object lock = new Object();
    private byte[] pendingFrame;
    private int frameWidth;
    private int frameHeight;
    private boolean busy;
    private boolean stopped;
    private boolean delivered;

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

        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
        }
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private FrameLayout buildScreen() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);

        preview = new SurfaceView(this);
        preview.getHolder().addCallback(this);
        root.addView(preview, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(0xCC000000);
        bar.setPadding(dp(16), dp(12), dp(16), dp(12));

        hint = new TextView(this);
        hint.setText("وجّه الكاميرا نحو الباركود");
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        hint.setGravity(Gravity.CENTER);
        bar.addView(hint);

        TextView cancel = new TextView(this);
        cancel.setText("إلغاء");
        cancel.setTextColor(0xFF7FD4FF);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(0, dp(8), 0, 0);
        cancel.setOnClickListener(new android.view.View.OnClickListener() {
            public void onClick(android.view.View v) {
                setResult(RESULT_CANCELED);
                finish();
            }
        });
        bar.addView(cancel);

        FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barParams.gravity = Gravity.BOTTOM;
        root.addView(bar, barParams);

        return root;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] granted) {
        if (code == REQ_CAMERA && (granted.length == 0 || granted[0] != PackageManager.PERMISSION_GRANTED)) {
            hint.setText("إذن الكاميرا مرفوض — فعّله من إعدادات التطبيق");
        }
    }

    public void surfaceCreated(SurfaceHolder holder) {
        openCamera(holder);
    }

    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        if (camera != null) {
            camera.setDisplayOrientation(90);
        }
    }

    public void surfaceDestroyed(SurfaceHolder holder) {
        releaseCamera();
    }

    private void openCamera(SurfaceHolder holder) {
        if (camera != null || Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        try {
            camera = Camera.open();
            if (camera == null) {
                hint.setText("تعذر فتح الكاميرا");
                return;
            }
            Camera.Parameters parameters = camera.getParameters();
            Camera.Size best = pickSize(parameters.getSupportedPreviewSizes());
            if (best != null) {
                parameters.setPreviewSize(best.width, best.height);
            }
            List<String> focusModes = parameters.getSupportedFocusModes();
            if (focusModes != null && focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                parameters.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            }
            camera.setParameters(parameters);
            camera.setDisplayOrientation(90);
            camera.setPreviewDisplay(holder);
            camera.startPreview();
            camera.setPreviewCallback(this);
        } catch (Exception error) {
            hint.setText("تعذر فتح الكاميرا: " + error.getClass().getSimpleName());
            releaseCamera();
            return;
        }
        startWorker();
    }

    private Camera.Size pickSize(List<Camera.Size> sizes) {
        if (sizes == null) {
            return null;
        }
        Camera.Size chosen = null;
        for (Camera.Size size : sizes) {
            if (size.width <= 1280 && size.height <= 1280) {
                if (chosen == null || size.width * size.height > chosen.width * chosen.height) {
                    chosen = size;
                }
            }
        }
        return chosen != null ? chosen : sizes.get(0);
    }

    private void startWorker() {
        stopped = false;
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
        if (data == null || delivered || cam == null) {
            return;
        }
        Camera.Size size = cam.getParameters().getPreviewSize();
        synchronized (lock) {
            if (busy) {
                return;
            }
            busy = true;
            pendingFrame = Arrays.copyOf(data, data.length);
            frameWidth = size.width;
            frameHeight = size.height;
            lock.notifyAll();
        }
    }

    private void decode(byte[] data, int width, int height) {
        try {
            LuminanceSource source =
                    new PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false);
            Result result = tryDecode(source);
            if (result == null && source.isRotateSupported()) {
                LuminanceSource rotated = source.rotateCounterClockwise();
                result = tryDecode(rotated);
                if (result == null) {
                    result = tryDecode(rotated.rotateCounterClockwise());
                }
            }
            if (result != null) {
                deliver(result);
            }
        } catch (Exception ignored) {
            // frame too small or not decodable yet: keep scanning
        }
    }

    private Result tryDecode(LuminanceSource source) {
        try {
            BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
            return reader.decodeWithState(bitmap);
        } catch (Exception notFound) {
            reader.reset();
            return null;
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
        if (camera != null) {
            try {
                camera.setPreviewCallback(null);
                camera.stopPreview();
            } catch (Exception ignored) {
            }
            try {
                camera.release();
            } catch (Exception ignored) {
            }
            camera = null;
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
