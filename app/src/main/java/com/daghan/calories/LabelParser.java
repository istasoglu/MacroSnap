package com.daghan.calories;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Turns positioned OCR words from a nutrition label into calories/protein. Pure Java, so it is unit-testable. */
public class LabelParser {
    public static class Word {
        final String text;
        final double x, y, w, h; // centre and size, already deskewed
        public Word(String text, double x, double y, double w, double h) { this.text = text; this.x = x; this.y = y; this.w = w; this.h = h; }
    }
    public static class Result {
        public Double kcal, protein, fat, carbs;
        public Double per;          // grams the values refer to; null = label didn't say
        public boolean suspicious;  // macros don't add up to the calories
    }
    static class Tok {
        String s, unit = "", key;   // key: energy / protein / fat / carb / skip
        double x;
        Double num;
        boolean pct, has9;
        int row, i;
    }

    static String norm(String s) {
        s = s.toLowerCase(Locale.ROOT).replace('ı', 'i').replace("ß", "ss");
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    private static final Pattern TOK = Pattern.compile("\\d+(?:[.,]\\d+)*|[a-zа-я]+|%");

    /** OCR reports small tilts poorly, so find the angle at which the words line up best into rows. */
    static List<Word> straighten(List<Word> ws) {
        double slope = tilt(ws);
        List<Word> out = new ArrayList<>();
        for (Word w : ws) out.add(new Word(w.text, w.x, w.y - slope * w.x, w.w, w.h));
        return out;
    }

    static double tilt(List<Word> ws) {
        double best = -1, slope = 0;
        for (int q = 0; q <= 64; q++) {
            double deg = (q % 2 == 0 ? q / 2 : -(q + 1) / 2) * 0.25; // 0, -0.25, 0.25, ... up to 8 degrees
            double k = Math.tan(Math.toRadians(deg)), score = 0;
            for (int i = 0; i < ws.size(); i++) for (int j = i + 1; j < ws.size(); j++) {
                Word a = ws.get(i), b = ws.get(j);
                double h = Math.min(a.h, b.h), d = (a.y - b.y - k * (a.x - b.x)) / (0.25 * h);
                if (Math.abs(d) < 3) score += Math.exp(-d * d);
            }
            score *= 1 - 0.02 * Math.abs(deg);
            if (score > best) { best = score; slope = k; }
        }
        return slope;
    }

    static boolean cyrillic(String s) { return s.codePoints().filter(c -> c >= 0x400 && c <= 0x4ff).count() >= 2; }

    /** Adds Cyrillic words from the second reader, replacing the Latin gibberish the main reader saw there. */
    static List<Word> merge(List<Word> main, List<Word> extra) {
        List<Word> out = new ArrayList<>();
        for (Word w : main) {
            boolean covered = false;
            for (Word c : extra) {
                double ox = Math.min(w.x + w.w / 2, c.x + c.w / 2) - Math.max(w.x - w.w / 2, c.x - c.w / 2);
                if (Math.abs(w.y - c.y) < 0.5 * Math.max(w.h, c.h) && ox > (w.text.matches(".*\\d.*") ? 0.8 : 0.5) * w.w) covered = true;
            }
            if (!covered) out.add(w);
        }
        out.addAll(extra);
        return out;
    }

    static List<List<Tok>> rows(List<Word> words) {
        List<Word> left = new ArrayList<>(words);
        left.sort(Comparator.comparingDouble(w -> w.x - w.w / 2));
        List<List<Word>> chains = new ArrayList<>();
        // Walk left to right; each word joins the chain whose last word is at the same height, so gentle
        // curves and tilts of the packet don't break rows apart.
        for (Word w : left) {
            List<Word> best = null;
            double bd = 1e9;
            for (List<Word> c : chains) {
                Word l = c.get(c.size() - 1);
                double h = Math.min(l.h, w.h), dy = Math.abs(l.y - w.y);
                if (dy < 0.6 * h && w.x > l.x && dy < bd) { best = c; bd = dy; }
            }
            if (best == null) { best = new ArrayList<>(); chains.add(best); }
            best.add(w);
        }
        chains.sort(Comparator.comparingDouble(c -> c.get(0).y));
        List<List<Tok>> out = new ArrayList<>();
        for (List<Word> c : chains) {
            List<Tok> r = new ArrayList<>();
            for (Word w : c) {
                String s = norm(w.text).replaceAll("(?<![a-zа-я0-9])o(?=[.,]\\d|g\\b)", "0").replaceAll("(?<=\\d)o", "0").replaceAll("(?<=\\d[.,])o", "0");
                Matcher m = TOK.matcher(s);
                while (m.find()) {
                    Tok t = new Tok();
                    t.s = m.group();
                    t.x = w.x - w.w / 2 + w.w * (m.start() + m.end()) / 2.0 / Math.max(1, s.length());
                    if (Character.isDigit(t.s.charAt(0))) t.num = number(t.s);
                    else t.key = key(t.s);
                    t.row = out.size();
                    t.i = r.size();
                    r.add(t);
                }
            }
            for (int i = 0; i < r.size(); i++) {
                Tok t = r.get(i), n = i + 1 < r.size() ? r.get(i + 1) : null;
                if (t.num == null) continue;
                if (n != null && n.s.equals("%")) t.pct = true;
                else if (n != null && n.num == null) t.unit = unit(n.s);
                if (i > 0 && r.get(i - 1).s.equals("%") && t.unit.isEmpty() && (i < 2 || !r.get(i - 2).pct)) t.pct = true; // %12
                t.has9 = t.unit.isEmpty() && t.s.length() > 1 && t.s.endsWith("9");
            }
            out.add(r);
        }
        return out;
    }

    static Double number(String s) {
        if (s.matches("\\d{1,2}[.,]\\d{3}")) s = s.replaceAll("[.,]", ""); // 1.046 kJ
        s = s.replace(',', '.');
        int d = s.indexOf('.');
        if (d >= 0) s = s.substring(0, d + 1) + s.substring(d + 1).replace(".", "");
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return null; }
    }

