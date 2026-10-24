import { router } from 'expo-router';
import { useState } from 'react';
import { Alert, Platform, Pressable, StyleSheet, Text, View } from 'react-native';

import { Body, Button, Card, Label, ProgressBar, Row, Screen, Title } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useStore } from '@/lib/store';
import { MEALS, type LogEntry } from '@/lib/types';
import { dateKey, prettyDate, round, shiftDate, sum } from '@/lib/utils';

export default function TodayScreen() {
  const c = useTheme();
  const { entries, goals, deleteEntry } = useStore();
  const [date, setDate] = useState(dateKey());

  const dayEntries = entries.filter((e) => e.date === date);
  const total = sum(dayEntries.map((e) => e.macros));
  const caloriesLeft = goals.calories - total.calories;

  const confirmDelete = (e: LogEntry) => {
    const message = `Remove ${e.name} (${round(e.grams)} g)?`;
    if (Platform.OS === 'web') {
      if (globalThis.confirm?.(message)) deleteEntry(e.id);
      return;
    }
    Alert.alert('Remove food', message, [
      { text: 'Cancel', style: 'cancel' },
      { text: 'Remove', style: 'destructive', onPress: () => deleteEntry(e.id) },
    ]);
  };

  return (
    <Screen>
      <Title>MacroSnap</Title>

      <Row>
        <Pressable hitSlop={12} onPress={() => setDate(shiftDate(date, -1))}>
          <Text style={[styles.arrow, { color: c.accent }]}>‹</Text>
        </Pressable>
        <Pressable onPress={() => setDate(dateKey())}>
          <Text style={[styles.date, { color: c.text }]}>{prettyDate(date)}</Text>
        </Pressable>
        <Pressable hitSlop={12} onPress={() => setDate(shiftDate(date, 1))}>
          <Text style={[styles.arrow, { color: c.accent }]}>›</Text>
        </Pressable>
      </Row>

      <Card>
        <Row style={{ alignItems: 'flex-end' }}>
          <View>
            <Label>Calories</Label>
            <Text style={[styles.big, { color: c.text }]}>
              {round(total.calories)}
              <Text style={{ fontSize: 16, color: c.textSecondary }}> / {goals.calories} kcal</Text>
            </Text>
          </View>
          <View style={{ alignItems: 'flex-end' }}>
            <Text style={{ fontSize: 20, fontWeight: '700', color: caloriesLeft < 0 ? c.danger : c.accent }}>
              {round(Math.abs(caloriesLeft))}
            </Text>
            <Label>{caloriesLeft < 0 ? 'over' : 'left'}</Label>
          </View>
        </Row>
        <ProgressBar value={total.calories} max={goals.calories} color={c.calories} />

        <View style={{ flexDirection: 'row', gap: Spacing.three }}>
          {(
            [
              ['Protein', total.protein, goals.protein, c.protein],
              ['Carbs', total.carbs, goals.carbs, c.carbs],
              ['Fat', total.fat, goals.fat, c.fat],
            ] as const
          ).map(([label, value, goal, color]) => (
            <View key={label} style={{ flex: 1, gap: 6 }}>
              <Label>{label}</Label>
              <Text style={{ color: c.text, fontWeight: '600' }}>
                {round(value)}
                <Text style={{ color: c.textSecondary, fontWeight: '400' }}> / {goal} g</Text>
              </Text>
              <ProgressBar value={value} max={goal} color={color} />
            </View>
          ))}
        </View>
      </Card>

      <Button title="+  Add food" onPress={() => router.push({ pathname: '/add-food', params: { date } })} />

      {MEALS.map((meal) => {
        const items = dayEntries.filter((e) => e.meal === meal.key);
        if (items.length === 0) return null;
        const mealTotal = sum(items.map((e) => e.macros));
        return (
          <Card key={meal.key} style={{ gap: Spacing.two }}>
            <Row>
              <Text style={{ color: c.text, fontWeight: '700', fontSize: 17 }}>{meal.label}</Text>
              <Label>{round(mealTotal.calories)} kcal</Label>
            </Row>
            {items.map((e) => (
              <Pressable
                key={e.id}
                onLongPress={() => confirmDelete(e)}
                style={[styles.entry, { borderTopColor: c.border }]}>
                <View style={{ flex: 1, gap: 2 }}>
                  <Body>{e.name}</Body>
                  <Text style={{ color: c.textSecondary, fontSize: 12 }}>
                    {round(e.grams)} g · P {round(e.macros.protein)} · C {round(e.macros.carbs)} · F {round(e.macros.fat)}
                  </Text>
                </View>
                <Text style={{ color: c.text, fontWeight: '600' }}>{round(e.macros.calories)}</Text>
                <Pressable hitSlop={10} onPress={() => confirmDelete(e)}>
                  <Text style={{ color: c.textSecondary, fontSize: 18 }}>✕</Text>
                </Pressable>
              </Pressable>
            ))}
          </Card>
        );
      })}

      {dayEntries.length === 0 ? (
        <Body muted style={{ textAlign: 'center', marginTop: Spacing.four }}>
          Nothing logged yet. Snap your food, scan a label or barcode, or type it in.
        </Body>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  arrow: { fontSize: 34, fontWeight: '300', paddingHorizontal: 8 },
  date: { fontSize: 17, fontWeight: '600' },
  big: { fontSize: 32, fontWeight: '700' },
  entry: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: Spacing.three,
    paddingTop: Spacing.two,
    borderTopWidth: StyleSheet.hairlineWidth,
  },
});
