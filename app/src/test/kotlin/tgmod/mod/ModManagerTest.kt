package tgmod.mod

import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import java.util.jar.Manifest

class ModManagerTest {
    @TempDir
    lateinit var tempDir: File

    private val context = mockk<ModContext>(relaxed = true)

    @Test
    fun `creates missing mods directory and does not fail`() {
        val modsDir = File(tempDir, "nested/mods")
        ModManager(modsDir, context).loadAll()
        assertTrue(modsDir.isDirectory)
    }

    @Test
    fun `corrupt jar is skipped without breaking loading of other mods`() {
        val modsDir = File(tempDir, "mods").apply { mkdirs() }
        File(modsDir, "broken.jar").writeText("not a jar")
        createModJar(File(modsDir, "hello.jar"))

        ModManager(modsDir, context).loadAll()

        verify(exactly = 1) { context.onEvent(any()) }
    }

    @Test
    fun `loads mod from jar and calls onDestroy on unload`() {
        val modsDir = File(tempDir, "mods").apply { mkdirs() }
        createModJar(File(modsDir, "hello.jar"))
        val manager = ModManager(modsDir, context)

        manager.loadAll()
        verify(exactly = 1) { context.onEvent(any()) }
        verify(exactly = 1) { context.log(match { it.contains("HelloMod загружен") }) }

        manager.unloadAll()
        verify(exactly = 1) { context.log("HelloMod выгружен") }

        manager.unloadAll()
        verify(exactly = 1) { context.log("HelloMod выгружен") }
    }

    /** Собирает минимальный jar с классом HelloMod из classpath теста. */
    private fun createModJar(target: File) {
        val classResource = "tgmod/example/HelloMod.class"
        val bytes =
            requireNotNull(javaClass.classLoader.getResourceAsStream(classResource)) {
                "В classpath нет $classResource (нужна зависимость testImplementation(project(\":example-mod\")))"
            }.use { it.readBytes() }

        val manifest =
            Manifest().apply {
                mainAttributes.putValue("Manifest-Version", "1.0")
            }
        JarOutputStream(target.outputStream(), manifest).use { out ->
            out.putNextEntry(JarEntry(classResource))
            out.write(bytes)
            out.closeEntry()
        }
    }
}
