package tgmod.mod

import kotlinx.serialization.json.JsonObject
import tgmod.tdlib.TdClient

/**
 * Контекст, который мод получает при инициализации.
 * Даёт доступ к клиенту TDLib и логирование.
 */
class ModContext(
    val client: TdClient,
    private val onLog: (String) -> Unit = { println(it) },
) {
    /** Отправить запрос в TDLib (fire-and-forget). */
    fun send(requestJson: String) = client.send(requestJson)

    /** Синхронный запрос-ответ. Возвращает JSON-строку ответа или null. */
    fun execute(requestJson: String): String? = client.execute(requestJson)

    /** Подписаться на все события TDLib (JsonObject). */
    fun onEvent(handler: (JsonObject) -> Unit) {
        client.addListener(handler)
    }

    fun log(message: String) = onLog("[mod] $message")
}
