package tgmod.android

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tgmod.Config
import tgmod.gui.AppTheme
import tgmod.gui.AuthStage
import tgmod.gui.BuiltInThemes
import tgmod.gui.ChatItem
import tgmod.gui.DefaultTheme
import tgmod.gui.DeletedItem
import tgmod.gui.MessageItem
import tgmod.gui.TdSession
import tgmod.gui.UiPrefs
import tgmod.gui.UiPrefsStore
import tgmod.gui.themeById
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class MobileScreen { Chats, Deleted, Settings }

private fun formatDate(seconds: Int): String =
    if (seconds <= 0) {
        ""
    } else {
        SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(seconds * 1000L))
    }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current.applicationContext
            var config by remember { mutableStateOf(Config.load(context)) }
            val current = config
            if (current == null) {
                SetupScreen { apiId, apiHash ->
                    Config.save(context, apiId, apiHash)
                    config = Config.load(context)
                }
            } else {
                TgmodApp(current)
            }
        }
    }
}

@Composable
private fun TgmodApp(config: Config) {
    val handler = remember { Handler(Looper.getMainLooper()) }
    var revision by remember { mutableStateOf(0) }
    val session =
        remember(config) {
            TdSession(config) {
                handler.post { revision++ }
            }
        }
    val prefsStore = remember(config) { UiPrefsStore(File(config.dataDir, "ui.properties")) }
    var prefs by remember { mutableStateOf(prefsStore.load()) }

    DisposableEffect(session) {
        session.start()
        onDispose { session.stop() }
    }

    val theme = themeById(prefs.themeId)
    MaterialTheme(colorScheme = colorScheme(theme)) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color(theme.background))
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding(),
        ) {
            if (session.stage != AuthStage.READY) {
                LoginScreen(session, theme)
            } else {
                @Suppress("UNUSED_VARIABLE")
                val tick = revision
                var screen by remember { mutableStateOf(MobileScreen.Chats) }
                var selectedChatId by remember { mutableStateOf<Long?>(null) }

                fun updatePrefs(newPrefs: UiPrefs) {
                    prefs = newPrefs
                    prefsStore.save(newPrefs)
                }

                val chatId = selectedChatId
                if (chatId != null && screen == MobileScreen.Chats) {
                    BackHandler { selectedChatId = null }
                    ChatDetail(
                        session = session,
                        theme = theme,
                        chatId = chatId,
                        showIds = prefs.showIds,
                        onBack = { selectedChatId = null },
                    )
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f)) {
                            when (screen) {
                                MobileScreen.Chats ->
                                    ChatsScreen(
                                        session = session,
                                        theme = theme,
                                        showIds = prefs.showIds,
                                        onSelectChat = { selectedChatId = it },
                                    )
                                MobileScreen.Deleted ->
                                    DeletedScreen(session.store.deleted(), theme, prefs.showIds)
                                MobileScreen.Settings ->
                                    SettingsScreen(
                                        theme = theme,
                                        prefs = prefs,
                                        config = config,
                                        onPrefs = ::updatePrefs,
                                    )
                            }
                        }
                        BottomTabs(
                            theme = theme,
                            screen = screen,
                            chatsCount = session.store.chats().size,
                            deletedCount = session.store.deleted().size,
                            onSelect = { screen = it },
                        )
                    }
                }
            }
        }
    }
}

private fun colorScheme(theme: AppTheme) =
    darkColorScheme(
        primary = Color(theme.accent),
        onPrimary = Color(0xFF16181C),
        background = Color(theme.background),
        surface = Color(theme.surface),
        onSurface = Color(theme.text),
        onBackground = Color(theme.text),
        surfaceVariant = Color(theme.surfaceAlt),
        onSurfaceVariant = Color(theme.muted),
        outline = Color(theme.surfaceAlt),
        error = Color(theme.danger),
    )

