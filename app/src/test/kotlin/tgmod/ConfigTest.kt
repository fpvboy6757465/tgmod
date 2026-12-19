package tgmod

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

class ConfigTest {
    private val oldUserHome = System.getProperty("user.home")
    private val tempDir = Files.createTempDirectory("tgmod-config-test").toFile()

    @AfterEach
    fun cleanup() {
        System.setProperty("user.home", oldUserHome)
        tempDir.deleteRecursively()
    }

    @Test
    fun `load falls back to tgmod properties in home data dir`() {
        System.setProperty("user.home", tempDir.absolutePath)
        val configDir = File(tempDir, ".tgmod").apply { mkdirs() }
        File(configDir, "tgmod.properties").writeText(
            """
            api_id=12345
            api_hash=abcdef
            data_dir=${File(tempDir, "custom-data").absolutePath}
            """.trimIndent(),
        )

        val config = Config.load()

        assertNotNull(config)
        assertEquals(12345, config!!.apiId)
        assertEquals("abcdef", config.apiHash)
        assertEquals(File(tempDir, "custom-data"), config.dataDir)
    }
}
