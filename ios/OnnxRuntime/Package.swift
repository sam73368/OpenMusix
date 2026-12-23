// swift-tools-version:5.5
//
// OpenMusix (2026)
// GPL-3.0 License | Contributors: see git history
//
// ONNX Runtime for iOS. Microsoft's own Swift package repository is gone, but its archive is still
// the one CocoaPods uses. The checksum is the one that package pinned for this version.
//

import PackageDescription

let package = Package(
    name: "OnnxRuntime",
    platforms: [.iOS(.v15)],
    products: [.library(name: "OnnxRuntime", targets: ["onnxruntime"])],
    targets: [
        .binaryTarget(
            name: "onnxruntime",
            url: "https://download.onnxruntime.ai/pod-archive-onnxruntime-c-1.24.2.zip",
            checksum: "f7100a992d2a8135168c8afd831e6a58b465349101982aa58b3e11d36e600b54"
        ),
    ]
)
