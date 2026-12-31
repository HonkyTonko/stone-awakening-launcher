# StoneAwakening Launcher

Десктопный лаунчер Minecraft Java Edition 1.21.1 (профиль запуска — **NeoForge 1.21.1**) на **Java 21 + JavaFX 21**.
Интерфейс повторяет утверждённый макет: кремовый фон, изометрический берег справа с тонкой кремовой рамкой по периметру окна,
сайдбар с разделами и кнопками сообществ Discord/Telegram, профиль игрока, карточка сборки «NeoForge / 1.21.1» и зелёная
кнопка «Установить» (пока версии нет) или «Играть» (когда версия установлена). Весь интерфейс набран шрифтом **Russo One**.

![Главный экран](docs/screenshot.png)

## Возможности

- **Установка версии в один клик**: если Minecraft 1.21.1 + NeoForge ещё не установлены, кнопка запуска показывает
  **«Установить»** (с иконкой загрузки). По нажатию лаунчер сам скачивает с официальных серверов Mojang описание
  версии 1.21.1 и клиент, библиотеки, индекс ресурсов и все объекты `assets/objects`, затем запускает официальный
  установщик NeoForge 21.1.269 (`--installClient`) и создаёт профиль `neoforge-21.1.269`. На кнопке и в подсказке
  отображается прогресс по этапам; уже скачанные и проверенные файлы (SHA-1 + размер) повторно не загружаются,
  поэтому прерванную установку можно продолжить. После успешной установки кнопка меняется на **«Играть»**.
- **Интерфейс по макету**: прозрачное окно без системной рамки (`StageStyle.TRANSPARENT`) со скруглёнными
  и по-настоящему прозрачными углами (без белых квадратов), двухстрочный логотип «Stone Awakening» слева вверху,
  форма входа по центру высоты, карточка сборки: крупно **«NeoForge»**, снизу мелко **«1.21.1»** (цвет карточки
  при наведении не меняется, клик по ней или по стрелке открывает «Настройки»). Фоновая картинка
  вписана с небольшим отступом от краёв, поэтому по периметру окна остаётся тонкая кремовая рамка. Шрифт всего
  интерфейса — **Russo One** (цвета оставлены как в макете). В сайдбаре над кнопкой «Настройки» — кнопки сообществ
  **Discord** и **Telegram**, открывающие ссылки в браузере. Окно изменяет
  размер за любой край или угол (по умолчанию 1280×728, минимум 980×558), разворачивается двойным кликом по фону
  или кнопкой; в широком/высоком окне макет расширяется фоном, а кнопки окна остаются прижатыми к правому краю.
  Размер окна запоминается в `launcher_config.json` и восстанавливается при следующем запуске.
- **Валидация никнейма как в Minecraft**: только латиница, цифры и «_», 3–16 символов. Недопустимые символы
  не вводятся (фильтр `TextFormatter`), при ошибке показываются понятные подсказки.
- **Поле пароля с «глазиком»**: скрытый пароль отображается точками (системный Segoe UI для маски, чтобы она
  выглядела привычно), кнопка-глаз в конце строки показывает/скрывает пароль, не сбрасывая фокус; текст синхронизируется между режимами.
- **Плавные анимации**: появление экранов и переход «вход ↔ профиль», наведение/нажатие кнопок, плиток сайдбара,
  карточки сборки и переключателей, плавное появление модальных окон, меню аккаунта и уведомлений.
- **Авторизация через Stone Awakening Accounts API**: тот же аккаунт, что и на сайте
  (Cloudflare Worker + D1, `https://stone-awakening-accounts.bluescreen120.workers.dev`):
  `POST /api/login` (`username`, `password` → `token`, `user`), проверка сохранённой сессии через `GET /api/me`
  (`Authorization: Bearer`), отзыв токена через `POST /api/logout`, сохранение `session.json` только при
  «Запомнить меня». Пароль никогда не сохраняется на диск. В форме входа есть кнопка
  **«Зарегистрироваться на сайте»** — она открывает <https://honkytonko.github.io/stone-awakening/> в браузере;
  оффлайн-входа в интерфейсе нет.
- **Стабильный вход на любых сетях (прокси и резервные порты)**: лаунчер учитывает системный прокси ОС
  (например, Happ в режиме системного прокси) и переменные окружения `HTTPS_PROXY`/`HTTP_PROXY`/`NO_PROXY`,
  обходя `localhost`: для API аккаунтов запрос идёт через прокси, затем напрямую, а для остальных хостов —
  сначала напрямую, затем через прокси. Для API аккаунтов при недоступности
  порта 443 лаунчер автоматически пробует резервные HTTPS-порты Cloudflare `2053`/`2083`/`2087`/`2096`
  (HTTP/1.1), поэтому вход работает даже без VPN на сетях, где провайдер режет HTTPS к Cloudflare.
- **Локальные скины из PNG (drag & drop)**: на вкладке «Скины» достаточно перетащить PNG-файл скина Minecraft
  (`64×64` или `64×32`) в большую карточку-зону; она же открывает выбор файла по клику. Лаунчер проверяет PNG
  и размер, сохраняет его в `%APPDATA%\.stoneawakening\cache\skin.png` и строит `cache\head.png` из лица скина
  (со слоем шляпы). Превью на вкладке и голова в шапке меню обновляются сразу, применение подтверждается
  всплывающим уведомлением; без скина используется стандартный Alex. В игре скин раздаётся
  `authlib-injector.jar` + `-javaagent` через локальный Yggdrasil-сервер `OfflineSkinServer` на
  `127.0.0.1:<случайный порт>` (файл `cache\skin.png` или встроенный `default_skin.png`) — интернет для скина не нужен.
- **Автообновление лаунчера**: версия берётся из `manifest.json` репозитория `stone-awakening-updates`; если она новее
  текущей, лаунчер показывает окно «Доступно обновление» (с заметками релиза; при `minLauncherVersion` — обязательное,
  без кнопки «Позже»), скачивает установщик с GitHub Releases, проверяет его размер и SHA-256, тихо устанавливает в
  `%APPDATA%\StoneAwakening` (без UAC, потому что установка per-user) и перезапускается. В режиме разработки
  установщик просто сохраняется во временную папку.
- **Обновление модов и конфигов с абсолютной защитой файлов игрока**: строгий белый список `server_files_cache.json`,
  SHA-256 и размер файла, повторы загрузки (3 попытки), локальный кэш скачанных объектов по SHA-256, `.jar.disabled`,
  запрет удаления/перезаписи любых файлов вне белого списка. Если что-то не скачалось, игра не запускается с неполным
  набором — показывается окно с ошибками и кнопкой «Повторить». Ссылки в манифесте привязаны к commit SHA.
- **Личные моды перетаскиванием**: `.jar`-файл можно перетащить прямо во вкладку «Моды» — лаунчер проверит, что это
  целый JAR (до 256 МБ), скопирует его в `mods\` как личный мод (заменив одноимённый включённый файл или убрав
  `.disabled`) и покажет итог. Серверный белый список при этом не меняется.
- **Запуск на готовых ресурсах или после установки**: если `assets/`, `libraries/`, `versions/` лежат рядом с лаунчером
  (портативная сборка, `-WithPayload`), они используются напрямую и не перекачиваются; в обычной установке лаунчер
  ставит версию в папку игры (`%APPDATA%\.stoneawakening`) и запускает её оттуда. Поддерживается наследование
  профилей (`neoforge-21.1.269` → `1.21.1`), правила ОС, распаковка нативных библиотек, аргументы `-p`/`--add-opens`/
  `--add-exports` NeoForge.
- **Crash Monitor**: перехват `stdout`/`stderr` игры, запись в `logs/launcher-game.log`; при выходе с кодом `!= 0`
  открывается окно «Отчёт об ошибке» с последними 100 строками лога и кнопкой копирования в буфер обмена.
- **Скрывать лаунчер в игре**: в «Настройках» есть переключатель **«Скрывать лаунчер в игре»**, включённый по
  умолчанию. После запуска игры окно лаунчера скрывается из панели задач и автоматически возвращается при выходе
  из Minecraft (вместе с отчётом об ошибке или уведомлением). Выбор хранится в `launcher_config.json`
  (`hideLauncherInGame`); если переключатель выключить, окно остаётся открытым. Старые конфиги без этого поля
  используют значение по умолчанию — включено.
- **Вкладки и сообщества**: сайдбар ведёт на Главную, Моды (серверные/личные, поиск, включение/выключение,
  перетаскивание личных `.jar`), Скины (перетаскивание PNG) и Настройки (ползунок RAM с режимом «Авто»,
  автоподключение к серверу, открытие папки `%APPDATA%\.stoneawakening`, скрытие лаунчера в игре, выбор языка
  интерфейса), а также
  открывает папку игры; над настройками расположены кнопки сообществ **Discord** (`https://discord.gg/puMBnfTTk8`)
  и **Telegram** (`https://t.me/qpyrock`).
