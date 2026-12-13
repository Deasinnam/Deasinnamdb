import Foundation
import SwiftUI

/// 방을 지켜보다가 AI가 멘션되면 그 AI의 맥 앱에 일을 시키고, 답을 방에 다시 올립니다.
@MainActor
final class Bridge: ObservableObject {
    struct Status: Equatable {
        var participantId: String?
        var state: String = "꺼짐"
        var installed = false
    }

    struct Job {
        let profile: AIProfile
        let message: Message
        let context: [Message]
    }

    @Published var serverURL: String = UserDefaults.standard.string(forKey: "serverURL") ?? "" {
        didSet { UserDefaults.standard.set(serverURL, forKey: "serverURL") }
    }
    @Published var adminToken: String = Keychain.get("admin") ?? ""
    @Published var connected = false
    @Published var statuses: [String: Status] = [:]
    @Published var enabled: [String: Bool] = [:]
    @Published var logs: [String] = []
    @Published var queueCount = 0
    @Published var trusted = AppDriver.isTrusted(prompt: false)

    let room = "lobby"
    private let driver = AppDriver()
    private var pollTask: Task<Void, Never>?
    private var queue: [Job] = []
    private var working = false
    private var recent: [String: [Message]] = [:]
    private var activity: NSObjectProtocol?

    init() {
        let saved = UserDefaults.standard.dictionary(forKey: "enabledAIs") as? [String: Bool]
        for p in AIProfile.all {
            enabled[p.id] = saved?[p.id] ?? true
            statuses[p.id] = Status(participantId: UserDefaults.standard.string(forKey: "pid.\(p.id)"),
                                    installed: isInstalled(p))
        }
        driver.log = { [weak self] in self?.log($0) }
    }

    private var cliCache: [String: Bool] = [:]
    private var cliChecked: [String: Date] = [:]

    /// 앱 조작 AI는 앱이 있는지, 터미널 AI는 명령이 있는지 봐요(터미널 확인은 한 번만).
    func isInstalled(_ p: AIProfile) -> Bool {
        if let c = p.cliCommand {
            if cliCache[c] == true { return true }
            // 없다고 나온 명령은 1분마다 다시 확인(설치하면 앱을 다시 켜지 않아도 됨)
            if let last = cliChecked[c], Date().timeIntervalSince(last) < 60 { return false }
            cliChecked[c] = Date()
            let v = CLIRunner.isInstalled(c)
            cliCache[c] = v
            return v
        }
        return driver.isInstalled(p)
    }

    func log(_ s: String) {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss"
        logs.insert("\(f.string(from: Date()))  \(s)", at: 0)
        if logs.count > 300 { logs.removeLast(logs.count - 300) }
    }

    func setEnabled(_ id: String, _ on: Bool) {
        enabled[id] = on
        UserDefaults.standard.set(enabled, forKey: "enabledAIs")
    }

    // MARK: 연결

    private var base: URL? {
        var s = serverURL.trimmingCharacters(in: .whitespacesAndNewlines)
        while s.hasSuffix("/") { s.removeLast() }
        return URL(string: s)
    }

    func connect() async {
        guard let base, !adminToken.isEmpty else { log("서버 주소와 관리자 토큰을 넣어 주세요."); return }
        Keychain.set(adminToken, for: "admin")
        let admin = RoomAPI(baseURL: base, token: adminToken)
        do {
            let me = try await admin.me()
            log("서버 연결됨: \(me.displayName)(관리자)")
            try await registerAgents(admin)
            connected = true
            trusted = AppDriver.isTrusted(prompt: true)
            startPolling()
            if activity == nil {
                activity = ProcessInfo.processInfo.beginActivity(
                    options: [.idleSystemSleepDisabled, .userInitiated],
                    reason: "덜누름 톡이 방을 지켜보는 중")
            }
        } catch {
            log("연결 실패: \(error.localizedDescription)")
        }
    }

    /// AI 참여자가 서버에 없으면 만들고, 받은 토큰을 키체인에 저장합니다.
    private func registerAgents(_ admin: RoomAPI) async throws {
        let existing = try await admin.participants()
        for p in AIProfile.all {
            let pid = UserDefaults.standard.string(forKey: "pid.\(p.id)")
            let token = Keychain.get("agent.\(p.id)")
            if let pid, token != nil, existing.contains(where: { $0.id == pid }) { continue }
            let created = try await admin.createAgent(name: p.displayName, aliases: p.aliases)
            Keychain.set(created.token, for: "agent.\(p.id)")
            UserDefaults.standard.set(created.participant.id, forKey: "pid.\(p.id)")
            UserDefaults.standard.removeObject(forKey: "cursor.\(p.id)")
            statuses[p.id]?.participantId = created.participant.id
            log("\(p.displayName) 참여자를 만들었어요 (@\(p.aliases.first ?? p.displayName))")
        }
    }

