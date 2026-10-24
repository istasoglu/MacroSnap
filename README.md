# MacroSnap

A simple calorie and macro tracker for iPhone and Android, built with Expo.

- **Snap food:** take a photo of your meal and AI estimates the calories, protein, carbs and fat per 100 g and how many grams are on the plate. You fix the grams.
- **Scan label:** photograph the nutrition facts on the back of a package. The values are read for you (per 100 g, or converted from per serving).
- **Barcode:** scan a packaged product's barcode. It's looked up in [Open Food Facts](https://world.openfoodfacts.org) (free, no key needed).
- **Manual:** type the values in yourself, per 100 g or per serving, then enter the grams you ate.
- **My foods:** everything you add is saved so you can log it again in two taps.
- **Goals:** set your daily calories, protein, carbs and fat.
- **Weight:** log your weight (kg or lb) and see your trend.

All data stays on the phone (each person has their own log).

## Run it on your phone (Expo Go)

1. Install **Expo Go** from the App Store / Google Play.
2. On your computer:

   ```bash
   npm install
   npx expo start
   ```

3. Scan the QR code: iPhone with the Camera app, Android from inside Expo Go.

Phone and computer need to be on the same Wi-Fi. If they're not (or a friend is somewhere else), use a tunnel:

```bash
npx expo start --tunnel
```

Expo Go only runs the app while `npx expo start` is running on your computer.

## Photo scanning (AI key)

"Snap food" and "Scan label" use Claude (Anthropic). Each person pastes their own API key in **Goals → Photo scanning**. Get one at <https://console.anthropic.com/settings/keys>. The key is stored only on that phone (in the iOS Keychain / Android Keystore). Each scan costs a fraction of a cent to a few cents.

Barcode lookups and manual entry work without a key.

## Install it for real (no computer needed)

**Android (free):** build an APK and send it to your friends:

```bash
npx eas-cli@latest build -p android --profile preview
```

When it finishes you get a download link. Open it on the Android phone to install.

**iPhone:** installing outside Expo Go needs an Apple Developer account ($99/year) and TestFlight:

```bash
npx eas-cli@latest build -p ios --profile production
npx eas-cli@latest submit -p ios
```

## Project layout

- `src/app/(tabs)/index.tsx`: today's log and totals
- `src/app/add-food.tsx`: photo, label, barcode, manual entry
- `src/app/(tabs)/weight.tsx`: weight log
- `src/app/(tabs)/goals.tsx`: goals, units, API key
- `src/lib/`: storage, AI scanning, barcode lookup