- **Русский и английский интерфейс**: в «Настройках» есть переключатель **«Русский / English»**. По умолчанию
  используется русский язык; выбор сохраняется в `launcher_config.json` (`"language": "ru"` или `"en"`),
  применяется сразу без перезапуска (перестраиваются все экраны, сайдбар и модальные окна с сохранением вкладки,
  аккаунта и черновика формы входа) и восстанавливается при следующем запуске. Переведены подписи, подсказки,
  тосты, ошибки и прогресс установки/запуска/синхронизации (пакет `i18n`: `L10n`, `Text`); отсутствие поля
  `language` или неизвестный код трактуются как русский.
- **Режим «Авто» для оперативной памяти**: крайнее левое положение ползунка RAM включает «Авто» — игре выделяется
  50% общей оперативной памяти компьютера (округление до шага 512 МБ в пределах 1 ГБ…доступного максимума);
  рядом с подписью показывается рассчитанный объём (`50% ОЗУ · 8 ГБ`). В `launcher_config.json` режим хранится
  как `"ramMb": 0`, при запуске игры вычисленное значение подставляется в `-Xms`/`-Xmx`; ручные значения
  (1 ГБ, 1,5 ГБ, 2 ГБ, …) сохраняются как раньше.
- **Установка без прав администратора**: установщик Inno Setup ставит лаунчер в `%APPDATA%\StoneAwakening`
  (`C:\Users\<user>\AppData\Roaming\StoneAwakening`) для текущего пользователя — это позволяет тихо обновляться
  без UAC. Данные игры по-прежнему лежат в `%APPDATA%\.stoneawakening` и при удалении не трогаются.

## Скриншоты

Все 14 снимков из `UiScreenshots`: главный экран — `docs/screenshot.png`, остальные 13 — в `docs/screens/`:

| Главная — «Установить» | Главная — «Играть» (версия установлена) |
|---|---|
| ![Главная — Установить](docs/screens/home-install.png) | ![Главная — Играть](docs/screens/home-installed.png) |

| Моды (серверные) | Моды (личные) | Скины |
|---|---|---|
| ![Моды серверные](docs/screens/mods.png) | ![Моды личные](docs/screens/mods-personal.png) | ![Скины](docs/screens/skins.png) |

| Настройки | Меню аккаунта | Обновление лаунчера |
|---|---|---|
| ![Настройки](docs/screens/settings.png) | ![Меню аккаунта](docs/screens/account-popup.png) | ![Обновление](docs/screens/update-modal.png) |

| Вход | Пароль скрыт | Пароль показан |
|---|---|---|
| ![Вход](docs/screens/login.png) | ![Пароль скрыт](docs/screens/login-masked.png) | ![Пароль показан](docs/screens/login-visible.png) |

| Ошибка входа | Crash Monitor |
|---|---|
| ![Ошибка входа](docs/screens/login-error.png) | ![Crash Monitor](docs/screens/crash-monitor.png) |

## Структура проекта

```
.
├─ pom.xml                         Maven-проект (Java 21, JavaFX 21.0.5, Gson 2.11.0, JUnit 5.11.4); версия сборки — здесь
├─ mvnw / mvnw.cmd / .mvn/         Maven Wrapper (Maven 3.9.11)
├─ manifest.example.json           пример manifest.json схемы 2 для репозитория обновлений
├─ release-notes/                  заметки к релизам (<версия>.md → текст GitHub Release и launcherNotes)
├─ .github/workflows/
│  ├─ ci.yml                       тесты на каждый push/PR
│  └─ release.yml                  по тегу vX.Y.Z: тесты, сборка установщика, GitHub Release
├─ src/main/resources-filtered/
│  └─ version.properties           версия лаунчера, фильтруется Maven из project.version
├─ src/main/java/com/stoneawakening/launcher/
│  ├─ AppConfig.java               константы и адреса (WORKER_API_URL, MANIFEST_URL, RELEASES_URL, источники Mojang/NeoForge)
│  ├─ LauncherPaths.java           пути лаунчера и %APPDATA%\.stoneawakening, поиск java.exe
│  ├─ LauncherContext.java         ручная сборка зависимостей
│  ├─ LauncherApp.java             JavaFX Application (прозрачное окно, запуск)
│  ├─ LauncherBootstrap.java       main() для jpackage/classpath (не наследует Application)
│  ├─ i18n/
│  │  ├─ L10n.java                 текущий язык (ru/en), нормализация кода, форматирование строк
│  │  └─ Text.java                 русские и английские тексты всех экранов, сервисов и ошибок
│  ├─ model/                       Account, Session, Manifest, ModInfo, LauncherSettings, SyncResult, ...
│  ├─ service/
│  │  ├─ NetworkClient.java        HTTP-клиент (таймауты, редиректы, прокси, резервные порты, лимиты размера)
│  │  ├─ ProxyConfig.java          определение системного/явного прокси и исключений NO_PROXY
│  │  ├─ AccountService.java       вход/валидация/сессия, локальный скин (skin.png + head.png)
│  │  ├─ SkinImages.java           проверка PNG-скина, голова из лица и слоя шляпы, вид спереди 16×32, превью 80×160
│  │  ├─ OfflineSkinServer.java    локальный Yggdrasil-сервер для локальных скинов
│  │  ├─ ManifestService.java      загрузка manifest.json, проверка версии и minLauncherVersion
│  │  ├─ FileSyncService.java      белый список, SHA-256/размер, ревизия, ретраи, кэш объектов, обновление/удаление
│  │  ├─ ModService.java           метаданные модов, переключение .jar ↔ .jar.disabled, импорт личных .jar
│  │  ├─ GameInstallService.java   проверка и установка Minecraft 1.21.1 (Mojang) + NeoForge 21.1.269
│  │  ├─ LaunchService.java        сборка команды NeoForge, нативы, javaagent, запуск, лог
│  │  ├─ LaunchHandle.java         процесс игры, последние строки лога, завершение
│  │  ├─ LauncherUpdater.java      загрузка установщика с проверкой SHA-256/размера, тихая установка, перезапуск
│  │  └─ SettingsService.java      launcher_config.json (RAM/авто, язык, автоподключение, окно, скрытие в игре)
│  ├─ ui/                          LauncherRoot, Sidebar, HomeView, VersionCard, PlayButton, LoginPanel,
│  │                               PasswordInput, Motion, AccountHeader, AccountPopup, ModsView, SkinsView,
│  │                               SettingsView, ModalLayer (Crash Monitor/обновление/инфо), Theme, Icons, ...
│  └─ util/                        AppLog, Hashes (SHA-1/SHA-256), JsonStore, VersionComparator
├─ src/main/resources/assets/
│  ├─ fonts/                       Russo One (RussoOne-Regular.ttf)
│  └─ ui/                          background.png, logo.png, avatar_alex.png, grass_block.png,
│                                  default_skin.png, launcher.css
├─ src/test/java/...               JUnit 5 тесты (133 теста) + UiScreenshots (14 снимков) и UiInteractionsQa
│                                  (64 проверки интерактивности)
├─ scripts/
│  ├─ package.ps1                  сборка app-image через jpackage (версия из pom.xml)
│  ├─ build-installer.ps1          сборка установщика Inno Setup (версия из pom.xml)
│  ├─ build-manifest.ps1           генерация manifest.json схемы 2 (SHA-256, размеры, filesRevision)
│  ├─ fetch-authlib.ps1            загрузка последнего authlib-injector.jar в payload\
│  └─ make-icon.ps1                генерация installer\StoneAwakening.ico из logo.png
├─ installer/StoneAwakening.iss    скрипт Inno Setup 6 (+ StoneAwakening.ico)
├─ payload/                        необязательные готовые authlib-injector.jar, assets\, libraries\, versions\
└─ docs/                           скриншоты (screenshot.png и 13 экранов в screens/ — всего 14)
```

## Требования

