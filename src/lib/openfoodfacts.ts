import type { Macros } from './types';

export type BarcodeProduct = {
  name: string;
  per100g: Macros;
  servingGrams?: number;
};

/** Looks up a barcode in Open Food Facts (free, no key). Returns null if not found. */
export async function lookupBarcode(code: string): Promise<BarcodeProduct | null> {
  const url =
    `https://world.openfoodfacts.org/api/v2/product/${encodeURIComponent(code)}.json` +
    '?fields=product_name,brands,nutriments,serving_quantity';
  const res = await fetch(url, { headers: { 'User-Agent': 'MacroSnap/1.0 (personal app)' } });
  if (!res.ok) return null;
  const json = await res.json();
  if (json.status !== 1 || !json.product) return null;

  const p = json.product;
  const n = p.nutriments ?? {};
  const kcal = n['energy-kcal_100g'] ?? (n['energy_100g'] != null ? n['energy_100g'] / 4.184 : undefined);
  if (kcal == null) return null;

  const name = [p.brands?.split(',')[0]?.trim(), p.product_name].filter(Boolean).join(' ') || 'Scanned product';
  const serving = Number(p.serving_quantity);
  return {
    name,
    per100g: {
      calories: Number(kcal) || 0,
      protein: Number(n.proteins_100g) || 0,
      carbs: Number(n.carbohydrates_100g) || 0,
      fat: Number(n.fat_100g) || 0,
    },
    servingGrams: Number.isFinite(serving) && serving > 0 ? serving : undefined,
  };
}
