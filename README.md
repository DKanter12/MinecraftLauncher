# MDD Launcher

Десктопный лаунчер Minecraft (JavaFX): сборки Vanilla / Fabric / Forge / NeoForge / Quilt,
импорт `.mrpack`, аккаунты offline и Ely.by, установка Java, проверка целостности,
самообновление, RU/EN интерфейс, темы оформления.

## Требования

- **JDK 17** (например, `C:\Program Files\Java\jdk-17`).
  Gradle 8.5 не работает на более новых JDK — переменную `JAVA_HOME` нужно указывать явно.
- Windows (для `desktopPackage` / jpackage).

## Запуск как приложение

Собрать standalone-приложение `MDD.exe` (app-image, с иконкой, без консоли):

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
.\gradlew.bat desktopPackage
```

Готовое приложение: `build\dist\MDD\MDD.exe` — можно запускать двойным
кликом или ярлыком с рабочего стола. Папку `build\dist\MDD` можно копировать
на другие машины целиком.

## Темы интерфейса

В настройках лаунчера:

- **Стандартная** — тёмно-зелёная тема по умолчанию.
- **Своя** — строится из двух цветов: **фона** и **акцента** (пикеры
  цвета). Остальные ~40 оттенков палитры (поверхности, границы, тексты,
  варианты акцента) вычисляются автоматически: тёмный фон даёт светлые
  поверхности, светлый — тёмные; текст всегда контрастен фону. Под
  превью-полоской видно, как будет выглядеть тема.
- Применяется сразу ко всем окнам, выбор сохраняется (в
  `launcher_preferences.json`: `theme`, `customThemeBg`,
  `customThemeAccent`).

## Выпуск обновления

1. Поднимите `version` в `launcher-version.json`.
2. Соберите пакет:

   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
   .\gradlew.bat launcherUpdatePackage
   ```

   Готовый ZIP: `build\updates\launcher-<version>.zip`; задача печатает
   его SHA-256 и размер.
3. Скопируйте ZIP в `updates\` под **новым уникальным именем**, например
   `updates\launcher-1.1-r2.zip` (добавляйте `-r2`, `-r3`, … при каждой
   пересборке). Не перезаписывайте уже опубликованный файл: GitHub отдаёт
   raw-файлы через кеш и некоторое время может возвращать старую версию по
   тому же пути.
4. В `launcher-version.json` укажите URL вида
   `https://raw.githubusercontent.com/DKanter12/MinecraftLauncher/refs/heads/main/updates/launcher-1.1-r2.zip`,
   а также `package.sha256` и `package.size` из вывода задачи.
5. Закоммитьте и запушьте `launcher-version.json` и ZIP.

Для raw-ссылок на новые ZIP используйте форму `refs/heads/main`:
короткий путь `.../main/...` для только что загруженных больших файлов
может временно отдавать 404.

## Как устанавливаются обновления

При каждом запуске лаунчер сам проверяет `launcher-version.json` в ветке
main. Если версия новее, он в фоне скачивает ZIP, проверяет SHA-256,
распаковывает его и запускает обновляльщик: тот ждёт выхода лаунчера,
копирует файлы поверх папки приложения, записывает новый `version.txt`
и перезапускает лаунчер. Никаких кнопок нажимать не нужно.

Если лаунчер запущен из IDE/Gradle, заменять файлы на месте нечего.
Тогда скачанное обновление раскладывается в стабильную портативную
копию (`%LOCALAPPDATA%\MDDLauncher` на Windows), и лаунчер
перезапускается уже из неё — тоже без ручного копирования. Версия
портативной копии запоминается, поэтому повторно то же обновление
не скачивается.

Окно обновления с кнопками остаётся только на случай ошибки
скачивания или применения.

## Запуск в режиме разработки

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
.\gradlew.bat run
```

## Тесты

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
.\gradlew.bat test
```

## Где хранятся данные

Всё в `~/.minecraft`:

- `instances.json`, `launcher_profiles.json`, `launcher_preferences.json`, `server_session.json`;
- сборки: `profiles/<loader>-<mc>/<name>/`;
- общие каталоги: `versions/`, `libraries/`, `assets/`, `natives/`, `java-runtimes/`.