- **JDK 21** (проверено на Oracle JDK 21.0.5) — для сборки и запуска из исходников; готовый `.exe` несёт свою runtime.
- **Maven 3.9+** не обязателен: в проекте есть `mvnw.cmd` (скачает Maven 3.9.11 сам).
- **Inno Setup 6.3+** (только для сборки установщика): <https://jrsoftware.org/isdl.php>.

## Быстрый старт (из исходников)

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"

# Тесты (133 JUnit-теста)
.\mvnw.cmd test

# Запуск приложения с JavaFX (плагин javafx-maven-plugin)
.\mvnw.cmd javafx:run

# Сборка jar
.\mvnw.cmd package
```

Для проверки запуска без JavaFX-плагина (classpath + модули):

```powershell
java --module-path "$env:USERPROFILE\.m2\repository\org\openjfx\javafx-base\21.0.5\javafx-base-21.0.5-win.jar;$env:USERPROFILE\.m2\repository\org\openjfx\javafx-graphics\21.0.5\javafx-graphics-21.0.5-win.jar;$env:USERPROFILE\.m2\repository\org\openjfx\javafx-controls\21.0.5\javafx-controls-21.0.5-win.jar" `
     --add-modules javafx.controls `
     -cp "target\classes;$env:USERPROFILE\.m2\repository\com\google\code\gson\gson\2.11.0\gson-2.11.0.jar" `
     com.stoneawakening.launcher.LauncherApp
```

Полезные системные свойства (удобно для отладки без пересборки):

| Свойство | Назначение |
|---|---|
| `-Dstoneawakening.workerUrl=https://...` | адрес Stone Awakening Accounts API (иначе `WORKER_API_URL` или env `STONEAWAKENING_WORKER_URL`) |
| `-Dstoneawakening.manifestUrl=https://.../manifest.json` | адрес манифеста (иначе `MANIFEST_URL` или env `STONEAWAKENING_MANIFEST_URL`) |
| `-Dstoneawakening.proxy=http://127.0.0.1:10809` | явный HTTP-прокси; `direct` отключает прокси и системные настройки (по умолчанию — системный прокси ОС и `HTTPS_PROXY`/`HTTP_PROXY`/`NO_PROXY`) |
| `-Dstoneawakening.gameDir=C:\path` | папка игры (по умолчанию `%APPDATA%\.stoneawakening`) |
| `-Dstoneawakening.launcherDir=C:\path` | папка лаунчера с `assets/libraries/versions/authlib-injector.jar` |
| `-Dstoneawakening.assetsDir=...`, `.librariesDir=...`, `.versionsDir=...` | явные пути к готовым ресурсам |
| `-Dstoneawakening.window.width=1280 -Dstoneawakening.window.height=728` | стартовый размер окна (по умолчанию берётся сохранённый из `launcher_config.json`) |
| `-Dstoneawakening.snapshot=C:\path\shot.png` | QA-хук: сохранить снимок окна и выйти (также `--snapshot=...` в командной строке) |
| `-Dstoneawakening.qa.alwaysOnTop=true` | QA-хук: закрепить окно поверх остальных (для автотестов с синтетической мышью) |

## Настройка под свой сервер

Все ключевые константы — в `src/main/java/com/stoneawakening/launcher/AppConfig.java`:

```java
public static final String WORKER_API_URL = "https://stone-awakening-accounts.bluescreen120.workers.dev";
public static final String REGISTER_URL = "https://honkytonko.github.io/stone-awakening/";
public static final String MANIFEST_URL =
        "https://raw.githubusercontent.com/HonkyTonko/stone-awakening-updates/main/manifest.json";
public static final String RELEASES_URL =
        "https://github.com/HonkyTonko/stone-awakening-launcher/releases/latest";
// Версия лаунчера — из version.properties (Maven фильтрует её из project.version в pom.xml):
public static final String CURRENT_LAUNCHER_VERSION = loadLauncherVersion();
public static final String DISPLAY_VERSION_TITLE = "NeoForge";
public static final String DISPLAY_VERSION_SUBTITLE = "1.21.1";
public static final String GAME_VERSION = "1.21.1";
public static final String NEOFORGE_VERSION = "21.1.269";
public static final String TARGET_PROFILE_ID = "NeoForge 1.21.1";
public static final String MOJANG_VERSION_MANIFEST_URL =
        "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
public static final String MOJANG_RESOURCES_URL = "https://resources.download.minecraft.net";
public static final String MOJANG_LIBRARIES_URL = "https://libraries.minecraft.net";
public static final String NEOFORGE_INSTALLER_URL = "https://maven.neoforged.net/releases/net/neoforged/neoforge/"
        + NEOFORGE_VERSION + "/neoforge-" + NEOFORGE_VERSION + "-installer.jar";
public static final String DEFAULT_SERVER_ADDRESS = "play.stoneawakening.ru";
```

Подписи на главном экране и тексты формы вынесены в `AppConfig`:
`PROJECT_NAME = "Stone Awakening"`, `PROJECT_TITLE_LINE_1 = "Stone"`, `PROJECT_TITLE_LINE_2 = "Awakening"`,
`DISPLAY_VERSION_TITLE = "NeoForge"` (крупный заголовок карточки сборки), `DISPLAY_VERSION_SUBTITLE = "1.21.1"`
(мелкая подпись под ним), `NICKNAME_RULE = "3–16 символов: латиница, цифры и «_»"`. Адрес API аккаунтов и манифест
можно переопределить без пересборки системными свойствами `stoneawakening.workerUrl` / `stoneawakening.manifestUrl`
или переменными окружения `STONEAWAKENING_WORKER_URL` / `STONEAWAKENING_MANIFEST_URL`.

Версия лаунчера хранится **в одном месте** — `pom.xml` (`<version>1.0.4</version>`). Maven подставляет её в
`target/classes/version.properties` (ресурс `/version.properties`), откуда `AppConfig.CURRENT_LAUNCHER_VERSION`
читает её при старте. `scripts/package.ps1` и `scripts/build-installer.ps1` тоже берут версию из `pom.xml`
(и сверяют явно переданный `-Version`), а релизный workflow проверяет, что тег `vX.Y.Z` совпадает с версией в `pom.xml`.

## Сборка .exe и установщика

### 1. app-image через jpackage

```powershell
.\scripts\package.ps1
# или сразу с ресурсами из payload\ (портативная сборка):
.\scripts\package.ps1 -WithPayload
```

Версия app-image берётся из `pom.xml` (сейчас `1.0.4`); явный `-Version` допускается только при совпадении с `pom.xml`.

Скрипт делает всё автоматически:

1. `mvnw package` (с тестами; `-SkipTests` — без них);
2. собирает `target\jpackage-input\`: `stoneawakening-launcher.jar` + JavaFX (`-win` jars) + Gson;
3. вызывает `jpackage` из JDK 21:

```powershell
jpackage --type app-image --name StoneAwakening --app-version 1.0.4 `
  --vendor StoneAwakening --description "Minecraft 1.21.1 / NeoForge launcher" `
  --input target\jpackage-input --main-jar stoneawakening-launcher.jar `
  --main-class com.stoneawakening.launcher.LauncherBootstrap `
  --dest dist --icon installer\StoneAwakening.ico `
  --add-modules java.base,java.compiler,java.desktop,java.instrument,java.logging,java.management,java.naming,java.net.http,java.rmi,java.scripting,java.sql,java.xml,jdk.charsets,jdk.crypto.ec,jdk.dynalink,jdk.httpserver,jdk.management,jdk.naming.dns,jdk.unsupported,jdk.zipfs `
  --java-options "-Dfile.encoding=UTF-8" --java-options "-Dstdout.encoding=UTF-8" --java-options "-Dstderr.encoding=UTF-8"
