package tgmod.gui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import tgmod.Config
import tgmod.consoleMain
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Screen { Chats, Deleted, Settings }

private fun formatDate(seconds: Int): String =
    if (seconds <= 0) {
        ""
    } else {
        SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(seconds * 1000L))
    }

fun main(args: Array<String>) {
    if ("--console" in args) {
        consoleMain()
        return
    }
    if (System.getProperty("jna.library.path").isNullOrEmpty()) {
        System.getenv("TDJSON_DIR")?.takeIf { it.isNotBlank() }?.let {
            System.setProperty("jna.library.path", it)
        }
    }
    val config = Config.load()
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "tgmod: Telegram mod",
            state = rememberWindowState(width = 1240.dp, height = 820.dp),
        ) {
            if (config == null) {
                SetupRequired()
            } else {
                TgmodApp(config)
            }
        }
    }
}

@Composable
private fun SetupRequired() {
    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF16181C)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(40.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("tgmod", color = Color(0xFFFF7A45), fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            Text("Не заданы api_id и api_hash.", color = Color(0xFFEDEFF3), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Text(
                "Получите их на https://my.telegram.org (API development tools) и укажите " +
                    "в переменных окружения TG_API_ID и TG_API_HASH или в файле tgmod.properties " +
                    "рядом с запуском. Для старого консольного интерфейса запустите с флагом --console.",
                color = Color(0xFF8E96A3),
                fontSize = 14.sp,
            )
        }
    }
}

@Composable
private fun TgmodApp(config: Config) {
    val prefsStore = remember { UiPrefsStore(File(config.dataDir, "ui.properties")) }
    var prefs by remember { mutableStateOf(prefsStore.load()) }
    var revision by remember { mutableStateOf(0) }
    val session = remember { TdSession(config) { revision++ } }
    DisposableEffect(Unit) {
        session.start()
        onDispose { session.stop() }
    }

    @Suppress("UNUSED_VARIABLE")
    val tick = revision
    val theme = themeById(prefs.themeId)
    val scheme =
        darkColorScheme(
            primary = Color(theme.accent),
            background = Color(theme.background),
            surface = Color(theme.surface),
            onSurface = Color(theme.text),
            onBackground = Color(theme.text),
            onPrimary = Color(0xFF16181C),
        )
    MaterialTheme(colorScheme = scheme) {
        var screen by remember { mutableStateOf(Screen.Chats) }
        var selectedChatId by remember { mutableStateOf<Long?>(null) }

        fun updatePrefs(newPrefs: UiPrefs) {
            prefs = newPrefs
            prefsStore.save(newPrefs)
        }

        Row(Modifier.fillMaxSize().background(Color(theme.background))) {
            Sidebar(
                theme = theme,
                screen = screen,
                chatsCount = session.store.chats().size,
                deletedCount = session.store.deleted().size,
                status = session.status,
                onSelect = { screen = it },
            )
            Box(Modifier.fillMaxSize().padding(18.dp)) {
                if (session.stage != AuthStage.READY) {
                    LoginPanel(session = session, theme = theme)
                } else {
                    when (screen) {
                        Screen.Chats ->
                            ChatScreen(
                                session = session,
                                theme = theme,
                                showIds = prefs.showIds,
                                selectedChatId = selectedChatId,
                                onSelectChat = { selectedChatId = it },
                            )
                        Screen.Deleted -> DeletedScreen(session.store.deleted(), theme, prefs.showIds)
                        Screen.Settings ->
                            SettingsScreen(
                                theme = theme,
                                prefs = prefs,
                                dataDir = config.dataDir,
                                onPrefs = ::updatePrefs,
                            )
                    }
                }
            }
        }
    }
}

@Composable
private fun Sidebar(
    theme: AppTheme,
    screen: Screen,
    chatsCount: Int,
    deletedCount: Int,
    status: String,
    onSelect: (Screen) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .width(230.dp)
                .fillMaxHeight()
                .background(Color(theme.surface))
                .padding(20.dp),
    ) {
        Text("tgmod", color = Color(theme.accent), fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Telegram mod", color = Color(theme.muted), fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .background(Color(theme.surfaceAlt), RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(status, color = Color(theme.text), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(24.dp))
        NavItem("Чаты", chatsCount.takeIf { it > 0 }?.toString(), screen == Screen.Chats, theme) { onSelect(Screen.Chats) }
        NavItem("Удалённые", deletedCount.takeIf { it > 0 }?.toString(), screen == Screen.Deleted, theme) {
            onSelect(Screen.Deleted)
        }
        NavItem("Настройки", null, screen == Screen.Settings, theme) { onSelect(Screen.Settings) }
        Spacer(Modifier.weight(1f))
        Text("Groove Box UI, TDLib", color = Color(theme.muted), fontSize = 11.sp)
    }
}

@Composable
private fun NavItem(
    label: String,
    badge: String?,
    active: Boolean,
    theme: AppTheme,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .background(if (active) Color(theme.accentSoft) else Color.Transparent, RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = if (active) Color(theme.accent) else Color(theme.text), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        if (badge != null) {
            Spacer(Modifier.weight(1f))
            Text(badge, color = Color(theme.muted), fontSize = 12.sp)
        }
    }
}