    func disconnect() {
        pollTask?.cancel()
        pollTask = nil
        connected = false
        if let activity { ProcessInfo.processInfo.endActivity(activity) }
        activity = nil
        for id in statuses.keys { statuses[id]?.state = "꺼짐" }
    }

    // MARK: 방 지켜보기

    private func startPolling() {
        pollTask?.cancel()
        pollTask = Task { [weak self] in
            while !Task.isCancelled {
                await self?.pollOnce()
                try? await Task.sleep(for: .seconds(5))
            }
        }
    }

    private func pollOnce() async {
        guard let base else { return }
        for p in AIProfile.all {
            guard enabled[p.id] == true,
                  let token = Keychain.get("agent.\(p.id)"),
                  let pid = statuses[p.id]?.participantId else {
                if enabled[p.id] != true { statuses[p.id]?.state = "꺼짐" }
                continue
            }
            statuses[p.id]?.installed = isInstalled(p)
            let api = RoomAPI(baseURL: base, token: token)
            let key = "cursor.\(p.id)"
            let firstRun = UserDefaults.standard.object(forKey: key) == nil
            var cursor = UserDefaults.standard.integer(forKey: key)
            do {
                var more = true
                while more {
                    let r = try await api.sync(room: room, since: cursor)
                    for m in r.messages {
                        remember(p.id, m)
                        // 처음 켰을 때 지난 메시지에는 반응하지 않음
                        if !firstRun, m.authorId != pid, m.mentions?.contains(pid) == true {
                            enqueue(Job(profile: p, message: m, context: recent[p.id] ?? []))
                        }
                    }
                    cursor = max(cursor, r.nextCursor ?? r.messages.map(\.id).max() ?? cursor)
                    more = r.hasMore == true && !r.messages.isEmpty
                }
                UserDefaults.standard.set(cursor, forKey: key)
                if statuses[p.id]?.state.hasPrefix("작업") != true {
                    statuses[p.id]?.state = statuses[p.id]?.installed == true ? "대기 중" : "앱 없음"
                }
            } catch {
                statuses[p.id]?.state = "서버 오류"
                log("\(p.displayName) 확인 실패: \(error.localizedDescription)")
            }
        }
    }

    private func remember(_ id: String, _ m: Message) {
        var list = recent[id] ?? []
        list.append(m)
        if list.count > 12 { list.removeFirst(list.count - 12) }
        recent[id] = list
    }

    // MARK: 작업 큐(앱 조작은 한 번에 하나씩)

    private func enqueue(_ job: Job) {
        // 터미널 AI는 화면을 쓰지 않으니 동시에 돌려요(여러 AI에게 한 번에 물어볼 때 빠름)
        if job.profile.usesCLI {
            log("\(job.message.authorName) → \(job.profile.displayName): 작업을 받았어요")
            Task { await run(job) }
            return
        }
        queue.append(job)
        queueCount = queue.count
        log("\(job.message.authorName) → \(job.profile.displayName): 작업을 받았어요")
        Task { await runQueue() }
    }

    private func runQueue() async {
        guard !working else { return }
        working = true
        defer { working = false; queueCount = queue.count }
        while !queue.isEmpty {
            let job = queue.removeFirst()
            queueCount = queue.count
            await run(job)
        }
    }