```

После `jpackage` скрипт копирует `java.exe` из того же JDK 21 в `dist\StoneAwakening\runtime\bin\java.exe`:
лаунчеру он нужен для запуска Minecraft 1.21.1 и установщика NeoForge (`runtime\bin\javaw.exe` из jpackage
для дочерних консольных процессов не подходит). Модули runtime подобраны так, чтобы встроенной Java хватало
и лаунчеру, и игре: `java.management`, `java.naming` и `jdk.naming.dns` нужны NeoForge/ModLauncher
(`--add-modules ALL-MODULE-PATH`, `--add-exports jdk.naming.dns/...`), `jdk.zipfs` — для Jar-in-Jar,
`java.scripting` и `jdk.dynalink` — для Nashorn (`nashorn-core`, его требует KubeJS), `java.compiler` и
`java.instrument` — для Mixin (`sponge-mixin`) и log4j-core, `java.rmi` — для log4j-core, `java.sql` — для
модов с JDBC/SQL, `jdk.charsets` — для расширенных кодировок, `jdk.management` —
для `com.sun.management.OperatingSystemMXBean`, который использует ModLauncher. Без этих модулей игра при запуске
падала с `FindException: Module java.scripting not found, required by org.openjdk.nashorn`.

Результат — `dist\StoneAwakening\StoneAwakening.exe` со встроенной урезанной runtime (jlink).
Java на компьютере игрока не требуется. Главный класс `LauncherBootstrap` намеренно не наследует `Application`,
поэтому JavaFX-библиотеки на classpath запускаются без ошибки «JavaFX runtime components are missing».

### 2. Подготовка payload (необязательно: готовые ресурсы и authlib-injector)

Обычной установке payload не нужен: версию Minecraft 1.21.1 и NeoForge лаунчер скачивает и ставит сам
по кнопке «Установить». Готовые папки в `payload\` имеют смысл для портативной сборки (`-WithPayload`) или
когда на компьютере игрока заранее лежат ресурсы рядом с `.exe`:

- `authlib-injector.jar` — `.\scripts\fetch-authlib.ps1` (скачивает последний релиз с GitHub);
- `assets\` — готовые ресурсы Minecraft 1.21.1;
- `libraries\` — готовые библиотеки 1.21.1 + NeoForge 21.1.x;
- `versions\1.21.1\` (`1.21.1.json`, `1.21.1.jar`) и `versions\neoforge-21.1.269\neoforge-21.1.269.json`.

Подробнее — в `payload\README.txt`. Установщик кладёт их в `{app}` рядом с `.exe`
(в `%APPDATA%\StoneAwakening`, то есть `C:\Users\<user>\AppData\Roaming\StoneAwakening`),
лаунчер использует их напрямую и ничего не перекачивает. Если payload пуст, установщик всё равно соберётся.

### 3. Установщик Inno Setup

```powershell
.\scripts\build-installer.ps1
# если Inno Setup установлен не в стандартную папку:
.\scripts\build-installer.ps1 -Iscc "C:\Program Files (x86)\Inno Setup 6\ISCC.exe"
# пересобрать только установщик из готового dist\StoneAwakening:
.\scripts\build-installer.ps1 -SkipPackage
# собрать установщик из другой папки с app-image:
.\scripts\build-installer.ps1 -SkipPackage -AppDir "D:\build\StoneAwakening"
```

Результат — `dist\installer\StoneAwakening-Setup-1.0.4.exe`. Что делает `installer\StoneAwakening.iss`:

- ставит приложение **per-user** в `%APPDATA%\StoneAwakening` (`{userappdata}\StoneAwakening`,
  `C:\Users\<user>\AppData\Roaming\StoneAwakening`) с `PrivilegesRequired=lowest` — без прав администратора и без UAC;
  именно поэтому тихое самообновление может заменить файлы лаунчера;
- копирует `dist\StoneAwakening\*` и (если есть) `payload\authlib-injector.jar`, `payload\assets\*`,
  `payload\libraries\*`, `payload\versions\*` (флаг `skipifsourcedoesntexist` — отсутствующие элементы пропускаются);
- создаёт ярлыки в меню «Пуск» и (опционально) на рабочем столе, добавляет деинсталлятор, предлагает запуск после установки;
- **не трогает** `%APPDATA%\.stoneawakening` при удалении — миры, моды и настройки игрока сохраняются.

Тихая установка / удаление (без администратора):

```powershell
Start-Process .\dist\installer\StoneAwakening-Setup-1.0.4.exe -ArgumentList '/VERYSILENT','/SUPPRESSMSGBOXES','/NORESTART','/CURRENTUSER' -Wait
& "$env:APPDATA\StoneAwakening\unins000.exe" /VERYSILENT /SUPPRESSMSGBOXES /NORESTART
```

### 4. Публикация лаунчера и обновлений (GitHub)

Исходники и релизы лаунчера — в репозитории
[`HonkyTonko/stone-awakening-launcher`](https://github.com/HonkyTonko/stone-awakening-launcher):

- `.github/workflows/ci.yml` — `mvnw test` на каждый push в `main` и pull request;
- `.github/workflows/release.yml` — по тегу `vX.Y.Z`: проверяет совпадение тега с `pom.xml`, прогоняет тесты,
  собирает app-image и установщик, публикует GitHub Release с `StoneAwakening-Setup-X.Y.Z.exe` и `SHA256SUMS.txt`.
  Если в настройках репозитория добавлен секрет `UPDATES_REPO_TOKEN` (fine-grained PAT с доступом к
  `stone-awakening-updates`, `Contents: Read and write`), workflow дополнительно шлёт `repository_dispatch`,
  и манифест обновляется мгновенно; без секрета — в течение ~15 минут по расписанию.

**Как выпустить новую версию лаунчера:**

```powershell
# 1. Поднять версию в pom.xml (например, 1.0.4) и обновить release-notes\1.0.4.md (необязательно)
# 2. Закоммитить изменения и поставить тег
git add pom.xml
git commit -m "Release 1.0.4"
git tag v1.0.4
git push origin main
git push origin v1.0.4
```

**Как выпустить обновление серверных модов/конфигов:** без релиза лаунчера — изменить файлы в
`server-files/` репозитория [`HonkyTonko/stone-awakening-updates`](https://github.com/HonkyTonko/stone-awakening-updates)
(через `git push` или кнопкой **Add file → Upload files** на сайте GitHub). Workflow `Publish manifest` проверит файлы,
посчитает SHA-256/размеры, пересоберёт `manifest.json` со ссылками, привязанными к commit SHA, и закоммитит его.
Если проверка не прошла, манифест не меняется. Подробнее — в README репозитория обновлений.

## Авторизация и аккаунты

Лаунчер использует **Stone Awakening Accounts API** — тот же аккаунт, что и на сайте
(`https://stone-awakening-accounts.bluescreen120.workers.dev`, Cloudflare Worker + D1, развёрнут отдельно от
лаунчера). Регистрация выполняется на сайте:
кнопка **«Зарегистрироваться на сайте»** в форме входа открывает `https://honkytonko.github.io/stone-awakening/`
в браузере по умолчанию, после регистрации в лаунчере вводятся тот же никнейм и пароль. Оффлайн-входа в интерфейсе нет.

- `POST /api/login` с телом `{ "username": "<ник>", "password": "<пароль>" }` →
  `200 { "token": "<64 hex>", "user": { "username": "...", "createdAt": "...", ... } }`.
  Ошибки: `400 INVALID_CREDENTIALS`, `401 WRONG_PASSWORD` («Неверный пароль. Попробуйте ещё раз.»),
  `404 USER_NOT_FOUND` («Аккаунт с таким никнеймом не найден. Проверьте раскладку или зарегистрируйтесь.») —
  текст `message` из ответа показывается в форме входа.
- `GET /api/me` с заголовком `Authorization: Bearer <token>` — проверка сохранённой сессии при запуске
  (`401 UNAUTHORIZED` — сессия истекла, нужно войти заново).
- `POST /api/logout` с `Authorization: Bearer <token>` — отзыв токена на сервере при выходе из аккаунта.
- UUID игрока выводится из ника как в Minecraft: `OfflinePlayer:<ник>`.
- В ответе API нет ссылок на скины и Yggdrasil-эндпоинтов нет, поэтому скин берётся из локального PNG
  (`cache\skin.png`), а в игре его раздаёт `OfflineSkinServer` (или используется встроенный `default_skin.png`).

Лаунчер:
- при входе сохраняет `session.json` только если отмечено «Запомнить меня»; пароль никогда не сохраняется;
- при запуске проверяет сохранённую сессию через `GET /api/me`; при недоступности сети показывает предупреждение,
  при `401` — просит войти заново;
- при выходе удаляет `session.json` и в фоне отзывает токен через `POST /api/logout`;
- для любого аккаунта запускает локальный Yggdrasil-сервер `OfflineSkinServer`
  на `127.0.0.1:<случайный порт>` и передаёт его адрес в `-javaagent` — локальный скин работает без интернета;
