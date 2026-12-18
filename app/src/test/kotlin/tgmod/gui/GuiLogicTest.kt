package tgmod.gui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

class GuiLogicTest {
    private fun obj(json: String) = Json.parseToJsonElement(json).jsonObject

    @Test
    fun `built-in themes have unique ids and valid colors`() {
        assertTrue(BuiltInThemes.size >= 4)
        assertEquals(BuiltInThemes.size, BuiltInThemes.map { it.id }.toSet().size)
        assertTrue(BuiltInThemes.any { it.id == "groove-box" })
        assertEquals("groove-box", DefaultTheme.id)
        assertEquals("midnight", themeById("midnight").id)
        assertEquals(DefaultTheme.id, themeById("unknown").id)
        assertEquals(DefaultTheme.id, themeById(null).id)
    }

    @Test
    fun `ui prefs survive reload and unknown theme falls back`(
        @TempDir dir: Path,
    ) {
        val file = File(dir.toFile(), "ui.properties")
        val store = UiPrefsStore(file)
        assertEquals(UiPrefs(themeId = "groove-box", showIds = true), store.load())

        store.save(UiPrefs(themeId = "forest", showIds = false))
        assertEquals(UiPrefs(themeId = "forest", showIds = false), UiPrefsStore(file).load())

        file.writeText("theme=does-not-exist\nshowIds=false\n")
        assertEquals(UiPrefs(themeId = "groove-box", showIds = false), store.load())
    }

    @Test
    fun `extractMessageText handles text photo caption and media`() {
        assertEquals(
            "Привет",
            extractMessageText(obj("""{"@type":"messageText","text":{"@type":"formattedText","text":"Привет"}}""")),
        )
        assertEquals(
            "Подпись",
            extractMessageText(obj("""{"@type":"messagePhoto","caption":{"@type":"formattedText","text":"Подпись"}}""")),
        )
        assertEquals(
            "[стикер]",
            extractMessageText(obj("""{"@type":"messageSticker"}""")),
        )
        assertEquals(
            "[Unsupported]",
            extractMessageText(obj("""{"@type":"messageUnsupported"}""")),
        )
    }

    @Test
    fun `parseMessage reads chat id sender id text and outgoing`() {
        val message =
            parseMessage(
                obj(
                    """
                    {"@type":"message","id":42,"chat_id":-1001,"date":1700000000,"is_outgoing":true,
                     "sender_id":{"@type":"messageSenderUser","user_id":777},
                     "content":{"@type":"messageText","text":{"@type":"formattedText","text":"hello"}}}
                    """.trimIndent(),
                ),
            )
        assertNotNull(message)
        assertEquals(42L, message!!.id)
        assertEquals(-1001L, message.chatId)
        assertEquals(777L, message.senderId)
        assertEquals("hello", message.text)
        assertTrue(message.outgoing)
        assertNull(parseMessage(obj("""{"@type":"message","id":1}""")))
    }

    @Test
    fun `parseChat maps type and last message`() {
        val chat =
            parseChat(
                obj(
                    """
                    {"@type":"chat","id":-1001,"title":"Команда","type":{"@type":"chatTypeSupergroup"},
                     "last_message":{"@type":"message","id":9,"chat_id":-1001,"date":1700000000,
                       "content":{"@type":"messageText","text":{"@type":"formattedText","text":"последнее"}}}}
                    """.trimIndent(),
                ),
            )
        assertNotNull(chat)
        assertEquals("Команда", chat!!.title)
        assertEquals("супергруппа", chat.kind)
        assertEquals("последнее", chat.lastText)
        assertEquals(9L, chat.lastMessageId)
        assertEquals(1700000000, chat.lastDate)
    }

    @Test
    fun `deleted cached message keeps copy and is removed from chat`() {
        val store = ChatStore()
        store.upsertChat(ChatItem(10, "Аня", "личный", lastDate = 100))
        store.upsertMessage(MessageItem(10, 1, 555, "привет", 100, outgoing = false))
        assertEquals(1, store.messages(10).size)

        store.deleteMessages(10, listOf(1))

        assertTrue(store.messages(10).isEmpty())
        val deleted = store.deleted()
        assertEquals(1, deleted.size)
        val item = deleted.first()
        assertEquals(10L, item.chatId)
        assertEquals(1L, item.messageId)
        assertEquals("Аня", item.chatTitle)
        assertEquals(555L, item.senderId)
        assertEquals("привет", item.text)
        assertTrue(item.cached)

        store.deleteMessages(10, listOf(1))
        assertEquals(1, store.deleted().size)
    }

    @Test
    fun `deleted uncached message is recorded by id only`() {
        val store = ChatStore()
        store.upsertChat(ChatItem(-5, "Группа", "группа"))
        store.deleteMessages(-5, listOf(77, 78))
        val deleted = store.deleted()
        assertEquals(2, deleted.size)
        assertTrue(deleted.all { !it.cached })
        assertTrue(deleted.all { it.text.isEmpty() })
        assertTrue(deleted.any { it.messageId == 77L && it.chatId == -5L })
    }

    @Test
    fun `history merges messages and chats sort by last activity`() {
        val store = ChatStore()
        store.upsertChat(ChatItem(1, "Старый", "личный", lastDate = 10))
        store.upsertChat(ChatItem(2, "Новый", "личный", lastDate = 200))
        store.setHistory(
            1,
            listOf(
                MessageItem(1, 5, 1, "второе", 300, false),
                MessageItem(1, 2, 1, "первое", 50, false),
            ),
        )
        assertEquals(listOf(2L, 5L), store.messages(1).map { it.id })
        assertEquals(listOf("Старый", "Новый"), store.chats().map { it.title })
        assertEquals("второе", store.chat(1)?.lastText)

        store.upsertChat(ChatItem(1, "Старый", "личный"))
        assertEquals("второе", store.chat(1)?.lastText)
    }

    @Test
    fun `parseMessageIds skips non numeric entries`() {
        val array = obj("""{"ids":[1,2,"x",3]}""")["ids"] as kotlinx.serialization.json.JsonArray
        assertEquals(listOf(1L, 2L, 3L), parseMessageIds(array))
    }
}
