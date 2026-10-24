import { CameraView, useCameraPermissions, type BarcodeScanningResult } from 'expo-camera';
import * as ImagePicker from 'expo-image-picker';
import { router, useLocalSearchParams } from 'expo-router';
import { useRef, useState } from 'react';
import { ActivityIndicator, Alert, FlatList, Modal, Platform, Pressable, StyleSheet, Text, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { Body, Button, Card, Field, Label, NumberField, Row, Screen, Segmented, Tile } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { analyzePhoto, describeError, type ScanMode } from '@/lib/ai';
import { lookupBarcode } from '@/lib/openfoodfacts';
import { useStore } from '@/lib/store';
import { MEALS, type Food, type FoodSource, type Macros, type Meal } from '@/lib/types';
import { dateKey, fieldText, num, round, scale } from '@/lib/utils';

type Basis = '100g' | 'serving';

function defaultMeal(): Meal {
  const h = new Date().getHours();
  if (h < 11) return 'breakfast';
  if (h < 16) return 'lunch';
  if (h < 21) return 'dinner';
  return 'snack';
}

function showError(title: string, message: string) {
  if (Platform.OS === 'web') globalThis.alert?.(`${title}\n\n${message}`);
  else Alert.alert(title, message);
}

/** Asks camera vs. library, returns the picked image uri or null. */
function pickImage(): Promise<string | null> {
  const fromCamera = async () => {
    const perm = await ImagePicker.requestCameraPermissionsAsync();
    if (!perm.granted) {
      showError('Camera access needed', 'Allow camera access in your phone settings to take a photo.');
      return null;
    }
    const r = await ImagePicker.launchCameraAsync({ mediaTypes: ['images'], quality: 1 });
    return r.canceled ? null : r.assets[0].uri;
  };
  const fromLibrary = async () => {
    const r = await ImagePicker.launchImageLibraryAsync({ mediaTypes: ['images'], quality: 1 });
    return r.canceled ? null : r.assets[0].uri;
  };
  if (Platform.OS === 'web') return fromLibrary();
  return new Promise((resolve) => {
    Alert.alert('Add a photo', undefined, [
      { text: 'Take photo', onPress: () => fromCamera().then(resolve) },
      { text: 'Choose from library', onPress: () => fromLibrary().then(resolve) },
      { text: 'Cancel', style: 'cancel', onPress: () => resolve(null) },
    ]);
  });
}

export default function AddFoodScreen() {
  const c = useTheme();
  const params = useLocalSearchParams<{ date?: string }>();
  const date = params.date ?? dateKey();
  const { foods, saveFood, addEntry, deleteFood } = useStore();

  const [name, setName] = useState('');
  const [basis, setBasis] = useState<Basis>('100g');
  const [servingGrams, setServingGrams] = useState('');
  const [cal, setCal] = useState('');
  const [protein, setProtein] = useState('');
  const [carbs, setCarbs] = useState('');
  const [fat, setFat] = useState('');
  const [grams, setGrams] = useState('');
  const [meal, setMeal] = useState<Meal>(defaultMeal());
  const [source, setSource] = useState<FoodSource>('manual');
  const [busy, setBusy] = useState<string | null>(null);
  const [note, setNote] = useState<string | null>(null);
  const [showScanner, setShowScanner] = useState(false);
  const [showFoods, setShowFoods] = useState(false);

  const fill = (f: { name: string; per100g: Macros; servingGrams?: number | null; grams?: number | null }, src: FoodSource) => {
    setName(f.name);
    setBasis('100g');
    setCal(fieldText(f.per100g.calories, 0));
    setProtein(fieldText(f.per100g.protein));
    setCarbs(fieldText(f.per100g.carbs));
    setFat(fieldText(f.per100g.fat));
    setServingGrams(fieldText(f.servingGrams));
    setGrams(fieldText(f.grams ?? f.servingGrams ?? null, 0));
    setSource(src);
  };

  const scanPhoto = async (mode: ScanMode) => {
    const uri = await pickImage();
    if (!uri) return;
    setBusy(mode === 'label' ? 'Reading the label…' : 'Looking at your food…');
    setNote(null);
    try {
      const r = await analyzePhoto(uri, mode);
      fill(
        {
          name: r.name,
          per100g: { calories: r.calories_per_100g, protein: r.protein_per_100g, carbs: r.carbs_per_100g, fat: r.fat_per_100g },
          servingGrams: r.serving_size_g,
          grams: mode === 'food' ? r.estimated_grams : null,
        },
        mode === 'label' ? 'label' : 'photo',
      );
      setNote(
        mode === 'label'
          ? 'Values read from the label (per 100 g). Check them, then enter how many grams you ate.'
          : `AI estimate${r.notes ? `: ${r.notes}` : ''}. Weigh it and fix the grams if you can.`,
      );
    } catch (e) {
      showError('Could not scan', describeError(e));
    } finally {
      setBusy(null);
    }
  };

  const onBarcode = async (code: string) => {
    setShowScanner(false);
    setBusy('Looking up barcode…');
    setNote(null);
    try {
      const product = await lookupBarcode(code);
      if (!product) {
        showError('Not found', `Barcode ${code} isn't in the Open Food Facts database. Try scanning the label instead.`);
        return;
      }
      fill(product, 'barcode');
      setNote('From Open Food Facts (per 100 g). Double-check against the package.');
    } catch (e) {
      showError('Lookup failed', describeError(e));
    } finally {
      setBusy(null);
    }
  };

  // Values the user typed, converted to per 100 g.
  const typed: Macros = { calories: num(cal), protein: num(protein), carbs: num(carbs), fat: num(fat) };
  const sg = num(servingGrams);
  const factor = basis === '100g' ? 1 : 100 / sg;
  const per100g: Macros = {
    calories: typed.calories * factor,
    protein: (typed.protein || 0) * factor,
    carbs: (typed.carbs || 0) * factor,
    fat: (typed.fat || 0) * factor,
  };
  const g = num(grams);
  const valid =
    name.trim() !== '' && Number.isFinite(per100g.calories) && per100g.calories >= 0 && Number.isFinite(g) && g > 0;
  const preview = valid ? scale(per100g, g) : null;

  const changeBasis = (b: Basis) => {
    if (b === basis) return;
    // Convert what's typed so the numbers stay correct when switching.
    if (Number.isFinite(sg) && sg > 0) {
      const f = b === 'serving' ? sg / 100 : 100 / sg;
      const conv = (t: string, d: number) => (Number.isFinite(num(t)) ? fieldText(num(t) * f, d) : t);
      setCal(conv(cal, 0));
      setProtein(conv(protein, 1));
      setCarbs(conv(carbs, 1));
      setFat(conv(fat, 1));
    }
    setBasis(b);
  };

  const save = () => {
    if (basis === 'serving' && !(sg > 0)) {
      showError('Serving size needed', 'Enter the serving size in grams (it is printed on the label).');
      return;
    }
    if (!valid || !preview) {
      showError('Missing info', 'Enter a name, the calories, and how many grams you ate.');
      return;
    }
    const foodId = saveFood({
      name: name.trim(),
      per100g,
      servingGrams: sg > 0 ? sg : undefined,
      source,
    });
    addEntry({ date, meal, name: name.trim(), grams: g, per100g, macros: preview, foodId });
    router.back();
  };

  const perLabel = basis === '100g' ? 'per 100 g' : 'per serving';

  return (
    <Screen tabs={false}>
      <View style={styles.tiles}>
        <Tile icon="📸" title="Snap food" subtitle="AI estimates it" onPress={() => scanPhoto('food')} />
        <Tile icon="🏷️" title="Scan label" subtitle="Nutrition facts" onPress={() => scanPhoto('label')} />
        {Platform.OS !== 'web' ? (
          <Tile icon="▥" title="Barcode" subtitle="Packaged food" onPress={() => setShowScanner(true)} />
        ) : null}
        <Tile icon="⭐" title="My foods" subtitle={`${foods.length} saved`} onPress={() => setShowFoods(true)} />
      </View>

      {busy ? (
        <Card style={{ flexDirection: 'row', alignItems: 'center' }}>
          <ActivityIndicator color={c.accent} />
          <Body>{busy}</Body>
        </Card>
      ) : null}

      {note ? (
        <Card style={{ backgroundColor: c.backgroundElement }}>
          <Body muted>{note}</Body>
        </Card>
      ) : null}

      <Card>
        <Field label="Food name" value={name} onChangeText={setName} placeholder="e.g. Oats" autoCapitalize="sentences" />

        <View style={{ gap: Spacing.one }}>
          <Label>Nutrition values are</Label>
          <Segmented
            options={[
              { key: '100g', label: 'Per 100 g' },
              { key: 'serving', label: 'Per serving' },
            ]}
            value={basis}
            onChange={changeBasis}
          />
        </View>

        {basis === 'serving' || servingGrams ? (
          <NumberField label="Serving size" suffix="g" value={servingGrams} onChangeText={setServingGrams} placeholder="e.g. 30" />
        ) : null}

        <Row>
          <NumberField label={`Calories ${perLabel}`} suffix="kcal" value={cal} onChangeText={setCal} placeholder="0" />
        </Row>
        <Row>
          <NumberField label="Protein" suffix="g" value={protein} onChangeText={setProtein} placeholder="0" />
          <NumberField label="Carbs" suffix="g" value={carbs} onChangeText={setCarbs} placeholder="0" />
          <NumberField label="Fat" suffix="g" value={fat} onChangeText={setFat} placeholder="0" />
        </Row>
      </Card>

      <Card>
        <Row style={{ alignItems: 'flex-end' }}>
          <NumberField label="How much did you eat?" suffix="g" value={grams} onChangeText={setGrams} placeholder="grams" />
          {sg > 0 ? (
            <Button variant="secondary" title="1 serving" onPress={() => setGrams(fieldText(sg, 0))} />
          ) : null}
        </Row>
        <Segmented options={MEALS} value={meal} onChange={setMeal} />
        {preview ? (
          <View style={[styles.preview, { backgroundColor: c.backgroundElement }]}>
            <Text style={{ color: c.text, fontSize: 22, fontWeight: '700' }}>{round(preview.calories)} kcal</Text>
            <Text style={{ color: c.textSecondary }}>
              <Text style={{ color: c.protein }}>P {round(preview.protein, 1)} g</Text> ·{' '}
              <Text style={{ color: c.carbs }}>C {round(preview.carbs, 1)} g</Text> ·{' '}
              <Text style={{ color: c.fat }}>F {round(preview.fat, 1)} g</Text>
            </Text>
          </View>
        ) : null}
        <Button title="Add to log" onPress={save} disabled={!!busy} />
      </Card>

      <BarcodeModal visible={showScanner} onClose={() => setShowScanner(false)} onScanned={onBarcode} />
      <FoodsModal
        visible={showFoods}
        foods={foods}
        onClose={() => setShowFoods(false)}
        onPick={(f) => {
          setShowFoods(false);
          fill({ ...f, grams: f.servingGrams ?? null }, f.source);
          setNote(null);
        }}
        onDelete={deleteFood}
      />
    </Screen>
  );
}

function BarcodeModal({ visible, onClose, onScanned }: { visible: boolean; onClose: () => void; onScanned: (code: string) => void }) {
  const c = useTheme();
  const insets = useSafeAreaInsets();
  const [permission, requestPermission] = useCameraPermissions();
  const handled = useRef(false);

  const onBarcodeScanned = (r: BarcodeScanningResult) => {
    if (handled.current) return;
    handled.current = true;
    onScanned(r.data);
  };

  return (
    <Modal
      visible={visible}
      animationType="slide"
      onRequestClose={onClose}
      onShow={() => {
        handled.current = false;
      }}>
      <View style={{ flex: 1, backgroundColor: '#000' }}>
        {!permission ? null : !permission.granted ? (
          <View style={[styles.center, { backgroundColor: c.background }]}>
            <Body>The camera is needed to scan barcodes.</Body>
            <Button title="Allow camera" onPress={requestPermission} />
          </View>
        ) : (
          <CameraView
            style={{ flex: 1 }}
            facing="back"
            barcodeScannerSettings={{ barcodeTypes: ['ean13', 'ean8', 'upc_a', 'upc_e'] }}
            onBarcodeScanned={onBarcodeScanned}
          />
        )}
        <View style={[styles.scanFooter, { paddingBottom: insets.bottom + Spacing.three }]}>
          <Text style={{ color: '#fff', textAlign: 'center' }}>Point the camera at the barcode</Text>
          <Button variant="secondary" title="Cancel" onPress={onClose} />
        </View>
      </View>
    </Modal>
  );
}

function FoodsModal({
  visible,
  foods,
  onClose,
  onPick,
  onDelete,
}: {
  visible: boolean;
  foods: Food[];
  onClose: () => void;
  onPick: (f: Food) => void;
  onDelete: (id: string) => void;
}) {
  const c = useTheme();
  const insets = useSafeAreaInsets();
  const [q, setQ] = useState('');
  const list = foods.filter((f) => f.name.toLowerCase().includes(q.trim().toLowerCase()));

  return (
    <Modal visible={visible} animationType="slide" presentationStyle="pageSheet" onRequestClose={onClose}>
      <View style={{ flex: 1, backgroundColor: c.background, padding: Spacing.three, paddingTop: Spacing.four, gap: Spacing.three }}>
        <Row>
          <Text style={{ color: c.text, fontSize: 22, fontWeight: '700' }}>My foods</Text>
          <Pressable onPress={onClose} hitSlop={12}>
            <Text style={{ color: c.accent, fontSize: 16, fontWeight: '600' }}>Done</Text>
          </Pressable>
        </Row>
        <Field label="Search" value={q} onChangeText={setQ} placeholder="Search saved foods" style={{ flex: 0 }} />
        <FlatList
          data={list}
          keyExtractor={(f) => f.id}
          contentContainerStyle={{ gap: Spacing.two, paddingBottom: insets.bottom + Spacing.four }}
          ListEmptyComponent={<Body muted>Foods you add are saved here so you can log them again quickly.</Body>}
          renderItem={({ item }) => (
            <Pressable
              onPress={() => onPick(item)}
              style={({ pressed }) => [styles.foodRow, { backgroundColor: c.card, borderColor: c.border, opacity: pressed ? 0.7 : 1 }]}>
              <View style={{ flex: 1 }}>
                <Body>{item.name}</Body>
                <Text style={{ color: c.textSecondary, fontSize: 12 }}>
                  per 100 g: {round(item.per100g.calories)} kcal · P {round(item.per100g.protein, 1)} · C{' '}
                  {round(item.per100g.carbs, 1)} · F {round(item.per100g.fat, 1)}
                </Text>
              </View>
              <Pressable hitSlop={10} onPress={() => onDelete(item.id)}>
                <Text style={{ color: c.textSecondary, fontSize: 16 }}>🗑</Text>
              </Pressable>
            </Pressable>
          )}
        />
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  tiles: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.two },
  preview: { borderRadius: 12, padding: Spacing.three, gap: 4, alignItems: 'center' },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', gap: Spacing.three, padding: Spacing.four },
  scanFooter: { position: 'absolute', left: 0, right: 0, bottom: 0, padding: Spacing.three, gap: Spacing.two, backgroundColor: 'rgba(0,0,0,0.5)' },
  foodRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: Spacing.three,
    padding: Spacing.three,
    borderRadius: 12,
    borderWidth: StyleSheet.hairlineWidth,
  },
});