- на вкладке «Скины» PNG-файл перетаскивают в карточку-зону (или выбирают кликом): лаунчер проверяет PNG
  (64×64 или 64×32, до 512 КБ), атомарно сохраняет `cache\skin.png` и перестраивает `cache\head.png`
  (лицо 8×8 в (8,8) + слой шляпы 8×8 в (40,8), увеличение без сглаживания до 128×128). Голова в шапке меню
  и превью скина сразу обновляются, применение подтверждается тостом.

### Сеть, прокси и резервные порты

- Системный прокси ОС (Windows: «Параметры прокси» / Internet Settings — например, Happ в режиме
  системного прокси; macOS: настройки сети) и переменные окружения `HTTPS_PROXY`/`HTTP_PROXY`/`ALL_PROXY`
  учитываются автоматически, `NO_PROXY` — список исключений. `-Dstoneawakening.proxy=http://host:port`
  задаёт прокси явно, `-Dstoneawakening.proxy=direct` отключает прокси. Адреса `localhost`,
  `127.0.0.0/8` и `::1` всегда запрашиваются напрямую.
- API аккаунтов (`*.workers.dev`): сначала пробуется системный/явный прокси (если настроен), затем
  прямое подключение к `:443`, а при сетевой ошибке — резервные HTTPS-порты Cloudflare
  `2053`, `2083`, `2087`, `2096` по HTTP/1.1. Подключение к основному адресу ждёт не дольше 4 секунд,
  поэтому резервный порт включается быстро. Это позволяет войти без VPN даже там, где провайдер режет
  HTTPS на 443 (частый случай мобильного интернета через USB-модем).
- Остальные хосты (GitHub, Mojang, NeoForge) сначала запрашиваются напрямую, а при ошибке — через прокси.
  В `logs\launcher.log` пишется, какой маршрут (прокси, прямое соединение или резервный порт) сработал.

## Репозитории и обновления

Обновления устроены через два публичных репозитория GitHub:

| Репозиторий | Что внутри | Кто пишет |
|---|---|---|
| `HonkyTonko/stone-awakening-launcher` | исходники лаунчера, workflows `ci.yml` и `release.yml`, GitHub Releases с установщиком и `SHA256SUMS.txt` | вы (коммиты, теги `vX.Y.Z`) |
| `HonkyTonko/stone-awakening-updates` | `server-files/` (моды, конфиги, kubejs, resourcepacks, shaderpacks, defaultconfigs), `launcher-release.json`, `manifest.json`, workflow `Publish manifest` | вы — `server-files/`; GitHub Actions — `launcher-release.json` и `manifest.json` |

`AppConfig.MANIFEST_URL` =
`https://raw.githubusercontent.com/HonkyTonko/stone-awakening-updates/main/manifest.json`.

### Как обновляются серверные моды (вы → игроки)

1. Вы меняете файлы в `server-files/` репозитория `stone-awakening-updates` — через `git push` или прямо на сайте
   GitHub (**Add file → Upload files**, **Delete file**).
2. GitHub Actions (`Publish manifest`) проверяет пути (только разрешённые корни), имена файлов, что `.jar`/`.zip` —
   целые архивы, что нет `.disabled` и файл не больше 100 МБ; считает SHA-256 и размер; собирает `manifest.json`
   со ссылками на `raw.githubusercontent.com/.../<commit-sha>/server-files/...` и коммитит его в `main`.
3. Если проверка не прошла, workflow падает, а `manifest.json` не меняется — у игроков остаётся рабочая версия.
4. Игрок при следующем запуске/нажатии «Играть» получает новый `manifest.json`, лаунчер скачивает только новые и
   изменившиеся файлы (сверка по SHA-256), удаляет устаревшие серверные файлы и запускает игру. Новая версия лаунчера
   для обновления модов не нужна. Откат — revert коммита в `server-files/`, workflow пересоберёт манифест.

### Как обновляется лаунчер (вы → игроки)

1. Вы поднимаете версию в `pom.xml`, коммитите и ставите тег `vX.Y.Z` (`git tag v1.0.4; git push origin v1.0.4`).
2. Workflow `Release` в `stone-awakening-launcher` проверяет совпадение тега с `pom.xml`, прогоняет тесты, собирает
   app-image и установщик, публикует GitHub Release с `StoneAwakening-Setup-X.Y.Z.exe` и `SHA256SUMS.txt`.
3. `stone-awakening-updates` узнаёт о релизе: мгновенно по `repository_dispatch` (если в `stone-awakening-launcher`
   добавлен секрет `UPDATES_REPO_TOKEN` — fine-grained PAT с доступом к `stone-awakening-updates`, `Contents: Read and write`),
   либо по расписанию каждые 15 минут (работает и без секретов). Скрипт `sync-launcher-release.ps1` обновляет
   `launcher-release.json`, после чего пересобирается `manifest.json`.
4. У игрока при запуске или нажатии «Играть»: если `launcherVersion` в манифесте новее текущей, показывается окно
   «Доступно обновление лаунчера» с заметками релиза (`launcherNotes`). По кнопке «Обновить и перезапустить» лаунчер
   скачивает установщик с прогрессом, сверяет размер и SHA-256, запускает скрытый PowerShell-скрипт, который ждёт
   выхода лаунчера, тихо ставит новую версию (`/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /CLOSEAPPLICATIONS /CURRENTUSER`)
   в `%APPDATA%\StoneAwakening` и перезапускает `StoneAwakening.exe`; ход установки пишется в `update.log` рядом с `.exe`.
   Кнопка «Позже» откладывает обновление до следующего запуска. Если текущая версия ниже `minLauncherVersion`
   (в `launcher-release.json` — поле `minVersion`), обновление обязательное и кнопки «Позже» нет.
5. В режиме разработки/portable (рядом с `.exe` нет `unins000.exe`) автоматическая установка недоступна — файл
   остаётся во временной папке, показывается путь для ручной установки.

### Формат `manifest.json` (схема 2)

`manifest.example.json`:

```json
{
  "schema": 2,
  "generatedAt": "2026-12-28T18:00:00Z",
  "launcherVersion": "1.0.4",
  "launcherDownloadUrl": "https://github.com/HonkyTonko/stone-awakening-launcher/releases/download/v1.0.4/StoneAwakening-Setup-1.0.4.exe",
  "launcherSha256": "0000000000000000000000000000000000000000000000000000000000000000",
  "launcherSize": 31133046,
  "launcherNotes": "Что нового в этой версии (необязательный текст для окна обновления).",
  "minLauncherVersion": "1.0.0",
  "filesRevision": "0123456789abcdef",
  "files": [
    {
      "path": "mods/create-1.21.1.jar",
      "url": "https://raw.githubusercontent.com/HonkyTonko/stone-awakening-updates/0123456789abcdef0123456789abcdef01234567/server-files/mods/create-1.21.1.jar",
      "sha256": "a65a4126574279eed61fd150e72eb34b33d433c3fd12db724d7fdf673a9dfa9b",
      "size": 12345678
    },
    {
      "path": "config/create-common.toml",
      "url": "https://raw.githubusercontent.com/HonkyTonko/stone-awakening-updates/0123456789abcdef0123456789abcdef01234567/server-files/config/create-common.toml",
      "sha256": "4f6c485822019bc312a7f5ddd6f10d6987c983d4e202fb9b0a8c165380aeee7b",
      "size": 1024
    }
  ]
}
```

- `launcherSha256`, `launcherSize` — обязательны для обновления лаунчера: без корректного SHA-256 (64 hex-символа)
  `LauncherUpdater` откажется устанавливать файл.
- `launcherNotes` — текст в окне обновления; `minLauncherVersion` — необязательное поле обязательного обновления.
- `filesRevision` — 16-символьный хеш набора серверных файлов (путь + SHA-256 + размер); сохраняется в
  `server_files_cache.json` вместе с белым списком.
- URL серверных файлов привязаны к полному SHA коммита — файлы неизменяемы, кэш CDN не мешает, старые версии
  доступны для отката.

Сгенерировать манифест локально (например, перед пушем в `stone-awakening-updates`):

```powershell
.\scripts\build-manifest.ps1 -FilesDir .\server-files `
  -Repo HonkyTonko/stone-awakening-updates `
  -CommitSha (git rev-parse HEAD) `
  -LauncherReleaseFile .\launcher-release.json `
  -Output .\manifest.json
```

