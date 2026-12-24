// swift-tools-version: 5.9
import PackageDescription

let package = Package(
  name: "PasteInput",
  platforms: [.iOS("15.1")],
  targets: [
    .target(name: "ExpoModulesCore"),
    .testTarget(name: "PasteInputTests", dependencies: ["ExpoModulesCore"])
  ]
)
