import type { ViewProps } from "react-native";

export type PasteEventPayload =
  | { type: "text"; value: string }
  | { type: "images"; uris: string[]; text?: string }
  | { type: "unsupported" };

export interface TextInputWrapperViewProps extends ViewProps {
  /**
   * Callback fired when a paste event is detected.
   * @param payload - The paste event payload containing type and content
   */
  onPaste?: (payload: PasteEventPayload) => void;

  /**
   * Hide native Paste actions and suppress paste events and rich content.
   * Ordinary typing and keyboard input remain enabled.
   * @default false
   */
  disabled?: boolean;

  /**
   * Child components to wrap. Typically a TextInput component.
   */
  children?: React.ReactNode;
}
