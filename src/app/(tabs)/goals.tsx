import { useEffect, useState } from 'react';
import { Linking, Text } from 'react-native';

import { Body, Button, Card, Field, Label, NumberField, Row, Screen, Segmented, Title } from '@/components/ui';
import { useTheme } from '@/hooks/use-theme';
import { getApiKey, setApiKey } from '@/lib/ai';
import { useStore } from '@/lib/store';
import { fieldText, num, round } from '@/lib/utils';

export default function GoalsScreen() {
  const { loaded } = useStore();
  // Mount the form only after stored goals load, so its inputs start with the saved values.
  return loaded ? <GoalsForm /> : <Screen>{null}</Screen>;
}

function GoalsForm() {
  const c = useTheme();
  const { goals, setGoals, settings, setSettings } = useStore();

  const [cal, setCal] = useState(fieldText(goals.calories, 0));
  const [protein, setProtein] = useState(fieldText(goals.protein, 0));
  const [carbs, setCarbs] = useState(fieldText(goals.carbs, 0));
  const [fat, setFat] = useState(fieldText(goals.fat, 0));
  const [saved, setSaved] = useState(false);

  const [key, setKey] = useState('');
  const [hasKey, setHasKey] = useState(false);
  const [keySaved, setKeySaved] = useState(false);

  useEffect(() => {
    getApiKey().then((k) => setHasKey(!!k));
  }, []);

  const p = num(protein) || 0;
  const cb = num(carbs) || 0;
  const f = num(fat) || 0;
  const macroKcal = p * 4 + cb * 4 + f * 9;
  const calories = num(cal);

  const save = () => {
    if (!(calories > 0)) return;
    setGoals({ calories: round(calories), protein: round(p), carbs: round(cb), fat: round(f) });
    setSaved(true);
    setTimeout(() => setSaved(false), 1500);
  };

  const fillFromMacros = () => setCal(String(round(macroKcal)));

  const saveKey = async () => {
    await setApiKey(key);
    setHasKey(!!key.trim());
    setKey('');
    setKeySaved(true);
    setTimeout(() => setKeySaved(false), 1500);
  };

  return (
    <Screen>
      <Title>Goals</Title>

      <Card>
        <Label>Daily targets</Label>
        <NumberField label="Calories" suffix="kcal" value={cal} onChangeText={setCal} />
        <Row>
          <NumberField label="Protein" suffix="g" value={protein} onChangeText={setProtein} />
          <NumberField label="Carbs" suffix="g" value={carbs} onChangeText={setCarbs} />
          <NumberField label="Fat" suffix="g" value={fat} onChangeText={setFat} />
        </Row>
        <Body muted>
          Your macros add up to {round(macroKcal)} kcal
          {Number.isFinite(calories) && Math.abs(macroKcal - calories) > 50 ? (
            <Text style={{ color: c.carbs }}> ({round(macroKcal - calories)} vs. your calorie goal)</Text>
          ) : null}
          . Protein and carbs are 4 kcal per gram, fat is 9.
        </Body>
        <Row>
          <Button variant="secondary" title="Use macro total" onPress={fillFromMacros} style={{ flex: 1 }} />
          <Button title={saved ? 'Saved ✓' : 'Save goals'} onPress={save} style={{ flex: 1 }} />
        </Row>
      </Card>

      <Card>
        <Label>Weight unit</Label>
        <Segmented
          options={[
            { key: 'kg', label: 'Kilograms (kg)' },
            { key: 'lb', label: 'Pounds (lb)' },
          ]}
          value={settings.weightUnit}
          onChange={(u) => setSettings({ ...settings, weightUnit: u })}
        />
      </Card>

      <Card>
        <Label>Photo scanning (AI)</Label>
        <Body muted>
          “Snap food” and “Scan label” use Claude to read photos. Each person adds their own Anthropic API key here.
          It is stored only on this phone. Barcode scanning and manual entry work without a key.
        </Body>
        <Body>{hasKey ? '✅ API key saved' : '⚠️ No API key yet'}</Body>
        <Field
          label={hasKey ? 'Replace key' : 'API key'}
          value={key}
          onChangeText={setKey}
          placeholder="sk-ant-..."
          autoCapitalize="none"
          autoCorrect={false}
          secureTextEntry
        />
        <Row>
          <Button
            variant="secondary"
            title="Get a key"
            onPress={() => Linking.openURL('https://console.anthropic.com/settings/keys')}
            style={{ flex: 1 }}
          />
          <Button title={keySaved ? 'Saved ✓' : 'Save key'} onPress={saveKey} disabled={!key.trim()} style={{ flex: 1 }} />
        </Row>
        {hasKey ? (
          <Button
            variant="danger"
            title="Remove key"
            onPress={async () => {
              await setApiKey('');
              setHasKey(false);
            }}
          />
        ) : null}
      </Card>
    </Screen>
  );
}
