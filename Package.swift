// swift-tools-version:5.9
import PackageDescription

let package = Package(
    name: "DeolnureumTalk",
    platforms: [.macOS(.v14)],
    targets: [
        .executableTarget(
            name: "DeolnureumTalk",
            path: "Sources/DeolnureumTalk"
        )
    ]
)
