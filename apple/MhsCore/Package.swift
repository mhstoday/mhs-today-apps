// swift-tools-version: 5.9
import PackageDescription

// The schedule logic and the mhstoday.com API for the iPhone and Apple Watch apps: a Swift port of ../../shared
// (itself a port of the site's calendar.js and bellSchedule.js). Plain Swift with no UI, so it builds and tests
// on Linux too: `swift test` checks it against the same 28,800 answers from the site's own JavaScript.
let package = Package(
    name: "MhsCore",
    platforms: [.iOS(.v17), .watchOS(.v10), .macOS(.v14)],
    products: [.library(name: "MhsCore", targets: ["MhsCore"])],
    targets: [
        .target(name: "MhsCore"),
        .testTarget(name: "MhsCoreTests", dependencies: ["MhsCore"], resources: [.copy("Resources/fixture.json")]),
    ]
)
