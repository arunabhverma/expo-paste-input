# expo-paste-input

`expo-paste-input` is a lightweight wrapper around React Native `TextInput` that lets users paste images, stickers, and GIFs directly from the system clipboard on **iOS and Android**.

It works at the native level to intercept paste events before React Native handles them, giving you access to pasted media as local file URIs while keeping full control over your own `TextInput` component.
On iOS, it also uses native text-input hooks to capture keyboard stickers that are not always exposed like normal clipboard image data.

See the original demo on [Twitter](https://x.com/iamarunabh/status/1997738168247062774)

| iOS                                                                                           | Android                                                                                       |
| --------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------- |
| <img src="https://github.com/user-attachments/assets/c7d9baac-b2f8-4942-9a7f-52932e65ae7e" /> | <img src="https://github.com/user-attachments/assets/6057745c-ccfc-4ca0-935d-9aa4668f22e3" /> |

---

## Features

- Paste **text, images, stickers, and multiple GIFs**
- Works on **iOS and Android**
- True wrapper around `TextInput` (bring your own input)
- No custom UI, no opinionated styles
- Returns local file URIs for pasted media
- Safe to import on Web (no crash, no-op)
- Supports Expo SwiftUI `TextField` as well.

---

## Installation

Version 0.3.0 requires **Expo SDK 53 or newer**. Apps on older SDKs can stay on 0.2.2.

### Quick install

```bash
npx expo install expo-paste-input
```

or

```bash
yarn add expo-paste-input
```

### Rebuild the app (required)

This library uses native code, so you must rebuild.

```bash
npx expo run:ios
npx expo run:android
```

(Expo Go will not work)

---

## Usage

Wrap your `TextInput` with `TextInputWrapper`:

```tsx
import { TextInputWrapper } from "expo-paste-input";
import { TextInput } from "react-native";

export default function MyInput() {
  return (
    <TextInputWrapper
      onPaste={(payload) => {
        if (payload.type === "images") {
          console.log(payload.uris, payload.text);
        }
      }}
    >
      <TextInput placeholder="Paste here..." />
    </TextInputWrapper>
  );
}
```

---

## Props

| Prop     | Type                                   | Description                                                                        |
| -------- | -------------------------------------- | ---------------------------------------------------------------------------------- |
| children | `React.ReactElement`                   | The `TextInput` (or any custom input) you want to wrap.                            |
| onPaste  | `(payload: PasteEventPayload) => void` | Callback fired when a paste event is detected. Receives text, image URIs with optional text, or an unsupported event. |
| disabled | `boolean` | Hides native Paste actions and suppresses paste events and rich content. Defaults to `false`. |

---

## Types

```ts
type PasteEventPayload =
  | { type: "text"; value: string }
  | { type: "images"; uris: string[]; text?: string }
  | { type: "unsupported" };
```

- `text` → pasted text
- `images` → local file URIs (`file://...`) and optional `text` from the same paste
- `unsupported` → anything else

---

When a clipboard contains both images and text, the wrapper consumes the paste and sends one `images` event. Use `payload.text` to insert the caption where you want it. Multiple nonempty text items are joined with a newline. Image-only events omit `text`. Text-only pastes still use the input’s native insertion behavior.

`disabled` leaves the input editable. Keyboards that send text as ordinary keystrokes can still type into it. Use the input’s own `editable` prop to prevent all editing.

## Why a wrapper?

This library does **not** reimplement `TextInput`.

Instead:

```tsx
<TextInputWrapper>
  <TextInput />
</TextInputWrapper>
```

This means:

- you keep full control of your input
- works with any custom TextInput
- no prop mirroring
- future-proof with RN updates

---

## Platform behavior

### iOS

- Intercepts native `paste(_:)`
- Extracts images from `UIPasteboard`
- Saves to temp files
- Preserves GIFs and stickers
- Adds native sticker handling for iOS keyboard media using text-input hooks (including adaptive image glyph insertion), because stickers are not always exposed like normal clipboard image data

### Android

- Uses `OnReceiveContentListener` + `ActionMode`
- Prevents Android "Can't paste images" toast
- Copies the original file to cache on a background thread. The original format, animation, quality, and EXIF orientation are preserved. Use an EXIF-aware viewer to display camera photos.
- Original files can contain metadata such as GPS coordinates. Remove sensitive metadata before sharing if needed.
- Stickers and images are handled through regular clipboard/content APIs

---

## Notes

- Image URIs are temporary files, move them if you need persistence.
- Text-only paste events report the clipboard value. Use `onChangeText` to read the updated input.
- Image paste events prevent default paste (since TextInput can't render images).
- Web is currently a no-op implementation.

---

## Inspiration

Inspired by work from:

- **Fernando Rojo** — [native paste handling in the v0 app](https://x.com/fernandorojo/status/1993098916456452464)

- **v0.dev** — real-world product pushing React Native closer to native UX

---

## License

MIT

---

## Maintained by

expo-paste-input is built and maintained by [Arunabh Verma](https://arunabhverma.com).

Founder of [Powstać](https://powstac.com) - a software consultancy focused on polished, high-performance mobile experiences.

X: [@imarunabh](https://x.com/imarunabh)
