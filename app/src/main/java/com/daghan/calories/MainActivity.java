package com.daghan.calories;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.text.method.DigitsKeyListener;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final int BG = 0xFF101418, CARD = 0xFF1A2027, TEXT = 0xFFF1F5F9, MUTED = 0xFF9AA5B1, GREEN = 0xFF4ADE80, RED = 0xFFF87171, BLUE = 0xFF60A5FA;
    private static final int CAMERA = 1, GALLERY = 2, PHOTO = 3;
    private Db.Entry photoFor;

    private Db db;
    private SharedPreferences prefs;
    private LocalDate day = LocalDate.now(), seenToday = LocalDate.now();
    private TextView dateView, leftView, kcalView, protView, weightView;
    private ProgressBar kcalBar, protBar;
    private LinearLayout list;
    private WeightChart chart;
    private ProgressDialog busy;
    private static volatile FoodSearch foods;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<Dialog> screens = new ArrayList<>();
    private Runnable savedChanged = () -> {};

    static String fmt(double d) {
        double r = Math.round(d * 10) / 10.0;
        return r == Math.rint(r) ? String.valueOf((long) r) : String.valueOf(r);
    }
    static Double num(EditText e) {
        try {
            double d = Double.parseDouble(e.getText().toString().trim().replace(',', '.'));
            return d >= 0 && d < 100000 ? Double.valueOf(d) : null;
        } catch (NumberFormatException x) { return null; }
    }
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle s) {
        super.onCreate(s);
        db = new Db(this);
        prefs = getSharedPreferences("goals", MODE_PRIVATE);
        if (s != null) day = LocalDate.ofEpochDay(s.getLong("day"));
        build();
        refresh();
    }
    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); o.putLong("day", day.toEpochDay()); }
    @Override protected void onResume() {
        super.onResume();
        LocalDate now = LocalDate.now(); // left open overnight: move on to the new day
        if (!now.equals(seenToday)) { if (day.equals(seenToday)) day = now; seenToday = now; refresh(); }
    }
    @Override protected void onDestroy() {
        if (busy != null) busy.dismiss();
        closeScreens();
        worker.shutdownNow();
        db.close();
        super.onDestroy();
    }

    // ---- screen ----
    private void build() {
        ScrollView sc = new ScrollView(this);
        sc.setBackgroundColor(BG);
        insets(sc, 0);
        LinearLayout root = col();
        root.setPadding(dp(16), dp(8), dp(16), dp(24));
        sc.addView(root);

        LinearLayout top = row();
        Button prev = btn("‹", CARD, TEXT, v -> { day = day.minusDays(1); refresh(); });
        prev.setContentDescription("Previous day");
        top.addView(prev, new LinearLayout.LayoutParams(dp(52), dp(48)));
        dateView = text("", 18, TEXT, true);
        dateView.setGravity(Gravity.CENTER);
        dateView.setOnClickListener(v -> new DatePickerDialog(this, (p, y, m, d) -> { day = LocalDate.of(y, m + 1, d); refresh(); }, day.getYear(), day.getMonthValue() - 1, day.getDayOfMonth()).show());
        top.addView(dateView, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button next = btn("›", CARD, TEXT, v -> { day = day.plusDays(1); refresh(); });
        next.setContentDescription("Next day");
        top.addView(next, new LinearLayout.LayoutParams(dp(52), dp(48)));
        root.addView(top);

        LinearLayout c = card(root);
        c.setOnClickListener(v -> goals());
        leftView = text("", 40, GREEN, true); c.addView(leftView);
        kcalView = text("", 15, TEXT, false); c.addView(kcalView);
        kcalBar = bar(GREEN); c.addView(kcalBar, new LinearLayout.LayoutParams(-1, dp(14)));
        protView = text("", 15, TEXT, false); protView.setPadding(0, dp(10), 0, 0); c.addView(protView);
        protBar = bar(BLUE); c.addView(protBar, new LinearLayout.LayoutParams(-1, dp(14)));
        TextView hint = text("Tap here to change your goals", 12, MUTED, false); hint.setPadding(0, dp(8), 0, 0); c.addView(hint);

        root.addView(btn("📷  Scan nutrition label", GREEN, 0xFF06210F, v -> scan()), lp(12, 56));
        LinearLayout one = row();
        LinearLayout.LayoutParams a1 = new LinearLayout.LayoutParams(0, dp(50), 1); a1.rightMargin = dp(8);
        one.addView(btn("🔍  Search foods", CARD, TEXT, v -> searchFoods()), a1);
        one.addView(btn("★  Saved foods", CARD, TEXT, v -> myFoods()), new LinearLayout.LayoutParams(0, dp(50), 1));
        root.addView(one, lp(8, -2));
        LinearLayout two = row();
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, dp(50), 1); a.rightMargin = dp(8);
        two.addView(btn("+  Add manually", CARD, TEXT, v -> manual(null)), a);
        two.addView(btn("↻  Eat again", CARD, TEXT, v -> again()), new LinearLayout.LayoutParams(0, dp(50), 1));
        root.addView(two, lp(8, -2));

        LinearLayout f = card(root);
        f.addView(text("Food", 17, TEXT, true));
        list = col(); f.addView(list);

        LinearLayout w = card(root);
        w.addView(text("Weight", 17, TEXT, true));
        weightView = text("", 15, MUTED, false); weightView.setPadding(0, dp(4), 0, dp(8)); w.addView(weightView);
        chart = new WeightChart(this);
        w.addView(chart, new LinearLayout.LayoutParams(-1, dp(170)));
        w.addView(btn("Enter weight", 0xFF27303A, TEXT, v -> weight()), lp(8, 50));
        setContentView(sc);
    }

    private void refresh() {
        LocalDate now = LocalDate.now();
        dateView.setText(day.equals(now) ? "Today" : day.equals(now.minusDays(1)) ? "Yesterday" : day.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)));
        double k = 0, p = 0;
        list.removeAllViews();
        List<Db.Entry> es = db.day(day.toEpochDay());
        for (Db.Entry e : es) {
            k += e.kcal; p += e.protein;
            item(list, e.name, (e.grams != null ? fmt(e.grams) + " g · " : "") + fmt(e.protein) + " g protein", Math.round(e.kcal) + " kcal",
                    v -> { if (e.grams == null) manual(e); else food(e, "Edit food", null); });
        }
        if (es.isEmpty()) list.addView(text("Nothing added yet", 14, MUTED, false));
        int gk = prefs.getInt("kcal", 2000), gp = prefs.getInt("protein", 120);
        long left = gk - Math.round(k);
        leftView.setText(left >= 0 ? left + " left" : -left + " over");
        leftView.setTextColor(left >= 0 ? GREEN : RED);
        kcalView.setText(Math.round(k) + " / " + gk + " kcal");
        protView.setText(fmt(p) + " / " + gp + " g protein");
        kcalBar.setProgress((int) Math.min(1000, k * 1000 / Math.max(1, gk)));
        kcalBar.setProgressTintList(ColorStateList.valueOf(left >= 0 ? GREEN : RED));
        protBar.setProgress((int) Math.min(1000, p * 1000 / Math.max(1, gp)));

        TreeMap<Long, Double> w = db.weights();
        chart.set(w);
        if (w.isEmpty()) { weightView.setText("No weight entered yet"); return; }
        double last = w.lastEntry().getValue(), diff = last - w.firstEntry().getValue();
        String s = "Latest: " + fmt(last) + " kg (" + LocalDate.ofEpochDay(w.lastKey()).format(SHORT) + ")";
        if (w.size() > 1) s += "\n" + (diff <= 0 ? "Lost " : "Gained ") + fmt(Math.abs(diff)) + " kg since " + LocalDate.ofEpochDay(w.firstKey()).format(SHORT);
        float goal = prefs.getFloat("goalKg", 0);
        if (goal > 0) s += "\n" + (last > goal ? fmt(last - goal) + " kg to your goal of " + fmt(goal) + " kg" : "Goal of " + fmt(goal) + " kg reached 🎉");
        weightView.setText(s);
    }

    // ---- scanning ----
    private boolean scanSave; // scan started from Saved foods → result is saved, not eaten
    private void scan() { scan(false); }
    private void scan(boolean save) {
        scanSave = save;
        new AlertDialog.Builder(this).setTitle("Scan nutrition label")
                .setItems(new String[]{"Live camera", "Choose from gallery"}, (d, i) -> {
                    try {
                        if (i == 0) {
                            startActivityForResult(new Intent(this, ScanActivity.class), CAMERA);
                        } else startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), GALLERY);
                    } catch (ActivityNotFoundException e) { toast("No app found for that on this phone"); }
                }).show();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        if (data == null) return;
        if (req == PHOTO) { if (photoFor != null && data.getData() != null) setPhoto(photoFor, data.getData()); photoFor = null; return; }
        if (req == CAMERA) {
            LabelParser.Result r = new LabelParser.Result();
            if (data.hasExtra("kcal")) r.kcal = data.getDoubleExtra("kcal", 0);
            if (data.hasExtra("protein")) r.protein = data.getDoubleExtra("protein", 0);
            if (data.hasExtra("per")) r.per = data.getDoubleExtra("per", 0);
            r.suspicious = data.getBooleanExtra("suspicious", false);
            scanned(r, !data.getBooleanExtra("sure", false));
            return;
        }
        Uri uri = data.getData();
        if (uri == null) return;
        busy = ProgressDialog.show(this, null, "Reading label…", true, false);
        Ocr.read(this, uri, (r, err) -> {
            if (isFinishing() || isDestroyed()) return;
            if (busy != null) { busy.dismiss(); busy = null; }
            scanned(r, false);
        });
    }

    private void scanned(LabelParser.Result r, boolean unsure) {
            Db.Entry en = new Db.Entry();
            en.name = "";
            String note;
            if (r == null || r.kcal == null && r.protein == null) {
                note = "⚠ Couldn't read the label. Type the numbers in, or cancel and try a closer, straighter photo.";
                en.per = 100.0;
            } else {
                en.kcalPer = r.kcal; en.protPer = r.protein; en.per = r.per;
                List<String> miss = new ArrayList<>();
                if (r.kcal == null) miss.add("the calories");
                if (r.protein == null) miss.add("the protein");
                if (r.per == null) miss.add("how many grams the label values are for");
                note = !miss.isEmpty() ? "⚠ Couldn't find " + String.join(" or ", miss) + ". Please fill it in."
                        : r.suspicious ? "⚠ These numbers don't add up. Check them against the label."
                        : unsure ? "⚠ Not fully sure about these. Check them against the label."
                        : "Check these match the label.";
            }
            en.saved = scanSave;
            food(en, scanSave ? "New food" : "Scanned food", note);
    }

    // ---- food database and saved foods ----
    private void insets(View v0, int extra) {
        v0.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | (extra > 0 ? WindowInsets.Type.ime() : 0));
                v.setPadding(i.left + extra, i.top, i.right + extra, i.bottom);
            } else v.setPadding(in.getSystemWindowInsetLeft() + extra, in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight() + extra, in.getSystemWindowInsetBottom());
            return in;
        });
    }

    /** Full-screen page on top of the main one. */
    private LinearLayout page(String title, boolean keyboard) {
        Dialog d = new Dialog(this, android.R.style.Theme_Material_NoActionBar);
        LinearLayout root = col();
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), 0, dp(16), 0);
        insets(root, dp(16));
        LinearLayout top = row();
        Button back = btn("‹", CARD, TEXT, v -> d.dismiss());
        back.setContentDescription("Back");
        top.addView(back, new LinearLayout.LayoutParams(dp(52), dp(48)));
        TextView t = text(title, 20, TEXT, true); t.setPadding(dp(14), 0, 0, 0);
        top.addView(t);
        root.addView(top, lp(8, -2));
        d.setContentView(root, new ViewGroup.LayoutParams(-1, -1));
        Window w = d.getWindow();
        w.setLayout(-1, -1);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | (keyboard ? WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE : WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN));
        screens.add(d);
        d.setOnDismissListener(x -> screens.remove(d));
        d.show();
        return root;
    }
    private void closeScreens() { for (Dialog d : new ArrayList<>(screens)) d.dismiss(); }

    private LinearLayout item(LinearLayout to, String name, String sub, String right, View.OnClickListener l) {
        LinearLayout r = row();
        r.setPadding(0, dp(10), 0, dp(10));
        LinearLayout c = col();
        c.addView(text(name, 16, TEXT, false));
        c.addView(text(sub, 13, MUTED, false));
        r.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        TextView k = text(right, 16, TEXT, true); k.setPadding(dp(10), 0, 0, 0);
        r.addView(k);
        r.setOnClickListener(l);
        to.addView(r);
        return r;
    }
    private LinearLayout scrolling(LinearLayout root) {
        ScrollView sv = new ScrollView(this);
        LinearLayout c = col(); c.setPadding(0, dp(8), 0, dp(16));
        sv.addView(c);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        return c;
    }

    private void searchFoods() { searchFoods(false); }
    private void searchFoods(boolean save) {
        LinearLayout root = page("Search foods", true);
        EditText q = new EditText(this);
        q.setSingleLine();
        q.setHint("chicken breast 200 g");
        q.setContentDescription("Search foods");
        q.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        root.addView(q, lp(8, -2));
        LinearLayout out = scrolling(root);
        String help = "Type a food and how many grams. Names are in English.\n\nSmall spelling mistakes are fine.";
        out.addView(text(help, 14, MUTED, false));
        q.setOnEditorActionListener((v, a, e) -> {
            ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(q.getWindowToken(), 0);
            return true;
        });
        int[] turn = {0};
        Handler main = new Handler(Looper.getMainLooper());
        Runnable go = () -> {
            int me = ++turn[0];
            FoodSearch.Query query = FoodSearch.parse(q.getText().toString());
            worker.execute(() -> {
                if (me != turn[0]) return;
                List<FoodSearch.Food> found;
                try {
                    if (foods == null) try (java.io.Reader r = new java.io.InputStreamReader(getAssets().open("foods.txt"), java.nio.charset.StandardCharsets.UTF_8)) { foods = FoodSearch.load(r); }
                    found = foods.find(query.text, 40);
                } catch (java.io.IOException e) { found = new ArrayList<>(); }
                List<FoodSearch.Food> res = found;
                main.post(() -> {
                    if (me != turn[0] || isDestroyed()) return;
                    out.removeAllViews();
                    ((ScrollView) out.getParent()).scrollTo(0, 0);
                    if (query.text.trim().isEmpty()) { out.addView(text(help, 14, MUTED, false)); return; }
                    if (res.isEmpty()) { out.addView(text("Nothing found. Try fewer words, or scan the label.", 14, MUTED, false)); return; }
                    double g = query.grams == null ? 100 : query.grams;
                    for (FoodSearch.Food f : res)
                        item(out, f.name, fmt(g) + " g · " + fmt(f.value(1) * g / 100) + " g protein", Math.round(f.value(0) * g / 100) + " kcal", v -> {
                            Db.Entry e = new Db.Entry();
                            e.name = f.name; e.n = f.nutrients; e.grams = g; e.per = 100.0; e.kcalPer = f.value(0); e.protPer = f.value(1);
                            e.saved = save;
                            food(e, save ? "New food" : "Food", f.name);
                        });
                });
            });
        };
        watch(q, () -> { main.removeCallbacks(go); turn[0]++; main.postDelayed(go, 150); });
        go.run(); // loads the database
        q.requestFocus();
    }

    private void myFoods() {
        LinearLayout root = page("Saved foods", false);
        root.addView(btn("+  New food", GREEN, 0xFF06210F, v -> new AlertDialog.Builder(this).setTitle("New food")
                .setItems(new String[]{"Find in food database", "Scan nutrition label", "Type the numbers"}, (d, i) -> {
                    if (i == 0) { searchFoods(true); return; }
                    if (i == 1) { scan(true); return; }
                    Db.Entry e = new Db.Entry();
                    e.saved = true; e.per = 100.0;
                    food(e, "New food", null);
                }).show()), lp(12, 52));
        LinearLayout out = scrolling(root);
        savedChanged = () -> {
            out.removeAllViews();
            List<Db.Entry> es = db.saved();
            if (es.isEmpty()) out.addView(text("No saved foods yet. Add one here, or press “Save food” on any food. Tap the picture square to add a photo.", 14, MUTED, false));
            for (Db.Entry e : es) {
                LinearLayout r = row();
                r.setBackground(round(CARD));
                r.setPadding(dp(10), dp(10), dp(10), dp(10));
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.topMargin = dp(10);
                out.addView(r, rp);
                r.addView(thumb(e), new LinearLayout.LayoutParams(dp(96), dp(96)));
                LinearLayout c = col(); c.setPadding(dp(14), 0, dp(6), 0);
                TextView nm = text(e.name, 16, TEXT, true); nm.setMaxLines(2); nm.setEllipsize(TextUtils.TruncateAt.END); c.addView(nm);
                if (e.grams != null) c.addView(text(fmt(e.grams) + " g serving", 12, MUTED, false));
                c.addView(macro(Math.round(e.kcal) + " kcal", GREEN));
                c.addView(macro(fmt(e.protein) + " g protein", BLUE));
                c.addView(macro(e.carbs == null ? "carbs –" : fmt(e.carbs) + " g carbs", 0xFFFBBF24));
                r.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
                r.setOnClickListener(v -> {
                    Db.Entry n = new Db.Entry();
                    n.name = e.name; n.n = e.n; n.kcal = e.kcal; n.protein = e.protein; n.grams = e.grams; n.per = e.per; n.kcalPer = e.kcalPer; n.protPer = e.protPer;
                    n.carbs = e.carbs; n.carbsPer = e.carbsPer; n.photo = e.photo;
                    if (e.grams != null) food(n, e.name, null); else manual(n);
                });
                Button ed = btn("✎", 0xFF27303A, TEXT, v -> { if (e.grams != null) food(e, "Edit saved food", null); else manual(e); });
                ed.setContentDescription("Edit " + e.name);
                r.addView(ed, new LinearLayout.LayoutParams(dp(44), dp(44)));
            }
        };
        savedChanged.run();
    }
    private TextView macro(String s, int color) { TextView t = text(s, 14, color, true); t.setPadding(0, dp(2), 0, 0); return t; }
    /** Square photo of a saved food; tap it to pick a picture from the gallery. */
    private View thumb(Db.Entry e) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(round(0xFF27303A));
        box.setClipToOutline(true);
        android.graphics.Bitmap bm = e.photo == null ? null : android.graphics.BitmapFactory.decodeFile(e.photo);
        if (bm != null) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(bm);
            box.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else {
            TextView t = text("📷\nAdd photo", 12, MUTED, false);
            t.setGravity(Gravity.CENTER);
            box.addView(t, new FrameLayout.LayoutParams(-1, -1));
        }
        box.setContentDescription((bm == null ? "Add photo of " : "Change photo of ") + e.name);
        box.setOnClickListener(v -> {
            photoFor = e;
            Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
            try { startActivityForResult(Intent.createChooser(i, "Food photo"), PHOTO); } catch (ActivityNotFoundException x) { toast("No gallery app found"); }
        });
        return box;
    }
    /** Copies the picked picture into app storage, shrunk to 600 px, and links it to the saved food. */
    private void setPhoto(Db.Entry e, Uri uri) {
        worker.execute(() -> {
            String path = null;
            try {
                android.graphics.ImageDecoder.Source src = android.graphics.ImageDecoder.createSource(getContentResolver(), uri);
                android.graphics.Bitmap bm = android.graphics.ImageDecoder.decodeBitmap(src, (dec, info, s2) -> {
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight(), m = Math.max(w, h);
                    if (m > 600) dec.setTargetSize(w * 600 / m, h * 600 / m);
                    dec.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                });
                java.io.File dir = new java.io.File(getFilesDir(), "photos"); dir.mkdirs();
                java.io.File f = new java.io.File(dir, UUID.randomUUID() + ".jpg");
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) { bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, o); }
                path = f.getAbsolutePath();
            } catch (Exception x) { /* unreadable picture */ }
            String done = path;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (done == null) { toast("Couldn't open that picture"); return; }
                if (e.photo != null) new java.io.File(e.photo).delete();
                e.photo = done;
                db.save(e);
                savedChanged.run();
            });
        });
    }

    /** Keeps a food in My foods; a food with the same name is replaced. */
    private void keep(Db.Entry e, EditText name) {
        if (name.getText().toString().trim().isEmpty()) { name.setError("Give it a name"); name.requestFocus(); return; }
        e.saved = true; e.id = 0; e.day = 0;
        for (Db.Entry o : db.saved()) if (o.name.equalsIgnoreCase(e.name)) { e.id = o.id; if (e.photo == null) e.photo = o.photo; }
        boolean was = e.id != 0;
        db.save(e);
        savedChanged.run();
        toast((was ? "Updated in Saved foods: " : "Saved: ") + e.name);
    }

    // ---- dialogs ----
    private void food(Db.Entry src, String title, String note) {
        LinearLayout f = form();
        if (note != null) { TextView n = text(note, 14, note.startsWith("⚠") ? 0xFFFBBF24 : MUTED, false); n.setPadding(0, 0, 0, dp(6)); f.addView(n); }
        EditText grams = field(f, src.saved ? "Grams you usually eat" : "Grams you ate", src.grams, true);
        TextView total = text("", 18, GREEN, true); f.addView(total);
        LinearLayout label = col(); f.addView(label);
        EditText kcal = field(label, "Calories (kcal) on label", src.kcalPer, true);
        EditText prot = field(label, "Protein (g) on label", src.protPer, true);
        EditText carb = field(label, "Carbs (g) on label, optional", src.carbsPer, true);
        EditText per = field(label, "Label values are per … grams", src.per, true);
        if (src.n != null) label.setVisibility(View.GONE); // the database already knows these
        EditText name = field(f, "Food name", src.name, false);
        java.util.function.Supplier<Db.Entry> read = () -> {
            Double g = need(grams, true), k = need(kcal, false), p = need(prot, false), b = need(per, true);
            if (g == null || k == null || b == null || p == null) return null;
            Db.Entry e = copy(src, name, "Food");
            e.grams = g; e.per = b; e.kcalPer = k; e.protPer = p; e.kcal = k * g / b; e.protein = p * g / b;
            Double cp = src.n != null ? FoodSearch.value(src.n, 4) : num(carb);
            e.carbsPer = cp; e.carbs = cp == null ? null : cp * g / b;
            return e;
        };
        if (!src.saved) f.addView(btn("★  Save food", 0xFF27303A, TEXT, v -> { Db.Entry e = read.get(); if (e != null) keep(e, name); }), lp(10, 46));
        LinearLayout inside = col(); f.addView(inside, lp(8, -2));
        Runnable calc = () -> {
            Double g = num(grams), k = num(kcal), p = num(prot), b = num(per);
            total.setText(g == null || k == null || b == null || b == 0 ? "" : "= " + Math.round(k * g / b) + " kcal, " + fmt((p == null ? 0 : p) * g / b) + " g protein");
            inside.removeAllViews();
            if (src.n == null || g == null) return;
            inside.addView(text("In " + fmt(g) + " g", 15, TEXT, true));
            for (int i = 0; i < FoodSearch.NAMES.length; i++) {
                Double x = FoodSearch.value(src.n, i);
                if (x == null) continue;
                LinearLayout r = row(); r.setPadding(0, dp(3), 0, dp(3));
                r.addView(text(FoodSearch.NAMES[i], 14, i < 7 ? TEXT : MUTED, false), new LinearLayout.LayoutParams(0, -2, 1));
                double y = x * g / 100;
                r.addView(text((i == 0 ? String.valueOf(Math.round(y)) : y < 1 ? fmt2(y) : fmt(y)) + " " + FoodSearch.UNITS[i], 14, i < 7 ? TEXT : MUTED, false));
                inside.addView(r);
            }
        };
        for (EditText e : new EditText[]{grams, kcal, prot, per}) watch(e, calc);
        calc.run();
        show(title, f, src, () -> {
            Db.Entry e = read.get();
            if (e == null) return false;
            if (src.saved && name.getText().toString().trim().isEmpty()) { name.setError("Give it a name"); name.requestFocus(); return false; }
            db.save(e);
            return true;
        });
        grams.requestFocus();
    }

    private void manual(Db.Entry old) {
        Db.Entry src = old == null ? new Db.Entry() : old;
        LinearLayout f = form();
        EditText kcal = field(f, "Calories (kcal)", old == null ? null : Double.valueOf(src.kcal), true);
        EditText prot = field(f, "Protein (g)", old == null ? null : Double.valueOf(src.protein), true);
        EditText carb = field(f, "Carbs (g, optional)", src.carbs, true);
        EditText name = field(f, "Name (optional)", src.name, false);
        java.util.function.Supplier<Db.Entry> read = () -> {
            boolean noK = kcal.getText().toString().trim().isEmpty(), noP = prot.getText().toString().trim().isEmpty();
            if (noK && noP) { kcal.setError("Enter calories or protein"); return null; }
            Double k = noK ? Double.valueOf(0) : need(kcal, false), p = noP ? Double.valueOf(0) : need(prot, false);
            if (k == null || p == null) return null;
            Db.Entry e = copy(src, name, "Manual entry");
            e.kcal = k; e.protein = p; e.carbs = num(carb);
            return e;
        };
        if (!src.saved) f.addView(btn("★  Save food", 0xFF27303A, TEXT, v -> { Db.Entry e = read.get(); if (e != null) keep(e, name); }), lp(10, 46));
        show(old == null || old.id == 0 ? "Add manually" : "Edit", f, src, () -> {
            Db.Entry e = read.get();
            if (e == null) return false;
            db.save(e);
            return true;
        });
        kcal.requestFocus();
    }

    private Db.Entry copy(Db.Entry src, EditText name, String def) {
        Db.Entry e = new Db.Entry();
        e.id = src.id; e.saved = src.saved; e.n = src.n; e.photo = src.photo; e.day = src.id == 0 ? day.toEpochDay() : src.day;
        e.name = name.getText().toString().trim();
        if (e.name.isEmpty()) e.name = def;
        return e;
    }

    private void again() {
        List<Db.Entry> es = db.recent();
        if (es.isEmpty()) { toast("Foods you add will show up here"); return; }
        String[] names = new String[es.size()];
        for (int i = 0; i < names.length; i++) {
            Db.Entry e = es.get(i);
            names[i] = e.name + (e.grams != null ? "  (" + fmt(e.kcalPer) + " kcal / " + fmt(e.per) + " g)" : "  (" + Math.round(e.kcal) + " kcal)");
        }
        new AlertDialog.Builder(this).setTitle("Eat again").setItems(names, (d, i) -> {
            Db.Entry e = es.get(i);
            e.id = 0;
            if (e.grams != null) food(e, "Eat again", null); else manual(e);
        }).show();
    }

    private void weight() {
        LinearLayout f = form();
        Double cur = db.weights().get(day.toEpochDay());
        EditText kg = field(f, "Weight (kg) on " + day.format(SHORT), cur, true);
        AlertDialog d = show("Weight", f, null, () -> {
            Double w = need(kg, true);
            if (w == null) return false;
            if (w < 20 || w > 400) { kg.setError("Enter kilograms"); return false; }
            db.setWeight(day.toEpochDay(), w);
            return true;
        });
        if (cur != null) {
            Button b = d.getButton(AlertDialog.BUTTON_NEUTRAL);
            b.setVisibility(View.VISIBLE);
            b.setOnClickListener(v -> { db.setWeight(day.toEpochDay(), null); d.dismiss(); refresh(); });
        }
        kg.requestFocus();
    }

    private void goals() {
        LinearLayout f = form();
        EditText k = field(f, "Daily calories (kcal)", (double) prefs.getInt("kcal", 2000), true);
        EditText p = field(f, "Daily protein (g)", (double) prefs.getInt("protein", 120), true);
        float g = prefs.getFloat("goalKg", 0);
        EditText w = field(f, "Goal weight (kg, optional)", g > 0 ? Double.valueOf(g) : null, true);
        show("Goals", f, null, () -> {
            boolean noW = w.getText().toString().trim().isEmpty();
            Double kk = need(k, true), pp = need(p, false), ww = noW ? Double.valueOf(0) : need(w, true);
            if (kk == null || pp == null || ww == null) return false;
            prefs.edit().putInt("kcal", (int) Math.round(kk)).putInt("protein", (int) Math.round(pp)).putFloat("goalKg", ww.floatValue()).apply();
            return true;
        });
    }

    private void changed() { refresh(); savedChanged.run(); }
    private interface Save { boolean save(); }
    private AlertDialog show(String title, LinearLayout f, Db.Entry del, Save s) {
        ScrollView sv = new ScrollView(this);
        sv.addView(f);
        boolean adding = del != null && del.id == 0 && !del.saved; // something eaten today
        AlertDialog d = new AlertDialog.Builder(this).setTitle(title).setView(sv).setPositiveButton(adding ? "Add" : "Save", null).setNegativeButton("Cancel", null).setNeutralButton("Delete", null).create();
        d.setCanceledOnTouchOutside(false);
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { if (s.save()) { d.dismiss(); if (adding) closeScreens(); changed(); } });
        Button n = d.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (del != null && del.id != 0) n.setOnClickListener(v -> { db.delete(del); d.dismiss(); changed(); });
        else n.setVisibility(View.GONE);
        return d;
    }

    // ---- view helpers ----
    private Double need(EditText e, boolean positive) {
        Double d = num(e);
        if (d == null || positive && d == 0) { e.setError("Enter a number"); e.requestFocus(); return null; }
        return d;
    }
    private void watch(EditText e, Runnable r) {
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { r.run(); }
        });
    }
    private EditText field(LinearLayout f, String label, Object val, boolean number) {
        TextView l = text(label, 13, MUTED, false); l.setPadding(0, dp(8), 0, 0); f.addView(l);
        EditText e = new EditText(this);
        e.setSingleLine();
        e.setContentDescription(label);
        if (number) {
            e.setKeyListener(DigitsKeyListener.getInstance("0123456789.,"));
            e.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            e.setSelectAllOnFocus(true);
        } else e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (val instanceof Double) e.setText(String.valueOf(fmt2((Double) val))); else if (val != null) e.setText(val.toString());
        f.addView(e);
        return e;
    }
    /** Two decimals in editable fields, so re-saving doesn't lose precision like 0.05. */
    static String fmt2(double d) {
        double r = Math.round(d * 100) / 100.0;
        return r == Math.rint(r) ? String.valueOf((long) r) : String.valueOf(r);
    }
    private LinearLayout form() { LinearLayout f = col(); f.setPadding(dp(24), dp(8), dp(24), dp(8)); return f; }
    private LinearLayout col() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private LinearLayout.LayoutParams lp(int top, int h) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, h < 0 ? h : dp(h)); p.topMargin = dp(top); return p; }
    private GradientDrawable round(int color) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(14)); return g; }
    private LinearLayout card(LinearLayout root) {
        LinearLayout c = col(); c.setBackground(round(CARD)); c.setPadding(dp(16), dp(14), dp(16), dp(14));
        root.addView(c, lp(12, -2)); return c;
    }
    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    private Button btn(String s, int bg, int fg, View.OnClickListener l) {
        Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setTextSize(16); b.setTextColor(fg);
        b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), round(bg), null));
        b.setStateListAnimator(null); b.setOnClickListener(l); return b;
    }
    private ProgressBar bar(int color) {
        ProgressBar p = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        p.setMax(1000); p.setProgressTintList(ColorStateList.valueOf(color)); return p;
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
