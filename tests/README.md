# Paste regression tests

## JavaScript and TypeScript

Run these commands in the repository root.

```sh
npm install
npm run build
npm run lint
npm run typecheck
CI=1 npm test -- --runInBand
```

The Jest suite exercises the public component with the Expo native view mocked. It covers event shapes, optional callbacks, prop changes, refs, children and the web fallback.

## iOS

From `tests/ios`, run the Swift package on a simulator available in Xcode. Substitute the simulator name as needed.

```sh
xcodebuild test -scheme PasteInput-Package \
  -destination 'platform=iOS Simulator,name=iPhone 17' \
  -parallel-testing-enabled NO
```

The package links the production Swift view into XCTest. Only the Expo base class and event bridge are test doubles. Tests use UIKit, isolated pasteboards, file I/O, and text view notifications. Build the example with `npx expo run:ios` from `example` to verify native integration with Expo.

## Android

The Robolectric tests run in the library’s Gradle project. Use JDK 17 and the Android SDK components required by the Expo SDK 54 example. From the repository root, install the example with npm so the local module is linked to this checkout.

```sh
cd example
npm install --no-package-lock
npx expo prebuild --platform android --no-install
cd android
./gradlew :expo-paste-input:testDebugUnitTest
```

Check that the report in `android/build/reports/tests/testDebugUnitTest` at the repository root contains the `PasteHandlerTest` cases. A copied dependency in `example/node_modules` can point Gradle at stale code.

## Device checks

- Paste into both a single-line field and a multiline input with selected text. Check the cursor, text insertion and event count.
- Paste a GIF, a photo with an EXIF rotation, and a large screenshot from another app. Confirm the files are readable and the input stays responsive.
- Paste a photo with a caption. Check for one event with media and text, with no duplicate native insertion.
- Toggle `disabled`, try the selection menu, insertion menu, and a keyboard sticker. Check that ordinary typing and copy still work. Repeat after re-enabling.
- Navigate away during a large paste. Check that a replacement input receives no old event.
