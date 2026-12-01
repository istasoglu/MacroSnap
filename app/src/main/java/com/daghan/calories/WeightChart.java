package com.daghan.calories;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.time.LocalDate;
import java.util.*;

class WeightChart extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private TreeMap<Long, Double> data = new TreeMap<>();
    private final float dp;
    WeightChart(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; }
    void set(TreeMap<Long, Double> d) { data = d; setVisibility(d.size() < 2 ? GONE : VISIBLE); invalidate(); }

    @Override protected void onDraw(Canvas c) {
        if (data.size() < 2) return;
        double lo = Collections.min(data.values()), hi = Collections.max(data.values());
        double pad = Math.max(0.5, (hi - lo) * 0.1);
        lo -= pad; hi += pad;
        long a = data.firstKey(), b = data.lastKey();
        float l = 44 * dp, r = getWidth() - 8 * dp, t = 10 * dp, bot = getHeight() - 24 * dp;
        p.setTextSize(11 * dp);
        for (int i = 0; i <= 2; i++) {
            float y = t + (bot - t) * i / 2;
            p.setColor(0xFF2A323A); p.setStrokeWidth(dp); c.drawLine(l, y, r, y, p);
            p.setColor(0xFF9AA5B1); p.setTextAlign(Paint.Align.LEFT);
            c.drawText(MainActivity.fmt(hi - (hi - lo) * i / 2), 0, y + 4 * dp, p);
        }
        c.drawText(LocalDate.ofEpochDay(a).format(MainActivity.SHORT), l, getHeight() - 4 * dp, p);
        p.setTextAlign(Paint.Align.RIGHT);
        c.drawText(LocalDate.ofEpochDay(b).format(MainActivity.SHORT), r, getHeight() - 4 * dp, p);
        p.setColor(0xFF4ADE80); p.setStrokeWidth(2.5f * dp);
        float px = -1, py = 0;
        for (Map.Entry<Long, Double> e : data.entrySet()) {
            float x = l + (r - l) * (e.getKey() - a) / (float) (b - a), y = (float) (t + (bot - t) * (hi - e.getValue()) / (hi - lo));
            if (px >= 0) c.drawLine(px, py, x, y, p);
            if (data.size() <= 40) c.drawCircle(x, y, 3.5f * dp, p);
            px = x; py = y;
        }
    }
}