    static String unit(String s) {
        if (s.equals("ккал") || s.equals("kkal") || s.startsWith("kka")) return "kcal"; // "ккал" seen as Latin
        if (s.equals("кдж")) return "kj";
        return s.equals("г") || s.equals("гр") ? "g" : s.equals("мл") ? "ml" : s;
    }

    static boolean like(String s, String k) { return dist(s, k) <= 1; }

    static String key(String s) {
        if (s.startsWith("protein") || like(s, "protein") || s.startsWith("eiweis") || s.startsWith("feherj") || like(s, "feherje") || s.startsWith("белт") || like(s, "белтъци") || like(s, "белтъчини") || s.startsWith("протеин") || like(s, "протеини")) return "protein";
        if (s.startsWith("energ") || s.startsWith("enerj") || s.startsWith("calorie") || like(s, "calories") || s.startsWith("kalori") || like(s, "brennwert") || s.startsWith("енерг") || like(s, "енергия") || s.startsWith("калор")) return "energy";
        if (s.startsWith("carb") || s.startsWith("karbonhid") || like(s, "carbohydrate") || like(s, "karbonhidrat") || s.startsWith("kohlenhyd") || s.equals("glucides") || s.startsWith("szenhid") || like(s, "szenhidrat") || s.startsWith("въглехид") || like(s, "въглехидрати")) return "carb";
        if (Arrays.asList("fat", "fats", "yag", "fett", "grasses", "grassi", "grasas", "zsir", "zsirok", "zsirtartalom").contains(s) || s.startsWith("мазнин") || like(s, "мазнини")) return "fat";
        for (String p : new String[]{"satur", "doymus", "gesatt", "sugar", "seker", "fiber", "fibre", "lif", "salt", "sodium", "cholest", "zucker", "salz", "telitett", "cukor", "cukrok", "rost", "насит", "захар", "влакнин", "фибри"})
            if (s.startsWith(p)) return "skip";
        return s.equals("trans") || s.equals("tuz") || s.equals("so") || s.equals("сол") ? "skip" : null;
    }

