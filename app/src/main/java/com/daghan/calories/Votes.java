package com.daghan.calories;

import java.util.*;

/** Combines readings from many camera frames: each frame votes for the values it saw. */
class Votes {
    static class Field {
        final Map<Double, Integer> n = new LinkedHashMap<>();
        int total;
        void add(Double v, int weight) { if (v != null) { n.merge(v, weight, Integer::sum); total += weight; } }
        Double best() { return n.isEmpty() ? null : Collections.max(n.entrySet(), Map.Entry.comparingByValue()).getKey(); }
        /** Enough frames agree, and clearly more than disagree. */
        boolean sure() { Double b = best(); return b != null && n.get(b) >= 6 && n.get(b) * 10 >= total * 6; }
    }
    // Kept apart by what the values refer to, so "per 30 g" numbers never mix with "per 100 g" ones. Key 0 = not stated.
    private final Map<Double, Field[]> groups = new HashMap<>();
    private final Field per = new Field();
    int frames; // frames with something useful in them

    /** weight 2 = a normal frame, 3 = a slow careful Cyrillic read. Doubtful frames count for less. */
    synchronized void add(LabelParser.Result r, int weight) {
        if (r == null || r.kcal == null && r.protein == null) return;
        frames++;
        if (r.suspicious) weight = 1;
        Field[] g = groups.computeIfAbsent(r.per == null ? 0 : r.per, k -> new Field[]{new Field(), new Field()});
        g[0].add(r.kcal, weight);
        g[1].add(r.protein, weight);
        // A frame that shows both numbers is better evidence of which column this is.
        per.add(r.per, r.kcal != null && r.protein != null ? weight : 1);
    }

    private Field[] group() {
        Field[] g = groups.get(per.best() == null ? 0 : per.best());
        return g == null ? new Field[]{new Field(), new Field()} : g;
    }

    synchronized LabelParser.Result best() {
        LabelParser.Result r = new LabelParser.Result();
        r.per = per.best();
        r.kcal = group()[0].best();
        r.protein = group()[1].best();
        r.suspicious = r.kcal != null && r.protein != null && r.protein * 4 > r.kcal * 1.15 + 8
                || r.per != null && r.per == 100 && (r.kcal != null && r.kcal > 905 || r.protein != null && r.protein > 100);
        return r;
    }

    /** Done when every value is agreed on; a label that never states its grams is let through after a while. */
    synchronized boolean done() {
        return group()[0].sure() && group()[1].sure() && !best().suspicious && (per.sure() || per.total == 0 && frames >= 14);
    }
}
