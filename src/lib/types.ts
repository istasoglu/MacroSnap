export type Macros = {
  calories: number;
  protein: number;
  carbs: number;
  fat: number;
};

export type Meal = 'breakfast' | 'lunch' | 'dinner' | 'snack';

export const MEALS: { key: Meal; label: string }[] = [
  { key: 'breakfast', label: 'Breakfast' },
  { key: 'lunch', label: 'Lunch' },
  { key: 'dinner', label: 'Dinner' },
  { key: 'snack', label: 'Snacks' },
];

export type FoodSource = 'manual' | 'label' | 'photo' | 'barcode';

/** A saved food in "My foods". Nutrition is always stored per 100 g. */
export type Food = {
  id: string;
  name: string;
  per100g: Macros;
  servingGrams?: number;
  source: FoodSource;
  updatedAt: number;
};

/** One thing you ate. `macros` is the total for the grams eaten. */
export type LogEntry = {
  id: string;
  date: string; // YYYY-MM-DD, local time
  createdAt: number;
  meal: Meal;
  name: string;
  grams: number;
  per100g: Macros;
  macros: Macros;
  foodId?: string;
};

export type WeightEntry = {
  id: string;
  date: string; // YYYY-MM-DD
  kg: number;
};

export type Goals = Macros;

export type Settings = {
  weightUnit: 'kg' | 'lb';
};
