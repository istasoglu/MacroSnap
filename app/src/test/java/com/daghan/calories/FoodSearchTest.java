package com.daghan.calories;

import static org.junit.Assert.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.*;

public class FoodSearchTest {
    static FoodSearch s;
    @BeforeClass public static void load() throws IOException {
        try (Reader r = new InputStreamReader(new FileInputStream("src/main/assets/foods.txt"), StandardCharsets.UTF_8)) { s = FoodSearch.load(r); }
    }
    static void grams(String in, Double g, String text) {
        FoodSearch.Query q = FoodSearch.parse(in);
        assertEquals(in, g, q.grams); assertEquals(in, text, q.text.replaceAll("\\s+", " "));
    }
    @Test public void amounts() {
        grams("chicken breast bonelss skinless 200 gr", 200.0, "chicken breast bonelss skinless");
        grams("200g rice", 200.0, "rice");
        grams("rice 0,5 kg cooked", 500.0, "rice cooked");
        grams("egg 150", 150.0, "egg");
        grams("150 egg", 150.0, "egg");
        grams("2 eggs", null, "2 eggs");
        grams("milk 2% 250ml", 250.0, "milk 2%");
        grams("7up", null, "7up");
        grams("banana", null, "banana");
        grams("feta 100 гр", 100.0, "feta");
        grams("0 g egg", null, "egg");
    }
    @Test public void everyFoodIsUsable() {
        assertTrue(s.size() > 13000);
        for (FoodSearch.Food f : s.find("chicken", 5000)) {
            assertEquals(f.name, FoodSearch.NAMES.length, f.nutrients.split("\\|", -1).length);
            assertNotNull(f.value(0)); assertNotNull(f.value(1));
        }
        assertEquals(FoodSearch.NAMES.length, FoodSearch.UNITS.length);
    }
    @Test public void finds() {
        String[][] cases = {
            {"chicken breast bonelss skinless", "Chicken, broiler or fryers, breast, skinless, boneless, meat only, raw"},
            {"chicken breast boneless skinless cooked", "Chicken, broiler or fryers, breast, skinless, boneless, meat only, cooked"},
            {"skinles chiken brest", "Chicken, broiler or fryers, breast, skinless"}, {"chicken breast", "Chicken, broiler or fryers, breast, skinless, boneless, meat only, raw"},
            {"egg", "Egg"}, {"eggs", "Egg"}, {"boiled egg", "Egg, whole, "}, {"banana", "Banana"}, {"bananna", "Banana"}, {"apple", "Apple"},
            {"white rice cooked", "Rice, white, cooked"}, {"whole milk", "Milk, whole"}, {"olive oil", "Olive oil"}, {"feta", "Cheese, feta"}, {"feta cheese", "Cheese, feta"},
            {"potato", "Potato"}, {"oats", "Oat"}, {"salmon", "Fish, salmon"}, {"tuna", "Fish, tuna"}, {"yoghurt", "Yogurt"}, {"greek yogurt", "Yogurt, Greek"}, {"minced beef", "Beef, ground"},
            {"avocado", "Avocado"}, {"almonds", "Almond"}, {"peanut butter", "Peanut butter"}, {"broccoli", "Broccoli"}, {"brocoli", "Broccoli"}, {"tomatos", "Tomato"}, {"lentils", "Lentil"},
            {"pasta", "Pasta"}, {"white bread", "Bread, white"}, {"pizza", "Pizza"}, {"honey", "Honey"}, {"sugar", "Sugar"}, {"butter", "Butter"}, {"cucumber", "Cucumber"}, {"hummus", "Hummus"},
            {"turkey breast", "Turkey"}, {"pork chop", "Pork"}, {"chedar", "Cheese, cheddar"}, {"cottage cheese", "Cheese, cottage"}, {"coke", "Soft drink, cola"}, {"beef steak", "Beef"}, {"shrimps", "Crustaceans, shrimp"}, {"rice", "Rice"}, {"chicken", "Chicken"}, {"cooked rice", "Rice"}};
        StringBuilder bad = new StringBuilder();
        for (String[] c : cases) {
            List<FoodSearch.Food> r = s.find(c[0], 4);
            StringBuilder b = new StringBuilder(c[0] + " ->");
            for (FoodSearch.Food f : r) b.append("\n     ").append(f.name).append(' ').append(f.value(0));
            System.out.println(b);
            if (r.isEmpty() || !r.get(0).name.startsWith(c[1])) bad.append('\n').append(b);
        }
        assertEquals("", bad.toString());
    }
    @Test public void partialAndNonsense() {
        String c = s.find("chick", 5).get(0).name; assertTrue(c, c.startsWith("Chick"));
        assertTrue(s.find("", 5).isEmpty());
        assertTrue(s.find("qqqqzzzzxx", 5).isEmpty());
        assertEquals(1, FoodSearch.distance("bonelss", "boneless", 2));
        assertEquals(1, FoodSearch.distance("chikcen", "chicken", 2));
    }
}