Скрипт проверяет файлы (`-ValidateOnly` — только проверка) и не перезаписывает манифест, если его содержимое
не изменилось (кроме `generatedAt`). В репозитории обновлений эту же версию скрипта запускает GitHub Actions.
Манифест загружается при старте лаунчера (фоновая проверка обновления) и при нажатии «Играть».

### Синхронизация файлов и белый список

`FileSyncService.sync(manifest)`:

1. Список отслеживаемых файлов хранится в `%APPDATA%\.stoneawakening\server_files_cache.json`
   (`{ "revision": "<filesRevision>", "files": [ { "path": "mods/example.jar" }, ... ] }`) — только пути, скачанные
   самим лаунчером из `manifest.json`; `revision` — ревизия набора (`filesRevision`).
2. **Удаление устаревших**: если путь есть в кэше, но пропал из нового манифеста — удаляется только этот файл
   (и парный `.disabled`, если игрок отключал серверный мод). Если файла нет — ничего не происходит.
3. **Файлы игрока неприкосновенны**: если файла нет в кэше, но он есть на диске (личный мод, конфиг, мир, шейдер),
   лаунчер его не удаляет и не перезаписывает — даже если такой путь есть в манифесте (в лог пишется предупреждение).
   Личные моды, добавленные перетаскиванием, тоже никогда не попадают в белый список.
4. **Обновление**: если файл в кэше и его SHA-256 не совпадает с манифестом — файл скачивается заново
   (или обновляется его `.disabled`-версия, если мод отключён игроком). Совпадающие файлы не перекачиваются.
5. Скачивание идёт во временную папку `cache\downloads`; до перемещения на место проверяются размер (`size`)
   и SHA-256. Скачанные объекты кэшируются в `cache\objects\<sha256>` и переиспользуются, если файл удалили или
   он повреждён. При ошибке загрузки — до 3 попыток с паузой, затем ошибка попадает в отчёт синхронизации.
6. Если синхронизация завершилась с ошибками, игра **не запускается** с неполным набором файлов: показывается окно
   «Не удалось обновить серверные файлы» со списком ошибок и кнопками «Повторить» / «Отмена». После успешной
   синхронизации с изменениями показывается тост «загружено / обновлено / удалено».
7. В кэш попадают только реально сопровождаемые файлы; пути нормализуются (`Hashes.normalizeRelativePath`):
   запрещены `..`, абсолютные пути, `\`, `:`, `*`, `.disabled` и т.п.
8. Разрешённые корни: `mods/`, `config/`, `kubejs/`, `resourcepacks/`, `shaderpacks/`, `defaultconfigs/`.
   Всё остальное (`saves/`, `screenshots/`, `logs/` и т.д.) отвергается ещё до скачивания.
9. Скачиваются только URL `https://` (`http://` разрешён только для `127.0.0.1`/`localhost` — локальные тесты и зеркала).

## Установка версии и запуск игры (Minecraft 1.21.1 / NeoForge 21.1.269)

### Установка: `GameInstallService`

Кнопка на главной показывает **«Установить»**, пока `GameInstallService.inspect()` не подтвердит, что профиль NeoForge,
клиент, все библиотеки и ресурсы на месте (при старте лаунчера быстрая проверка выполняется в фоне, затем полная —
с перебором всех объектов `assets\objects`). Нажатие на «Установить» запускает установку в фоне с прогрессом:

1. `version_manifest_v2.json` с `piston-meta.mojang.com` → ссылка и SHA-1 на JSON версии 1.21.1 → `versions\1.21.1\1.21.1.json`;
2. клиент `versions\1.21.1\1.21.1.jar` (SHA-1 из JSON версии);
3. библиотеки 1.21.1 с `libraries.minecraft.net` по правилам ОС (включая нативные classifier'ы старого формата),
   при необходимости — с зеркала `resources.download.minecraft.net`;
4. индекс ресурсов `assets\indexes\17.json`, конфиг логирования `assets\log_configs\client-1.12.xml` и все объекты
   `assets\objects\<2 hex>\<sha1>` (8 потоков, `.part` → атомарное перемещение, 3 попытки, проверка SHA-1 и размера);
5. официальный установщик NeoForge `neoforge-21.1.269-installer.jar` в `cache\downloads\` (проверяется по `.sha1`;
   если контрольная сумма недоступна — предупреждение в лог) и его запуск:
   `java -Djava.awt.headless=true -jar <installer> --installClient <gameDir>` (таймаут 10 минут, вывод — в
   `logs\neoforge-install.log`; при отсутствии создаётся `launcher_profiles.json` с `{"profiles": {}}`);
6. итоговая проверка `inspect()`: при успехе кнопка становится **«Играть»** и показывается уведомление
   «Minecraft 1.21.1 и NeoForge 21.1.269 установлены — можно играть», при ошибке — окно «Не удалось установить версию»
   с последними строками вывода установщика и повторная проверка статуса.

Установка идёт в папки из `LauncherPaths`: `assets\`, `libraries\`, `versions\` рядом с `.exe`, если они там уже есть
(портативная сборка, `-WithPayload`), иначе — в `%APPDATA%\.stoneawakening\`. Уже корректные файлы (SHA-1 + размер)
пропускаются, поэтому прерванную установку можно просто запустить заново. Ошибки загрузки (HTTP-код, обрыв,
несовпадение SHA-1 после трёх попыток) показываются пользователю понятным текстом. Во время установки или запуска
закрытие окна крестиком не завершает лаунчер — показывается подсказка дождаться завершения.

### Запуск: `LaunchService`

- ищет профиль NeoForge в `versions\` рядом с лаунчером или в папке игры: сначала точный `NeoForge 1.21.1`,
  затем любой NeoForge-профиль для 1.21.1 (например, созданный установщиком `neoforge-21.1.269`);
- разворачивает цепочку `inheritsFrom` (`neoforge-21.1.269` → `1.21.1`): `mainClass`, `assetIndex`, `libraries`,
  `arguments`, `minecraftArguments`;
- проверяет наличие всех библиотек (с учётом правил ОС) и клиентского jar `versions\1.21.1\1.21.1.jar`, при нехватке
  показывает понятный список отсутствующих файлов;
- ванильный `1.21.1.jar` для профилей на `BootstrapLauncher`/`ModLauncher` не добавляется в `-cp`: его читает
  production client provider FML, а в classpath он конфликтовал бы с модулем `minecraft` из `neoforge-client`
  (`ResolutionException`); официальный лаунчер тоже не передаёт его в classpath. Для обычного
  `net.minecraft.client.main.Main` jar добавляется в classpath;
- использует готовую `assets\` (не пустую) с `indexes\<assetIndex>.json`; ничего не перекачивает;
- распаковывает нативные библиотеки в `%APPDATA%\.stoneawakening\natives\1.21.1-neoforge` (папкой управляет только лаунчер);
- подставляет плейсхолдеры (`${auth_player_name}`, `${auth_uuid}`, `${auth_access_token}`, `${game_directory}`,
  `${assets_root}`, `${assets_index_name}`, `${version_name}`, `${launcher_name}`, `${launcher_version}` и др.);
- добавляет `-Xms`, `-Xmx<RAM>M`, `-Dfile.encoding=UTF-8`, `-Dminecraft.launcher.brand=StoneAwakening`,
  `-javaagent:<authlib-injector.jar>=http://127.0.0.1:<порт>` (локальный сервер скинов `OfflineSkinServer`
  для любого аккаунта), `--quickPlayMultiplayer <адрес>` при включённом автоподключении;
- Java ищется так: `runtime\bin\java.exe` рядом с лаунчером (его кладёт `scripts\package.ps1`), `runtime` в папке игры,
  `java.home` текущего процесса, затем системные JDK (JDK 21 в приоритете) и `PATH`;
- `stdout` и `stderr` объединены и читаются в отдельном потоке: строки пишутся в `logs\launcher-game.log`,
  последние 100 строк попадают в окно «Отчёт об ошибке» при ненулевом коде выхода.

При закрытии окна во время запуска или работы игры лаунчер сворачивается, показывая уведомление, и не убивает игру.
Если включена настройка «Скрывать лаунчер в игре» (по умолчанию), после успешного запуска игры окно лаунчера
скрывается (`stage.hide()`) и автоматически возвращается после выхода из Minecraft — перед показом уведомления
или отчёта об ошибке.

## Данные и логи

