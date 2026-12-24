import UIKit
import XCTest

private class TestWrapper: ExpoPasteInputView {
  private let board = UIPasteboard.withUniqueName()
  override var pasteboard: UIPasteboard { board }
}

// Keep the original paste action local so plain text tests never use the system clipboard.
private class Input: UITextView {
  var originalPasteCount = 0
  override func paste(_ sender: Any?) { originalPasteCount += 1 }
}

@MainActor
final class PasteTests: XCTestCase {
  private let paste = #selector(UIResponderStandardEditActions.paste(_:))
  private let png = UIGraphicsImageRenderer(size: CGSize(width: 8, height: 4)).pngData { ctx in
    ctx.fill(CGRect(x: 0, y: 0, width: 8, height: 4))
  }
  private let gif = Data(base64Encoded: "R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw==")!

  private func perform(_ items: [[String: Any]]) throws -> [String: Any] {
    let wrapper = TestWrapper()
    let input = Input()
    wrapper.addSubview(input)
    wrapper.pasteboard.items = items
    let received = expectation(description: "Exactly one event on the main queue")
    var event: [String: Any] = [:]
    wrapper.onPaste.onEventSent = {
      XCTAssertTrue(Thread.isMainThread)
      event = $0
      received.fulfill()
    }
    input.paste(nil)
    wrapper.pasteboard.string = "different clipboard"
    wait(for: [received], timeout: 3)
    XCTAssertEqual(input.originalPasteCount, event["type"] as? String == "text" ? 1 : 0)
    return event
  }

  private func media(_ event: [String: Any]) throws -> [Data] {
    XCTAssertEqual(event["type"] as? String, "images")
    return try XCTUnwrap(event["uris"] as? [String]).map {
      let file = try XCTUnwrap(URL(string: $0))
      XCTAssertTrue(file.isFileURL)
      defer { try? FileManager.default.removeItem(at: file) }
      return try Data(contentsOf: file)
    }
  }

  func testTextUsesOriginalPasteAndSnapshotsValue() throws {
    let event = try perform([["public.utf8-plain-text": "hello"]])
    XCTAssertEqual(event["type"] as? String, "text")
    XCTAssertEqual(event["value"] as? String, "hello")
  }

  func testImageOnlyHasNoText() throws {
    let event = try perform([["public.png": png]])
    XCTAssertNil(event["text"])
    XCTAssertEqual(try media(event), [png])
  }

  func testSameItemCaption() throws {
    let event = try perform([["public.png": png, "public.utf8-plain-text": "caption"]])
    XCTAssertEqual(event["text"] as? String, "caption")
    XCTAssertEqual(try media(event), [png])
  }

  func testMultipleImagesGifAndSeparateTextItems() throws {
    let event = try perform([
      ["public.png": png], ["public.utf8-plain-text": "one"],
      ["com.compuserve.gif": gif], ["public.utf8-plain-text": "two"]
    ])
    XCTAssertEqual(event["text"] as? String, "one\ntwo")
    XCTAssertEqual(try media(event), [gif, png])
  }

  func testInvalidImage() throws {
    let event = try perform([["public.png": Data("invalid image".utf8)]])
    XCTAssertEqual(event["type"] as? String, "unsupported")
  }

  func testDisablingHidesPasteBlocksOriginalAndRestoresGlyphs() {
    let wrapper = TestWrapper()
    let input = Input()
    wrapper.addSubview(input)
    XCTAssertTrue(input.canPerformAction(paste, withSender: nil))
    wrapper.disabled = true
    XCTAssertFalse(input.canPerformAction(paste, withSender: nil))
    if #available(iOS 18.0, *) { XCTAssertFalse(input.supportsAdaptiveImageGlyph) }
    input.paste(nil)
    XCTAssertEqual(input.originalPasteCount, 0)
    wrapper.disabled = false
    XCTAssertTrue(input.canPerformAction(paste, withSender: nil))
    if #available(iOS 18.0, *) { XCTAssertTrue(input.supportsAdaptiveImageGlyph) }
  }

  func testRemovedInputIsNoLongerDisabledOrIntercepted() {
    let wrapper = TestWrapper()
    let input = Input()
    wrapper.disabled = true
    wrapper.addSubview(input)
    input.removeFromSuperview()
    input.paste(nil)
    XCTAssertEqual(input.originalPasteCount, 1)
  }

  func testKeyboardAttachmentIgnoresUnrelatedClipboardText() throws {
    let wrapper = TestWrapper()
    let input = Input()
    wrapper.addSubview(input)
    wrapper.pasteboard.string = "private unrelated text"
    let received = expectation(description: "Keyboard attachment")
    var event: [String: Any] = [:]
    wrapper.onPaste.onEventSent = { event = $0; received.fulfill() }
    input.attributedText = NSAttributedString(attachment: NSTextAttachment(data: png, ofType: "public.png"))
    NotificationCenter.default.post(name: UITextView.textDidChangeNotification, object: input)
    wait(for: [received], timeout: 3)
    XCTAssertNil(event["text"])
    XCTAssertEqual(try media(event), [png])
  }

  func testPendingPasteIsDiscardedAcrossDisableAndReenable() {
    let wrapper = TestWrapper()
    let input = Input()
    wrapper.addSubview(input)
    wrapper.pasteboard.items = [["public.png": png]]
    let pending = expectation(description: "Stale event")
    pending.isInverted = true
    wrapper.onPaste.onEventSent = { _ in pending.fulfill() }
    input.paste(nil)
    wrapper.disabled = true
    wrapper.disabled = false
    wait(for: [pending], timeout: 0.25)
  }

  func testDisabledStickerIsRemovedButDictationPlaceholderSurvives() {
    let wrapper = TestWrapper()
    let input = Input()
    wrapper.disabled = true
    wrapper.addSubview(input)
    let text = NSMutableAttributedString(string: "abc")
    text.append(NSAttributedString(attachment: NSTextAttachment()))
    text.append(NSAttributedString(attachment: NSTextAttachment(data: png, ofType: "public.png")))
    input.attributedText = text
    input.selectedRange = NSRange(location: 5, length: 0)
    let event = expectation(description: "Disabled attachment")
    event.isInverted = true
    wrapper.onPaste.onEventSent = { _ in event.fulfill() }
    NotificationCenter.default.post(name: UITextView.textDidChangeNotification, object: input)
    XCTAssertEqual(input.text, "abc\u{fffc}")
    XCTAssertEqual(input.selectedRange.location, 4)
    wait(for: [event], timeout: 0.15)
  }
}
