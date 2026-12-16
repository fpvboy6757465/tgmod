package tgmod.tdlib

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Обёртка над td_json_client: event-loop в отдельном потоке,
 * диспетчеризация событий слушателям и синхронные запросы.
 */
class TdClient {
    private val lib = TdJsonLibraryHolder.INSTANCE
    private val clientPtr = lib.td_json_client_create()
    private val running = AtomicBoolean(true)
    private val listeners = CopyOnWriteArrayList<(JsonObject) -> Unit>()
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    private var eventLoop: Thread? = null

    /** Отправляет запрос (fire-and-forget). Ответ придёт через слушателей. */
    fun send(requestJson: String) {
        lib.td_json_client_send(clientPtr, requestJson)
    }

    /** Синхронный запрос-ответ в текущем потоке. */
    fun execute(requestJson: String): String? = lib.td_json_client_execute(clientPtr, requestJson)

    /** Добавляет слушателя событий (получает распарсенный JsonObject). */
    fun addListener(listener: (JsonObject) -> Unit) {
        listeners.add(listener)
    }

    /** Запускает event-loop в фоновом потоке. */
    fun startEventLoop() {
        if (eventLoop != null) return
        eventLoop =
            Thread({
                while (running.get()) {
                    val response = lib.td_json_client_receive(clientPtr, 1.0)
                    if (response != null) {
                        dispatch(response)
                    }
                }
            }, "tdlib-event-loop").apply {
                isDaemon = true
                start()
            }
    }

    private fun dispatch(raw: String) {
        val obj =
            try {
                json.parseToJsonElement(raw) as JsonObject
            } catch (e: Exception) {
                System.err.println("Ошибка разбора ответа TDLib: ${e.message}")
                return
            }

        // Ошибка в одном моде не должна ломать остальные слушатели и event-loop.
        for (listener in listeners) {
            try {
                listener(obj)
            } catch (e: Exception) {
                System.err.println("Ошибка в обработчике события TDLib: ${e.message}")
            }
        }
    }

    fun destroy() {
        running.set(false)
        eventLoop?.join(2000)
        lib.td_json_client_destroy(clientPtr)
    }
}
