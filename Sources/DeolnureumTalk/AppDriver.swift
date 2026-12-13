import AppKit
import ApplicationServices

enum DriverError: LocalizedError {
    case notTrusted
    case appNotFound(String)
    case noWindow(String)
    case timeout(String)
    case emptyAnswer(String)

    var errorDescription: String? {
        switch self {
        case .notTrusted: return "손쉬운 사용 권한이 없어요. 시스템 설정 → 개인정보 보호 및 보안 → 손쉬운 사용에서 덜누름 톡을 켜 주세요."
        case .appNotFound(let n): return "\(n) 앱을 찾지 못했어요. 응용 프로그램 폴더에 설치돼 있는지 확인해 주세요."
        case .noWindow(let n): return "\(n) 앱 창을 찾지 못했어요. 앱을 한 번 열어 로그인해 두세요."
        case .timeout(let n): return "\(n)의 답이 제한 시간 안에 끝나지 않았어요."
        case .emptyAnswer(let n): return "\(n)의 답을 화면에서 읽지 못했어요."
        }
    }
}

/// 맥에 설치된 AI 앱을 손쉬운 사용(Accessibility) API로 조작합니다.
/// 한 번에 하나의 앱만 조작해야 하므로 Bridge의 직렬 큐에서만 부릅니다.
@MainActor
final class AppDriver {
    var log: (String) -> Void = { _ in }

    static func isTrusted(prompt: Bool) -> Bool {
        let key = kAXTrustedCheckOptionPrompt.takeUnretainedValue() as String
        return AXIsProcessTrustedWithOptions([key: prompt] as CFDictionary)
    }

    // MARK: 앱 찾기·실행

    func findApp(_ p: AIProfile) -> NSRunningApplication? {
        NSWorkspace.shared.runningApplications.first { app in
            if let b = app.bundleIdentifier, p.bundleIds.contains(b) { return true }
            if let n = app.localizedName, p.appNames.contains(n) { return true }
            return false
        }
    }

    func appURL(_ p: AIProfile) -> URL? {
        for b in p.bundleIds {
            if let u = NSWorkspace.shared.urlForApplication(withBundleIdentifier: b) { return u }
        }
        for n in p.appNames {
            for dir in ["/Applications", NSHomeDirectory() + "/Applications"] {
                let u = URL(fileURLWithPath: "\(dir)/\(n).app")
                if FileManager.default.fileExists(atPath: u.path) { return u }
            }
        }
        return nil
    }

    func isInstalled(_ p: AIProfile) -> Bool { findApp(p) != nil || appURL(p) != nil }

    private func launch(_ p: AIProfile) async throws -> NSRunningApplication {
        if let app = findApp(p) { return app }
        guard let url = appURL(p) else { throw DriverError.appNotFound(p.displayName) }
        let config = NSWorkspace.OpenConfiguration()
        config.activates = true
        _ = try await NSWorkspace.shared.openApplication(at: url, configuration: config)
        for _ in 0..<30 {
            try await Task.sleep(for: .milliseconds(500))
            if let app = findApp(p) {
                try await Task.sleep(for: .seconds(3)) // 첫 화면이 뜰 시간
                return app
            }
        }
        throw DriverError.appNotFound(p.displayName)
    }

    // MARK: 묻고 답 받기

    struct Answer {
        let text: String
        let startedAt: Date
    }

    func ask(_ p: AIProfile, prompt: String, timeout: TimeInterval = 15 * 60) async throws -> Answer {
        // 새 macOS(System & App Protection Override)에서는 AXIsProcessTrusted가 false여도
        // 실제 조작은 되는 경우가 있어서, 막지 않고 직접 시도해 봅니다.
        let startedAt = Date()
        let app = try await launch(p)
        let ax = AXUIElementCreateApplication(app.processIdentifier)
        if p.isElectron {
            AXUIElementSetAttributeValue(ax, "AXManualAccessibility" as CFString, kCFBooleanTrue)
            AXUIElementSetAttributeValue(ax, "AXEnhancedUserInterface" as CFString, kCFBooleanTrue)
        }

        app.activate()
        try await Task.sleep(for: .milliseconds(900))
        guard window(of: ax) != nil else {
            var probe: CFTypeRef?
            let err = AXUIElementCopyAttributeValue(ax, kAXWindowsAttribute as CFString, &probe)
            if err == .apiDisabled || err == .cannotComplete { throw DriverError.notTrusted }
            throw DriverError.noWindow(p.displayName)
        }

        if let key = p.newChatKey {
            Keys.press(key, command: true)
            try await Task.sleep(for: .milliseconds(1500))
        }

        // 붙여넣기로 입력하고 Return으로 보냄(클립보드는 끝나면 되돌림)
        let saved = Pasteboard.save()
        Pasteboard.setString(prompt)
        app.activate()
        try await Task.sleep(for: .milliseconds(300))
        Keys.press("v", command: true)
        try await Task.sleep(for: .milliseconds(700))
        Keys.press("return")
        try await Task.sleep(for: .milliseconds(800))
        Pasteboard.restore(saved)
        log("\(p.displayName)에게 보냈어요. 답을 기다리는 중…")

        // 화면 글자가 settleSeconds 동안 그대로이고, 중지 버튼이 없으면 끝
        var last: [String] = []
        var lastChange = Date()
        var sawBusy = false
        while true {
            try await Task.sleep(for: .milliseconds(1500))
            if Date().timeIntervalSince(startedAt) > timeout { throw DriverError.timeout(p.displayName) }
            guard let win = window(of: ax) else { continue }
            let snap = Snapshot.take(win)
            let busy = snap.buttons.contains { title in
                p.busyButtonTitles.contains { title.caseInsensitiveCompare($0) == .orderedSame }
            }
            if busy { sawBusy = true }
            if snap.texts != last {
                last = snap.texts
                lastChange = Date()
                continue
            }
            let quiet = Date().timeIntervalSince(lastChange)
            let minWait: TimeInterval = sawBusy ? 2 : 8
            if !busy && quiet >= p.settleSeconds && Date().timeIntervalSince(startedAt) > minWait {
                break
            }
        }

        let text = Self.extractAnswer(texts: last, prompt: prompt)
        guard !text.isEmpty else { throw DriverError.emptyAnswer(p.displayName) }
        return Answer(text: text, startedAt: startedAt)
    }

