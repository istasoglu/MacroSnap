package com.daghan.calories;

import java.io.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Offline food database: finds foods by words in any order, forgiving typos, and reads the grams out of the query. */
class FoodSearch {
    /** Column order of foods.txt. */
    static final String[] NAMES = {"Calories", "Protein", "Fat", "  of which saturated", "Carbs", "  of which sugar", "Fiber", "Sodium", "Cholesterol", "Potassium", "Calcium",
            "Iron", "Magnesium", "Zinc", "Vitamin A", "Vitamin C", "Vitamin D", "Vitamin E", "Vitamin K", "Vitamin B6", "Vitamin B12", "Folate"};
    static final String[] UNITS = {"kcal", "g", "g", "g", "g", "g", "g", "mg", "mg", "mg", "mg", "mg", "mg", "mg", "µg", "mg", "µg", "mg", "µg", "mg", "µg", "µg"};

    static class Food {
        String name, nutrients; char src; int[] words; int firstLen;
        Double value(int i) { return FoodSearch.value(nutrients, i); }
    }
    static Double value(String nutrients, int i) {
        String[] p = nutrients.split("\\|", -1);
        return i >= p.length || p[i].isEmpty() ? null : Double.valueOf(p[i]);
    }

    static class Query { String text; Double grams; }

