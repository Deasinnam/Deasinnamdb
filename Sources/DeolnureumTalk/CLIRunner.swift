import Foundation

enum CLIError: LocalizedError {
    case notInstalled(String, String)
    case failed(String, Int32, String)
    case timeout(String)
    case empty(String)

    var errorDescription: String? {
        switch self {
        case .notInstalled(let c, let how):
            return "'\(c)' 명령을 찾지 못했어요. 설치: \(how)"
        case .failed(let c, let code, let err):
            return "'\(c)' 실행 실패(코드 \(code)): \(err.prefix(300))"
        case .timeout(let c):
            return "'\(c)'의 답이 제한 시간 안에 끝나지 않았어요."
        case .empty(let c):
            return "'\(c)'가 빈 답을 돌려줬어요."
        }
    }
}

/// Claude Code 같은 터미널 AI를 화면 없이 돌립니다. 맥 화면을 건드리지 않아 다른 앱 조작과 동시에 돌 수 있어요.
enum CLIRunner {
    /// 작업 폴더: AI가 만든 파일이 여기 생기고, 새로 생긴 파일은 방에 첨부돼요.
    static let workFolder: URL = {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first!
        let url = docs.appendingPathComponent("덜누름 톡 작업", isDirectory: true)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }()

    /// 앱은 로그인 셸의 PATH를 모르므로, 흔한 설치 위치를 먼저 보고 없으면 로그인 셸에 물어봐요.
    static func locate(_ command: String) -> String? {
        let home = NSHomeDirectory()
        let candidates = [
            "\(home)/.local/bin/\(command)",
            "\(home)/.claude/local/\(command)",
            "/opt/homebrew/bin/\(command)",
            "/usr/local/bin/\(command)",
            "\(home)/.npm-global/bin/\(command)",
            "\(home)/.bun/bin/\(command)",
            "\(home)/.volta/bin/\(command)",
        ]
        for c in candidates where FileManager.default.isExecutableFile(atPath: c) { return c }
        let p = Process()
        p.executableURL = URL(fileURLWithPath: "/bin/zsh")
        p.arguments = ["-lc", "command -v \(command)"]
        let out = Pipe()
        p.standardOutput = out
        p.standardError = Pipe()
        do { try p.run() } catch { return nil }
        p.waitUntilExit()
        let path = String(data: out.fileHandleForReading.readDataToEndOfFile(), encoding: .utf8)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return path.hasPrefix("/") ? path : nil
    }

    static func isInstalled(_ command: String) -> Bool { locate(command) != nil }

    /// 한 번 묻고 답을 텍스트로 받아요. args의 {prompt}·{out}을 채워 실행.
    static func ask(_ profile: AIProfile, prompt: String, timeout: TimeInterval = 15 * 60) async throws -> String {
        let command = profile.cliCommand ?? ""
        guard let exe = locate(command) else { throw CLIError.notInstalled(command, profile.cliInstall) }
        let outFile = FileManager.default.temporaryDirectory
            .appendingPathComponent("dnt-\(profile.id)-\(UUID().uuidString).txt")
        let args = profile.cliArgs.map {
            $0 == "{prompt}" ? prompt : ($0 == "{out}" ? outFile.path : $0)
        }
        return try await withCheckedThrowingContinuation { cont in
            DispatchQueue.global().async {
                let p = Process()
                p.executableURL = URL(fileURLWithPath: exe)
                p.arguments = args
                p.currentDirectoryURL = workFolder
                var env = ProcessInfo.processInfo.environment
                let extra = ["/opt/homebrew/bin", "/usr/local/bin", "\(NSHomeDirectory())/.local/bin"]
                env["PATH"] = (extra + [(env["PATH"] ?? "/usr/bin:/bin:/usr/sbin:/sbin")]).joined(separator: ":")
                p.environment = env
                let out = Pipe(), err = Pipe()
                p.standardOutput = out
                p.standardError = err
                p.standardInput = FileHandle.nullDevice

                // 파이프가 가득 차서 멈추지 않게 끝까지 읽어 둠
                var outData = Data(), errData = Data()
                let group = DispatchGroup()
                group.enter()
                DispatchQueue.global().async { outData = out.fileHandleForReading.readDataToEndOfFile(); group.leave() }
                group.enter()
                DispatchQueue.global().async { errData = err.fileHandleForReading.readDataToEndOfFile(); group.leave() }

                let done = DispatchSemaphore(value: 0)
                p.terminationHandler = { _ in done.signal() }
                do { try p.run() } catch {
                    cont.resume(throwing: CLIError.failed(command, -1, error.localizedDescription)); return
                }
                let deadline = DispatchTime.now() + timeout
                if done.wait(timeout: deadline) == .timedOut {
                    p.terminate()
                    cont.resume(throwing: CLIError.timeout(command)); return
                }
                group.wait()
                var text = String(data: outData, encoding: .utf8)?
                    .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                // --output-last-message 처럼 답만 파일로 주는 명령은 그 파일을 우선
                if let last = try? String(contentsOf: outFile, encoding: .utf8) {
                    let t = last.trimmingCharacters(in: .whitespacesAndNewlines)
                    if !t.isEmpty { text = t }
                    try? FileManager.default.removeItem(at: outFile)
                }
                if p.terminationStatus != 0 {
                    let e = String(data: errData, encoding: .utf8) ?? ""
                    cont.resume(throwing: CLIError.failed(command, p.terminationStatus, e.isEmpty ? text : e)); return
                }
                if text.isEmpty { cont.resume(throwing: CLIError.empty(command)); return }
                cont.resume(returning: text)
            }
        }
    }
}
