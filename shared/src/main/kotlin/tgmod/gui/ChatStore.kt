package tgmod.gui

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Чат из TDLib, сведённый к тому, что нужно интерфейсу. */
data class ChatItem(
    val id: Long,
    val title: String,
    val kind: String,
    val lastText: String = "",
    val lastDate: Int = 0,
    val lastMessageId: Long = 0,
)

/** Сообщение чата. */
data class MessageItem(
    val chatId: Long,
    val id: Long,
    val senderId: Long?,
    val text: String,
    val date: Int,
    val outgoing: Boolean,
)

/** Сохранённая копия удалённого сообщения. cached = false, если текста у нас не было. */
data class DeletedItem(
    val chatId: Long,
    val messageId: Long,
    val chatTitle: String,
    val senderId: Long?,
    val text: String,
    val date: Int,
    val cached: Boolean,
)

private fun JsonObject.str(key: String): String? = get(key)?.jsonPrimitive?.contentOrNull

private fun JsonObject.long(key: String): Long? = get(key)?.jsonPrimitive?.longOrNull

private fun JsonObject.int(key: String): Int? = get(key)?.jsonPrimitive?.intOrNull

private fun JsonObject.obj(key: String): JsonObject? = get(key) as? JsonObject

/** Достаёт текст из content-объекта TDLib; для медиа берёт подпись или тип. */
fun extractMessageText(content: JsonObject): String {
    val type = content.str("@type").orEmpty()
    val formatted = content.obj("text") ?: content.obj("caption")
    if (type == "messageText" || type == "messagePhoto" || type == "messageVideo" || type == "messageDocument") {
        val text = formatted?.str("text")
        if (!text.isNullOrBlank()) return text
    }
    if (type == "messageSticker") return "[стикер]"
    if (type == "messageVoiceNote") return "[голосовое сообщение]"
    if (type == "messageAnimation") return "[GIF]"
    if (type == "messagePoll") return "[опрос]"
    if (type == "messageLocation") return "[геолокация]"
    if (type == "messageContact") return "[контакт]"
    if (type == "messageCall") return "[звонок]"
    return "[" + type.removePrefix("message").ifEmpty { "сообщение" } + "]"
}

fun parseSenderId(message: JsonObject): Long? {
    val sender = message.obj("sender_id") ?: return null
    return if (sender.str("@type") == "messageSenderUser") sender.long("user_id") else null
}

fun parseMessage(json: JsonObject): MessageItem? {
    val chatId = json.long("chat_id") ?: return null
    val id = json.long("id") ?: return null
    val content = json.obj("content") ?: return null
    return MessageItem(
        chatId = chatId,
        id = id,
        senderId = parseSenderId(json),
        text = extractMessageText(content),
        date = json.int("date") ?: 0,
        outgoing = json["is_outgoing"]?.jsonPrimitive?.booleanOrNull ?: false,
    )
}

private fun chatKind(type: String?): String =
    when (type) {
        "chatTypePrivate" -> "личный"
        "chatTypeBasicGroup" -> "группа"
        "chatTypeSupergroup" -> "супергруппа"
        "chatTypeSecret" -> "секретный"
        "chatTypeChannel" -> "канал"
        else -> type?.removePrefix("chatType")?.lowercase() ?: "чат"
    }

fun parseChat(json: JsonObject): ChatItem? {
    val id = json.long("id") ?: return null
    val title = json.str("title")?.takeIf { it.isNotBlank() } ?: "Чат $id"
    val type = json.obj("type")?.str("@type")
    val last = json.obj("last_message")
    val lastMessage = last?.let(::parseMessage)
    return ChatItem(
        id = id,
        title = title,
        kind = chatKind(type),
        lastText = lastMessage?.text ?: "",
        lastDate = lastMessage?.date ?: 0,
        lastMessageId = lastMessage?.id ?: 0,
    )
}

fun parseMessageIds(array: JsonArray?): List<Long> = array?.mapNotNull { it.jsonPrimitive.longOrNull } ?: emptyList()

/** Хранилище чатов, сообщений и удалённых копий — без привязки к UI и TDLib. */
class ChatStore {
    private val chatsById = LinkedHashMap<Long, ChatItem>()
    private val messagesByChat = LinkedHashMap<Long, LinkedHashMap<Long, MessageItem>>()
    private val deletedByKey = LinkedHashMap<Pair<Long, Long>, DeletedItem>()

    fun chats(): List<ChatItem> = chatsById.values.sortedWith(compareByDescending<ChatItem> { it.lastDate }.thenBy { it.title })

    fun chat(chatId: Long): ChatItem? = chatsById[chatId]

    fun messages(chatId: Long): List<MessageItem> = messagesByChat[chatId]?.values?.sortedBy { it.id } ?: emptyList()

    fun deleted(): List<DeletedItem> =
        deletedByKey.values.sortedWith(
            compareByDescending<DeletedItem> {
                it.date
            }.thenByDescending { it.messageId },
        )

    fun upsertChat(chat: ChatItem) {
        val old = chatsById[chat.id]
        chatsById[chat.id] =
            if (old != null && chat.lastDate == 0 && old.lastDate > 0) {
                chat.copy(lastText = old.lastText, lastDate = old.lastDate, lastMessageId = old.lastMessageId)
            } else {
                chat
            }
    }

    fun updateChatLastMessage(
        chatId: Long,
        message: MessageItem,
    ) {
        val old = chatsById[chatId] ?: ChatItem(chatId, "Чат $chatId", "чат")
        chatsById[chatId] =
            old.copy(lastText = message.text, lastDate = message.date, lastMessageId = message.id)
    }

    fun upsertMessage(message: MessageItem) {
        val chat = messagesByChat.getOrPut(message.chatId) { LinkedHashMap() }
        chat[message.id] = message
        val existing = chatsById[message.chatId]
        if (existing == null || message.date >= existing.lastDate) {
            updateChatLastMessage(message.chatId, message)
        }
    }

    fun setHistory(
        chatId: Long,
        messages: List<MessageItem>,
    ) {
        for (message in messages) upsertMessage(message.copy(chatId = chatId))
    }

    /** Помечает сообщения удалёнными и сохраняет их последнюю известную копию. */
    fun deleteMessages(
        chatId: Long,
        ids: List<Long>,
    ) {
        val chatMessages = messagesByChat[chatId]
        val chatTitle = chatsById[chatId]?.title ?: "Чат $chatId"
        for (messageId in ids) {
            val known = chatMessages?.remove(messageId)
            val key = chatId to messageId
            if (key !in deletedByKey) {
                deletedByKey[key] =
                    if (known != null) {
                        DeletedItem(chatId, messageId, chatTitle, known.senderId, known.text, known.date, cached = true)
                    } else {
                        DeletedItem(chatId, messageId, chatTitle, null, "", 0, cached = false)
                    }
            }
        }
    }

    fun clear() {
        chatsById.clear()
        messagesByChat.clear()
        deletedByKey.clear()
    }
}