    private static final Pattern AMOUNT = Pattern.compile("(?<![\\p{L}\\d.,])(\\d+(?:[.,]\\d+)?)\\s*(kg|kilos?|g|gr|grs|gm|gms|grams?|gramm|ml|l|oz|lbs?|г|гр|кг)(?![\\p{L}\\d])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern BARE = Pattern.compile("^\\s*(\\d{2,4})\\s+(?=\\p{L})|(?<=\\p{L})\\s+(\\d{2,4})\\s*$");

    static Query parse(String s) {
        Query q = new Query();
        q.text = s;
        Matcher m = AMOUNT.matcher(s);
        if (m.find()) {
            double v = Double.parseDouble(m.group(1).replace(',', '.'));
            switch (m.group(2).toLowerCase(Locale.ROOT)) {
                case "kg": case "kilo": case "kilos": case "кг": case "l": v *= 1000; break;
                case "oz": v *= 28.35; break;
                case "lb": case "lbs": v *= 453.6; break;
            }
            q.grams = v;
        } else {
            m = BARE.matcher(s);
            if (!m.find()) return q;
            q.grams = Double.valueOf(m.group(1) != null ? m.group(1) : m.group(2));
        }
        if (q.grams <= 0 || q.grams >= 100000) q.grams = null;
        q.text = (s.substring(0, m.start()) + " " + s.substring(m.end())).trim();
        return q;
    }

    private static final Set<String> STOP = new HashSet<>(Arrays.asList("of", "the", "a", "an", "with", "and", "in", "some", "my"));
    private static final Map<String, String> ALIAS = new HashMap<>();
    static {
        String[] a = {"yoghurt", "yogurt", "yoghurts", "yogurt", "mince", "ground", "minced", "ground", "prawn", "shrimp", "prawns", "shrimp", "aubergine", "eggplant", "courgette", "zucchini",
                "courgettes", "zucchini", "rocket", "arugula", "coriander", "cilantro", "maize", "corn", "coke", "soft drink cola", "chilli", "chili", "wholegrain", "whole grain", "wholemeal", "whole wheat",
                "wholewheat", "whole wheat", "porridge", "oatmeal", "filet", "fillet", "bbq", "barbecue", "doner", "gyro", "swede", "rutabaga", "beetroot", "beets", "icecream", "ice cream", "sweetcorn", "sweet corn"};
        for (int i = 0; i < a.length; i += 2) ALIAS.put(a[i], a[i + 1]);
    }

    private final List<Food> foods = new ArrayList<>();
    private final Map<String, Integer> vocab = new HashMap<>();
    private final List<String> words = new ArrayList<>();
    private int[] df;

    static FoodSearch load(Reader in) throws IOException {
        FoodSearch s = new FoodSearch();
        BufferedReader r = new BufferedReader(in);
        for (String line; (line = r.readLine()) != null; ) {
            int a = line.indexOf('|'), b = line.indexOf('|', a + 1);
            if (b < 0) continue;
            Food f = new Food();
            f.name = line.substring(0, a); f.src = line.charAt(a + 1); f.nutrients = line.substring(b + 1);
            // "Fish, salmon, raw" is looked up as "salmon, raw, fish"
            String n = f.name.replaceFirst("^(Fish|Crustaceans|Mollusks|Nuts|Seeds|Spices|Game meat|Cheese|Beverages|Snacks), (.*)", "$2, $1");
            int comma = n.indexOf(',');
            f.firstLen = tokens(comma < 0 ? n : n.substring(0, comma)).size();
            List<String> t = tokens(n);
            f.words = new int[t.size()];
            for (int i = 0; i < f.words.length; i++) f.words[i] = s.id(t.get(i));
            s.foods.add(f);
        }
        s.df = new int[s.words.size()];
        for (Food f : s.foods) for (int w : f.words) s.df[w]++;
        return s;
    }
    int size() { return foods.size(); }

    private int id(String w) {
        Integer i = vocab.get(w);
        if (i == null) { vocab.put(w, i = words.size()); words.add(w); }
        return i;
    }

    static List<String> tokens(String s) {
        s = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replace("ı", "i").replace("'", "");
        List<String> out = new ArrayList<>();
        for (String w : s.split("[^\\p{L}\\d]+")) if (!w.isEmpty() && !STOP.contains(w)) out.add(stem(w));
        return out;
    }
    /** Singular form, so "eggs" and "egg" are the same word. */
    static String stem(String w) {
        if (w.length() < 4 || !w.endsWith("s") || w.endsWith("ss") || w.endsWith("us")) return w;
        if (w.endsWith("ies") && w.length() > 5) return w.substring(0, w.length() - 3) + "y";
        if (w.endsWith("oes") || w.endsWith("ches") || w.endsWith("shes") || w.endsWith("sses") || w.endsWith("xes")) return w.substring(0, w.length() - 2);
        return w.substring(0, w.length() - 1);
    }

    /** How well each known word matches a typed one, 0..1; only the matching ones are listed. */
    private Map<Integer, Double> matches(String t, boolean last) {
        Map<Integer, Double> m = new HashMap<>();
        Integer exact = vocab.get(t);
        if (exact != null) m.put(exact, 1.0);
        for (int i = 0; i < words.size(); i++) {
            String w = words.get(i);
            if (w.length() > t.length() && w.startsWith(t) && (last || t.length() >= 4)) m.put(i, last ? .9 : .6);
        }
        if (t.length() < 4 || exact != null || !m.isEmpty() && t.length() < 7) return m;
        int best = t.length() >= 7 ? 2 : 1;
        Map<Integer, Integer> near = new HashMap<>();
        for (int i = 0; i < words.size(); i++) {
            String w = words.get(i);
            if (w.length() < 3 || w.charAt(0) != t.charAt(0) && t.length() < 6) continue;
            int d = distance(t, w, best);
            if (d <= best) { near.put(i, d); best = d; }
        }
        for (Map.Entry<Integer, Integer> e : near.entrySet()) if (e.getValue() == best) m.merge(e.getKey(), best == 1 ? .85 : .7, Math::max);
        return m;
    }

    /** Edit distance where swapping two neighbouring letters counts as one mistake. */
    static int distance(String a, String b, int max) {
        if (Math.abs(a.length() - b.length()) > max) return max + 1;
        int[] p2 = null, p = new int[b.length() + 1];
        for (int j = 0; j < p.length; j++) p[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int[] c = new int[b.length() + 1];
            int low = c[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                c[j] = Math.min(Math.min(c[j - 1], p[j]) + 1, p[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) c[j] = Math.min(c[j], p2[j - 2] + 1);
                low = Math.min(low, c[j]);
            }
            if (low > max) return max + 1;
            p2 = p; p = c;
        }
        return p[b.length()];
    }

    List<Food> find(String text, int limit) {
        StringBuilder sb = new StringBuilder();
        for (String w : text.trim().toLowerCase(Locale.ROOT).split("\\s+")) sb.append(ALIAS.getOrDefault(w, w)).append(' ');
        List<String> q = new ArrayList<>(new LinkedHashSet<>(tokens(sb.toString())));
        int n = q.size();
        List<Map<Integer, Double>> ms = new ArrayList<>();
        double[] weight = new double[n];
        double all = 0;
        for (int i = 0; i < n; i++) {
            Map<Integer, Double> m = matches(q.get(i), i == n - 1 && !text.endsWith(" "));
            ms.add(m);
            int f = 0;
            for (Map.Entry<Integer, Double> e : m.entrySet()) if (e.getValue() >= .7) f += df[e.getKey()];
            weight[i] = m.isEmpty() ? 0 : .6 + .5 / Math.log10(10 + f); // rare words say more
            all += weight[i];
        }
        List<Food> out = new ArrayList<>();
        if (all == 0) return out;
        boolean wantDry = q.contains("dried") || q.contains("powder") || q.contains("dehydrated") || q.contains("dry");
        List<Map.Entry<Double, Food>> hits = new ArrayList<>();
        for (Food f : foods) {
            double score = 0;
            int used = 0, inFirst = 0;
            for (int i = 0; i < n; i++) {
                double b = 0;
                boolean first = false;
                Map<Integer, Double> m = ms.get(i);
                if (!m.isEmpty()) for (int k = 0; k < f.words.length; k++) {
                    Double v = m.get(f.words[k]);
                    if (v != null && v > b) { b = v; first = k < f.firstLen; }
                }
                score += b * weight[i];
                if (b > 0) { used++; if (first) inFirst++; }
            }
            if (score < all * .45) continue;
            score /= all;
            // Plain foods first: the name starts with what was typed, has few extra words and no brand.
            if (ms.get(0).containsKey(f.words[0])) score += .06;
            score += .16 * inFirst / Math.max(1, f.firstLen);
            score -= .008 * Math.max(0, f.words.length - used);
            if (f.src == 'b') score -= .15;
            String l = f.name.toLowerCase(Locale.ROOT);
            if (l.contains("babyfood") || l.contains("baby food") || l.contains("infant") || l.contains("baby toddler")) score -= .4;
            if (l.contains("added solution") || l.contains("as ingredient") || l.contains("frozen, salted")) score -= .06;
            if (!wantDry && (l.contains("dried") || l.contains("powder") || l.contains("dehydrated"))) score -= .12;
            if (l.endsWith(", raw") || l.contains(", raw,") || l.endsWith("any kind")) score += .05;
            if (l.contains("breast, skinless, boneless, meat only")) score += .08; // what people mean by chicken breast
            if (l.contains(", plain") || l.contains("no added fat")) score += .05;
            hits.add(new AbstractMap.SimpleEntry<>(score, f));
        }
        hits.sort((a, b) -> { int c = Double.compare(b.getKey(), a.getKey()); return c != 0 ? c : a.getValue().name.compareTo(b.getValue().name); });
        for (Map.Entry<Double, Food> h : hits) { if (out.size() == limit) break; out.add(h.getValue()); }
        return out;
    }
}
