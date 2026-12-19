package tgmod.gui

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import tgmod.Config
import tgmod.mod.ModContext
import tgmod.mod.ModManager
import tgmod.tdlib.TdClient
import java.io.File

enum class AuthStage {
    STARTING,
    WAIT_PHONE,
    WAIT_CODE,
    WAIT_PASSWORD,
    READY,
    CLOSED,
    ERROR,
}

/**
 * Связка TDLib и UI: авторизация, чаты, сообщения, удалённые копии и моды.
 * Хранит состояние в [ChatStore], об изменениях сообщает через [onChange].
 */
class TdSession(
    val config: Config,
    private val onChange: () -> Unit,
) {
    val store = ChatStore()
    var stage: AuthStage = AuthStage.STARTING
        private set
    var status: String = "Запуск TDLib…"
        private set
    var errorText: String = ""
        private set
    var confirmationLink: String = ""
        private set

    private val client = TdClient()
    private var modManager: ModManager? = null
    private var started = false

    fun start() {
        if (started) return
        started = true
        client.addListener(::onEvent)
        client.send("""{"@type":"setLogVerbosityLevel","new_verbosity_level":1}""")
        client.startEventLoop()
    }

    fun stop() {
        modManager?.unloadAll()
        modManager = null
        client.destroy()
    }

    fun submitPhone(phone: String) {
        send(
            buildJsonObject {
                put("@type", "setAuthenticationPhoneNumber")
                put("phone_number", phone.trim())
                putJsonObject("settings") { put("@type", "phoneNumberAuthenticationSettings") }
            }.toString(),
        )
    }

    fun submitCode(code: String) {
        send(
            buildJsonObject {
                put("@type", "checkAuthenticationCode")
                put("code", code.trim())
            }.toString(),
        )
    }

    fun submitPassword(password: String) {
        send(
            buildJsonObject {
                put("@type", "checkAuthenticationPassword")
                put("password", password)
            }.toString(),
        )
    }

    fun loadChats() {
        send(
            buildJsonObject {
                put("@type", "loadChats")
                putJsonObject("chat_list") { put("@type", "chatListMain") }
                put("limit", 50)
            }.toString(),
        )
    }

    fun openChat(chatId: Long) {
        val chat = store.chat(chatId) ?: return
        store.upsertChat(chat)
        send(
            buildJsonObject {
                put("@type", "getChatHistory")
                put("chat_id", chatId)
                put("from_message_id", 0)
                put("offset", 0)
                put("limit", 40)
                put("only_local", false)
                put("@extra", "history:$chatId")
            }.toString(),
        )
    }

    fun sendMessage(
        chatId: Long,
        text: String,
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        send(
            buildJsonObject {
                put("@type", "sendMessage")
                put("chat_id", chatId)
                put("topic_id", JsonNull)
                put("reply_to", JsonNull)
                putJsonObject("options") { put("@type", "messageSendOptions") }
                put("reply_markup", JsonNull)
                putJsonObject("input_message_content") {
                    put("@type", "inputMessageText")
                    putJsonObject("text") {
                        put("@type", "formattedText")
                        put("text", trimmed)
                    }
                    put("clear_draft", false)
                }
            }.toString(),
        )
    }

    private fun send(json: String) = client.send(json)

    private fun notifyChange() = onChange()

    private fun onEvent(event: JsonObject) {
        when (event["@type"]?.jsonPrimitive?.contentOrNull) {
            "updateAuthorizationState" -> onAuthState(event)
            "updateNewChat" -> {
                event.jsonObject["chat"]
                    ?.jsonObject
                    ?.let(::parseChat)
                    ?.let(store::upsertChat)
                notifyChange()
            }
            "updateNewMessage" -> {
                event.jsonObject["message"]
                    ?.jsonObject
                    ?.let(::parseMessage)
                    ?.let(store::upsertMessage)
                notifyChange()
            }
            "updateChatLastMessage" -> {
                val chatId = event["chat_id"]?.jsonPrimitive?.longOrNull
                val message = event["last_message"]?.jsonObject?.let(::parseMessage)
                if (chatId != null && message != null) store.updateChatLastMessage(chatId, message)
                notifyChange()
            }
            "updateDeleteMessages" -> {
                val chatId = event["chat_id"]?.jsonPrimitive?.longOrNull
                val ids = parseMessageIds(event["message_ids"] as? JsonArray)
                if (chatId != null && ids.isNotEmpty()) {
                    store.deleteMessages(chatId, ids)
                    notifyChange()
                }
            }
            "messages" -> {
                val chatId = event["chat_id"]?.jsonPrimitive?.longOrNull
                val messages = (event["messages"] as? JsonArray)?.mapNotNull { it.jsonObject.let(::parseMessage) }
                if (chatId != null && messages != null) {
                    store.setHistory(chatId, messages)
                    notifyChange()
                }
            }
            "error" -> {
                val code = event["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val message = event["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
                // loadChats на пустом списке может вернуть 404 — это не ошибка входа.
                if (code != "404") {
                    errorText = "Ошибка TDLib $code: $message"
                    notifyChange()
                }
            }
            "ok" -> notifyChange()
        }
    }

    private fun onAuthState(event: JsonObject) {
        val state = event["authorization_state"]?.jsonObject ?: return
        when (val type = state["@type"]?.jsonPrimitive?.contentOrNull) {
            "authorizationStateWaitTdlibParameters" -> {
                stage = AuthStage.STARTING
                status = "Инициализация хранилища…"
                sendTdlibParameters()
            }
            "authorizationStateWaitPhoneNumber" -> {
                stage = AuthStage.WAIT_PHONE
                status = "Введите номер телефона"
                errorText = ""
            }
            "authorizationStateWaitCode" -> {
                stage = AuthStage.WAIT_CODE
                status = "Код отправлен в Telegram"
                errorText = ""
            }
            "authorizationStateWaitPassword" -> {
                stage = AuthStage.WAIT_PASSWORD
                status = "Аккаунт защищён паролем (2FA)"
                errorText = ""
            }
            "authorizationStateWaitOtherDeviceConfirmation" -> {
                stage = AuthStage.WAIT_PHONE
                confirmationLink = state["link"]?.jsonPrimitive?.contentOrNull.orEmpty()
                status = "Подтвердите вход по ссылке"
            }
            "authorizationStateReady" -> {
                stage = AuthStage.READY
                status = "Онлайн"
                errorText = ""
                loadChats()
                loadMods()
            }
            "authorizationStateClosed" -> {
                stage = AuthStage.CLOSED
                status = "Соединение закрыто"
            }
            else -> status = "Состояние: $type"
        }
        notifyChange()
    }

    private fun loadMods() {
        try {
            val context = ModContext(client)
            val manager = ModManager(File(config.dataDir, "mods"), context)
            manager.loadAll()
            modManager = manager
        } catch (e: Exception) {
            errorText = "Не удалось загрузить моды: ${e.message}"
        }
    }

    private fun sendTdlibParameters() {
        val dbDir = File(config.dataDir, "db")
        val filesDir = File(config.dataDir, "files")
        dbDir.mkdirs()
        filesDir.mkdirs()
        send(
            buildJsonObject {
                put("@type", "setTdlibParameters")
                put("database_directory", dbDir.absolutePath)
                put("files_directory", filesDir.absolutePath)
                put("database_encryption_key", "")
                put("use_message_database", true)
                put("use_secret_chats", true)
                put("api_id", config.apiId)
                put("api_hash", config.apiHash)
                put("system_language_code", "ru")
                put("device_model", "tgmod desktop")
                put("system_version", "0.2")
                put("application_version", "0.2")
                put("enable_storage_optimizer", true)
            }.toString(),
        )
    }
}