    static int dist(String a, String b) {
        if (Math.abs(a.length() - b.length()) > 2) return 9;
        int[] p = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) p[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int prev = p[0];
            p[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int t = p[j];
                p[j] = Math.min(Math.min(p[j], p[j - 1]) + 1, prev + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                prev = t;
            }
        }
        return p[b.length()];
    }

    private boolean cyr; // Cyrillic label: the main reader sees the unit "г" as r, t or f
    private boolean grams(String u) { return mass(u) || cyr && Arrays.asList("r", "t", "f", "rp").contains(u); }
    private static boolean mass(String u) { return Arrays.asList("g", "gr", "ml", "gram", "grams").contains(u); }

    private Double colX; // x of the "per 100 g" column, when there is one

    private Tok pick(List<Tok> nums) {
        if (colX == null) return nums.get(0);
        return Collections.min(nums, Comparator.comparingDouble(t -> Math.abs(t.x - colX)));
    }

    /** Numbers that belong to a keyword: right of it up to the next nutrient, else the row below. */
    private List<Tok> values(List<List<Tok>> rows, Tok k) {
        List<Tok> out = collect(rows.get(k.row), k.i + 1, k.key);
        if (out.isEmpty() && k.row + 1 < rows.size()) {
            List<Tok> below = rows.get(k.row + 1);
            if (below.stream().allMatch(t -> t.key == null)) out = collect(below, 0, k.key);
        }
        return out;
    }
    private List<Tok> collect(List<Tok> r, int from, String key) {
        List<Tok> out = new ArrayList<>();
        for (int i = from; i < r.size(); i++) {
            Tok t = r.get(i);
            if (t.key != null && !t.key.equals(key)) break;
            if (t.num != null && !t.pct && !(t.num == 100 && grams(t.unit))) out.add(t);
        }
        return out;
    }

    private Tok macro(List<List<Tok>> rows, String key) {
        for (List<Tok> r : rows) for (Tok t : r) {
            if (!key.equals(t.key)) continue;
            boolean sub = false; // "Saturated fat", "Trans fat", "Calories from fat"
            for (int i = Math.max(0, t.i - 2); i < t.i; i++) if ("skip".equals(r.get(i).key) && r.get(i).num == null && t.i - i == 1 || r.get(i).s.equals("from")) sub = true;
            if (sub && key.equals("fat")) continue;
            List<Tok> v = values(rows, t);
            v.removeIf(n -> n.unit.equals("mg") || n.unit.equals("kcal") || n.unit.equals("kj") || n.num > 999);
            if (!v.isEmpty()) return pick(v);
        }
        return null;
    }

