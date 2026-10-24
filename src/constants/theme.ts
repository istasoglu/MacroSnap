import { Platform } from 'react-native';

export const Colors = {
  light: {
    text: '#111316',
    textSecondary: '#60646C',
    background: '#F4F5F7',
    card: '#FFFFFF',
    border: '#E2E4E8',
    backgroundElement: '#ECEEF1',
    accent: '#16A34A',
    accentText: '#FFFFFF',
    danger: '#DC2626',
    calories: '#16A34A',
    protein: '#3B82F6',
    carbs: '#F59E0B',
    fat: '#EC4899',
  },
  dark: {
    text: '#F4F5F7',
    textSecondary: '#A0A4AB',
    background: '#0B0C0E',
    card: '#17191C',
    border: '#2A2D31',
    backgroundElement: '#212327',
    accent: '#22C55E',
    accentText: '#06210F',
    danger: '#F87171',
    calories: '#22C55E',
    protein: '#60A5FA',
    carbs: '#FBBF24',
    fat: '#F472B6',
  },
} as const;

export type ThemeColors = { [K in keyof typeof Colors.light]: string };

export const Spacing = {
  half: 2,
  one: 4,
  two: 8,
  three: 16,
  four: 24,
  five: 32,
  six: 64,
} as const;

export const BottomTabInset = Platform.select({ ios: 50, android: 80 }) ?? 0;
export const MaxContentWidth = 800;
