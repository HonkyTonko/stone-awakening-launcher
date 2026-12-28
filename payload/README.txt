Содержимое папки payload
=======================

Файлы из этой папки scripts\build-installer.ps1 упаковывает в установщик, а
scripts\package.ps1 -WithPayload копирует в портативную сборку dist\StoneAwakening.
После установки они лежат в C:\Program Files\StoneAwakening рядом с StoneAwakening.exe
и используются лаунчером напрямую (лаунчер НЕ перекачивает их заново).

Что положить сюда:

1. authlib-injector.jar
   Скачайте последний релиз authlib-injector (файл authlib-injector-<версия>.jar)
   со страницы https://github.com/yushijinhun/authlib-injector/releases
   и переименуйте в authlib-injector.jar.
   Автоматически: .\scripts\fetch-authlib.ps1
   Без него лаунчер запустит игру, но скины в игре отображаться не будут.

2. assets\
   Готовая папка ресурсов Minecraft 1.21.1 (indexes\, objects\, ...).
   Можно скопировать из официального .minecraft\assets или из существующей сборки.

3. libraries\
   Готовые библиотеки Minecraft 1.21.1 и NeoForge 21.1.x.

4. versions\
   Должны быть:
     versions\1.21.1\1.21.1.json
     versions\1.21.1\1.21.1.jar
     versions\NeoForge 1.21.1\NeoForge 1.21.1.json
   Папка NeoForge-профиля может называться иначе (например, neoforge-21.1.1-custom):
   лаунчер найдёт NeoForge-профиль для 1.21.1 по содержимому versions\*\*.json.
   Главное, чтобы в профиле был "inheritsFrom": "1.21.1" и корректный mainClass.

Примечания:
- Лаунчер ищет assets\, libraries\, versions\ сначала рядом с .exe (в папке установки),
  затем в %APPDATA%\.stoneawakening. Если папок рядом с .exe нет, их можно положить
  в %APPDATA%\.stoneawakening.
- Пользовательские данные (моды, конфиги, миры, session.json, server_files_cache.json)
  всегда хранятся в %APPDATA%\.stoneawakening и при обновлении/удалении лаунчера не трогаются.
- Если payload пуст, установщик всё равно соберётся: лаунчер установится и запустится,
  но при нажатии «Играть» сообщит, каких файлов не хватает.