@Composable
private fun SetupScreen(onSave: (Int, String) -> Unit) {
    val theme = DefaultTheme
    var apiId by remember { mutableStateOf("") }
    var apiHash by remember { mutableStateOf("") }
    val parsedId = apiId.trim().toIntOrNull()

    MaterialTheme(colorScheme = colorScheme(theme)) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color(theme.background))
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding()
                    .padding(18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(Color(theme.surface), RoundedCornerShape(20.dp))
                        .border(1.dp, Color(theme.surfaceAlt), RoundedCornerShape(20.dp))
                        .padding(22.dp),
            ) {
                Text("tgmod", color = Color(theme.accent), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text("Telegram-клиент на TDLib", color = Color(theme.muted), fontSize = 12.sp)
                Spacer(Modifier.height(18.dp))
                Text("Подключение", color = Color(theme.text), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Получите api_id и api_hash на my.telegram.org → API development tools. " +
                        "Ключи сохранятся на устройстве.",
                    color = Color(theme.muted),
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = apiId,
                    onValueChange = { apiId = it.filter(Char::isDigit) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("api_id") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = TextStyle(color = Color(theme.text), fontSize = 15.sp),
                    colors = fieldColors(theme),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = apiHash,
                    onValueChange = { apiHash = it.trim() },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("api_hash") },
                    textStyle = TextStyle(color = Color(theme.text), fontSize = 15.sp),
                    colors = fieldColors(theme),
                )
                Spacer(Modifier.height(16.dp))
                WhiteButton(
                    text = "Сохранить и войти",
                    enabled = parsedId != null && parsedId > 0 && apiHash.isNotBlank(),
                ) {
                    onSave(parsedId ?: return@WhiteButton, apiHash.trim())
                }
            }
        }
    }
}

@Composable
private fun LoginScreen(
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
    Box(Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(Color(theme.surface), RoundedCornerShape(20.dp))
                    .border(1.dp, Color(theme.surfaceAlt), RoundedCornerShape(20.dp))
                    .padding(22.dp),
        ) {
            Text("tgmod", color = Color(theme.accent), fontSize = 16.sp, fontWeight = FontWeight.Bold)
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
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType =
                                when (stage) {
                                    AuthStage.WAIT_PHONE -> KeyboardType.Phone
                                    AuthStage.WAIT_CODE -> KeyboardType.Number
                                    else -> KeyboardType.Password
                                },
                        ),
                    visualTransformation =
                        if (stage == AuthStage.WAIT_PASSWORD) {
                            PasswordVisualTransformation()
                        } else {
                            VisualTransformation.None
                        },
                    textStyle = TextStyle(color = Color(theme.text), fontSize = 15.sp),
                    colors = fieldColors(theme),
                )
                Spacer(Modifier.height(14.dp))
                WhiteButton("Продолжить", enabled = input.isNotBlank()) {
                    when (stage) {
                        AuthStage.WAIT_PHONE -> session.submitPhone(input)
                        AuthStage.WAIT_CODE -> session.submitCode(input)
                        AuthStage.WAIT_PASSWORD -> session.submitPassword(input)
                        else -> Unit
                    }
                    input = ""
                }
            }
        }
    }
}

@Composable
private fun BottomTabs(
    theme: AppTheme,
    screen: MobileScreen,
    chatsCount: Int,
    deletedCount: Int,
    onSelect: (MobileScreen) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(Color(theme.surface), RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Tab("Чаты", chatsCount.takeIf { it > 0 }?.toString(), screen == MobileScreen.Chats, theme, Modifier.weight(1f)) {
            onSelect(MobileScreen.Chats)
        }
        Tab("Удалённые", deletedCount.takeIf { it > 0 }?.toString(), screen == MobileScreen.Deleted, theme, Modifier.weight(1f)) {
            onSelect(MobileScreen.Deleted)
        }
        Tab("Настройки", null, screen == MobileScreen.Settings, theme, Modifier.weight(1f)) {
            onSelect(MobileScreen.Settings)
        }
    }
}

@Composable
private fun Tab(
    label: String,
    badge: String?,
    active: Boolean,
    theme: AppTheme,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier.clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            label,
            color = if (active) Color(theme.accent) else Color(theme.text),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        if (badge != null) {
            Text(badge, color = Color(theme.muted), fontSize = 11.sp)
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
private fun fieldColors(theme: AppTheme) =
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color(theme.text),
        unfocusedTextColor = Color(theme.text),
        focusedBorderColor = Color(theme.accent),
        unfocusedBorderColor = Color(theme.surfaceAlt),
        focusedLabelColor = Color(theme.accent),
        unfocusedLabelColor = Color(theme.muted),
        cursorColor = Color(theme.accent),
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
    )

@Composable
private fun ChatsScreen(
    session: TdSession,
    theme: AppTheme,
    showIds: Boolean,
    onSelectChat: (Long) -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Чаты", color = Color(theme.text), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(10.dp))
            Text(session.status, color = Color(theme.muted), fontSize = 11.sp)
        }
        Spacer(Modifier.height(10.dp))
        val chats = session.store.chats()
        if (chats.isEmpty()) {
            Text("Чаты ещё не загружены.", color = Color(theme.muted), fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            WhiteButton("Загрузить чаты") { session.loadChats() }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(chats, key = { it.id }) { chat ->
                    ChatRow(chat, theme, showIds) { onSelectChat(chat.id) }
                }
            }
        }
    }
}