    private func run(_ job: Job) async {
        let p = job.profile
        guard let base, let token = Keychain.get("agent.\(p.id)") else { return }
        let api = RoomAPI(baseURL: base, token: token)
        statuses[p.id]?.state = "작업 중"
        defer { statuses[p.id]?.state = "대기 중" }
        let downloads = DownloadsWatcher()
        do {
            let answer: AppDriver.Answer
            if let cmd = p.cliCommand {
                let started = Date()
                log("\(p.displayName)에게 보냈어요 (터미널 \(cmd)). 답을 기다리는 중…")
                let text = try await CLIRunner.ask(p, prompt: Prompt.build(job))
                answer = AppDriver.Answer(text: text, startedAt: started)
                cliCache[cmd] = true
            } else {
                answer = try await driver.ask(p, prompt: Prompt.build(job))
            }
            let files = downloads.newFiles(since: answer.startedAt)
                + DownloadsWatcher(folder: CLIRunner.workFolder).newFiles(since: answer.startedAt)
            var ids: [String] = []
            for f in files.prefix(5) {
                do { ids.append(try await api.upload(room: room, fileURL: f).id) }
                catch { log("파일 올리기 실패(\(f.lastPathComponent)): \(error.localizedDescription)") }
            }
            let chunks = Prompt.split(answer.text, limit: 7_500)
            for (i, chunk) in chunks.enumerated() {
                try await api.post(room: room, text: chunk,
                                   replyTo: i == 0 ? job.message.id : nil,
                                   attachmentIds: i == chunks.count - 1 ? ids : [])
            }
            log("\(p.displayName) 답을 방에 올렸어요 (\(answer.text.count)자\(ids.isEmpty ? "" : ", 파일 \(ids.count)개"))")
        } catch {
            log("\(p.displayName) 실패: \(error.localizedDescription)")
            try? await api.post(room: room, text: "⚠️ \(p.displayName) 실행 실패: \(error.localizedDescription)",
                                replyTo: job.message.id)
        }
    }
}

// MARK: - 질문 만들기

enum Prompt {
    static func build(_ job: Bridge.Job) -> String {
        let p = job.profile
        let others = AIProfile.all.filter { $0.id != p.id }
            .map { "@\($0.aliases.first ?? $0.displayName)" }.joined(separator: ", ")
        var lines: [String] = [
            "[덜누름 톡] 당신은 단체 채팅방의 \(p.displayName)입니다. 방에는 사용자와 다른 AI(\(others))가 있어요.",
            "아래 요청에 대한 답만 한국어로 써 주세요. 다른 AI의 의견이 필요하면 답 안에 @이름으로 부르면 그 AI에게 전달돼요.",
            p.usesCLI
                ? "파일을 만들었다면 지금 작업 폴더에 저장해 주세요. 자동으로 방에 첨부돼요."
                : "파일을 만들었다면 다운로드 폴더에 저장해 주세요. 자동으로 방에 첨부돼요.",
        ]
        let context = job.context.filter { $0.id != job.message.id }.suffix(8)
        if !context.isEmpty {
            lines.append("")
            lines.append("최근 대화:")
            for m in context {
                lines.append("- \(m.authorName): \(m.body.prefix(400).replacingOccurrences(of: "\n", with: " "))")
            }
        }
        lines.append("")
        lines.append("\(job.message.authorName)님의 요청:")
        lines.append(job.message.body)
        return lines.joined(separator: "\n")
    }

    static func split(_ text: String, limit: Int) -> [String] {
        guard text.count > limit else { return [text] }
        var out: [String] = []
        var current = ""
        for line in text.components(separatedBy: "\n") {
            if current.count + line.count + 1 > limit, !current.isEmpty {
                out.append(current)
                current = ""
            }
            var l = line
            while l.count > limit {
                out.append(String(l.prefix(limit)))
                l = String(l.dropFirst(limit))
            }
            current += current.isEmpty ? l : "\n" + l
        }
        if !current.isEmpty { out.append(current) }
        return out
    }
}

// MARK: - 다운로드 폴더에서 새 파일 찾기

struct DownloadsWatcher {
    var folder = FileManager.default.urls(for: .downloadsDirectory, in: .userDomainMask).first!

    func newFiles(since: Date) -> [URL] {
        let keys: [URLResourceKey] = [.creationDateKey, .contentModificationDateKey, .fileSizeKey, .isRegularFileKey]
        let items = (try? FileManager.default.contentsOfDirectory(
            at: folder, includingPropertiesForKeys: keys, options: [.skipsHiddenFiles])) ?? []
        let skip = ["crdownload", "download", "part", "tmp"]
        return items.filter { url in
            guard !skip.contains(url.pathExtension.lowercased()),
                  let v = try? url.resourceValues(forKeys: Set(keys)),
                  v.isRegularFile == true,
                  (v.fileSize ?? 0) > 0, (v.fileSize ?? 0) <= 10 * 1024 * 1024 else { return false }
            let d = max(v.creationDate ?? .distantPast, v.contentModificationDate ?? .distantPast)
            return d >= since
        }
        .sorted { $0.lastPathComponent < $1.lastPathComponent }
    }
}