@Composable
private fun WhiteButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = Color.White,
                contentColor = Color(0xFF16181C),
                disabledContainerColor = Color(0xFF3A3F47),
                disabledContentColor = Color(0xFF8E96A3),
            ),
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun LoginPanel(
    session: TdSession,
    theme: AppTheme,
) {
    var input by remember(session.stage) { mutableStateOf("") }
    val stage = session.stage
    val title =
        when (stage) {
            AuthStage.WAIT_PHONE -> "Вход в Telegram"
            AuthStage.WAIT_CODE -> "Код из Telegram"
            AuthStage.WAIT_PASSWORD -> "Пароль 2FA"
            AuthStage.CLOSED -> "Соединение закрыто"
            AuthStage.ERROR -> "Ошибка"
            else -> "Подключение…"
        }
    val hint =
        when (stage) {
            AuthStage.WAIT_PHONE -> "+7 900 000-00-00"
            AuthStage.WAIT_CODE -> "12345"
            AuthStage.WAIT_PASSWORD -> "пароль"
            else -> ""
        }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier =
                Modifier
                    .width(420.dp)
                    .background(Color(theme.surface), RoundedCornerShape(20.dp))
                    .border(1.dp, Color(theme.surfaceAlt), RoundedCornerShape(20.dp))
                    .padding(28.dp),
        ) {
            Text("tgmod", color = Color(theme.accent), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(title, color = Color(theme.text), fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(session.status, color = Color(theme.muted), fontSize = 13.sp)
            if (session.confirmationLink.isNotBlank() && stage == AuthStage.WAIT_PHONE) {
                Spacer(Modifier.height(8.dp))
                Text(session.confirmationLink, color = Color(theme.accent), fontSize = 12.sp)
            }
            if (session.errorText.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(session.errorText, color = Color(theme.danger), fontSize = 13.sp)
            }
            if (stage == AuthStage.WAIT_PHONE || stage == AuthStage.WAIT_CODE || stage == AuthStage.WAIT_PASSWORD) {
                Spacer(Modifier.height(18.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(hint) },
                    textStyle = TextStyle(color = Color(theme.text), fontSize = 15.sp),
                )
                Spacer(Modifier.height(14.dp))
                WhiteButton("Продолжить", enabled = input.isNotBlank()) {
                    when (stage) {
                        AuthStage.WAIT_PHONE -> session.submitPhone(input)
                        AuthStage.WAIT_CODE -> session.submitCode(input)
                        AuthStage.WAIT_PASSWORD -> session.submitPassword(input)
                    }
                    input = ""
                }
            }
        }
    }
}

