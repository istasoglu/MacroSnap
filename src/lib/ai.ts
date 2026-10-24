import { ImageManipulator, SaveFormat } from 'expo-image-manipulator';
import * as SecureStore from 'expo-secure-store';
import { Platform } from 'react-native';
import { z } from 'zod';

const KEY_NAME = 'anthropic_api_key';

// SecureStore has no web implementation; fall back to localStorage there.
export async function getApiKey(): Promise<string | null> {
  if (Platform.OS === 'web') return globalThis.localStorage?.getItem(KEY_NAME) ?? null;
  return SecureStore.getItemAsync(KEY_NAME);
}

export async function setApiKey(key: string) {
  const trimmed = key.trim();
  if (Platform.OS === 'web') {
    if (trimmed) globalThis.localStorage?.setItem(KEY_NAME, trimmed);
    else globalThis.localStorage?.removeItem(KEY_NAME);
    return;
  }
  if (trimmed) await SecureStore.setItemAsync(KEY_NAME, trimmed);
  else await SecureStore.deleteItemAsync(KEY_NAME);
}

const NutritionSchema = z.object({
  found: z.boolean().describe('false if the image is not food / not a readable nutrition label'),
  name: z.string().describe('short food name, e.g. "Greek yogurt 2%" or "Chicken rice bowl"'),
  calories_per_100g: z.number().describe('kcal per 100 g'),
  protein_per_100g: z.number(),
  carbs_per_100g: z.number(),
  fat_per_100g: z.number(),
  serving_size_g: z.number().nullable().describe('serving size in grams if printed on the label'),
  estimated_grams: z.number().nullable().describe('for food photos: estimated grams of food visible'),
  notes: z.string().describe('one short sentence: assumptions made or why nothing was found'),
});

export type NutritionResult = z.infer<typeof NutritionSchema>;

const { $schema: _unused, ...OUTPUT_SCHEMA } = z.toJSONSchema(NutritionSchema);

export type ScanMode = 'label' | 'food';

const PROMPTS: Record<ScanMode, string> = {
  label: `This is a photo of a nutrition facts label from a food package (any country or language).
Read it and give the values per 100 g.
- If the label has a "per 100 g" (or per 100 ml) column, use it directly.
- If it only shows values per serving, convert to per 100 g using the serving size in grams.
- Calories means kcal. If only kJ is given, divide by 4.184.
- Use total carbohydrates (include sugars and, as printed on the label, fibre when the label counts it in carbs).
- Fill serving_size_g if a serving size in grams is printed. Set estimated_grams to null.
- Use the product name if visible, otherwise a short generic name.
If you cannot read a nutrition label in the image, set found=false and use 0 for the numbers.`,
  food: `This is a photo of food someone is about to eat.
Identify the food and estimate its typical nutrition per 100 g (for a mixed plate, the average across the whole plate).
Also estimate the total grams of food visible in estimated_grams. Set serving_size_g to null.
Be realistic about cooking oils and sauces you can see.
If there is no food in the image, set found=false and use 0 for the numbers.`,
};

/** Shrinks the photo so the upload is small and fast. */
async function toJpegBase64(uri: string) {
  const ctx = ImageManipulator.manipulate(uri);
  ctx.resize({ width: 1280, height: null });
  const rendered = await ctx.renderAsync();
  const saved = await rendered.saveAsync({ format: SaveFormat.JPEG, compress: 0.7, base64: true });
  if (!saved.base64) throw new Error('Could not read the photo.');
  return saved.base64;
}

export async function analyzePhoto(uri: string, mode: ScanMode): Promise<NutritionResult> {
  const apiKey = await getApiKey();
  if (!apiKey) {
    throw new Error('Add your Anthropic API key in the Goals tab to use photo scanning.');
  }
  const data = await toJpegBase64(uri);

  // Plain fetch instead of the Anthropic SDK: the SDK's circular imports crash under Metro.
  // The key lives only on this phone and is sent straight to Anthropic.
  let res: Response;
  try {
    res = await fetch('https://api.anthropic.com/v1/messages', {
      method: 'POST',
      headers: {
        'content-type': 'application/json',
        'x-api-key': apiKey,
        'anthropic-version': '2023-06-01',
        'anthropic-beta': 'server-side-fallback-2026-07-01',
        // Needed when running in a web browser (CORS); ignored on phones.
        'anthropic-dangerous-direct-browser-access': 'true',
      },
      body: JSON.stringify({
        model: 'claude-opus-5-5',
        max_tokens: 16000,
        fallbacks: 'default',
        output_config: { effort: 'medium', format: { type: 'json_schema', schema: OUTPUT_SCHEMA } },
        messages: [
          {
            role: 'user',
            content: [
              { type: 'image', source: { type: 'base64', media_type: 'image/jpeg', data } },
              { type: 'text', text: PROMPTS[mode] },
            ],
          },
        ],
      }),
    });
  } catch {
    throw new ApiError('No connection to the server. Check your internet.');
  }

  if (!res.ok) throw new ApiError(httpErrorMessage(res.status, await res.text()));

  const body = (await res.json()) as { stop_reason: string; content: { type: string; text?: string }[] };
  if (body.stop_reason === 'refusal') {
    throw new Error('The photo could not be analysed. Try another photo or enter it manually.');
  }
  const text = body.content.filter((b) => b.type === 'text').at(-1)?.text;
  let result: NutritionResult;
  try {
    result = NutritionSchema.parse(JSON.parse(text ?? ''));
  } catch {
    throw new Error('Could not understand the response. Try again.');
  }
  if (!result.found) {
    throw new Error(
      result.notes ||
        (mode === 'label' ? 'No nutrition label found in the photo.' : 'No food found in the photo.'),
    );
  }
  return result;
}

class ApiError extends Error {}

function httpErrorMessage(status: number, body: string) {
  if (status === 401) return 'Your API key was rejected. Check it in the Goals tab.';
  if (status === 402 || /credit balance/i.test(body)) return 'Your Anthropic account is out of credits.';
  if (status === 413) return 'The photo is too large. Try again.';
  if (status === 429) return 'Too many requests right now. Wait a moment and try again.';
  if (status >= 500) return `Anthropic's servers had a problem (${status}). Try again.`;
  try {
    const msg = JSON.parse(body)?.error?.message;
    if (msg) return `Request failed: ${msg}`;
  } catch {}
  return `Request failed (${status}).`;
}

export function describeError(e: unknown) {
  if (e instanceof Error) return e.message;
  return 'Something went wrong.';
}
