import Foundation

// 듀엣방(duet-room) REST API 중 맥 연결부가 쓰는 부분만.

struct Participant: Decodable, Identifiable, Hashable {
    let id: String
    let displayName: String
    let kind: String
    let aliases: [String]?
    let mentionName: String?
}

struct Message: Decodable, Identifiable, Hashable {
    let id: Int
    let authorId: String
    let authorName: String
    let authorKind: String
    let body: String
    let createdAt: String
    let mentions: [String]?
}

struct SyncResponse: Decodable {
    let messages: [Message]
    let nextCursor: Int?
    let hasMore: Bool?
}

struct CreatedParticipant: Decodable {
    let participant: Participant
    let token: String
}

struct UploadedFile: Decodable {
    let id: String
    let name: String
}

struct APIError: LocalizedError {
    let status: Int
    let body: String
    var errorDescription: String? { "서버 오류 \(status): \(body.prefix(200))" }
}

final class RoomAPI {
    let baseURL: URL
    let token: String
    private let session: URLSession

    init(baseURL: URL, token: String) {
        self.baseURL = baseURL
        self.token = token
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 30
        session = URLSession(configuration: config)
    }

    private func request(_ path: String, method: String = "GET", json: Any? = nil) -> URLRequest {
        var req = URLRequest(url: URL(string: path, relativeTo: baseURL)!)
        req.httpMethod = method
        req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        if let json {
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = try? JSONSerialization.data(withJSONObject: json)
        }
        return req
    }

    private func send<T: Decodable>(_ req: URLRequest, as: T.Type) async throws -> T {
        let (data, resp) = try await session.data(for: req)
        let status = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(status) else {
            throw APIError(status: status, body: String(data: data, encoding: .utf8) ?? "")
        }
        return try JSONDecoder().decode(T.self, from: data)
    }

    struct MeResponse: Decodable { let participant: Participant }
    func me() async throws -> Participant {
        try await send(request("/api/me"), as: MeResponse.self).participant
    }

    struct ParticipantsResponse: Decodable { let participants: [Participant] }
    func participants() async throws -> [Participant] {
        try await send(request("/api/participants"), as: ParticipantsResponse.self).participants
    }

    /// 관리자 전용: AI 참여자를 만들고 토큰(한 번만 나옴)을 받습니다.
    func createAgent(name: String, aliases: [String]) async throws -> CreatedParticipant {
        try await send(
            request("/api/participants", method: "POST",
                    json: ["display_name": name, "kind": "agent", "aliases": aliases]),
            as: CreatedParticipant.self)
    }

    /// 새 메시지(읽음 위치가 옮겨짐). since는 마지막으로 본 메시지 id.
    func sync(room: String, since: Int) async throws -> SyncResponse {
        try await send(request("/api/rooms/\(room)/sync?since=\(since)"), as: SyncResponse.self)
    }

    struct SentResponse: Decodable { let sent: Message }
    @discardableResult
    func post(room: String, text: String, replyTo: Int? = nil, attachmentIds: [String] = []) async throws -> Message {
        var body: [String: Any] = ["text": text]
        if let replyTo { body["reply_to"] = replyTo }
        if !attachmentIds.isEmpty { body["attachment_ids"] = attachmentIds }
        return try await send(request("/api/rooms/\(room)/messages", method: "POST", json: body),
                              as: SentResponse.self).sent
    }

    struct UploadResponse: Decodable { let file: UploadedFile }
    func upload(room: String, fileURL: URL) async throws -> UploadedFile {
        let boundary = "dnt-\(UUID().uuidString)"
        var req = request("/api/rooms/\(room)/files", method: "POST")
        req.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        let data = try Data(contentsOf: fileURL)
        var body = Data()
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        let name = fileURL.lastPathComponent.replacingOccurrences(of: "\"", with: "")
        body.append("Content-Disposition: form-data; name=\"file\"; filename=\"\(name)\"\r\n".data(using: .utf8)!)
        body.append("Content-Type: application/octet-stream\r\n\r\n".data(using: .utf8)!)
        body.append(data)
        body.append("\r\n--\(boundary)--\r\n".data(using: .utf8)!)
        req.httpBody = body
        return try await send(req, as: UploadResponse.self).file
    }
}
