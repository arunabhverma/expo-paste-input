import UIKit

// Isolate the view's UIKit behavior from the React Native bridge. The example
// app builds the same Swift source against the real ExpoModulesCore pod.
public class AppContext {}

open class ExpoView: UIView {
  required public init(appContext: AppContext? = nil) {
    super.init(frame: .zero)
  }

  @available(*, unavailable)
  required public init?(coder: NSCoder) { fatalError() }
}

public final class EventDispatcher {
  public init() {}
  public var onEventSent: (([String: Any]) -> Void)?
  public func callAsFunction(_ event: [String: Any]) {
    onEventSent?(event)
  }
}
