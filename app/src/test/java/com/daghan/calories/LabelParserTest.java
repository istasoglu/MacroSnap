package com.daghan.calories;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

public class LabelParserTest {
    /** Monospace text block -> positioned words; slope tilts the rows. */
    static LabelParser.Result p(double slope, String... lines) {
        List<LabelParser.Word> w = new ArrayList<>();
        for (int y = 0; y < lines.length; y++) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\S+").matcher(lines[y]);
            while (m.find()) { double x = (m.start() + m.end()) * 5; w.add(new LabelParser.Word(m.group(), x, y * 30 + x * slope, (m.end() - m.start()) * 10, 20)); }
        }
        Collections.shuffle(w, new Random(1));
        return new LabelParser().parse(w);
    }
    static void check(LabelParser.Result r, double k, Double pr, Double per) {
        assertEquals(Double.valueOf(k), r.kcal); assertEquals(pr, r.protein); assertEquals(per, r.per);
    }
    @Test public void turkish() {
        for (double s : new double[]{0, .02, -.02, .06, -.06, .1, -.1}) check(p(s,
            "Besin Değerleri         100 g      Porsiyon 30 g  %RA",
            "Enerji (kJ/kcal)        2247/539   674/162        %8",
            "Yağ                     30,9 g     9,3 g          %13",
            "Doymuş yağ              10,6 g     3,2 g          %16",
            "Karbonhidrat            57,5 g     17,3 g         %7",
            "Şekerler                56,3 g     16,9 g         %19",
            "Protein                 6,3 g      1,9 g          %4"), 539, 6.3, 100.0);
    }
    @Test public void servingColumnFirst() {
        LabelParser.Result r = p(0,
            "                Per serving 30g    Per 100g",
            "Energy          474kJ/113kcal      1580kJ/375kcal",
            "Fat             0.9g               3.0g",
            "Carbohydrate    20g                67g",
            "Protein         3.6g               12g");
        check(r, 375, 12.0, 100.0);
        assertFalse(r.suspicious);
    }
    @Test public void us() {
        LabelParser.Result r = p(0, "Nutrition Facts", "Serving size  2/3 cup (55g)", "Amount per serving", "Calories      230", "% Daily Value*",
            "Total Fat 8g     10%", "Saturated Fat 1g    5%", "Trans Fat 0g", "Total Carbohydrate 37g   13%", "Protein 3g", "2,000 calories a day is used for general nutrition advice.");
        check(r, 230, 3.0, 55.0);
        assertEquals(Double.valueOf(8), r.fat);
    }
    @Test public void gReadAs9() {
        check(p(0, "Per 100 g", "Energy 1046 kJ", "      250 kcal", "Fat 109", "Carbohydrate 30.09", "Protein 109"), 250, 10.0, 100.0);
    }
    @Test public void energyTwoRowsBare() {
        check(p(0, "Nutrition        per 100 g", "Energy kJ        1046", "Energy kcal      250", "Protein          10 g"), 250, 10.0, 100.0);
    }
    @Test public void kjOnlyAndNoBasis() { check(p(0, "Energy 418 kJ", "Protein 5 g"), 100, 5.0, null); }
    @Test public void nothing() { LabelParser.Result r = p(0, "hello world"); assertNull(r.kcal); assertNull(r.protein); }
    @Test public void german() {
        check(p(0, "Durchschnittliche Nährwerte   pro 100 g", "Brennwert    1046 kJ / 250 kcal", "Fett   10 g", "davon gesättigte Fettsäuren 2 g", "Kohlenhydrate 30 g", "Eiweiß 10 g"), 250, 10.0, 100.0);
    }
    @Test public void hungarian() {
        check(p(0, "Átlagos tápérték        100 g      1 adag (30 g)", "Energia                 1580 kJ / 375 kcal      474 kJ / 113 kcal", "Zsír                    3,0 g      0,9 g", "amelyből telített zsírsavak  0,6 g   0,2 g",
            "Szénhidrát              67 g       20 g", "amelyből cukrok         3,3 g      1 g", "Fehérje                 12 g       3,6 g", "Só                      1,1 g      0,3 g"), 375, 12.0, 100.0);
    }
    @Test public void bulgarian() {
        check(p(0, "Хранителна стойност     на 100 r", "Енергийна стойност      1580 kJ / 375 ккал", "Мазнини                 3,0 r", "от които наситени мастни киселини 0,6 r",
            "Въглехидрати            67 r", "от които захари         3,3 r", "Белтъци                 12 r", "Сол                     1,1 r"), 375, 12.0, 100.0);
    }
    @Test public void highProteinServing() { check(p(0, "Serving size (200 g)", "Calories 900", "Protein 140 g"), 900, 140.0, 200.0); }
}
