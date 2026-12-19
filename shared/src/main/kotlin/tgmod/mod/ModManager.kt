package tgmod.mod

import java.io.File
import java.net.URLClassLoader
import java.util.jar.JarInputStream

/**
 * Загружает моды из директории mods/ (jar-файлы) и инициализирует их.
 * Классы модов должны реализовывать интерфейс [Mod].
 */
class ModManager(
    private val modsDir: File,
    private val context: ModContext,
) {
    private val loadedMods = mutableListOf<Mod>()

    fun loadAll() {
        if (!modsDir.exists()) {
            modsDir.mkdirs()
            println("Директория модов создана: ${modsDir.absolutePath}")
            return
        }

        val jars = modsDir.listFiles()?.filter { it.extension == "jar" } ?: emptyList()
        if (jars.isEmpty()) {
            println("Моды не найдены в ${modsDir.absolutePath}")
            return
        }

        for (jar in jars) {
            loadMod(jar)
        }
    }

    private fun loadMod(jar: File) {
        try {
            // Родительский загрузчик = загрузчик приложения, чтобы интерфейс Mod
            // был общим у приложения и мода.
            val classLoader =
                URLClassLoader(
                    arrayOf(jar.toURI().toURL()),
                    ModManager::class.java.classLoader,
                )

            val found = findModClasses(jar, classLoader)
            if (found.isEmpty()) {
                System.err.println("В ${jar.name} не найдено классов, реализующих Mod")
                return
            }

            for (modClass in found) {
                val mod = modClass.getDeclaredConstructor().newInstance() as Mod
                loadedMods.add(mod)
                println("Загружен мод: ${mod.id} (${jar.name})")
                mod.onInit(context)
            }
        } catch (e: Exception) {
            System.err.println("Не удалось загрузить мод ${jar.name}: ${e.message}")
        }
    }

    /** Перебирает .class-файлы внутри jar и отбирает реализации [Mod]. */
    private fun findModClasses(
        jar: File,
        classLoader: URLClassLoader,
    ): List<Class<*>> {
        val result = mutableListOf<Class<*>>()

        JarInputStream(jar.inputStream()).use { jis ->
            var entry = jis.nextJarEntry
            while (entry != null) {
                if (entry.name.endsWith(".class")) {
                    val className = entry.name.removeSuffix(".class").replace('/', '.')
                    try {
                        val clazz = classLoader.loadClass(className)
                        if (Mod::class.java.isAssignableFrom(clazz) && clazz != Mod::class.java) {
                            result.add(clazz)
                        }
                    } catch (_: ClassNotFoundException) {
                        // класс из зависимостей мода — пропускаем
                    } catch (_: NoClassDefFoundError) {
                        // не хватает зависимости — пропускаем
                    }
                }
                entry = jis.nextJarEntry
            }
        }
        return result
    }

    fun unloadAll() {
        for (mod in loadedMods) {
            try {
                mod.onDestroy()
            } catch (_: Exception) {
            }
        }
        loadedMods.clear()
    }
}
