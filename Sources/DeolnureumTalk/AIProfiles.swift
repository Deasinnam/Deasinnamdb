import Foundation

/// AI 하나를 맥 앱으로 조작하는 데 필요한 정보. 앱 화면이 바뀌면 여기만 고치면 됩니다.
struct AIProfile: Identifiable, Hashable {
    /// 내부 키(키체인 이름 등에 씀)
    let id: String
    /// 채팅방에 보일 이름
    let displayName: String
    /// 멘션으로 부를 별칭(첫 번째가 대표 이름)
    let aliases: [String]
    /// 앱을 찾을 때 쓰는 번들 id 후보
    let bundleIds: [String]
    /// 번들 id로 못 찾을 때 쓰는 앱 이름 후보(/Applications/<이름>.app)
    let appNames: [String]
    /// 새 대화를 여는 단축키 (⌘ + 이 글자). nil이면 지금 대화에 이어서 씀
    let newChatKey: String?
    /// Electron 앱은 접근성 트리를 켜려면 AXManualAccessibility가 필요
    let isElectron: Bool
    /// 답이 이 시간(초) 동안 바뀌지 않으면 끝난 것으로 봄
    let settleSeconds: Double
    /// 답을 쓰는 중일 때 보이는 버튼 이름(있으면 아직 안 끝남)
    let busyButtonTitles: [String]
    /// 앱 화면 대신 터미널 명령으로 돌릴 때의 명령 이름(예: Claude Code의 "claude"). nil이면 앱 조작
    var cliCommand: String? = nil

    var usesCLI: Bool { cliCommand != nil }

    static let claude = AIProfile(
        id: "claude", displayName: "Claude", aliases: ["클로드", "Claude"],
        bundleIds: ["com.anthropic.claudefordesktop"], appNames: ["Claude"],
        newChatKey: "n", isElectron: true, settleSeconds: 6,
        busyButtonTitles: ["Stop", "Stop response", "중지", "응답 중지"],
        cliCommand: "claude") // Claude는 Claude Code(터미널)로 돌림: 쓰고 있는 Claude 앱과 엉키지 않음

    static let chatgpt = AIProfile(
        id: "chatgpt", displayName: "ChatGPT", aliases: ["챗지피티", "ChatGPT", "지피티"],
        bundleIds: ["com.openai.chat", "com.openai.codex"], appNames: ["ChatGPT"],
        newChatKey: "n", isElectron: false, settleSeconds: 6,
        busyButtonTitles: ["Stop generating", "Stop", "중지", "생성 중지"])

    static let gemini = AIProfile(
        id: "gemini", displayName: "Gemini", aliases: ["제미나이", "Gemini"],
        bundleIds: ["com.google.GeminiMacOS", "com.google.gemini"], appNames: ["Gemini"],
        newChatKey: "n", isElectron: false, settleSeconds: 6,
        busyButtonTitles: ["Stop response", "Stop", "대답 중지", "중지"])

    static let muse = AIProfile(
        id: "muse", displayName: "뮤즈", aliases: ["뮤즈", "Muse"],
        bundleIds: ["com.meta.endo", "com.meta.muse", "com.facebook.metaai", "com.meta.ai"], appNames: ["Muse", "Meta AI"],
        newChatKey: "n", isElectron: false, settleSeconds: 6,
        busyButtonTitles: ["Stop", "중지"])

    /// 2단계에서는 Claude만 켜 두고, 나머지는 3단계에서 기본으로 켭니다.
    static let all: [AIProfile] = [.claude, .chatgpt, .gemini, .muse]
}
