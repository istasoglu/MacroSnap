import AsyncStorage from '@react-native-async-storage/async-storage';
import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';

import type { Food, Goals, LogEntry, Settings, WeightEntry } from './types';
import { uid } from './utils';

type Data = {
  entries: LogEntry[];
  foods: Food[];
  weights: WeightEntry[];
  goals: Goals;
  settings: Settings;
};

const DEFAULTS: Data = {
  entries: [],
  foods: [],
  weights: [],
  goals: { calories: 2200, protein: 150, carbs: 220, fat: 70 },
  settings: { weightUnit: 'kg' },
};

const KEYS = Object.keys(DEFAULTS) as (keyof Data)[];
const storageKey = (k: keyof Data) => `macrosnap:${k}`;

type Store = Data & {
  loaded: boolean;
  addEntry: (e: Omit<LogEntry, 'id' | 'createdAt'>) => void;
  deleteEntry: (id: string) => void;
  /** Saves a food to "My foods", replacing one with the same name. Returns its id. */
  saveFood: (f: Omit<Food, 'id' | 'updatedAt'>) => string;
  deleteFood: (id: string) => void;
  setWeight: (date: string, kg: number) => void;
  deleteWeight: (id: string) => void;
  setGoals: (g: Goals) => void;
  setSettings: (s: Settings) => void;
};

const StoreContext = createContext<Store | null>(null);

export function StoreProvider({ children }: { children: ReactNode }) {
  const [data, setData] = useState<Data>(DEFAULTS);
  const [loaded, setLoaded] = useState(false);

  useEffect(() => {
    (async () => {
      const pairs = await AsyncStorage.multiGet(KEYS.map(storageKey));
      const next = { ...DEFAULTS };
      pairs.forEach(([, value], i) => {
        if (value == null) return;
        try {
          (next as Record<string, unknown>)[KEYS[i]] = JSON.parse(value);
        } catch {
          // Corrupt value: keep the default for this slice.
        }
      });
      setData(next);
      setLoaded(true);
    })();
  }, []);

  const update = <K extends keyof Data>(key: K, fn: (prev: Data[K]) => Data[K]) => {
    setData((prev) => {
      const value = fn(prev[key]);
      AsyncStorage.setItem(storageKey(key), JSON.stringify(value));
      return { ...prev, [key]: value };
    });
  };

  const saveFood: Store['saveFood'] = (f) => {
    const existing = data.foods.find((x) => x.name.trim().toLowerCase() === f.name.trim().toLowerCase());
    const id = existing?.id ?? uid();
    update('foods', (foods) => [
      { ...f, id, updatedAt: Date.now() },
      ...foods.filter((x) => x.id !== id),
    ]);
    return id;
  };

  const store: Store = {
    ...data,
    loaded,
    addEntry: (e) => update('entries', (list) => [...list, { ...e, id: uid(), createdAt: Date.now() }]),
    deleteEntry: (id) => update('entries', (list) => list.filter((e) => e.id !== id)),
    saveFood,
    deleteFood: (id) => update('foods', (list) => list.filter((f) => f.id !== id)),
    setWeight: (date, kg) =>
      update('weights', (list) =>
        [...list.filter((w) => w.date !== date), { id: uid(), date, kg }].sort((a, b) =>
          a.date.localeCompare(b.date),
        ),
      ),
    deleteWeight: (id) => update('weights', (list) => list.filter((w) => w.id !== id)),
    setGoals: (g) => update('goals', () => g),
    setSettings: (s) => update('settings', () => s),
  };

  return <StoreContext.Provider value={store}>{children}</StoreContext.Provider>;
}

export function useStore() {
  const store = useContext(StoreContext);
  if (!store) throw new Error('useStore must be used inside <StoreProvider>');
  return store;
}