```
%APPDATA%\.stoneawakening\
├─ launcher_config.json        настройки (ramMb: 0 — режим «Авто» = 50% ОЗУ, иначе ручной объём;
│                              language: ru/en; hideLauncherInGame — скрывать окно в игре (по умолчанию true);
│                              автоподключение; адрес сервера; последний логин;
│                              windowWidth/windowHeight — размер окна)
├─ session.json                сохранённая сессия (только при «Запомнить меня»; без пароля)
├─ server_files_cache.json     белый список серверных файлов + revision (filesRevision)
├─ launcher_profiles.json      создаётся установщиком NeoForge (профиль neoforge-21.1.269)
├─ cache\
│  ├─ skin.png                 локальный скин игрока из PNG (для игры, превью и головы)
│  ├─ head.png                 голова 128×128, построенная из лица skin.png (для шапки меню)
│  ├─ objects\<sha256>         кэш скачанных серверных файлов (повторно не скачиваются)
│  └─ downloads\               временные загрузки; neoforge-21.1.269-installer.jar (+ .sha1)
├─ logs\launcher.log           лог лаунчера
├─ logs\launcher-game.log      лог игры (stdout + stderr)
├─ logs\neoforge-install.log   вывод установщика NeoForge
├─ mods\, config\, kubejs\, resourcepacks\, shaderpacks\, saves\
├─ natives\1.21.1-neoforge\    распакованные нативные библиотеки
└─ assets\, libraries\, versions\   установленная версия Minecraft 1.21.1 + NeoForge 21.1.269
                                    (если готовых папок рядом с .exe нет — портативный режим)
```

Сам лаунчер при установке живёт в `%APPDATA%\StoneAwakening\` (`StoneAwakening.exe`, `app\`, `runtime\`,
`unins000.exe`); после самообновления там же появляется `update.log` с ходом тихой установки.

## Тесты и проверка

```powershell
# Java: 133 теста (JUnit 5)
.\mvnw.cmd test
```

Что покрыто JUnit-тестами:

- `AppConfigTest` — правила никнейма Minecraft (латиница/цифры/`_`, 3–16 символов), фильтрация ввода,
  брендинг «Stone Awakening», подписи карточки «NeoForge» / «1.21.1», версия игры, версия NeoForge, адреса
  источников загрузки (Mojang, NeoForge Maven), ссылки сообществ Discord/Telegram, адрес манифеста и версия
  из `version.properties`, расчёт режима «Авто» RAM (50% общей памяти, округление к шагу 512 МБ, границы
  `MIN_RAM_MB`…`maxRamMb`, `ramMb = 0` → авто);
- `L10nTest` — язык по умолчанию `ru`, нормализация `ru`/`en` и неизвестных кодов к `ru`, форматирование
  строк, непустые русские и английские значения для всех ключей `Text`;
- `SettingsServiceTest` — сохранение и чтение `ramMb: 0` (режим «Авто»), нормализация ручных значений
  меньше 1024 МБ к значению по умолчанию, язык `ru` по умолчанию, сохранение/загрузка `language: en`,
  нормализация неизвестного языка, старый `launcher_config.json` без поля `language` → `ru`, режим
  «Скрывать лаунчер в игре» включён по умолчанию (в том числе для старых конфигов без поля
  `hideLauncherInGame`) и сохраняется/восстанавливается после выключения;
- `GameInstallServiceTest` — сквозная установка на локальном `HttpServer` с фейковым установщиком NeoForge:
  скачивание описания версии, клиента, библиотек, ресурсов и установщика, прогресс, итоговая проверка и
  `LaunchService.prepare` на установленном профиле; докачка после обрыва (уже корректные файлы не перекачиваются);
  несовпадение SHA-1 клиента (3 попытки, файл не сохраняется); 404 на библиотеке; падение установщика (код ≠ 0,
  лог установки, `launcher_profiles.json`); быстрая и полная проверка `inspect(false)` / `inspect(true)`;
- `AccountServiceTest` — вход через mock Stone Awakening Accounts API (`HttpServer`, поля `username`/`password`,
  ответ `{token, user}`), локальная валидация ника и пароля, «Запомнить меня», ошибки сервера (`WRONG_PASSWORD`,
  `USER_NOT_FOUND`, 5xx без JSON) и неполные ответы, оффлайн-вход и UUID, проверка сессии через `GET /api/me`
  с `Authorization: Bearer`, истечение сессии, сетевые ошибки, локальный PNG-скин (сохранение `skin.png`, голова из
  лица и шляпы, 64×32, отказ для не-PNG/неверного размера без порчи кэша, пересборка и удаление устаревшей головы),
  выход с отзывом токена через `/api/logout`;
- `NetworkClientTest` — резервные HTTPS-порты Cloudflare для `*.workers.dev` (только https и порт 443,
  с сохранением пути/query), порядок маршрутов «прокси → напрямую → 2053/2083/2087/2096» для API аккаунтов и
  «напрямую → прокси» для остальных хостов, откат на прокси при сбое прямого подключения (mock HTTP-прокси);
- `ProxyConfigTest` — разбор адресов прокси (`host:port`, `http://`, `socks5://`), обход `localhost`/`127.*`/`::1`,
  шаблоны `NO_PROXY`, приоритет явного `-Dstoneawakening.proxy` и значение `direct`;
- `SkinImagesTest` — голова из лица и оверлея шляпы, вид скина спереди (64×64 и зеркалирование конечностей для
  64×32), масштаб без сглаживания, встроенный `default_skin.png`, понятные ошибки для пустого/не-PNG/неверного размера;
- `FileSyncServiceTest` — первичная загрузка, неизменные файлы, удаление только устаревших серверных файлов,
  защита личных файлов, `.disabled` (удаление и обновление), несовпадение SHA-256 и размера (3 попытки),
  кэш объектов по SHA-256, `filesRevision` в кэше, запрет `http://` для внешних хостов, path traversal, запрещённые
  корни, дубликаты, прогресс;
- `ModServiceTest` — метаданные NeoForge (`neoforge.mods.toml`), Fabric (`fabric.mod.json`), `MANIFEST.MF`,
  повреждённые jar, сортировка серверных/личных, `.jar ↔ .jar.disabled`, неизменность кэша при переключении,
  импорт личных модов перетаскиванием (`importPersonalMod`: добавление, идемпотентность, замена, снятие `.disabled`,
  отказ для не-JAR/пустых/повреждённых/отсутствующих файлов);
- `OfflineSkinServerTest` — метаданные, профиль, текстуры, `hasJoined`, `authserver/*`, fallback на `default_skin.png`;
- `LaunchServiceTest` — команда NeoForge (наследование, правила ОС, плейсхолдеры, classpath, нативы, authlib-injector),
  отсутствие ванильного client jar в `-cp` для `BootstrapLauncher`/`ModLauncher`, Maven-координаты, ошибки
  отсутствующих файлов, поиск профиля с другим именем папки, подстановка авто-объёма RAM в `-Xms`/`-Xmx`;
