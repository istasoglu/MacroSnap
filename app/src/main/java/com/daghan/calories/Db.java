package com.daghan.calories;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.util.*;

class Db extends SQLiteOpenHelper {
    static class Entry { long id, day; String name; double kcal, protein; Double grams, per, kcalPer, protPer, carbs, carbsPer;
        /** Photo file for a saved food. */ String photo;
        /** Nutrients per 100 g when the food came from the database. */ String n;
        /** A food in My foods rather than something eaten on a day. */ boolean saved; }

    Db(Context c) { super(c, "calories.db", null, 3); }
    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE entry(id INTEGER PRIMARY KEY, day INTEGER, name TEXT, kcal REAL, protein REAL, grams REAL, per REAL, kcalPer REAL, protPer REAL, n TEXT)");
        d.execSQL("CREATE INDEX entry_day ON entry(day)");
        d.execSQL("CREATE TABLE weight(day INTEGER PRIMARY KEY, kg REAL)");
        saved(d);
        v3(d);
    }
    private static void saved(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE saved(id INTEGER PRIMARY KEY, day INTEGER, name TEXT, kcal REAL, protein REAL, grams REAL, per REAL, kcalPer REAL, protPer REAL, n TEXT)");
    }
    @Override public void onUpgrade(SQLiteDatabase d, int a, int b) {
        if (a < 2) { d.execSQL("ALTER TABLE entry ADD COLUMN n TEXT"); saved(d); }
        if (a < 3) v3(d);
    }
    private static void v3(SQLiteDatabase d) {
        for (String t : new String[]{"entry", "saved"}) {
            d.execSQL("ALTER TABLE " + t + " ADD COLUMN carbs REAL");
            d.execSQL("ALTER TABLE " + t + " ADD COLUMN carbsPer REAL");
            d.execSQL("ALTER TABLE " + t + " ADD COLUMN photo TEXT");
        }
    }
    private static String table(Entry e) { return e.saved ? "saved" : "entry"; }

    void save(Entry e) {
        ContentValues v = new ContentValues();
        v.put("day", e.day); v.put("name", e.name); v.put("kcal", e.kcal); v.put("protein", e.protein);
        v.put("grams", e.grams); v.put("per", e.per); v.put("kcalPer", e.kcalPer); v.put("protPer", e.protPer); v.put("n", e.n);
        v.put("carbs", e.carbs); v.put("carbsPer", e.carbsPer); v.put("photo", e.photo);
        if (e.id == 0) e.id = getWritableDatabase().insertOrThrow(table(e), null, v);
        else getWritableDatabase().update(table(e), v, "id=" + e.id, null);
    }
    void delete(Entry e) { getWritableDatabase().delete(table(e), "id=" + e.id, null); }
    List<Entry> day(long day) { return list("SELECT * FROM entry WHERE day=" + day + " ORDER BY id", false); }
    /** Most recent version of every differently named food. */
    List<Entry> recent() { return list("SELECT * FROM entry WHERE id IN (SELECT MAX(id) FROM entry GROUP BY lower(name)) ORDER BY id DESC LIMIT 100", false); }
    List<Entry> saved() { return list("SELECT * FROM saved ORDER BY name COLLATE NOCASE", true); }

    private List<Entry> list(String sql, boolean saved) {
        List<Entry> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(sql, null)) {
            while (c.moveToNext()) {
                Entry e = new Entry();
                e.id = c.getLong(0); e.day = c.getLong(1); e.name = c.getString(2); e.kcal = c.getDouble(3); e.protein = c.getDouble(4);
                e.grams = opt(c, 5); e.per = opt(c, 6); e.kcalPer = opt(c, 7); e.protPer = opt(c, 8); e.n = c.getString(9); e.saved = saved;
                e.carbs = opt(c, c.getColumnIndexOrThrow("carbs")); e.carbsPer = opt(c, c.getColumnIndexOrThrow("carbsPer")); e.photo = c.getString(c.getColumnIndexOrThrow("photo"));
                out.add(e);
            }
        }
        return out;
    }
    private static Double opt(Cursor c, int i) { return c.isNull(i) ? null : Double.valueOf(c.getDouble(i)); }

    void setWeight(long day, Double kg) {
        if (kg == null) { getWritableDatabase().delete("weight", "day=" + day, null); return; }
        ContentValues v = new ContentValues();
        v.put("day", day); v.put("kg", kg);
        getWritableDatabase().insertWithOnConflict("weight", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }
    TreeMap<Long, Double> weights() {
        TreeMap<Long, Double> m = new TreeMap<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT day,kg FROM weight", null)) { while (c.moveToNext()) m.put(c.getLong(0), c.getDouble(1)); }
        return m;
    }
}
