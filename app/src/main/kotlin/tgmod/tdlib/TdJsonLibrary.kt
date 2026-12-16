@file:Suppress("ktlint:standard:function-naming")

package tgmod.tdlib

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer

/**
 * JNA-биндинг к C API TDLib (td_json_client.h).
 * Все функции работают с JSON-строками, что избавляет от необходимости
 * писать ~2000 typed-биндингов TdApi вручную.
 */
interface TdJsonLibrary : Library {
    /** Создаёт экземпляр клиента. Возвращает указатель на него. */
    fun td_json_client_create(): Pointer

    /** Освобождает ресурсы клиента. */
    fun td_json_client_destroy(client: Pointer)

    /** Отправляет запрос. Возвращает указатель на ответ или NULL (fire-and-forget). */
    fun td_json_client_send(
        client: Pointer,
        request: String,
    ): Pointer?

    /** Получает следующий ответ/событие с таймаутом в секундах. Блокирует вызывающий поток. */
    fun td_json_client_receive(
        client: Pointer,
        timeout: Double,
    ): String?

    /** Синхронный запрос-ответ в том же потоке. Возвращает JSON-строку ответа или NULL. */
    fun td_json_client_execute(
        client: Pointer,
        request: String,
    ): String?
}

object TdJsonLibraryHolder {
    val INSTANCE: TdJsonLibrary = Native.load("tdjson", TdJsonLibrary::class.java) as TdJsonLibrary
}
