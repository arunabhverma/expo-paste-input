import { fireEvent, render } from "@testing-library/react-native";
import * as React from "react";
import { Text, View } from "react-native";

import { TextInputWrapper, TextInputWrapperView } from "../src";
import type { PasteEventPayload } from "../src";
import { TextInputWrapperView as WebWrapper } from "../src/TextInputWrapperView.web";

jest.mock("expo", () => ({
  requireNativeView: (name: string) => {
    if (name !== "ExpoPasteInput") throw new Error(name);
    return require("react-native").View;
  },
}));

const events: PasteEventPayload[] = [
  { type: "text", value: "hello" },
  { type: "images", uris: ["file:///a.png"] },
  {
    type: "images",
    uris: ["file:///a.gif", "file:///b.jpg"],
    text: "📷\ncaption",
  },
  { type: "unsupported" },
];

test.each(events)("delivers one unchanged $type payload", (payload) => {
  const onPaste = jest.fn();
  const { getByTestId } = render(
    <TextInputWrapper testID="wrapper" onPaste={onPaste} />,
  );
  fireEvent(getByTestId("wrapper"), "paste", { nativeEvent: payload });
  expect(onPaste).toHaveBeenCalledTimes(1);
  expect(onPaste).toHaveBeenCalledWith(payload);
});

test("disabled suppresses late native events and resets when omitted", () => {
  const onPaste = jest.fn();
  const { getByTestId, rerender } = render(
    <TextInputWrapper testID="wrapper" disabled onPaste={onPaste} />,
  );
  const wrapper = () => getByTestId("wrapper");
  expect(wrapper().props.disabled).toBe(true);
  for (const nativeEvent of events) wrapper().props.onPaste({ nativeEvent });
  expect(onPaste).not.toHaveBeenCalled();
  rerender(<TextInputWrapper testID="wrapper" onPaste={onPaste} />);
  expect(wrapper().props.disabled).toBe(false);
  wrapper().props.onPaste({ nativeEvent: events[2] });
  expect(onPaste).toHaveBeenCalledWith(events[2]);
});

test("forwards refs, view props and children without requiring a callback", () => {
  expect(TextInputWrapper).toBe(TextInputWrapperView);
  const ref = React.createRef<View>();
  const { getByTestId, getByText } = render(
    <TextInputWrapper ref={ref} testID="wrapper" style={{ flex: 1 }}>
      <Text>child</Text>
    </TextInputWrapper>,
  );
  expect(getByText("child")).toBeTruthy();
  expect(getByTestId("wrapper").props.style).toEqual({ flex: 1 });
  expect(ref.current?.props.testID).toBe("wrapper");
  fireEvent(getByTestId("wrapper"), "paste", { nativeEvent: events[0] });
});

test("web renders children without leaking native props", () => {
  const { getByTestId, getByText } = render(
    <WebWrapper disabled onPaste={jest.fn()} testID="web">
      <Text>plain child</Text>
    </WebWrapper>,
  );
  expect(getByTestId("web").props.onPaste).toBeUndefined();
  expect(getByTestId("web").props.disabled).toBeUndefined();
  expect(getByText("plain child")).toBeTruthy();
});
