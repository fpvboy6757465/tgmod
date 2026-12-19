package tgmod

import android.content.Context
import java.io.File

/** Конфигурация Android-клиента: api_id/api_hash из SharedPreferences. */
data class Config(
    val apiId: Int,
    val apiHash: String,
    val dataDir: File,
) {
    companion object {
        private const val PREFS = "tgmod"

        fun load(context: Context): Config? {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val apiId = prefs.getInt("api_id", 0)
            val apiHash = prefs.getString("api_hash", "").orEmpty().trim()
            if (apiId <= 0 || apiHash.isEmpty()) return null
            return Config(apiId, apiHash, File(context.filesDir, "tgmod"))
        }

        fun save(
            context: Context,
            apiId: Int,
            apiHash: String,
        ) {
            context
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putInt("api_id", apiId)
                .putString("api_hash", apiHash.trim())
                .apply()
        }
    }
}
