import { requireNativeView } from "expo";
import * as React from "react";
import type { View } from "react-native";

import type {
  PasteEventPayload,
  TextInputWrapperViewProps,
} from "./TextInputWrapper.types";

const NativeTextInputWrapper = requireNativeView("ExpoPasteInput");

export const TextInputWrapperView = React.forwardRef<
  View,
  TextInputWrapperViewProps
>((props, ref) => {
  const { onPaste, disabled = false, children, ...viewProps } = props;

  const handlePaste = React.useCallback(
    (event: { nativeEvent: PasteEventPayload }) => {
      if (!disabled && onPaste) {
        // Expo View events wrap the payload in nativeEvent
        onPaste(event.nativeEvent);
      }
    },
    [disabled, onPaste],
  );

  return (
    <NativeTextInputWrapper
      ref={ref}
      onPaste={handlePaste}
      disabled={disabled}
      {...viewProps}
    >
      {children}
    </NativeTextInputWrapper>
  );
});

TextInputWrapperView.displayName = "TextInputWrapperView";