    private func window(of ax: AXUIElement) -> AXUIElement? {
        if let w: AXUIElement = AX.attr(ax, kAXFocusedWindowAttribute) { return w }
        if let ws: [AXUIElement] = AX.attr(ax, kAXWindowsAttribute) { return ws.first }
        return nil
    }

    // MARK: 화면 글자에서 답만 골라내기

    /// 보낸 질문이 화면에 마지막으로 나온 곳 뒤의 글자를 답으로 봅니다.
    static func extractAnswer(texts: [String], prompt: String) -> String {
        let anchor = anchorOf(prompt)
        var start = 0
        if !anchor.isEmpty, let i = texts.lastIndex(where: { normalize($0).contains(anchor) }) {
            start = i + 1
        }
        let noise: Set<String> = [
            "Copy", "Retry", "Edit", "Share", "복사", "다시 시도", "수정", "공유",
            "Good response", "Bad response", "좋은 응답", "나쁜 응답",
        ]
        let body = texts[start...]
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty && !noise.contains($0) }
            .filter { line in
                let l = line.lowercased()
                return !(l.contains("can make mistakes") || l.contains("실수를 할 수 있") ||
                         l.contains("may display inaccurate") || l.contains("부정확한 정보"))
            }
        return dedupeAdjacent(Array(body)).joined(separator: "\n")
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func normalize(_ s: String) -> String {
        s.components(separatedBy: .whitespacesAndNewlines).joined()
    }

    /// 질문 마지막 줄의 끝 30글자(공백 제외)를 기준점으로 씁니다.
    private static func anchorOf(_ prompt: String) -> String {
        let lastLine = prompt.split(separator: "\n").last.map(String.init) ?? prompt
        let n = normalize(lastLine)
        return String(n.suffix(30))
    }

    private static func dedupeAdjacent(_ lines: [String]) -> [String] {
        var out: [String] = []
        for l in lines where out.last != l { out.append(l) }
        return out
    }
}

// MARK: - 접근성 트리 도우미

enum AX {
    static func attr<T>(_ el: AXUIElement, _ name: String) -> T? {
        var value: CFTypeRef?
        guard AXUIElementCopyAttributeValue(el, name as CFString, &value) == .success, let value else { return nil }
        return value as? T
    }
}

struct Snapshot {
    var texts: [String] = []
    var buttons: [String] = []

    static func take(_ root: AXUIElement) -> Snapshot {
        var snap = Snapshot()
        var visited = 0
        func walk(_ el: AXUIElement, depth: Int) {
            visited += 1
            if visited > 30_000 || depth > 80 { return }
            let role: String = AX.attr(el, kAXRoleAttribute) ?? ""
            switch role {
            case kAXStaticTextRole:
                if let v: String = AX.attr(el, kAXValueAttribute), !v.isEmpty { snap.texts.append(v) }
                else if let d: String = AX.attr(el, kAXDescriptionAttribute), !d.isEmpty { snap.texts.append(d) }
            case kAXButtonRole:
                for key in [kAXTitleAttribute, kAXDescriptionAttribute] {
                    if let t: String = AX.attr(el, key), !t.isEmpty { snap.buttons.append(t) }
                }
            case kAXTextAreaRole, kAXTextFieldRole:
                return // 입력창은 건너뜀
            default:
                break
            }
            if let kids: [AXUIElement] = AX.attr(el, kAXChildrenAttribute) {
                for k in kids { walk(k, depth: depth + 1) }
            }
        }
        walk(root, depth: 0)
        return snap
    }
}

// MARK: - 키 입력, 클립보드

enum Keys {
    private static let codes: [String: CGKeyCode] = [
        "a": 0, "c": 8, "v": 9, "n": 45, "k": 40, "return": 36, "escape": 53,
    ]

    static func press(_ key: String, command: Bool = false) {
        guard let code = codes[key] else { return }
        let src = CGEventSource(stateID: .combinedSessionState)
        let down = CGEvent(keyboardEventSource: src, virtualKey: code, keyDown: true)
        let up = CGEvent(keyboardEventSource: src, virtualKey: code, keyDown: false)
        if command {
            down?.flags = .maskCommand
            up?.flags = .maskCommand
        }
        down?.post(tap: .cghidEventTap)
        up?.post(tap: .cghidEventTap)
    }
}

enum Pasteboard {
    static func save() -> String? { NSPasteboard.general.string(forType: .string) }

    static func setString(_ s: String) {
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(s, forType: .string)
    }

    static func restore(_ s: String?) {
        NSPasteboard.general.clearContents()
        if let s { NSPasteboard.general.setString(s, forType: .string) }
    }
}
