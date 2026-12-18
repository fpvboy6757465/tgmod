package tgmod.gui

import java.io.File
import java.util.Properties

/** Цветовая схема интерфейса. Цвета хранятся как ARGB-числа 0xAARRGGBB. */
data class AppTheme(
    val id: String,
    val name: String,
    val background: Long,
    val surface: Long,
    val surfaceAlt: Long,
    val accent: Long,
    val accentSoft: Long,
    val text: Long,
    val muted: Long,
    val danger: Long,
)

val BuiltInThemes: List<AppTheme> =
    listOf(
        AppTheme(
            id = "groove-box",
            name = "Groove Box",
            background = 0xFF16181C,
            surface = 0xFF1E2127,
            surfaceAlt = 0xFF262A31,
            accent = 0xFFFF7A45,
            accentSoft = 0xFF3A2A24,
            text = 0xFFEDEFF3,
            muted = 0xFF8E96A3,
            danger = 0xFFFF6B6B,
        ),
        AppTheme(
            id = "midnight",
            name = "Midnight",
            background = 0xFF0B1020,
            surface = 0xFF141B31,
            surfaceAlt = 0xFF1C2542,
            accent = 0xFF7DE9FF,
            accentSoft = 0xFF16304A,
            text = 0xFFEEF2FF,
            muted = 0xFF9AA4C7,
            danger = 0xFFFF8AAC,
        ),
        AppTheme(
            id = "forest",
            name = "Forest",
            background = 0xFF0E1512,
            surface = 0xFF16211C,
            surfaceAlt = 0xFF1F2E27,
            accent = 0xFF8FD6AB,
            accentSoft = 0xFF1E3529,
            text = 0xFFEAF3EE,
            muted = 0xFF8FA79B,
            danger = 0xFFFF8F8F,
        ),
        AppTheme(
            id = "paper",
            name = "Paper",
            background = 0xFFF3EFE6,
            surface = 0xFFFFFCF5,
            surfaceAlt = 0xFFEAE4D7,
            accent = 0xFFD65A2B,
            accentSoft = 0xFFF7D9C9,
            text = 0xFF1D1B18,
            muted = 0xFF6B655B,
            danger = 0xFFC0392B,
        ),
    )

val DefaultTheme: AppTheme = BuiltInThemes.first()

fun themeById(id: String?): AppTheme = BuiltInThemes.firstOrNull { it.id == id } ?: DefaultTheme

/** Настройки интерфейса, которые переживают перезапуск. */
data class UiPrefs(
    val themeId: String = DefaultTheme.id,
    val showIds: Boolean = true,
)

/** Хранит выбранную тему и переключатель ID в ui.properties. */
class UiPrefsStore(
    private val file: File,
) {
    fun load(): UiPrefs {
        val props = Properties()
        if (file.exists()) {
            file.inputStream().use { props.load(it) }
        }
        val themeId = props.getProperty("theme") ?: DefaultTheme.id
        val showIds = props.getProperty("showIds")?.toBooleanStrictOrNull() ?: true
        return UiPrefs(themeId = themeById(themeId).id, showIds = showIds)
    }

    fun save(prefs: UiPrefs) {
        file.parentFile?.mkdirs()
        val props = Properties()
        props.setProperty("theme", themeById(prefs.themeId).id)
        props.setProperty("showIds", prefs.showIds.toString())
        file.outputStream().use { props.store(it, "tgmod ui prefs") }
    }
}