- `LauncherUpdaterTest` — PowerShell-скрипт тихой установки и перезапуска, экранирование кавычек, проверки
  manifest/URL/`launcherSha256`/размера/сигнатуры `MZ`, отказ при несовпадении SHA-256 и размера, имя файла,
  определение установленной копии по `unins000.exe` + `app\`;
- `HashesTest` — SHA-1 файлов и байтов, проверка формата SHA-1, SHA-256 и нормализация путей;
- `ManifestServiceTest` — разбор схемы 2 (`launcherSha256`, `launcherSize`, заметки, `filesRevision`, `size`),
  `isUpdateAvailable` и `isUpdateRequired` (`minLauncherVersion`), ошибки загрузки; `VersionComparatorTest`.

Дополнительно проверено вручную (Windows 11, JDK 21):

- `scripts\package.ps1` → `dist\StoneAwakening\StoneAwakening.exe` (с `runtime\bin\java.exe` и модулями для игры)
  запускается, сохраняет снимок окна и выходит с кодом 0;
- `scripts\build-installer.ps1` → `StoneAwakening-Setup-1.0.4.exe` (Inno Setup 6.7.4; сборка релизов в GitHub Actions), установка per-user в
  `%APPDATA%\StoneAwakening` без прав администратора, тихая установка `/VERYSILENT /CURRENTUSER`, запуск
  установленного `.exe`, снимок окна, тихое удаление;
- **реальная установка версии** через `GameInstallService` в отдельную папку: Minecraft 1.21.1 и NeoForge 21.1.269
  скачаны с серверов Mojang/Maven NeoForge (~156 с, ~790 МБ ресурсов), `inspect()` вернул `installed=true`,
  профиль `neoforge-21.1.269`, `missing=[]`; `LaunchService.prepare` собрал команду с `cpw.mods.bootstraplauncher.BootstrapLauncher`,
  `-p`/`--add-modules ALL-MODULE-PATH`, `--add-opens`/`--add-exports`, `--fml.neoForgeVersion 21.1.269`, `--fml.mcVersion 1.21.1`;
- **реальный запуск игры** этой командой: NeoForge 21.1.269 загрузил Minecraft 1.21.1, OpenGL/LWJGL и звук
  инициализированы, ресурсы и атласы построены, окно оставалось живым 40 секунд до принудительной остановки —
  ошибок модулей/classpath нет;
- **реальный запуск игры на встроенной runtime из `dist\StoneAwakening\runtime`** (после жалобы на
  `FindException: Module java.scripting not found, required by org.openjdk.nashorn`): ModLauncher 11.0.5 и
  NeoForge 21.1.269 стартуют, Minecraft 1.21.1 загружает ресурсы, LWJGL 3.3.3 и OpenAL (`Sound engine started`)
  инициализированы — в runtime добавлены `java.scripting`, `jdk.dynalink`, `java.compiler`, `java.instrument`,
  `java.rmi`, `java.sql`, `jdk.charsets`, `jdk.management`;
- 14 экранов интерфейса (`UiScreenshots`: главная с «Установить» и с «Играть», моды серверные/личные, настройки,
  скины, попап аккаунта, Crash Monitor, обновление, вход, заполненное поле пароля скрыто/показано, ошибка входа)
  сняты и сверены с новым оформлением (Russo One, кремовая рамка вокруг фона, вкладка «Скины» с drag & drop,
  кнопки Discord/Telegram в сайдбаре, карточки выбора языка, скрытия лаунчера в игре и ползунок RAM с «Авто»),
  лежат в `docs\screenshot.png`
  и `docs\screens\` (13 файлов);
- переключение языка «Русский ↔ English» в живом окне: экраны «Настройки», «Моды», «Скины» и главная
  перестраиваются на месте без потери аккаунта и вкладки, значения `language` сохраняются в
  `launcher_config.json` (`ru`/`en`) и применяются при следующем запуске; английская и русская вёрстка
  «Настроек» проверена по снимкам (включая режим «Авто» — «50% RAM · 8 GB» / «50% ОЗУ · 8 ГБ» на машине с 15,5 ГБ ОЗУ);
- `UiInteractionsQa` (64 проверки) — шрифт интерфейса Russo One, кремовая рамка 12 ед. вокруг фоновой картинки,
  кнопки Discord и Telegram в сайдбаре над «Настройками» и ссылки `AppConfig.DISCORD_URL`/`TELEGRAM_URL`,
  карточка сборки «NeoForge» / «1.21.1» (цвет при наведении не меняется, клик по стрелке открывает «Настройки»),
  переключатель «Скрывать лаунчер в игре» в «Настройках» (включён по умолчанию, выключение и повторное включение
  сохраняются в `launcher_config.json`),
  переключение кнопки
  «Установить» ↔ «Играть» (`PlayButton.IdleMode.INSTALL`/`PLAY`), фильтр никнейма (кириллица, пробелы, символы,
  лимит 16), сообщения валидации, «глазик» (клик по кнопке), синхронизация скрытого и видимого полей, отсутствие
  оффлайн-кнопки и наличие кнопки «Зарегистрироваться на сайте» с адресом `REGISTER_URL`, ошибка сервера и успешный
  вход через локальный mock Stone Awakening Accounts API, создание/удаление `session.json`, упрощённая вкладка
  «Скины» (зона `skins-drop-zone` с обработчиками drag & drop и клика, фильтр `.png`, применение
  `skin.png` → `head.png` → голова в шапке меню и превью, тосты об успехе и ошибке), вкладка «Моды»
  (скрытая подсветка зоны перетаскивания `mods-drop-overlay`, фильтр `.jar`, импорт личного мода перетаскиванием
  в `mods\` с тостом «добавлено 1, пропущено не-JAR 1», отклонение повреждённого `.jar` с окном ошибки),
  сохранение скина после выхода, выход из аккаунта;
- живое окно: ресайз за края и углы (E/S/NW/SE, ограничение 980×558), прозрачные скруглённые углы, разворот
  двойным кликом по фону и кнопкой, сворачивание окна, закрытие кнопкой, сохранение и восстановление размера;
- живой вход через настоящий `https://stone-awakening-accounts.bluescreen120.workers.dev`: временный аккаунт
  зарегистрирован через `/api/register`, затем кодом лаунчера выполнены `loginOnline` → `validateSession`
  (`GET /api/me`) → `logout` (токен отозван, `GET /api/me` вернул `401`) → повторный вход; временный аккаунт
  удалён через `/api/delete-account`, после чего вход по нему возвращает `404 USER_NOT_FOUND`.

## Безопасность

- Файловая синхронизация работает только по строгому белому списку и только в разрешённых корнях;
  файлы игрока не удаляются, не перемещаются и не перезаписываются.
- Пути из манифеста и кэша проходят валидацию (запрет `..`, абсолютных путей, недопустимых символов).
- Все скачанные серверные файлы проверяются по SHA-256 и размеру, установщик лаунчера — по `launcherSha256`,
  `launcherSize` и сигнатуре `MZ`; внешние URL допускаются только по `https://`.
- Ссылки на серверные файлы привязаны к commit SHA, а `manifest.json` и `launcher-release.json` генерируются
  GitHub Actions из репозитория обновлений; токены и секреты в публичных репозиториях не хранятся.
- Пароли не сохраняются на диск и не логируются; API аккаунтов хранит только PBKDF2-SHA256 хеши паролей
  (100 000 итераций, случайная соль), а сессии — SHA-256 хеши токенов со сроком жизни 30 дней.
- Токен сессии хранится только в `session.json` (если включено «Запомнить меня») и отзывается на сервере при выходе.
- Локальный скин проверяется до записи: сигнатура PNG, декодирование, размеры 64×64 или 64×32, лимит 512 КБ;
  `skin.png` и `head.png` записываются атомарно, битый файл не попадает в кэш.
- Локальный сервер скинов `OfflineSkinServer` слушает только loopback (`127.0.0.1`) и только на время запущенной игры;
  `authlib-injector` подключается к нему как `-javaagent` и наружу ничего не открывает.

## Примечания и ограничения

- Карточка сборки: крупно `NeoForge` (`AppConfig.DISPLAY_VERSION_TITLE`), мелко `1.21.1`
  (`AppConfig.DISPLAY_VERSION_SUBTITLE`). Лаунчер ищет профиль `NeoForge 1.21.1` (`AppConfig.TARGET_PROFILE_ID`),
  а при его отсутствии — профиль, созданный установщиком NeoForge (`neoforge-21.1.269`).
- Пока версия не установлена, кнопка запуска показывает «Установить» и запускает загрузку Minecraft 1.21.1 с серверов
  Mojang и установку NeoForge 21.1.269; после установки кнопка показывает «Играть». Для установки нужно подключение
  к интернету и около 1 ГБ свободного места (`assets` ~790 МБ, `libraries` ~150 МБ, версия ~26 МБ, установщик ~7 МБ);
  для самой игры после установки интернет не требуется.
- `authlib-injector` в поставку не входит: скачайте его скриптом `scripts\fetch-authlib.ps1` или вручную
  и положите в `payload\authlib-injector.jar` (рядом с `.exe`). Без него игра запускается, но скины не подгружаются.
- Аккаунт для входа в лаунчер регистрируется на сайте Stone Awakening (кнопка «Зарегистрироваться на сайте»
  открывает `https://honkytonko.github.io/stone-awakening/` в браузере) — отдельной регистрации в лаунчере нет;
  если ника нет в базе, сервер вернёт понятное сообщение с предложением зарегистрироваться.
- Сервер `play.stoneawakening.ru` и его режим проверки входа настраиваются отдельно; лаунчер передаёт ник,
  UUID `OfflinePlayer:<ник>` и токен сессии, а локальный скин из `cache\skin.png` отдаёт Yggdrasil-сервер.
- Скин — только локальный PNG: API сайта не хранит и не раздаёт скины, поэтому у каждого игрока свой файл
  `cache\skin.png` на этом компьютере; после смены скина перезапустите игру, чтобы текстура обновилась.
