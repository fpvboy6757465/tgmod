package tgmod

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import tgmod.mod.ModContext
import tgmod.mod.ModManager
import tgmod.tdlib.TdClient
import java.io.File
import java.util.Properties
import java.util.concurrent.LinkedBlockingQueue
import kotlin.system.exitProcess

/**
 * Точка входа клиента: конфиг, логин через TDLib, загрузка модов.
 */
fun consoleMain() {
    // Позволяет указывать каталог с libtdjson.so через TDJSON_DIR
    // и для установленного дистрибутива, а не только через gradle :app:run.
    if (System.getProperty("jna.library.path").isNullOrEmpty()) {
        System.getenv("TDJSON_DIR")?.takeIf { it.isNotBlank() }?.let {
            System.setProperty("jna.library.path", it)
        }
    }

    val config = Config.load()
    if (config == null) {
        println(
            """
            Не заданы api_id/api_hash.
            Получите их на https://my.telegram.org (API development tools) и укажите:
              - переменными окружения TG_API_ID и TG_API_HASH, либо
              - в файле tgmod.properties рядом с запуском:
                    api_id=123456
                    api_hash=0123456789abcdef0123456789abcdef
            """.trimIndent(),
        )
        exitProcess(1)
    }

    println("tgmod — клиент Telegram с поддержкой модов")
    val client =
        try {
            TdClient()
        } catch (e: UnsatisfiedLinkError) {
            println(
                "Не удалось загрузить libtdjson.so.\n" +
                    "Укажите путь к библиотеке: -Djna.library.path=/path/to/tdlib\n" +
                    "При запуске через gradle: TDJSON_DIR=/path/to/tdlib gradle :app:run",
            )
            exitProcess(1)
        }
    val console = ConsoleInput()
    val login = LoginFlow(client, console, config)
    client.addListener(login::onEvent)
    // 1 — только ошибки: TDLib по умолчанию сыпет отладочные сообщения в stderr.
    client.send("""{"@type":"setLogVerbosityLevel","new_verbosity_level":1}""")
    client.startEventLoop()

    // Моды грузим после успешной авторизации (см. LoginFlow.onReady).
    val modContext = ModContext(client)
    val modManager = ModManager(File(config.dataDir, "mods"), modContext)
    login.onReady = { modManager.loadAll() }

    Runtime.getRuntime().addShutdownHook(
        Thread {
            modManager.unloadAll()
            client.destroy()
        },
    )

    // Ждём завершения авторизации/выхода.
    login.awaitClosed()
}

/** Конфигурация клиента. */
data class Config(
    val apiId: Int,
    val apiHash: String,
    val dataDir: File,
) {
    companion object {
        fun load(): Config? {
            val propsFile = File("tgmod.properties")
            val props =
                Properties().apply {
                    if (propsFile.exists()) propsFile.inputStream().use { load(it) }
                }

            val apiId =
                System.getenv("TG_API_ID")?.toIntOrNull()
                    ?: props.getProperty("api_id")?.toIntOrNull()
                    ?: return null
            val apiHash =
                System.getenv("TG_API_HASH")
                    ?: props.getProperty("api_hash")
                    ?: return null

            val dataDir =
                props.getProperty("data_dir")?.let { File(it) }
                    ?: File(System.getProperty("user.home"), ".tgmod")

            return Config(apiId, apiHash, dataDir)
        }
    }
}

/** Читает строки из stdin в фоновом потоке, чтобы не блокировать event-loop. */
class ConsoleInput {
    private val lines = LinkedBlockingQueue<String>()

    init {
        Thread({
            while (true) {
                val line = readlnOrNull() ?: break
                lines.put(line)
            }
        }, "console-input").apply { isDaemon = true }.start()
    }

    /** Печатает приглашение и ждёт введённую строку. */
    fun ask(prompt: String): String {
        print(prompt)
        System.out.flush()
        return lines.take().trim()
    }
}

/**
 * Обрабатывает updateAuthorizationState и проводит пользователя по шагам логина.
 */
class LoginFlow(
    private val client: TdClient,
    private val console: ConsoleInput,
    private val config: Config,
) {
    /** Вызывается, когда авторизация завершена (сюда вешаем загрузку модов). */
    var onReady: () -> Unit = {}

    private val closed = java.util.concurrent.CountDownLatch(1)
    private val prompting =
        java.util.concurrent.atomic
            .AtomicBoolean(false)

    fun awaitClosed() = closed.await()

    /** Спрашивает данные в отдельном потоке, чтобы не блокировать event-loop. */
    private fun prompt(action: () -> Unit) {
        if (!prompting.compareAndSet(false, true)) return
        Thread({
            try {
                action()
            } finally {
                prompting.set(false)
            }
        }, "login-prompt").apply { isDaemon = true }.start()
    }

    fun onEvent(event: JsonObject) {
        val type = event["@type"]?.jsonPrimitive?.content ?: return
        if (type != "updateAuthorizationState") return

        val state = event["authorization_state"]?.jsonObject ?: return
        when (val stateType = state["@type"]?.jsonPrimitive?.content) {
            "authorizationStateWaitTdlibParameters" -> sendTdlibParameters()
            "authorizationStateWaitPhoneNumber" ->
                prompt {
                    val phone = console.ask("Введите номер телефона (+7...): ")
                    client.send(
                        """{"@type":"setAuthenticationPhoneNumber","phone_number":"$phone","settings":{"@type":"phoneNumberAuthenticationSettings"}}""",
                    )
                }
            "authorizationStateWaitCode" ->
                prompt {
                    val code = console.ask("Введите код из Telegram: ")
                    client.send("""{"@type":"checkAuthenticationCode","code":"$code"}""")
                }
            "authorizationStateWaitPassword" ->
                prompt {
                    println("Аккаунт защищён паролем (2FA).")
                    val password = console.ask("Введите пароль: ")
                    client.send("""{"@type":"checkAuthenticationPassword","password":"$password"}""")
                }
            "authorizationStateWaitOtherDeviceConfirmation" -> {
                val link = state["link"]?.jsonPrimitive?.content ?: ""
                println("Подтвердите вход по ссылке: $link")
            }
            "authorizationStateReady" -> {
                println("Авторизация успешна.")
                onReady()
            }
            "authorizationStateLoggingOut" -> println("Выход из аккаунта...")
            "authorizationStateClosed" -> {
                println("Соединение закрыто.")
                closed.countDown()
            }
            else -> println("Состояние авторизации: $stateType")
        }
    }

    private fun sendTdlibParameters() {
        val dbDir = File(config.dataDir, "db")
        val filesDir = File(config.dataDir, "files")
        dbDir.mkdirs()
        filesDir.mkdirs()
        client.send(
            """
            {"@type":"setTdlibParameters",
             "database_directory":"${dbDir.absolutePath}",
             "files_directory":"${filesDir.absolutePath}",
             "database_encryption_key":"",
             "use_message_database":true,
             "use_secret_chats":true,
             "api_id":${config.apiId},
             "api_hash":"${config.apiHash}",
             "system_language_code":"en",
             "device_model":"tgmod",
             "system_version":"0.1",
             "application_version":"0.1",
             "enable_storage_optimizer":true}
            """.trimIndent(),
        )
    }
}