@Composable
private fun ChatRow(
    chat: ChatItem,
    theme: AppTheme,
    showIds: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(Color(theme.surface), RoundedCornerShape(14.dp))
                .clickable(onClick = onClick)
                .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                chat.title,
                color = Color(theme.text),
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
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

@Composable
private fun ChatDetail(
    session: TdSession,
    theme: AppTheme,
    chatId: Long,
    showIds: Boolean,
    onBack: () -> Unit,
) {
    val chat = session.store.chat(chatId)
    var draft by remember(chatId) { mutableStateOf("") }
    LaunchedEffect(chatId) { session.openChat(chatId) }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "← Чаты",
                color = Color(theme.accent),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onBack).padding(6.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    chat?.title ?: "Чат $chatId",
                    color = Color(theme.text),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showIds) {
                    Text(
                        "chat_id $chatId" + (chat?.let { ", ${it.kind}" } ?: ""),
                        color = Color(theme.accent),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        val messages = session.store.messages(chatId)
        if (messages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Сообщений пока нет", color = Color(theme.muted), fontSize = 13.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(messages, key = { it.id }) { message ->
                    MessageBubble(message, theme, showIds)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Text("Сообщение") },
                textStyle = TextStyle(color = Color(theme.text), fontSize = 14.sp),
                colors = fieldColors(theme),
            )
            Spacer(Modifier.width(8.dp))
            WhiteButton("Отправить", enabled = draft.isNotBlank()) {
                session.sendMessage(chatId, draft)
                draft = ""
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: MessageItem,
    theme: AppTheme,
    showIds: Boolean,
) {
    val bubbleColor = if (message.outgoing) Color(theme.accentSoft) else Color(theme.surfaceAlt)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.outgoing) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth(0.88f)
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

@Composable
private fun DeletedScreen(
    deleted: List<DeletedItem>,
    theme: AppTheme,
    showIds: Boolean,
) {
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Text("Удалённые сообщения", color = Color(theme.text), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Копии текста сохраняются в памяти, пока tgmod открыт. Сообщения, которых не было в кэше, видны только по ID.",
            color = Color(theme.muted),
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(12.dp))
        if (deleted.isEmpty()) {
            Text("Пока ничего не удалялось.", color = Color(theme.muted), fontSize = 14.sp)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(deleted, key = { "${it.chatId}:${it.messageId}" }) { item ->
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(Color(theme.surface), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                item.chatTitle,
                                color = Color(theme.text),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                modifier = Modifier.weight(1f),
                            )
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
                        if (item.date > 0) {
                            Text(formatDate(item.date), color = Color(theme.muted), fontSize = 10.sp)
                        }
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
    config: Config,
    onPrefs: (UiPrefs) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Swatch(item.background)
                    Swatch(item.surface)
                    Swatch(item.accent)
                    Swatch(item.text)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.name, color = Color(item.text), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(item.id, color = Color(item.muted), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                if (selected) {
                    Text("выбрана", color = Color(item.accent), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(Color(theme.surface), RoundedCornerShape(14.dp))
                            .clickable { onPrefs(prefs.copy(showIds = !prefs.showIds)) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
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
                Text("api_id: ${config.apiId}", color = Color(theme.muted), fontSize = 11.sp)
                Text("Данные: ${config.dataDir.absolutePath}", color = Color(theme.muted), fontSize = 11.sp)
                Text("tgmod 0.1.0 · Android · TDLib", color = Color(theme.muted), fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun Swatch(color: Long) {
    Box(Modifier.width(22.dp).height(22.dp).background(Color(color), RoundedCornerShape(6.dp)))
}
