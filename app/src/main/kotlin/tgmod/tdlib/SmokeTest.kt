package tgmod.tdlib

/**
 * Минимальная проверка, что libtdjson.so подхватывается и JSON-интерфейс работает.
 *
 * Запуск (после installDist; все jar-файлы из app/build/install/app/lib/
 * нужно добавить в classpath):
 *   java -cp '<jars>' -Djna.library.path=/path/to/tdlib tgmod.tdlib.SmokeTestKt
 */
fun main() {
    val client = TdClient()
    try {
        println("TDLib version: " + client.execute("""{"@type":"getOption","name":"version"}"""))
        client.send("""{"@type":"getOption","name":"version"}""")
        println("send() выполнен без ошибок")
    } finally {
        client.destroy()
    }
}
