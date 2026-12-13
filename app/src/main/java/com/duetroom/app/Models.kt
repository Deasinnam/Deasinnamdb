package com.duetroom.app

import kotlinx.serialization.Serializable

@Serializable
data class Participant(
    val id: String,
    val displayName: String = "",
    val kind: String = "human",
    val isAdmin: Boolean = false,
    val aliases: List<String> = emptyList(),
    val mentionName: String = "",
    val needsNaming: Boolean = false,
    val suggestedName: String? = null,
)

@Serializable
data class MeResponse(val participant: Participant)

@Serializable
data class Room(
    val id: String,
    val name: String = "",
    val createdAt: String = "",
    val pinnedMessageId: Long? = null,
    val messageCount: Int = 0,
    val lastActivityAt: String? = null,
)

@Serializable
data class RoomsResponse(val rooms: List<Room> = emptyList())

@Serializable
data class Reaction(
    val emoji: String,
    val count: Int = 0,
    val participantIds: List<String> = emptyList(),
    val participantNames: List<String> = emptyList(),
)

@Serializable
data class QuotedMessage(
    val id: Long,
    val authorId: String = "",
    val authorName: String = "",
    val authorKind: String = "human",
    val body: String = "",
)

@Serializable
data class Attachment(
    val id: String,
    val name: String = "file",
    val contentType: String = "application/octet-stream",
    val size: Long = 0,
    val url: String = "",
) {
    val isImage: Boolean get() = contentType.startsWith("image/")
}

@Serializable
data class Message(
    val id: Long,
    val roomId: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorKind: String = "human",
    val body: String = "",
    val createdAt: String = "",
    val replyTo: Long? = null,
    val replyToMessage: QuotedMessage? = null,
    val reactions: List<Reaction> = emptyList(),
    val unreadCount: Int = 0,
    val pinned: Boolean = false,
    val mentions: List<String> = emptyList(),
    val attachments: List<Attachment> = emptyList(),
)

@Serializable
data class MessagesResponse(
    val messages: List<Message> = emptyList(),
    val nextCursor: Long = 0,
)

@Serializable
data class SyncResponse(
    val messages: List<Message> = emptyList(),
    val nextCursor: Long = 0,
    val hasMore: Boolean = false,
    val reactions: Map<String, List<Reaction>> = emptyMap(),
    val pinnedMessageId: Long? = null,
)

@Serializable
data class StatusParticipant(
    val id: String,
    val displayName: String = "",
    val kind: String = "human",
    val aliases: List<String> = emptyList(),
    val mentionName: String = "",
    val lastMessageAt: String? = null,
    val lastReadMessageId: Long = 0,
)

@Serializable
data class RoomStatus(
    val room: Room,
    val participants: List<StatusParticipant> = emptyList(),
    val messageCount: Int = 0,
    val lastActivityAt: String? = null,
    val pinnedMessage: Message? = null,
    val mentionsForMe: Int = 0,
)

@Serializable
data class SendResponse(val sent: Message)

@Serializable
data class FileResponse(val file: Attachment)

@Serializable
data class ParticipantsResponse(val participants: List<Participant> = emptyList())

@Serializable
data class CreatedParticipant(val participant: Participant, val token: String)