@Composable
private fun ChatScreen(
    session: TdSession,
    theme: AppTheme,
    showIds: Boolean,
    selectedChatId: Long?,
    onSelectChat: (Long) -> Unit,
) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(
            modifier =
                Modifier
                    .width(320.dp)
                    .fillMaxHeight()
                    .background(Color(theme.surface), RoundedCornerShape(18.dp))
                    .padding(12.dp),
        ) {
            Text("Чаты", color = Color(theme.text), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            val chats = session.store.chats()
            if (chats.isEmpty()) {
                Text("Чаты ещё не загружены.", color = Color(theme.muted), fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                WhiteButton("Загрузить чаты") { session.loadChats() }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(chats, key = { it.id }) { chat ->
                        val selected = chat.id == selectedChatId
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (selected) Color(theme.surfaceAlt) else Color.Transparent,
                                        RoundedCornerShape(12.dp),
                                    ).clickable { onSelectChat(chat.id) }
                                    .padding(10.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    chat.title,
                                    color = Color(theme.text),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(formatDate(chat.lastDate), color = Color(theme.muted), fontSize = 10.sp)
                            }
                            if (showIds) {
                                Text(
                                    "id ${chat.id}, ${chat.kind}",
                                    color = Color(theme.accent),
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            } else {
                                Text(chat.kind, color = Color(theme.muted), fontSize = 10.sp)
                            }
                            if (chat.lastText.isNotBlank()) {
                                Text(
                                    chat.lastText,
                                    color = Color(theme.muted),
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(Color(theme.surface), RoundedCornerShape(18.dp))
                    .padding(14.dp),
        ) {
            if (selectedChatId == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Выберите чат слева", color = Color(theme.muted), fontSize = 15.sp)
                }
            } else {
                val chat = session.store.chat(selectedChatId)
                Text(chat?.title ?: "Чат $selectedChatId", color = Color(theme.text), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (showIds) {
                    Text(
                        "chat_id $selectedChatId" + (chat?.let { ", ${it.kind}" } ?: ""),
                        color = Color(theme.accent),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Spacer(Modifier.height(8.dp))
                LaunchedEffect(selectedChatId) { session.openChat(selectedChatId) }
                val messages = session.store.messages(selectedChatId)
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(messages, key = { it.id }) { message ->
                        val bubbleColor = if (message.outgoing) Color(theme.accentSoft) else Color(theme.surfaceAlt)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = if (message.outgoing) Alignment.End else Alignment.Start,
                        ) {
                            Column(
                                modifier =
                                    Modifier
                                        .width(520.dp)
                                        .background(bubbleColor, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(message.text, color = Color(theme.text), fontSize = 14.sp)
                                Spacer(Modifier.height(3.dp))
                                val meta =
                                    if (showIds) {
                                        "msg ${message.id}, sender ${message.senderId ?: "нет"}, ${formatDate(message.date)}"
                                    } else {
                                        formatDate(message.date)
                                    }
                                Text(
                                    meta,
                                    color = if (showIds) Color(theme.accent) else Color(theme.muted),
                                    fontSize = 10.sp,
                                    fontFamily = if (showIds) FontFamily.Monospace else FontFamily.Default,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                var draft by remember(selectedChatId) { mutableStateOf("") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("Сообщение") },
                        textStyle = TextStyle(color = Color(theme.text), fontSize = 14.sp),
                    )
                    Spacer(Modifier.width(10.dp))
                    WhiteButton("Отправить", enabled = draft.isNotBlank()) {
                        session.sendMessage(selectedChatId, draft)
                        draft = ""
                    }
                }
            }
        }
    }
}

@Composable
private fun DeletedScreen(
    deleted: List<DeletedItem>,
    theme: AppTheme,
    showIds: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Color(theme.surface), RoundedCornerShape(18.dp)).padding(20.dp),
    ) {
        Text("Удалённые сообщения", color = Color(theme.text), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            "Копии текста сохраняются в памяти, пока tgmod открыт. Сообщения, которых не было в кэше, видны только по ID.",
            color = Color(theme.muted),
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(14.dp))
        if (deleted.isEmpty()) {
            Text("Пока ничего не удалялось.", color = Color(theme.muted), fontSize = 14.sp)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(deleted, key = { "${it.chatId}:${it.messageId}" }) { item ->
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(Color(theme.surfaceAlt), RoundedCornerShape(12.dp))
                                .padding(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(item.chatTitle, color = Color(theme.text), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Spacer(Modifier.weight(1f))
                            Text("удалено", color = Color(theme.danger), fontSize = 11.sp)
                        }
                        if (showIds) {
                            Text(
                                "chat ${item.chatId}, msg ${item.messageId}, sender ${item.senderId ?: "нет"}",
                                color = Color(theme.accent),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (item.cached) item.text else "[текст не был загружен, пока сообщение существовало]",
                            color = if (item.cached) Color(theme.text) else Color(theme.muted),
                            fontSize = 13.sp,
                        )
                        if (item.date > 0) Text(formatDate(item.date), color = Color(theme.muted), fontSize = 10.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    theme: AppTheme,
    prefs: UiPrefs,
    dataDir: File,
    onPrefs: (UiPrefs) -> Unit,
) {
    LazyColumn(
        modifier =
            Modifier
                .fillMaxSize()
                .background(
                    Color(theme.surface),
                    RoundedCornerShape(18.dp),
                ).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Настройки", color = Color(theme.text), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Готовые темы", color = Color(theme.muted), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        items(BuiltInThemes, key = { it.id }) { item ->
            val selected = item.id == theme.id
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(if (selected) Color(item.accentSoft) else Color(item.background), RoundedCornerShape(14.dp))
                        .border(
                            if (selected) 1.5.dp else 1.dp,
                            if (selected) Color(item.accent) else Color(item.surfaceAlt),
                            RoundedCornerShape(14.dp),
                        ).clickable { onPrefs(prefs.copy(themeId = item.id)) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Swatch(item.background)
                    Swatch(item.surface)
                    Swatch(item.accent)
                    Swatch(item.text)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.name, color = Color(item.text), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(item.id, color = Color(item.muted), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                if (selected) Text("выбрана", color = Color(item.accent), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(Color(theme.surfaceAlt), RoundedCornerShape(14.dp))
                            .clickable { onPrefs(prefs.copy(showIds = !prefs.showIds)) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = prefs.showIds,
                        onCheckedChange = { onPrefs(prefs.copy(showIds = it)) },
                        colors = CheckboxDefaults.colors(checkedColor = Color(theme.accent)),
                    )
                    Column {
                        Text("Показывать ID", color = Color(theme.text), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("chat_id, user_id, message_id в чатах и удалённых", color = Color(theme.muted), fontSize = 11.sp)
                    }
                }
                Text("Данные: ${dataDir.absolutePath}", color = Color(theme.muted), fontSize = 11.sp)
                Text("Моды: ${File(dataDir, "mods").absolutePath} (*.jar)", color = Color(theme.muted), fontSize = 11.sp)
                Text("Консольный режим: tgmod --console", color = Color(theme.muted), fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun Swatch(color: Long) {
    Box(Modifier.width(22.dp).height(22.dp).background(Color(color), RoundedCornerShape(6.dp)))
}