    private Double energy(List<List<Tok>> rows) {
        List<Tok> kcal = new ArrayList<>(), kj = new ArrayList<>();
        for (List<Tok> r : rows) for (Tok t : r) {
            if (t.num == null || t.pct) continue;
            if (t.unit.equals("kcal") || t.unit.equals("cal")) kcal.add(t);
            if (t.unit.equals("kj")) kj.add(t);
        }
        kcal.removeIf(t -> t.num > 1500); // "based on a 2000 kcal diet" footnotes
        if (!kcal.isEmpty()) return pick(kcal).num;
        for (List<Tok> r : rows) for (Tok t : r) {
            if (!"energy".equals(t.key)) continue;
            boolean from = false;
            for (Tok o : r) if (o.s.equals("from") && o.i == t.i + 1) from = true;
            if (from) continue;
            List<Tok> v = values(rows, t);
            if (v.isEmpty()) continue;
            List<Tok> all = new ArrayList<>(v);
            if (t.row + 1 < rows.size()) for (Tok o : rows.get(t.row + 1)) {
                if (o.key != null && !o.key.equals("energy")) break;
                if (o.num != null && !o.pct && !all.contains(o)) all.add(o);
            }
            List<Tok> paired = new ArrayList<>(); // 1046/250: the kcal half of a kJ/kcal pair
            for (Tok a : all) for (Tok b : all) if (a != b && b.num > 0 && a.num / b.num > 3.9 && a.num / b.num < 4.5 && !paired.contains(b)) paired.add(b);
            if (!paired.isEmpty()) return pick(paired).num;
            boolean kjRow = r.stream().anyMatch(o -> o.s.equals("kj")) && r.stream().noneMatch(o -> o.s.equals("kcal"));
            if (kjRow) { kj.addAll(v); continue; }
            v.removeIf(n -> n.num > 1500);
            if (!v.isEmpty()) return pick(v).num;
        }
        // "kcal" printed before its number
        for (List<Tok> r : rows) for (Tok t : r) if (t.s.equals("kcal")) {
            List<Tok> v = collect(r, t.i + 1, "energy");
            v.removeIf(n -> n.num > 1500 || n.unit.equals("g"));
            if (!v.isEmpty()) return pick(v).num;
        }
        return kj.isEmpty() ? null : (double) Math.round(pick(kj).num / 4.184);
    }

    private static List<Double> candidates(Tok t) {
        List<Double> c = new ArrayList<>();
        c.add(t == null ? null : t.num);
        // OCR often reads "3.5g" as "3.59"
        if (t != null && t.has9) c.add(number(t.s.substring(0, t.s.length() - 1).replaceAll("[.,]$", "")));
        return c;
    }

    public Result parse(List<Word> words) {
        List<List<Tok>> rows = rows(straighten(words));
        Result res = new Result();
        cyr = words.stream().anyMatch(w -> cyrillic(w.text));
        double labelX = -1e9;
        for (List<Tok> r : rows) for (Tok t : r) if (labelX < -1e8 && "protein".equals(t.key)) labelX = t.x;
        Double serving = null;
        boolean hundred = false;
        for (List<Tok> r : rows) {
            boolean sv = r.stream().anyMatch(t -> t.s.startsWith("serving") || t.s.startsWith("portion") || t.s.startsWith("porsiyon") || t.s.equals("servis") || t.s.startsWith("adag") || t.s.startsWith("порци"));
            boolean plain = r.stream().allMatch(t -> t.key == null);
            for (Tok t : r) {
                if (t.num == null || !grams(t.unit) && !(cyr && plain && t.num == 100 && t.unit.isEmpty() && !t.pct)) continue;
                if (t.num == 100) {
                    hundred = true;
                    if (t.x > labelX && colX == null) colX = t.x;
                } else if (sv && serving == null && t.num > 1 && t.num <= 1000) serving = t.num;
            }
        }
        res.per = hundred ? Double.valueOf(100) : serving;
        res.kcal = energy(rows);
        Tok tp = macro(rows, "protein"), tf = macro(rows, "fat"), tc = macro(rows, "carb");
        double best = 1e18;
        for (Double p : candidates(tp)) for (Double f : candidates(tf)) for (Double c : candidates(tc)) {
            double err = 0;
            if (p != null && f != null && c != null && res.kcal != null) err = Math.abs(4 * p + 9 * f + 4 * c - res.kcal);
            else if (p != null && res.kcal != null && 4 * p > res.kcal * 1.15 + 8) err = 1e4;
            if (hundred) for (Double d : new Double[]{p, f, c}) if (d != null && d > 100) err += 1e6;
            if (err < best) { best = err; res.protein = p; res.fat = f; res.carbs = c; }
        }
        boolean all = res.kcal != null && res.protein != null && res.fat != null && res.carbs != null;
        res.suspicious = all && best > Math.max(25, res.kcal * 0.3)
                || res.protein != null && res.kcal != null && res.protein * 4 > res.kcal * 1.15 + 8
                || hundred && (res.kcal != null && res.kcal > 905 || res.protein != null && res.protein > 100);
        return res;
    }
}
