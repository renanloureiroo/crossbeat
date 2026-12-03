// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "CrossbeatKit",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [
        .library(name: "CrossbeatProtocol", targets: ["CrossbeatProtocol"]),
    ],
    targets: [
        // Pure Swift, no Apple-only frameworks: protobuf codec, messages, framing and reassembly.
        .target(name: "CrossbeatProtocol"),
        .testTarget(
            name: "CrossbeatProtocolTests",
            dependencies: ["CrossbeatProtocol"],
            resources: [.copy("Resources/vectors.json")]
        ),
    ]
)
