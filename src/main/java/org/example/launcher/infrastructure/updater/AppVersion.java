package org.example.launcher.infrastructure.updater;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;

/**
 * Собственная версия лаунчера: что сейчас запущено и как она
 * соотносится с публикуемой в ветке main.
 * <p>
 * Запущенная версия берётся из {@code version.txt} рядом с
 * приложением (записывается обновляльщиком при каждом применении) и откатывается
 * к встроенной версии {@link #BUILT_IN} для запусков при разработке.
 */
public final class AppVersion {

    /**
     * Версия для запусков из IDE/Gradle, когда рядом с приложением нет
     * version.txt. В установленной сборке актуальная версия пишется в
     * version.txt (её обновляет и апдейтер).
     */
    public static final String BUILT_IN = "v1.0";

    private AppVersion() {
    }

    /** @return запущенная версия лаунчера. */
    public static String current() {
        String installed = markerVersion(appHome());
        if (installed != null) {
            return installed;
        }
        // Запуск из IDE/Gradle: версией считаем установленную портативную
        // копию — иначе одно и то же обновление скачивалось бы при каждом
        // старте, даже когда оно уже установлено.
        return PortableUpdateInstaller.installedVersion().orElse(BUILT_IN);
    }

    private static String markerVersion(Path home) {
        if (home == null) {
            return null;
        }
        try {
            Path marker = home.resolve("version.txt");
            if (Files.isRegularFile(marker)) {
                String version = Files.readString(marker).trim();
                if (!version.isEmpty()) {
                    return version;
                }
            }
        } catch (Exception ignored) {
            // откат к встроенной версии
        }
        return null;
    }

    /**
     * @return домашний каталог приложения (папка с запущенным jar или образом установки),
     *         или {@code null}, когда его нельзя определить (напр. запуски из IDE/Gradle)
     */
    public static Path appHome() {
        try {
            Path code = Paths.get(AppVersion.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
            if (Files.isRegularFile(code)) {
                Path dir = code.getParent();
                if (dir == null) {
                    return null;
                }
                // jpackage app-image: <home>/app/<jar>, <home>/runtime,
                // <home>/MDD.exe. Домашним каталогом считается <home>,
                // иначе апдейтер копировал бы файлы внутрь app/.
                if ("app".equals(dir.getFileName().toString())) {
                    Path home = dir.getParent();
                    if (home != null && (looksLikeAppImage(home)
                            || PortableUpdateInstaller
                                    .isPortableLayout(home))) {
                        return home;
                    }
                }
                // installDist: <home>/lib/<jar> + <home>/bin/*.bat
                if ("lib".equals(dir.getFileName().toString())
                        && dir.getParent() != null
                        && Files.isDirectory(dir.getParent().resolve("bin"))) {
                    return dir.getParent();
                }
                return dir;
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /** jpackage app-image: рядом есть runtime/ и хотя бы один .exe. */
    private static boolean looksLikeAppImage(Path home) {
        if (Files.isDirectory(home.resolve("runtime"))) {
            return true;
        }
        try (var stream = Files.list(home)) {
            return stream.anyMatch(path -> Files.isRegularFile(path)
                    && path.getFileName().toString().toLowerCase(Locale.ROOT)
                            .endsWith(".exe"));
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Сравнивает версии с разделителями точка/дефис, допуская ведущий
     * {@code v} ({@code v1.10} &gt; {@code 1.9.0} &gt;
     * {@code 1.0-SNAPSHOT}).
     *
     * @return отрицательное, если {@code a} старее, ноль при равенстве,
     *         положительное, если {@code a} новее
     */
    public static int compare(String a, String b) {
        String[] partsA = split(a);
        String[] partsB = split(b);
        int len = Math.max(partsA.length, partsB.length);
        for (int i = 0; i < len; i++) {
            String segA = i < partsA.length ? partsA[i] : "0";
            String segB = i < partsB.length ? partsB[i] : "0";
            int cmp = compareSegment(segA, segB);
            if (cmp != 0) {
                return cmp;
            }
        }
        return 0;
    }

    /** @return true, если {@code candidate} строго новее. */
    public static boolean isNewer(String candidate, String current) {
        return compare(candidate, current) > 0;
    }

    private static String[] split(String version) {
        if (version == null) {
            return new String[0];
        }
        String clean = version.trim();
        if (clean.startsWith("v") || clean.startsWith("V")) {
            clean = clean.substring(1);
        }
        if (clean.isEmpty()) {
            return new String[0];
        }
        return clean.split("[.\\-]");
    }

    private static int compareSegment(String a, String b) {
        boolean numericA = isNumeric(a);
        boolean numericB = isNumeric(b);
        if (numericA && numericB) {
            return Long.compare(Long.parseLong(a), Long.parseLong(b));
        }
        if (numericA != numericB) {
            // Простое число бьёт тег: 1.0 > 1.0-SNAPSHOT,
            // а 1.0.1 > 1.0 сохраняется за счёт недостающего «0».
            return numericA ? 1 : -1;
        }
        return a.compareTo(b);
    }

    private static boolean isNumeric(String segment) {
        if (segment.isEmpty()) {
            return false;
        }
        for (int i = 0; i < segment.length(); i++) {
            char c = segment.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }
}
