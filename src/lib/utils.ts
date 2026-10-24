import type { Macros } from './types';

export const ZERO: Macros = { calories: 0, protein: 0, carbs: 0, fat: 0 };

export function uid() {
  return Date.now().toString(36) + Math.random().toString(36).slice(2, 8);
}

/** Local date as YYYY-MM-DD. */
export function dateKey(d = new Date()) {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export function parseDateKey(key: string) {
  const [y, m, d] = key.split('-').map(Number);
  return new Date(y, m - 1, d);
}

export function shiftDate(key: string, days: number) {
  const d = parseDateKey(key);
  d.setDate(d.getDate() + days);
  return dateKey(d);
}

export function prettyDate(key: string) {
  const today = dateKey();
  if (key === today) return 'Today';
  if (key === shiftDate(today, -1)) return 'Yesterday';
  if (key === shiftDate(today, 1)) return 'Tomorrow';
  return parseDateKey(key).toLocaleDateString(undefined, {
    weekday: 'short',
    month: 'short',
    day: 'numeric',
  });
}

/** Accepts "12,5" as well as "12.5". Returns NaN for empty/invalid input. */
export function num(text: string) {
  const cleaned = text.replace(',', '.').trim();
  if (cleaned === '') return NaN;
  return Number(cleaned);
}

export function scale(per100g: Macros, grams: number): Macros {
  const f = grams / 100;
  return {
    calories: per100g.calories * f,
    protein: per100g.protein * f,
    carbs: per100g.carbs * f,
    fat: per100g.fat * f,
  };
}

export function sum(list: Macros[]): Macros {
  return list.reduce(
    (a, m) => ({
      calories: a.calories + m.calories,
      protein: a.protein + m.protein,
      carbs: a.carbs + m.carbs,
      fat: a.fat + m.fat,
    }),
    ZERO,
  );
}

export function round(n: number, digits = 0) {
  const p = 10 ** digits;
  return Math.round(n * p) / p;
}

/** Text for an input field: blank for 0/NaN-ish, trimmed decimals otherwise. */
export function fieldText(n: number | null | undefined, digits = 1) {
  if (n == null || !Number.isFinite(n)) return '';
  return String(round(n, digits));
}

export const KG_PER_LB = 0.45359237;
export const toUnit = (kg: number, unit: 'kg' | 'lb') => (unit === 'kg' ? kg : kg / KG_PER_LB);
export const fromUnit = (v: number, unit: 'kg' | 'lb') => (unit === 'kg' ? v : v * KG_PER_LB);
