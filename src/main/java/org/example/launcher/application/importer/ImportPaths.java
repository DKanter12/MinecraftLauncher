package org.example.launcher.application.importer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import org.example.launcher.domain.model.ModLoaderType;
import org.example.launcher.infrastructure.filesystem.FileSystemBuildRepository;

/**
 * Безопасные файловые операции импорта: проверка относительных путей
 * (защита от zip-slip/path traversal), дайджесты, служебные имена.
 * Все методы работают только на чтение исходника и запись в целевой
 * каталог нового инстанса; исходные файлы никогда не изменяются.
 */
final class ImportPaths {

    private ImportPaths() {
    }

    /**
     * Проверяет, что относительный путь из архива/манифеста безопасен:
     * не абсолютный, без {@code ..}, двоеточий и обратных слэшей,
     * не пустой. Возвращает нормализованный путь с {@code /}.
     */
    static String validateRelative(String raw) throws ImportException {
        if (raw == null) {
            throw new ImportException("Unsafe path in archive: <null>");
        }
        String normalized = raw.replace('\\', '/').trim();
        if (normalized.isEmpty() || normalized.startsWith("/")
                || normalized.endsWith("/") || normalized.contains(":")
                || normalized.indexOf('\0') >= 0) {
            throw new ImportException("Unsafe path in archive: " + raw);
        }
        for (String part : normalized.split("/")) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) {
                throw new ImportException("Unsafe path in archive: " + raw);
            }
        }
        return normalized;
    }

    /**
     * Разрешает относительный путь внутри {@code base} с защитой от
     * выхода за пределы каталога. Создаёт родительские каталоги.
     */
    static Path safeResolve(Path base, String relative) throws IOException {
        String normalized = validateRelative(relative);
        Path root = base.toAbsolutePath().normalize();
        Path resolved = root.resolve(normalized).normalize();
        if (!resolved.startsWith(root)) {
            throw new IOException("Unsafe path: " + relative);
        }
        Path parent = resolved.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        return resolved;
    }

    /** Проверяет, что путь лежит внутри каталога (после нормализации). */
    static Path requireInside(Path root, Path path) throws IOException {
        Path normalizedRoot = root.toAbsolutePath().normalize();
        Path normalized = path.toAbsolutePath().normalize();
        if (!normalized.startsWith(normalizedRoot)) {
            throw new IOException("Path escapes target folder: " + path);
        }
        return normalized;
    }

    static String digest(Path file, String algorithm) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance(algorithm);
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("Digest unavailable: " + algorithm, e);
        }
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /** Удаляет временную рабочую папку сессии; ошибки удаления игнорируются. */
    static void deleteRecursively(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file,
                                                 BasicFileAttributes attrs) {
                    try {
                        Files.deleteIfExists(file);
                    } catch (IOException ignored) {
                        // временный файл мог остаться занятым — не критично
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir,
                                                          IOException exc) {
                    try {
                        Files.deleteIfExists(dir);
                    } catch (IOException ignored) {
                        // не критично для завершения импорта
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file,
                                                        IOException exc) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ignored) {
            // очистка временной папки не должна ломать результат
        }
    }

    static boolean hasAnyFile(Path dir) {
        if (dir == null || !Files.isDirectory(dir)) {
            return false;
        }
        try (var stream = Files.walk(dir, 4)) {
            return stream.anyMatch(Files::isRegularFile);
        } catch (IOException e) {
            return false;
        }
    }

    static long sizeOf(Path file) {
        try {
            return Files.isRegularFile(file) ? Files.size(file) : 0;
        } catch (IOException e) {
            return 0;
        }
    }

    static String categoryOf(String relative) {
        String normalized = relative.replace('\\', '/');
        String top = normalized.contains("/")
                ? normalized.substring(0, normalized.indexOf('/'))
                : normalized;
        return switch (top.toLowerCase(Locale.ROOT)) {
            case "mods" -> "mods";
            case "config", "defaultconfigs" -> "config";
            case "saves" -> "worlds";
            case "resourcepacks" -> "resourcepacks";
            case "shaderpacks" -> "shaderpacks";
            case "datapacks" -> "datapacks";
            default -> "other";
        };
    }

    /**
     * Критичные для сборки области: ошибка копирования файла из них
     * помечается как критическая, остальные неизвестные файлы —
     * некритическим замечанием.
     */
    static boolean isCorePath(String relative) {
        String normalized = relative.replace('\\', '/').toLowerCase(Locale.ROOT);
        String top = normalized.contains("/")
                ? normalized.substring(0, normalized.indexOf('/'))
                : normalized;
        return switch (top) {
            case "mods", "config", "defaultconfigs", "saves",
                    "resourcepacks", "shaderpacks", "datapacks",
                    "options.txt", "servers.dat", "optionsshaders.txt" -> true;
            default -> false;
        };
    }

    /**
     * Безопасное имя папки для предпросмотра (та же логика очистки,
     * что и в репозитории сборок, но без создания каталога).
     */
    static String sanitizeFolderName(String name) {
        if (name == null) {
            return "";
        }
        String cleaned = name.strip()
                .replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", "");
        cleaned = cleaned.strip().replaceAll("[. ]+$", "");
        if (cleaned.isEmpty() || cleaned.equals(".") || cleaned.equals("..")) {
            return "";
        }
        return cleaned;
    }

    /** Предполагаемый путь установки для предпросмотра. */
    static String proposedFolder(ModLoaderType loaderType,
                                 String minecraftVersion,
                                 String name) {
        String group = FileSystemBuildRepository.versionGroup(
                loaderType, minecraftVersion == null ? "" : minecraftVersion);
        String leaf = sanitizeFolderName(name);
        if (leaf.isEmpty()) {
            leaf = "profile";
        }
        return "profiles/" + group + "/" + leaf;
    }

    static String extensionOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        for (String ext : new String[]{"png", "jpg", "jpeg", "webp", "gif"}) {
            if (lower.endsWith("." + ext)) {
                return ext;
            }
        }
        return "";
    }

    static boolean isImageName(String name) {
        return !extensionOf(name).isEmpty();
    }

    static boolean isHttpUrl(String url) {
        if (url == null) {
            return false;
        }
        String lower = url.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(Objects.requireNonNull(message));
        }
    }

    /**
     * Top-level names that are launcher/runtime data rather than pack content.
     * They are skipped when copying a whole instance folder so that a generic
     * game directory does not drag huge shared caches and logs into a fresh
     * isolated instance. Anything else (including unknown user folders) is
     * copied as-is.
     */
    private static final java.util.Set<String> RUNTIME_SKIP_TOP = java.util.Set.of(
            "versions", "libraries", "assets", "natives", "logs",
            "crash-reports", "webcache", ".mixin.out", "__MACOSX",
            "server-overrides", "launcher_profiles.json",
            "launcher_accounts.json", "launcher_profiles_microsoft_store.json",
            "usercache.json", "usernamecache.json");

    /**
     * Whether a relative path under the content root is skipped by both the
     * analyzer counters and the copier.
     *
     * @param relative         path with {@code /} separators
     * @param excludedTopLevel extra top-level names (consumed launcher
     *                         metadata files) excluded for this import
     */
    static boolean isExcludedPath(String relative, java.util.Set<String> excludedTopLevel) {
        if (relative == null || relative.isBlank()) {
            return false;
        }
        String normalized = relative.replace('\\', '/');
        String top = normalized.contains("/")
                ? normalized.substring(0, normalized.indexOf('/'))
                : normalized;
        if (excludedTopLevel != null && (excludedTopLevel.contains(normalized)
                || excludedTopLevel.contains(top))) {
            return true;
        }
        if (RUNTIME_SKIP_TOP.contains(top)) {
            return true;
        }
        String leaf = normalized.contains("/")
                ? normalized.substring(normalized.lastIndexOf('/') + 1)
                : normalized;
        return leaf.equals(".DS_Store") || leaf.equalsIgnoreCase("Thumbs.db");
    }

    static Set<String> defaultExcludedTopLevel() {
        return new java.util.LinkedHashSet<>();
    }

    /** Canonical component token for a profile/analysis preview. */
    static List<String> componentsOf(String minecraftVersion,
                                     ModLoaderType loaderType,
                                     String loaderVersion) {
        List<String> result = new java.util.ArrayList<>();
        if (minecraftVersion != null && !minecraftVersion.isBlank()) {
            result.add("minecraft:" + minecraftVersion.trim());
        }
        if (loaderType != null && loaderType != ModLoaderType.VANILLA
                && loaderVersion != null && !loaderVersion.isBlank()) {
            result.add(loaderType.name().toLowerCase(Locale.ROOT) + ":"
                    + loaderVersion.trim());
        }
        return result;
    }
}
