// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "LmtProtocol",
    platforms: [
        .iOS(.v17),
        .macOS(.v14),
    ],
    products: [
        .library(
            name: "LmtProtocol",
            targets: ["LmtProtocol"]
        ),
    ],
    targets: [
        .target(
            name: "LmtProtocol",
            path: "Sources/LmtProtocol"
        ),
        .testTarget(
            name: "LmtProtocolTests",
            dependencies: ["LmtProtocol"],
            path: "Tests/LmtProtocolTests"
        ),
    ]
)
