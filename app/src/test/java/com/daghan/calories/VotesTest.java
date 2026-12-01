package com.daghan.calories;

import static org.junit.Assert.*;
import org.junit.Test;

public class VotesTest {
    static LabelParser.Result r(Double k, Double p, Double per) { LabelParser.Result r = new LabelParser.Result(); r.kcal = k; r.protein = p; r.per = per; return r; }
    @Test public void misreadsAreOutvoted() {
        Votes v = new Votes();
        v.add(r(359.0, 12.0, 100.0), 2);
        v.add(r(375.0, 12.0, null), 2);
        assertFalse(v.done());
        for (int i = 0; i < 4; i++) v.add(r(375.0, i == 0 ? 72.0 : 12.0, 100.0), 2);
        assertTrue(v.done());
        assertEquals(Double.valueOf(375), v.best().kcal);
        assertEquals(Double.valueOf(12), v.best().protein);
    }
    @Test public void neverFinishesOnImpossibleOrDisagreeingValues() {
        Votes v = new Votes();
        for (int i = 0; i < 20; i++) v.add(r(50.0, 60.0, 100.0), 2);
        assertFalse(v.done());
        v = new Votes();
        for (int i = 0; i < 20; i++) v.add(r(i % 2 == 0 ? 100.0 : 200.0, 5.0, 100.0), 2);
        assertFalse(v.done());
    }
    @Test public void unknownGramsLetThroughLater() {
        Votes v = new Votes();
        for (int i = 0; i < 13; i++) v.add(r(100.0, 5.0, null), 2);
        assertFalse(v.done());
        v.add(r(100.0, 5.0, null), 2);
        assertTrue(v.done());
    }
    @Test public void emptyFramesIgnored() { Votes v = new Votes(); v.add(null, 2); v.add(r(null, null, 100.0), 2); assertEquals(0, v.frames); }
    @Test public void columnsNeverMix() {
        Votes v = new Votes();
        for (int i = 0; i < 3; i++) v.add(r(113.0, null, 30.0), 2);
        for (int i = 0; i < 4; i++) v.add(r(375.0, 12.0, 100.0), 2);
        assertTrue(v.done());
        assertEquals(Double.valueOf(375), v.best().kcal);
        assertEquals(Double.valueOf(100), v.best().per);
    }
}
