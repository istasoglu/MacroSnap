package com.daghan.calories;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.*;
import android.util.Size;
import android.view.*;
import android.widget.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.util.*;
import java.util.concurrent.*;

/** Live label scanner: reads sharp camera frames one after another until they agree. */
public class ScanActivity extends Activity implements TextureView.SurfaceTextureListener {
    private TextureView view;
    private TextView status;
    private Button use, light;
    private FrameLayout root;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private CaptureRequest.Builder req;
    private Size size = new Size(1920, 1080);
    private Surface surface;
    private String cameraId;
    private boolean torch, resumed, busy, finished, opening;
    private final Votes votes = new Votes();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final TextRecognizer rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
    private final ArrayDeque<Double> recent = new ArrayDeque<>();
    private int skipped;
    private volatile int misses; // frames in a row that plain reading couldn't make sense of (bg thread)

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle s) {
        super.onCreate(s);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        view = new TextureView(this);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(dp(16), dp(14), dp(16), dp(16));
        bottom.setBackgroundColor(0xCC101418);
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(17);
        status.setText("Point at the nutrition table");
        bottom.addView(status);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(10), 0, 0);
        Button cancel = btn("Cancel", 0xFF27303A, Color.WHITE);
        cancel.setOnClickListener(v -> finish());
        light = btn("Light", 0xFF27303A, Color.WHITE);
        light.setOnClickListener(v -> { torch = !torch; request(); });
        use = btn("Use this", 0xFF4ADE80, 0xFF06210F);
        use.setEnabled(false);
        use.setAlpha(.4f);
        use.setOnClickListener(v -> deliver());
        for (Button b : new Button[]{cancel, light, use}) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(50), 1);
            p.setMargins(dp(4), 0, dp(4), 0);
            row.addView(b, p);
        }
        bottom.addView(row);
        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            bottom.setPadding(dp(16), dp(14), dp(16), dp(16) + in.getSystemWindowInsetBottom());
            return in;
        });
        setContentView(root);
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> main.post(this::fit));
        view.setSurfaceTextureListener(this);
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
    }

    private Button btn(String s, int bgc, int fg) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(fg);
        b.setTextSize(16);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bgc);
        g.setCornerRadius(dp(14));
        b.setBackground(g);
        b.setStateListAnimator(null);
        return b;
    }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] g) {
        if (g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) open();
        else if (g.length > 0) {
            Toast.makeText(this, "Camera permission is needed for live scanning. You can still use a gallery photo.", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override protected void onResume() { super.onResume(); resumed = true; open(); main.postDelayed(tick, 400); }
    @Override protected void onPause() {
        resumed = false;
        main.removeCallbacks(tick);
        close();
        super.onPause();
    }
    @Override protected void onDestroy() {
        bg.execute(rec::close);
        bg.shutdown();
        super.onDestroy();
    }

    // ---- camera ----
    private void open() {
        if (!resumed || camera != null || opening || !view.isAvailable() || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            CameraManager m = getSystemService(CameraManager.class);
            cameraId = null;
            for (String id : m.getCameraIdList()) {
                Integer f = m.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                if (cameraId == null || f != null && f == CameraCharacteristics.LENS_FACING_BACK) {
                    cameraId = id;
                    if (f != null && f == CameraCharacteristics.LENS_FACING_BACK) break;
                }
            }
            if (cameraId == null) { fail(); return; }
            CameraCharacteristics ch = m.getCameraCharacteristics(cameraId);
            StreamConfigurationMap map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size best = null;
            for (Size s : map.getOutputSizes(SurfaceTexture.class))
                if (s.getWidth() <= 2000 && s.getHeight() <= 1500 && (best == null || (long) s.getWidth() * s.getHeight() > (long) best.getWidth() * best.getHeight())) best = s;
            if (best != null) size = best;
            light.setVisibility(Boolean.TRUE.equals(ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)) ? View.VISIBLE : View.GONE);
            fit();
            opening = true;
            m.openCamera(cameraId, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice d) {
                    opening = false;
                    if (!resumed) { d.close(); return; }
                    camera = d;
                    start(ch);
                }
                @Override public void onDisconnected(CameraDevice d) { opening = false; d.close(); if (camera == d) camera = null; }
                @Override public void onError(CameraDevice d, int e) { opening = false; d.close(); if (camera == d) camera = null; if (resumed) fail(); }
            }, main);
        } catch (CameraAccessException | RuntimeException e) {
            opening = false;
            android.util.Log.e("Scan", "open", e);
            fail();
        }
    }

    private void start(CameraCharacteristics ch) {
        try {
            SurfaceTexture st = view.getSurfaceTexture();
            if (st == null) return;
            st.setDefaultBufferSize(size.getWidth(), size.getHeight());
            surface = new Surface(st);
            req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            req.addTarget(surface);
            int[] af = ch.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
            if (af != null) for (int mode : af) if (mode == CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) req.set(CaptureRequest.CONTROL_AF_MODE, mode);
            camera.createCaptureSession(Collections.singletonList(surface), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession s) { if (camera == null) return; session = s; request(); }
                @Override public void onConfigureFailed(CameraCaptureSession s) { fail(); }
            }, main);
        } catch (CameraAccessException | RuntimeException e) {
            android.util.Log.e("Scan", "start", e);
            fail();
        }
    }

    private void request() {
        if (session == null) return;
        try {
            req.set(CaptureRequest.FLASH_MODE, torch ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
            session.setRepeatingRequest(req.build(), null, main);
        } catch (CameraAccessException | RuntimeException e) { android.util.Log.w("Scan", "request", e); }
    }

    private void close() {
        if (session != null) { session.close(); session = null; }
        if (camera != null) { camera.close(); camera = null; }
        if (surface != null) { surface.release(); surface = null; }
    }

    private void fail() {
        Toast.makeText(this, "Couldn't open the camera", Toast.LENGTH_LONG).show();
        finish();
    }

    /** Portrait-locked, so the preview is the sensor image turned on its side. */
    private void fit() {
        int w = root.getWidth(), h = root.getHeight();
        if (w == 0) return;
        int vh = w * size.getWidth() / size.getHeight(), vw = w;
        if (vh > h) { vh = h; vw = h * size.getHeight() / size.getWidth(); }
        ViewGroup.LayoutParams p = view.getLayoutParams();
        if (p.width != vw || p.height != vh) view.setLayoutParams(new FrameLayout.LayoutParams(vw, vh, Gravity.CENTER_HORIZONTAL | Gravity.TOP));
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { open(); }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {}
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { return true; }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture s) {}

    // ---- reading ----
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!resumed || finished) return;
            if (!busy && session != null) grab();
            main.postDelayed(this, 120);
        }
    };

    private void grab() {
        Bitmap bmp = view.getBitmap(size.getHeight(), size.getWidth());
        if (bmp == null) return;
        busy = true;
        bg.execute(() -> {
            double sharp = sharpness(bmp);
            List<Double> sorted = new ArrayList<>(recent);
            Collections.sort(sorted);
            recent.add(sharp);
            if (recent.size() > 12) recent.poll();
            // Only bother with frames at least as clear as a typical recent one; never skip more than 4 in a row.
            boolean blurry = sorted.size() >= 4 && sharp < sorted.get(sorted.size() / 2) * 0.85 && skipped < 4;
            if (blurry) { skipped++; main.post(() -> busy = false); return; }
            skipped = 0;
            rec.process(InputImage.fromBitmap(bmp, 0)).addOnCompleteListener(bg, task -> {
                LabelParser.Result r = null;
                int weight = 2;
                try {
                    if (task.isSuccessful()) {
                        Text t = task.getResult();
                        r = Ocr.latin(t);
                        boolean good = Ocr.complete(r);
                        misses = good ? 0 : misses + 1;
                        // Text is visible but makes no sense: maybe Cyrillic. Slow, so not on every frame.
                        if (!good && misses >= 3 && misses % 3 == 0 && t.getText().length() > 30) {
                            LabelParser.Result c = Ocr.withCyrillic(getApplicationContext(), bmp, t, r);
                            if (c != r) { r = c; weight = 3; }
                        }
                    }
                } catch (Exception | OutOfMemoryError e) { android.util.Log.e("Scan", "read", e); }
                votes.add(r, weight);
                main.post(this::update);
            });
        });
    }

    private void update() {
        busy = false;
        if (finished || !resumed) return;
        if (votes.done()) { deliver(); return; }
        LabelParser.Result r = votes.best();
        boolean any = r.kcal != null || r.protein != null;
        use.setEnabled(any);
        use.setAlpha(any ? 1 : .4f);
        status.setText(!any ? "Point at the nutrition table" : "Checking…  " + (r.kcal == null ? "? " : MainActivity.fmt(r.kcal)) + " kcal, "
                + (r.protein == null ? "?" : MainActivity.fmt(r.protein)) + " g protein" + (r.per == null ? "" : " per " + MainActivity.fmt(r.per) + " g"));
    }

    private void deliver() {
        if (finished) return;
        finished = true;
        LabelParser.Result r = votes.best();
        if (votes.done() && Build.VERSION.SDK_INT >= 30) view.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        Intent d = new Intent();
        if (r.kcal != null) d.putExtra("kcal", r.kcal.doubleValue());
        if (r.protein != null) d.putExtra("protein", r.protein.doubleValue());
        if (r.per != null) d.putExtra("per", r.per.doubleValue());
        d.putExtra("suspicious", r.suspicious);
        d.putExtra("sure", votes.done());
        setResult(RESULT_OK, d);
        finish();
    }

    /** Variance of the Laplacian on a small grey sample of the middle: higher is crisper. */
    static double sharpness(Bitmap b) {
        int w = Math.min(480, b.getWidth() - 2), h = Math.min(480, b.getHeight() - 2);
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, (b.getWidth() - w) / 2, (b.getHeight() - h) / 2, w, h);
        int[] g = new int[w * h];
        for (int i = 0; i < px.length; i++) g[i] = ((px[i] >> 16 & 255) * 3 + (px[i] >> 8 & 255) * 6 + (px[i] & 255)) / 10;
        double sum = 0, sq = 0;
        int n = 0;
        for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) {
            int i = y * w + x;
            double l = 4 * g[i] - g[i - 1] - g[i + 1] - g[i - w] - g[i + w];
            sum += l;
            sq += l * l;
            n++;
        }
        return sq / n - (sum / n) * (sum / n);
    }
}
