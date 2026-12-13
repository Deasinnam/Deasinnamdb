import SwiftUI
import AppKit

@main
struct DeolnureumTalkApp: App {
    @StateObject private var bridge = Bridge()

    var body: some Scene {
        WindowGroup("덜누름 톡") {
            ContentView()
                .environmentObject(bridge)
                .frame(minWidth: 560, minHeight: 560)
        }
        .windowResizability(.contentMinSize)

        MenuBarExtra {
            Text(bridge.connected ? "방 지켜보는 중 · 대기 \(bridge.queueCount)" : "연결 안 됨")
            Divider()
            Button("창 열기") { NSApp.activate(ignoringOtherApps: true) }
            Button("끝내기") { NSApp.terminate(nil) }
        } label: {
            Image(systemName: bridge.connected ? "bubble.left.and.bubble.right.fill" : "bubble.left.and.bubble.right")
        }
    }
}

struct ContentView: View {
    @EnvironmentObject var bridge: Bridge

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            header
            connection
            // 모든 AI를 터미널 명령으로 돌리면 손쉬운 사용 권한이 필요 없음
            if !bridge.trusted && AIProfile.all.contains(where: { !$0.usesCLI }) { permissionBanner }
            aiList
            logView
        }
        .padding(20)
        .background(Color(red: 0.73, green: 0.81, blue: 0.88).opacity(0.25))
    }

    private var header: some View {
        HStack {
            Image(systemName: "bubble.left.and.bubble.right.fill")
                .font(.title)
                .foregroundStyle(Color(red: 0.98, green: 0.84, blue: 0.0))
            VStack(alignment: .leading) {
                Text("덜누름 톡").font(.title2.bold())
                Text("AI 연결부 — 방에서 부르면 맥의 AI 앱이 일하고 답을 올려요")
                    .font(.caption).foregroundStyle(.secondary)
            }
            Spacer()
            Circle().fill(bridge.connected ? .green : .gray).frame(width: 10, height: 10)
        }
    }

    private var connection: some View {
        GroupBox("서버") {
            VStack(alignment: .leading, spacing: 8) {
                TextField("서버 주소 (https://deolnureum-talk.….workers.dev)", text: $bridge.serverURL)
                SecureField("관리자 토큰", text: $bridge.adminToken)
                HStack {
                    if bridge.connected {
                        Button("연결 끊기") { bridge.disconnect() }
                    } else {
                        Button("연결") { Task { await bridge.connect() } }
                            .keyboardShortcut(.defaultAction)
                    }
                    Spacer()
                    Text("대기 중인 작업 \(bridge.queueCount)개").font(.caption).foregroundStyle(.secondary)
                }
            }
            .textFieldStyle(.roundedBorder)
            .padding(4)
        }
    }

    private var permissionBanner: some View {
        HStack {
            Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange)
            Text("손쉬운 사용 권한이 확인되지 않아요. 켜 두었다면 그대로 써도 돼요(새 macOS에서는 이렇게 보일 수 있음).")
            Spacer()
            Button("권한 열기") {
                bridge.trusted = AppDriver.isTrusted(prompt: true)
                NSWorkspace.shared.open(URL(string: "x-apple.systempreferences:com.apple.preference.security?Privacy_Accessibility")!)
            }
            Button("다시 확인") { bridge.trusted = AppDriver.isTrusted(prompt: false) }
        }
        .padding(10)
        .background(.orange.opacity(0.12), in: RoundedRectangle(cornerRadius: 8))
    }

    private var aiList: some View {
        GroupBox("AI") {
            VStack(spacing: 6) {
                ForEach(AIProfile.all) { p in
                    let st = bridge.statuses[p.id] ?? .init()
                    HStack {
                        Toggle("", isOn: Binding(
                            get: { bridge.enabled[p.id] ?? false },
                            set: { bridge.setEnabled(p.id, $0) }))
                            .toggleStyle(.switch).labelsHidden()
                        Text(p.displayName).bold().frame(width: 80, alignment: .leading)
                        Text("@\(p.aliases.first ?? p.displayName)").foregroundStyle(.secondary)
                        if let c = p.cliCommand {
                            Text("터미널 \(c)").font(.caption2).foregroundStyle(.tertiary)
                        }
                        Spacer()
                        if !st.installed {
                            Text(p.usesCLI ? "\(p.cliCommand ?? "") 설치 필요" : "앱 없음").font(.caption).foregroundStyle(.red)
                        }
                        Text(st.state).font(.caption)
                            .padding(.horizontal, 8).padding(.vertical, 2)
                            .background(.quaternary, in: Capsule())
                    }
                }
            }
            .padding(4)
        }
    }

    private var logView: some View {
        GroupBox("기록") {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 2) {
                    ForEach(Array(bridge.logs.enumerated()), id: \.offset) { _, line in
                        Text(line).font(.system(.caption, design: .monospaced)).textSelection(.enabled)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }
}
