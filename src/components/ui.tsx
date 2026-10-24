import type { ReactNode } from 'react';
import {
  ActivityIndicator,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
  type StyleProp,
  type TextInputProps,
  type ViewStyle,
} from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { BottomTabInset, MaxContentWidth, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';

export function Screen({ children, tabs = true }: { children: ReactNode; tabs?: boolean }) {
  const c = useTheme();
  const insets = useSafeAreaInsets();
  return (
    <ScrollView
      style={{ flex: 1, backgroundColor: c.background }}
      contentContainerStyle={{
        paddingTop: tabs ? insets.top + Spacing.three : Spacing.three,
        paddingBottom: (tabs ? BottomTabInset : 0) + insets.bottom + Spacing.five,
        paddingHorizontal: Spacing.three,
        gap: Spacing.three,
        width: '100%',
        maxWidth: MaxContentWidth,
        alignSelf: 'center',
      }}
      keyboardShouldPersistTaps="handled"
      keyboardDismissMode="on-drag">
      {children}
    </ScrollView>
  );
}

export function Title({ children, right }: { children: ReactNode; right?: ReactNode }) {
  const c = useTheme();
  return (
    <View style={styles.row}>
      <Text style={[styles.title, { color: c.text }]}>{children}</Text>
      {right}
    </View>
  );
}

export function Card({ children, style }: { children: ReactNode; style?: StyleProp<ViewStyle> }) {
  const c = useTheme();
  return (
    <View style={[styles.card, { backgroundColor: c.card, borderColor: c.border }, style]}>{children}</View>
  );
}

export function Label({ children }: { children: ReactNode }) {
  const c = useTheme();
  return <Text style={[styles.label, { color: c.textSecondary }]}>{children}</Text>;
}

export function Body({ children, muted, style }: { children: ReactNode; muted?: boolean; style?: object }) {
  const c = useTheme();
  return <Text style={[{ color: muted ? c.textSecondary : c.text, fontSize: 15 }, style]}>{children}</Text>;
}

type ButtonProps = {
  title: string;
  onPress: () => void;
  variant?: 'primary' | 'secondary' | 'danger';
  loading?: boolean;
  disabled?: boolean;
  style?: StyleProp<ViewStyle>;
};

export function Button({ title, onPress, variant = 'primary', loading, disabled, style }: ButtonProps) {
  const c = useTheme();
  const bg = variant === 'primary' ? c.accent : c.backgroundElement;
  const fg = variant === 'primary' ? c.accentText : variant === 'danger' ? c.danger : c.text;
  return (
    <Pressable
      onPress={onPress}
      disabled={disabled || loading}
      style={({ pressed }) => [
        styles.button,
        { backgroundColor: bg, opacity: disabled ? 0.4 : pressed ? 0.75 : 1 },
        style,
      ]}>
      {loading ? <ActivityIndicator color={fg} /> : <Text style={[styles.buttonText, { color: fg }]}>{title}</Text>}
    </Pressable>
  );
}

/** Big square-ish button used for the "add food" methods. */
export function Tile({ icon, title, subtitle, onPress }: { icon: string; title: string; subtitle: string; onPress: () => void }) {
  const c = useTheme();
  return (
    <Pressable
      onPress={onPress}
      style={({ pressed }) => [
        styles.tile,
        { backgroundColor: c.card, borderColor: c.border, opacity: pressed ? 0.7 : 1 },
      ]}>
      <Text style={{ fontSize: 26 }}>{icon}</Text>
      <Text style={{ color: c.text, fontWeight: '600', fontSize: 15 }}>{title}</Text>
      <Text style={{ color: c.textSecondary, fontSize: 12 }}>{subtitle}</Text>
    </Pressable>
  );
}

type FieldProps = TextInputProps & { label: string; suffix?: string; style?: StyleProp<ViewStyle> };

export function Field({ label, suffix, style, ...input }: FieldProps) {
  const c = useTheme();
  return (
    <View style={[{ gap: Spacing.one, flex: 1 }, style]}>
      <Label>{label}</Label>
      <View style={[styles.inputWrap, { backgroundColor: c.backgroundElement }]}>
        <TextInput
          placeholderTextColor={c.textSecondary}
          style={[styles.input, { color: c.text }]}
          {...input}
        />
        {suffix ? <Text style={{ color: c.textSecondary }}>{suffix}</Text> : null}
      </View>
    </View>
  );
}

export function NumberField(props: FieldProps) {
  return <Field keyboardType="decimal-pad" inputMode="decimal" selectTextOnFocus {...props} />;
}

export function Segmented<T extends string>({
  options,
  value,
  onChange,
}: {
  options: { key: T; label: string }[];
  value: T;
  onChange: (v: T) => void;
}) {
  const c = useTheme();
  return (
    <View style={[styles.segmented, { backgroundColor: c.backgroundElement }]}>
      {options.map((o) => {
        const active = o.key === value;
        return (
          <Pressable
            key={o.key}
            onPress={() => onChange(o.key)}
            style={[styles.segment, active && { backgroundColor: c.card }]}>
            <Text style={{ color: active ? c.text : c.textSecondary, fontWeight: active ? '600' : '400', fontSize: 13 }}>
              {o.label}
            </Text>
          </Pressable>
        );
      })}
    </View>
  );
}

export function ProgressBar({ value, max, color }: { value: number; max: number; color: string }) {
  const c = useTheme();
  const pct = max > 0 ? Math.min(value / max, 1) : 0;
  const over = max > 0 && value > max;
  return (
    <View style={[styles.track, { backgroundColor: c.backgroundElement }]}>
      <View style={{ width: `${pct * 100}%`, height: '100%', borderRadius: 99, backgroundColor: over ? c.danger : color }} />
    </View>
  );
}

export function Row({ children, style }: { children: ReactNode; style?: StyleProp<ViewStyle> }) {
  return <View style={[styles.row, { gap: Spacing.two }, style]}>{children}</View>;
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  title: { fontSize: 30, fontWeight: '700' },
  card: { borderRadius: 16, borderWidth: StyleSheet.hairlineWidth, padding: Spacing.three, gap: Spacing.three },
  label: { fontSize: 13, fontWeight: '500' },
  button: { minHeight: 48, borderRadius: 12, alignItems: 'center', justifyContent: 'center', paddingHorizontal: Spacing.three },
  buttonText: { fontSize: 16, fontWeight: '600' },
  tile: {
    flexBasis: '47%',
    flexGrow: 1,
    borderRadius: 16,
    borderWidth: StyleSheet.hairlineWidth,
    padding: Spacing.three,
    gap: Spacing.one,
  },
  inputWrap: { flexDirection: 'row', alignItems: 'center', borderRadius: 10, paddingHorizontal: 12, gap: 6 },
  input: { flex: 1, fontSize: 16, paddingVertical: 11, minWidth: 0 },
  segmented: { flexDirection: 'row', borderRadius: 10, padding: 3 },
  segment: { flex: 1, alignItems: 'center', paddingVertical: 8, borderRadius: 8 },
  track: { height: 8, borderRadius: 99, overflow: 'hidden' },
});
