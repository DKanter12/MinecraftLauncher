package org.example.launcher.infrastructure.updater;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Портативная установка лаунчера для запусков из IDE/Gradle.
 * <p>
 * При обычном запуске обновление ставится поверх домашнего каталога
 * приложения ({@link UpdateApplier}). Но когда лаунчер запущен из классов
 * Gradle, заменять на месте нечего: такого каталога ещё нет. В этом случае
 * скачанное обновление раскладывается в стабильную пользовательскую папку
 * ({@code %LOCALAPPDATA%\MDDLauncher} на Windows) и лаунчер перезапускается
 * уже из неё — пользователю не нужно копировать файлы вручную.
 * <p>
 * Раскладка портативной копии повторяет пакет обновления:
 * {@code <home>/app/*.jar} и {@code <home>/version.txt}. Запуск идёт через
 * {@code javaw -cp "<home>/app/*" org.example.launcher.app.DesktopLauncher},
 * поэтому копия не зависит от IDE и работает без установки.
 */
public final class PortableUpdateInstaller {

    /** Каталог с jar-файлами лаунчера и JavaFX. */
    public static final String APP_DIR = "app";
    /** Маркер установленной версии. */
    public static final String VERSION_FILE = "version.txt";
    /** Скрипт запуска портативной копии. */
    public static final String LAUNCHER_SCRIPT = "MDD.bat";
    /** Стартовый класс: не наследует {@code Application}, поэтому годится для classpath. */
    private static final String MAIN_CLASS =
            "org.example.launcher.app.DesktopLauncher";

    private PortableUpdateInstaller() {
    }

    /**
     * Стабильный домашний каталог портативной копии. Переопределяется
     * системным свойством {@code mdd.portableHome} (используется тестами).
     */
    public static Path portableHome() {
        String override = System.getProperty("mdd.portableHome");
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        String os = System.getProperty("os.name", "")
                .toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            String localAppData = System.getenv("LOCALAPPDATA");
            if (localAppData != null && !localAppData.isBlank()) {
                return Path.of(localAppData, "MDDLauncher");
            }
            return Path.of(System.getProperty("user.home"),
                    "MDDLauncher");
        }
        if (os.contains("mac")) {
            return Path.of(System.getProperty("user.home"), "Library",
                    "Application Support", "MDDLauncher");
        }
        String dataHome = System.getenv("XDG_DATA_HOME");
        if (dataHome != null && !dataHome.isBlank()) {
            return Path.of(dataHome, "MDDLauncher");
        }
        return Path.of(System.getProperty("user.home"), ".local", "share",
                "MDDLauncher");
    }

    /**
     * @return true, если каталог — готовая портативная копия:
     *         {@code app/*.jar} и {@code version.txt}.
     */
    public static boolean isPortableLayout(Path root) {
        if (root == null) {
            return false;
        }
        Path appDir = root.resolve(APP_DIR);
        return Files.isRegularFile(root.resolve(VERSION_FILE))
                && Files.isDirectory(appDir)
                && containsJar(appDir);
    }

    /** @return версия установленной портативной копии, если она есть. */
    public static Optional<String> installedVersion() {
        Path home = portableHome();
        if (!isPortableLayout(home)) {
            return Optional.empty();
        }
        try {
            String version = Files.readString(home.resolve(VERSION_FILE)).trim();
            return version.isEmpty() ? Optional.empty() : Optional.of(version);
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /** @return true, если подготовленное обновление можно установить. */
    public static boolean isInstallable(Path stageDir) {
        if (stageDir == null) {
            return false;
        }
        Path appDir = stageDir.resolve(APP_DIR);
        return Files.isDirectory(appDir) && containsJar(appDir);
    }

    /**
     * Раскладывает подготовленное обновление в портативную копию,
     * перезаписывая {@code app/} и {@code version.txt}. Посторонние файлы
     * (например, {@code bin/} со скриптом запуска) сохраняются.
     *
     * @return домашний каталог портативной копии
     */
    public static Path install(Path stageDir, String version)
            throws IOException {
        if (!isInstallable(stageDir)) {
            throw new IOException(
                    "Update package has no app/*.jar: " + stageDir);
        }
        Path home = portableHome();
        Files.createDirectories(home);
        copyTree(stageDir, home);
        Files.writeString(home.resolve(VERSION_FILE),
                version + System.lineSeparator());
        writeLauncherScript(home);
        return home;
    }

    /** Путь к скрипту запуска портативной копии. */
    public static Path launcherScript(Path home) {
        return home.resolve("bin").resolve(LAUNCHER_SCRIPT);
    }

    /** Создаёт {@code bin/MDD.bat} для запуска без консольного окна. */
    public static void writeLauncherScript(Path home) throws IOException {
        Path script = launcherScript(home);
        Path parent = script.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        String content = "@echo off\r\n"
                + "cd /d \"" + home + "\"\r\n"
                + "start \"\" \"" + javaExecutable() + "\" -cp \""
                + home.resolve(APP_DIR) + "\\*\" " + MAIN_CLASS
                + " %*\r\n";
        Files.writeString(script, content);
    }

    /**
     * Команда запуска портативной копии — используется и скриптом
     * обновляльщика после перезаписи файлов.
     */
    public static List<String> launchCommand(Path home) {
        List<String> command = new ArrayList<>();
        command.add(javaExecutable());
        command.add("-cp");
        // «*» нельзя передать через Path.resolve: на Windows это
        // недопустимый символ пути, поэтому classpath собирается строкой.
        command.add(home.resolve(APP_DIR).toString()
                + java.io.File.separator + "*");
        command.add(MAIN_CLASS);
        return command;
    }

    /** Запускает установленную копию отдельным процессом. */
    public static void launch(Path home) throws IOException {
        new ProcessBuilder(launchCommand(home))
                .directory(home.toFile())
                .start();
    }

    private static boolean containsJar(Path dir) {
        try (var stream = Files.list(dir)) {
            return stream.anyMatch(path -> Files.isRegularFile(path)
                    && path.getFileName().toString()
                            .toLowerCase(Locale.ROOT).endsWith(".jar"));
        } catch (IOException e) {
            return false;
        }
    }

    private static void copyTree(Path source, Path target) throws IOException {
        try (var stream = Files.walk(source)) {
            for (Path path : stream.toList()) {
                Path relative = source.relativize(path);
                if (relative.toString().isEmpty()) {
                    continue;
                }
                Path destination = target.resolve(relative.toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(destination);
                    continue;
                }
                Path parent = destination.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.copy(path, destination,
                        StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /**
     * @return javaw рядом с текущей JVM (чтобы портативная копия
     *         запускалась без консоли), иначе java, иначе {@code java}
     *         из PATH
     */
    private static String javaExecutable() {
        Path bin = Path.of(System.getProperty("java.home"), "bin");
        for (String name : List.of("javaw.exe", "javaw", "java.exe", "java")) {
            Path candidate = bin.resolve(name);
            if (Files.isRegularFile(candidate)) {
                return candidate.toString();
            }
        }
        return "java";
    }
}
