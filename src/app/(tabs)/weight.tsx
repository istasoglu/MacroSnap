import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { Body, Button, Card, Label, NumberField, Row, Screen, Title } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useStore } from '@/lib/store';
import { dateKey, fromUnit, num, prettyDate, round, shiftDate, toUnit } from '@/lib/utils';

const CHART_HEIGHT = 140;

export default function WeightScreen() {
  const c = useTheme();
  const { weights, setWeight, deleteWeight, settings } = useStore();
  const unit = settings.weightUnit;
  const [value, setValue] = useState('');
  const [date, setDate] = useState(dateKey());

  const v = num(value);
  const save = () => {
    if (!(v > 0)) return;
    setWeight(date, fromUnit(v, unit));
    setValue('');
  };

  const show = (kg: number) => round(toUnit(kg, unit), 1);
  const latest = weights.at(-1);
  const first = weights[0];
  const weekAgo = [...weights].reverse().find((w) => w.date <= shiftDate(dateKey(), -7));

  // Chart: last 30 entries, bars scaled between min and max.
  const recent = weights.slice(-30);
  const min = Math.min(...recent.map((w) => w.kg));
  const max = Math.max(...recent.map((w) => w.kg));
  const span = Math.max(max - min, 0.5);

  const change = (from?: { kg: number }) => {
    if (!from || !latest) return '—';
    const d = show(latest.kg) - show(from.kg);
    return `${d > 0 ? '+' : ''}${round(d, 1)} ${unit}`;
  };

  return (
    <Screen>
      <Title>Weight</Title>

      <Card>
        <Row style={{ alignItems: 'flex-end' }}>
          <NumberField label={`Weight on ${prettyDate(date).toLowerCase()}`} suffix={unit} value={value} onChangeText={setValue} placeholder={latest ? String(show(latest.kg)) : '0'} />
          <Button title="Save" onPress={save} disabled={!(v > 0)} />
        </Row>
        <Row>
          <Pressable onPress={() => setDate(shiftDate(date, -1))} hitSlop={8}>
            <Text style={{ color: c.accent }}>‹ Earlier day</Text>
          </Pressable>
          {date !== dateKey() ? (
            <Pressable onPress={() => setDate(dateKey())} hitSlop={8}>
              <Text style={{ color: c.accent }}>Back to today</Text>
            </Pressable>
          ) : null}
        </Row>
      </Card>

      {latest ? (
        <Card>
          <Row>
            <View>
              <Label>Current</Label>
              <Text style={{ color: c.text, fontSize: 28, fontWeight: '700' }}>
                {show(latest.kg)} <Text style={{ fontSize: 16, color: c.textSecondary }}>{unit}</Text>
              </Text>
            </View>
            <View style={{ alignItems: 'flex-end', gap: 2 }}>
              <Label>Last 7 days: {change(weekAgo)}</Label>
              <Label>Since start: {change(first)}</Label>
            </View>
          </Row>

          {recent.length > 1 ? (
            <View style={styles.chart}>
              {recent.map((w) => (
                <View key={w.id} style={styles.barSlot}>
                  <View
                    style={{
                      height: 12 + ((w.kg - min) / span) * (CHART_HEIGHT - 12),
                      backgroundColor: w === latest ? c.accent : c.backgroundElement,
                      borderRadius: 4,
                    }}
                  />
                </View>
              ))}
            </View>
          ) : null}
        </Card>
      ) : (
        <Body muted style={{ textAlign: 'center' }}>
          Log your weight regularly (same time of day works best) to see your trend.
        </Body>
      )}

      {weights.length > 0 ? (
        <Card style={{ gap: 0 }}>
          {[...weights].reverse().map((w, i) => (
            <View key={w.id} style={[styles.item, i > 0 && { borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: c.border }]}>
              <Body style={{ flex: 1 }}>{prettyDate(w.date)}</Body>
              <Body>
                {show(w.kg)} {unit}
              </Body>
              <Pressable hitSlop={10} onPress={() => deleteWeight(w.id)}>
                <Text style={{ color: c.textSecondary, fontSize: 16 }}>✕</Text>
              </Pressable>
            </View>
          ))}
        </Card>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  chart: { height: CHART_HEIGHT, flexDirection: 'row', alignItems: 'flex-end', gap: 3 },
  barSlot: { flex: 1, maxWidth: 24, justifyContent: 'flex-end' },
  item: { flexDirection: 'row', alignItems: 'center', gap: Spacing.three, paddingVertical: Spacing.two + 2 },
});
