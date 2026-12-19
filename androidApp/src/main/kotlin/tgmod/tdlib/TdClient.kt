package tgmod.tdlib

import io.github.up9cloud.td.JsonClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android-версия обёртки над td_json_client: тот же API, что у desktop-класса,
 * но без JNA — вызовы идут через JNI из libtdjson.so.
 */
class TdClient {
    private val clientPtr = JsonClient.td_json_client_create()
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
        JsonClient.td_json_client_send(clientPtr, requestJson)
    }

    /** Синхронный запрос-ответ в текущем потоке. */
    fun execute(requestJson: String): String? = JsonClient.td_json_client_execute(clientPtr, requestJson)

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
                    val response = JsonClient.td_json_client_receive(clientPtr, 1.0)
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
        JsonClient.td_json_client_destroy(clientPtr)
    }
}
