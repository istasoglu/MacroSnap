package com.daghan.calories;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.googlecode.tesseract.android.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Runs the bundled (on-phone) text model on a photo. */
class Ocr {
    interface Done { void done(LabelParser.Result r, Throwable e); }
    private static final ExecutorService BG = Executors.newSingleThreadExecutor();
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());

    static void read(Context ctx, Uri uri, Done cb) {
        Context app = ctx.getApplicationContext();
        BG.execute(() -> {
            try {
                // ImageDecoder also applies the camera's rotation tag
                Bitmap bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.getContentResolver(), uri), (d, info, s) -> {
                    d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                    double k = Math.min(1, 2600.0 / Math.max(w, h));
                    d.setTargetSize(Math.max(1, (int) (w * k)), Math.max(1, (int) (h * k)));
                });
                TextRecognizer rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                rec.process(InputImage.fromBitmap(bmp, 0))
                        .addOnSuccessListener(BG, t -> {
                            LabelParser.Result r = null;
                            try { r = parse(app, bmp, t); } catch (Exception | OutOfMemoryError e) { android.util.Log.e("Ocr", "parse", e); }
                            LabelParser.Result res = r;
                            MAIN.post(() -> cb.done(res, null));
                        })
                        .addOnFailureListener(e -> cb.done(null, e))
                        .addOnCompleteListener(x -> rec.close());
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.e("Ocr", "read", e);
                MAIN.post(() -> cb.done(null, e));
            }
        });
    }

    private static LabelParser.Result parse(Context ctx, Bitmap bmp, Text t) throws java.io.IOException {
        LabelParser.Result r = latin(t);
        return complete(r) ? r : withCyrillic(ctx, bmp, t, r);
    }

    static LabelParser.Result latin(Text t) { return new LabelParser().parse(words(t, angle(t))); }
    static boolean complete(LabelParser.Result r) { return r.kcal != null && r.protein != null && !r.suspicious; }

    /** Returns r itself when Cyrillic reading didn't help. */
    static LabelParser.Result withCyrillic(Context ctx, Bitmap bmp, Text t, LabelParser.Result r) throws java.io.IOException {
        double a = angle(t);
        List<LabelParser.Word> ws = words(t, a);
        if (ws.isEmpty()) return r;
        // Not a Latin-script label (or a bad photo): look for Cyrillic words on a straightened copy.
        a += Math.atan(LabelParser.tilt(ws));
        List<LabelParser.Word> cyr = cyrillic(ctx, bmp, a);
        if (cyr.isEmpty()) return r;
        LabelParser.Result c = new LabelParser().parse(LabelParser.merge(words(t, a), cyr));
        return score(c) >= score(r) ? c : r;
    }

    private static int score(LabelParser.Result r) {
        return (r.kcal != null ? 4 : 0) + (r.protein != null ? 4 : 0) + (r.per != null ? 1 : 0) - (r.suspicious ? 2 : 0);
    }

    private static List<LabelParser.Word> cyrillic(Context ctx, Bitmap bmp, double a) throws java.io.IOException {
        File f = new File(ctx.getFilesDir(), "tessdata/bul.traineddata");
        if (!f.exists()) {
            f.getParentFile().mkdirs();
            File tmp = new File(f.getPath() + ".tmp");
            try (InputStream in = ctx.getAssets().open("tessdata/bul.traineddata")) {
                java.nio.file.Files.copy(in, tmp.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            if (!tmp.renameTo(f)) throw new java.io.IOException("rename");
        }
        Matrix m = new Matrix();
        m.setRotate((float) -Math.toDegrees(a));
        RectF box = new RectF(0, 0, bmp.getWidth(), bmp.getHeight());
        m.mapRect(box);
        m.postTranslate(-box.left, -box.top);
        Bitmap up = Bitmap.createBitmap((int) Math.ceil(box.width()), (int) Math.ceil(box.height()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(up);
        c.drawColor(Color.GRAY);
        c.drawBitmap(bmp, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        List<LabelParser.Word> out = new ArrayList<>();
        TessBaseAPI tess = new TessBaseAPI();
        try {
            if (!tess.init(ctx.getFilesDir().getPath(), "bul")) return out;
            tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT);
            tess.setImage(up);
            tess.getUTF8Text();
            ResultIterator it = tess.getResultIterator();
            if (it == null) return out;
            it.begin();
            do {
                String s = it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD);
                Rect b = it.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD);
                if (s != null && b != null && LabelParser.cyrillic(s) && !s.matches(".*\\d.*") && it.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD) > 30)
                    out.add(new LabelParser.Word(s, b.exactCenterX() + box.left, b.exactCenterY() + box.top, b.width(), b.height()));
            } while (it.next(TessBaseAPI.PageIteratorLevel.RIL_WORD));
            it.delete();
        } finally {
            tess.recycle();
            up.recycle();
        }
        return out;
    }

    private static double angle(Text t) {
        List<Double> angles = new ArrayList<>();
        for (Text.TextBlock b : t.getTextBlocks()) for (Text.Line l : b.getLines()) if (l.getText().length() > 3) angles.add(Math.toRadians(l.getAngle()));
        Collections.sort(angles);
        return angles.isEmpty() ? 0 : angles.get(angles.size() / 2);
    }

    static List<LabelParser.Word> words(Text t, double a) {
        double cos = Math.cos(-a), sin = Math.sin(-a);
        List<LabelParser.Word> out = new ArrayList<>();
        for (Text.TextBlock b : t.getTextBlocks()) for (Text.Line l : b.getLines()) for (Text.Element e : l.getElements()) {
            Point[] p = e.getCornerPoints();
            if (p == null || p.length < 4) continue;
            double cx = 0, cy = 0;
            for (Point q : p) { cx += q.x / 4.0; cy += q.y / 4.0; }
            double w = Math.hypot(p[1].x - p[0].x, p[1].y - p[0].y), h = Math.hypot(p[3].x - p[0].x, p[3].y - p[0].y);
            out.add(new LabelParser.Word(e.getText(), cx * cos - cy * sin, cx * sin + cy * cos, w, h));
        }
        return out;
    }
}
