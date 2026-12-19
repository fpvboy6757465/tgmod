# tgmod

![CI](https://github.com/fpvboy6757465/tgmod/actions/workflows/ci.yml/badge.svg)
![Kotlin](https://img.shields.io/badge/Kotlin-2.5-7F52FF?logo=kotlin&logoColor=white)
![JVM](https://img.shields.io/badge/JVM-21-orange?logo=openjdk&logoColor=white)
![Android](https://img.shields.io/badge/Android-APK-3DDC84?logo=android&logoColor=white)
![TDLib](https://img.shields.io/badge/TDLib-1.8.72-2CA5E0?logo=telegram&logoColor=white)
![JUnit 5](https://img.shields.io/badge/JUnit-5.14-25A162?logo=junit5&logoColor=white)
![License](https://img.shields.io/badge/license-MIT-green)

Небольшой клиент Telegram на Kotlin поверх TDLib: десктопный GUI на Compose
Desktop, Android-приложение на Compose и консольный режим в том же процессе.
Мне хотелось потрогать официальную библиотеку TDLib за пределами пугающих
примеров на C++ и заодно сделать десктопный клиент, который расширяется без
пересборки: закинул jar в `~/.tgmod/mods` — получил новый сценарий. Не бот, не
Mini App и не обёртка над веб-версией.

![Демо-сессия tgmod](docs/screenshots/demo.png)

## Зачем я это делал

- **Любопытно было, как устроен TDLib изнутри.** Шифрование, MTProto и обновления
  схемы уже внутри библиотеки; мне оставалось разобраться с её JSON-API и
  event-loop. Кода в итоге совсем немного.
- **Хотелось проверить идею «ядро + плагины».** Авторизация и транспорт живут в
  ядре, а предметная логика — в отдельных jar. Добавить автоответчик или архив
  можно без релиза всего клиента.
- **Учебный пет-проект, который не жалко показать.** Поэтому здесь есть
  `ktlint`, unit-тесты на MockK и GitHub Actions, а моды специально сделаны
  максимально простыми.

## Что умеет

- GUI на Compose Desktop: вход по номеру/коду/2FA, список чатов, история и отправка
  сообщений;
- Android-приложение в том же стиле Groove Box: вход, чаты, сообщения, удалённые и
  настройки тем; общая логика сессии и хранилищ вынесена в `shared/`;
- четыре готовые темы (Groove Box, Midnight, Forest, Paper) и переключатель ID
  (chat_id, user_id, message_id) в чатах, сообщениях и удалённых;
- экран «Удалённые»: копии текста сообщений, которые были загружены в сессию, до
  `updateDeleteMessages`;
- консольный режим `--console` с тем же логином и модами;
- event-loop TDLib в отдельном потоке: UI и ввод не блокируют обработку событий;
- синхронные запросы (`execute`) и асинхронные (`send`) через JSON API TDLib;
- загрузка модов из `~/.tgmod/mods/*.jar` (или `data_dir/mods`) после авторизации;
- небольшой публичный API мода: `Mod`, `ModContext`, события TDLib;
- пример мода `example-mod`: отвечает `pong` на сообщение `/ping`;
- конфигурация через `tgmod.properties` или переменные окружения;
- unit-тесты на JUnit 5 + MockK и линтер ktlint в CI.

## Как это устроено

```mermaid
flowchart LR
    subgraph CLI["app · Kotlin/JVM 21"]
        Main["Main.kt<br/>конфиг · login flow"]
        Client["TdClient<br/>event-loop · listeners"]
        Mods["ModManager<br/>URLClassLoader"]
    end
    JNA["TdJsonLibrary<br/>JNA"]
    TDLib["libtdjson.so<br/>TDLib 1.8.72"]
    TG["Telegram API"]
    Jar["mods/*.jar"] --> Mods
    Main --> Client
    Mods --> Client
    Client --> JNA --> TDLib --> TG
    TG --> TDLib --> JNA --> Client --> Mods
```

- **`tdlib/`** — JNA-биндинг `td_json_client_*` и `TdClient`: event-loop, парсинг JSON,
  диспетчеризация слушателей с изоляцией исключений.
- **`mod/`** — контракт `Mod`, `ModContext` (доступ к `send`/`execute`/`onEvent`/`log`)
  и `ModManager`: сканирует jar, находит реализации `Mod` и инициализирует их.
- **`Main.kt`** — консольный режим: загрузка конфига, машина состояний авторизации,
  запуск модов и ожидание завершения.
- **`gui/`** — Compose Desktop UI (`GuiMain.kt`), темы и настройки (`Theme.kt`),
  состояние чатов/сообщений/удалённых (`ChatStore.kt`) и связка с TDLib
  (`TdSession.kt`).
- **`shared/`** — общий Kotlin-код десктопа и Android: `Mod`, `ModContext`,
  `ModManager`, темы и настройки, состояние чатов/сообщений/удалённых (`ChatStore.kt`)
  и связка с TDLib (`TdSession.kt`).
- **`androidApp/`** — Android-модуль: `MainActivity.kt` на Compose Material 3,
  конфиг в `SharedPreferences`, `TdClient` через JNI-обёртку `JsonClient` над
  `libtdjson.so` (без JNA) и экраны чатов/удалённых/настроек.
- **`example-mod/`** — отдельный Gradle-модуль, который собирается в свой jar и
  зависит от приложения только через `compileOnly(project(":app"))`.

Моды загружаются `URLClassLoader` с загрузчиком приложения в качестве родителя,
поэтому интерфейс `Mod` у клиента и мода — один и тот же класс. Моды считаются
доверенными: они исполняются в процессе приложения без песочницы.

## Стек

| Слой | Технологии |
|---|---|
| Язык и сборка | Kotlin 2.5, Gradle 9.7 (wrapper), JDK 21 |
| Telegram | TDLib 1.8.72 на десктопе (JSON API), 1.8.65 на Android (JNI) |
| GUI | Compose Desktop 1.12 + JNA 5.19; Android Compose Material 3 1.4 |
| JSON | kotlinx.serialization 1.13 |
| Тесты | JUnit 5.14, MockK 1.14 |
| Качество кода | ktlint 15 (Gradle plugin) |
| CI | GitHub Actions |

## Запуск

Нужны JDK 21+, `libtdjson.so` (см. ниже) и `api_id`/`api_hash` с
<https://my.telegram.org> → API development tools.

```bash
# 1. конфигурация
cp tgmod.properties.example tgmod.properties
# впишите api_id и api_hash

# 2. запуск GUI одной командой (из корня репозитория)
TDJSON_DIR=$(pwd)/native ./gradlew :app:run

# консольный режим вместо GUI
TDJSON_DIR=$(pwd)/native ./gradlew :app:run --args="--console"
```

Локальный дистрибутив без системы пакетов:

```bash
./gradlew :app:createDistributable
TDJSON_DIR=$(pwd)/native app/build/compose/binaries/main/app/tgmod/bin/tgmod
```

`TDJSON_DIR` — каталог с `libtdjson.so`; приложение само выставляет
`-Djna.library.path`. В установленном пакете библиотека уже лежит внутри,
а конфиг дополнительно ищется в `~/.tgmod/tgmod.properties`
(`%USERPROFILE%\.tgmod\tgmod.properties` на Windows).

В GUI: номер телефона → код из Telegram → пароль 2FA (если включён). Выбранная
тема и показ ID сохраняются в `~/.tgmod/ui.properties`. База и файлы TDLib хранятся
в `~/.tgmod` (переопределяется `data_dir`).

### Пакеты .deb, .exe и .apk

Готовые пакеты собираются в GitHub Actions (`.github/workflows/release.yml`) по
тегу `v*` и прикладываются к GitHub Release; вручную тот же workflow запускается
через `workflow_dispatch` и оставляет файлы в артефактах прогона.

**Debian/Ubuntu (.deb):**

```bash
./gradlew :app:packageDeb
sudo apt install ./app/build/compose/binaries/main/deb/tgmod_0.1.0_amd64.deb
```

После установки: `tgmod` в меню приложений или `/opt/tgmod/bin/tgmod`,
консольный режим — `/opt/tgmod/bin/tgmod --console`. Нужны glibc 2.38+ и
`libssl3` (Debian 13 / Ubuntu 24.04 и новее). В deb уже входят TDLib и JRE.

**Windows (.exe):**

Собрать на Windows (нужен WiX Toolset 3.x):

```powershell
./gradlew :app:packageExe
```

Инсталлятор появится в `app\build\compose\binaries\main\exe\tgmod-0.1.0.exe`
(установка per-user, ярлык в меню «Пуск»). В CI Windows-сборка складывает
`tdjson.dll` и его MinGW-зависимости в ресурсы пакета.

**Android (.apk):**

APK собирается из модуля `androidApp` (debug-подпись, `minSdk 24`, `targetSdk 37`,
ABI `arm64-v8a` и `x86_64`). Нужны JDK 21, Android SDK с `platforms;android-37.0`
и `build-tools;36.0.0` и `libtdjson.so` для Android из
[up9cloud/android-libtdjson](https://github.com/up9cloud/android-libtdjson/releases/tag/v1.8.65)
(в репозиторий не коммитится):

```bash
curl -fsSL -o /tmp/jniLibs.tar.gz \
  https://github.com/up9cloud/android-libtdjson/releases/download/v1.8.65/jniLibs.tar.gz
tar -xzf /tmp/jniLibs.tar.gz -C /tmp
mkdir -p native/android
cp -r /tmp/jniLibs/arm64-v8a /tmp/jniLibs/x86_64 native/android/

./gradlew :androidApp:assembleDebug
adb install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

`local.properties` с `sdk.dir=/path/to/android-sdk` или переменная `ANDROID_HOME`.
При первом запуске приложение попросит `api_id` и `api_hash` и сохранит их в
`SharedPreferences`; данные TDLib и настройки тем лежат во внутреннем каталоге
приложения. Проверка без устройства: `apksigner verify` и `aapt2 dump badging`.

### Сборка libtdjson.so

Готовую библиотеку в репозиторий не коммичу — она весит 48 МБ. Официальная
инструкция: <https://tdlib.github.io/td/build.html>. Для Android используется
готовая сборка `jniLibs.tar.gz` из `up9cloud/android-libtdjson` (см. раздел APK).

```bash
git clone --depth 1 https://github.com/tdlib/td.git tdlib-src
cmake -S tdlib-src -B tdlib-build -DCMAKE_BUILD_TYPE=Release
cmake --build tdlib-build --target tdjson -j"$(nproc)"
mkdir -p native && cp tdlib-build/libtdjson.so native/
```

В CI нативные тесты не нужны: unit-тесты не загружают `libtdjson.so`.

## Тесты и качество

```bash
./gradlew test          # JUnit 5 + MockK
./gradlew ktlintCheck   # линтер
./gradlew check         # всё вместе
```

Что покрыто:

- `HelloModTest` — мод отвечает `pong` в тот же чат, игнорирует чужие сообщения и
  другие типы событий, пишет жизненный цикл в лог;
- `ModManagerTest` — создание отсутствующей директории модов, пропуск битого jar без
  влияния на остальные моды, загрузка мода из настоящего jar и вызов `onDestroy`;
- `GuiLogicTest` — темы и сохранение настроек, разбор сообщений/чатов TDLib, кэш
  удалённых сообщений и сортировка истории;
- `ConfigTest` — чтение `tgmod.properties` из `~/.tgmod`.

CI (`.github/workflows/ci.yml`) запускается на каждый push и pull request: JDK 21,
`ktlintCheck`, `test`, публикация отчётов о тестах как артефакта и отдельная
job `Android APK` (сборка `:androidApp:assembleDebug` + `apksigner verify`).

## Моды

```kotlin
interface Mod {
    val id: String
    fun onInit(context: ModContext)
    fun onDestroy() {}
}
```

`ModContext` даёт `send(json)`, `execute(json)`, `onEvent { event -> ... }`
и `log(message)`. Подробнее — в [example-mod](example-mod/src/main/kotlin/tgmod/example/HelloMod.kt).

Сборка и установка примера:

```bash
./gradlew :example-mod:jar
mkdir -p ~/.tgmod/mods
cp example-mod/build/libs/example-mod.jar ~/.tgmod/mods/
```

После авторизации отправьте `/ping` в любом чате — мод ответит `pong`.

## Структура

```
tgmod/
├── app/                         # десктопный клиент: конфиг, логин, TDLib, загрузчик модов
│   └── src/
│       ├── main/kotlin/tgmod/   # Main.kt (консоль), gui/GuiMain.kt, tdlib/
│       └── test/kotlin/tgmod/   # JUnit 5 + MockK
├── shared/                      # общий код десктопа и Android: mod/, gui/ (логика, темы, ChatStore, TdSession)
├── androidApp/                  # Android-приложение: Compose Material 3, SharedPreferences, JNI TdClient
│   └── src/main/
│       ├── kotlin/tgmod/android/MainActivity.kt
│       ├── kotlin/tgmod/tdlib/TdClient.kt
│       ├── java/io/github/up9cloud/td/JsonClient.java
│       └── AndroidManifest.xml
├── example-mod/                 # пример мода (собирается в отдельный jar)
├── docs/screenshots/            # скриншоты для README и портфолио
├── packaging/                   # иконки для .deb, .exe и .apk
├── .github/workflows/ci.yml     # CI: ktlint + тесты + сборка APK
├── .github/workflows/release.yml # сборка .deb/.exe/.apk и GitHub Release
├── gradle/wrapper/              # Gradle Wrapper 9.7.0
└── tgmod.properties.example     # шаблон конфигурации
```

## Ограничения

- Android-приложение — минимальный клиент в духе десктопного GUI, а не форк
  Telegram: APK под debug-подписью, только `arm64-v8a` и `x86_64`, а локально он
  проверен лишь сборкой (`apksigner verify`, `aapt2 dump badging`) без запуска на
  устройстве или эмуляторе;
- удалённые сообщения хранятся только в памяти, пока клиент запущен: если текст
  сообщения не был загружен в сессию, остаётся только его ID;
- GUI собран и покрыт тестами логики, но визуально локально не проверялся — в
  окружении разработки нет дисплея;
- моды доверенные: без песочницы и проверки подписи;
- `api_id`/`api_hash` и сессия TDLib не шифруются приложением;
- учебный пет-проект, не для повседневного использования.

## Что бы я сделал иначе

- Заложил бы версию в API модов сразу, а не «когда-нибудь потом»: сейчас старый
  jar после изменения интерфейса просто молча не загрузится.
- Подумал бы про нормальный терминальный UI (хотя бы статус-строку), а не только
  `println` — в консоли легко потерять, что происходит.
- Добавил бы интеграционный тест с настоящим `libtdjson.so` в отдельную CI-джобу,
  но пока жалко тащить 48 МБ и собирать TDLib на каждом прогоне.

## Roadmap

- [ ] хуки на исходящие и входящие сообщения в API модов;
- [ ] горячая перезагрузка модов;
- [ ] менеджер установки модов с проверкой версии API;
- [x] GUI-клиент на Compose Desktop;
- [ ] интеграционные тесты с настоящим `libtdjson.so` в отдельном CI-джобе.

## Лицензия

MIT — см. [LICENSE](LICENSE).
