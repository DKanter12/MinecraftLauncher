package org.example.launcher.application.importer;

import java.util.List;
import java.util.Objects;

import org.example.launcher.domain.model.ModLoaderType;

/**
 * Результат анализа источника импорта для предпросмотра.
 * <p>
 * Содержит только данные, без открытых файловых дескрипторов; сами
 * временные файлы принадлежат {@link ImportSession} и удаляются при
 * его закрытии.
 */
public record ImportAnalysis(
        java.nio.file.Path source,
        ImportFormat format,
        String packRoot,
        String contentRoot,
        boolean copyContent,
        String name,
        String version,
        String description,
        byte[] iconBytes,
        String iconExtension,
        String minecraftVersion,
        ModLoaderType loaderType,
        String loaderVersion,
        boolean loaderVersionKnown,
        List<String> components,
        List<ImportCandidate> candidates,
        int modCount,
        int configCount,
        int worldCount,
        int fileCount,
        long totalBytes,
        int remoteFileCount,
        int overrideFileCount,
        int optionalSkippedCount,
        boolean serverOverridesPresent,
        List<String> warnings,
        List<String> criticalErrors) {

    public ImportAnalysis {
        Objects.requireNonNull(source, "source");
        format = format == null ? ImportFormat.GENERIC_FOLDER : format;
        packRoot = packRoot == null ? "" : packRoot;
        contentRoot = contentRoot == null ? "" : contentRoot;
        name = name == null ? "" : name;
        version = version == null ? "" : version;
        description = description == null ? "" : description;
        iconExtension = iconExtension == null || iconExtension.isBlank()
                ? "png" : iconExtension.toLowerCase(java.util.Locale.ROOT);
        minecraftVersion = minecraftVersion == null ? "" : minecraftVersion.trim();
        loaderVersion = loaderVersion == null ? "" : loaderVersion.trim();
        components = components == null ? List.of() : List.copyOf(components);
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        criticalErrors = criticalErrors == null
                ? List.of() : List.copyOf(criticalErrors);
    }

    @Override
    public byte[] iconBytes() {
        return iconBytes == null ? null : iconBytes.clone();
    }

    public boolean hasIcon() {
        return iconBytes != null && iconBytes.length > 0;
    }

    public boolean ambiguous() {
        return candidates.size() > 1;
    }

    public boolean hasCriticalErrors() {
        return !criticalErrors.isEmpty();
    }

    public boolean needsManualMinecraftVersion() {
        return minecraftVersion.isBlank();
    }

    /**
     * Требуется ли ручной выбор загрузчика/его версии. Никогда не
     * подставляем случайную версию загрузчика: если семество или версия
     * не определены, пользователь выбирает их явно.
     */
    public boolean needsManualLoader() {
        if (loaderType == null) {
            return true;
        }
        if (loaderType == ModLoaderType.VANILLA) {
            return false;
        }
        return !loaderVersionKnown || loaderVersion.isBlank();
    }

    public ImportAnalysis withCandidateRoot(String root) {
        // Полный пересчёт делает ImportSession; здесь только копия
        // для безопасного обновления списка кандидатов.
        return new ImportAnalysis(source, format, root == null ? "" : root,
                contentRoot, copyContent, name, version, description,
                iconBytes, iconExtension, minecraftVersion, loaderType,
                loaderVersion, loaderVersionKnown, components, candidates,
                modCount, configCount, worldCount, fileCount, totalBytes,
                remoteFileCount, overrideFileCount, optionalSkippedCount,
                serverOverridesPresent, warnings, criticalErrors);
    }

    /** Copy of this analysis carrying the candidate list for preview selection. */
    public ImportAnalysis withCandidates(List<ImportCandidate> newCandidates) {
        return new ImportAnalysis(source, format, packRoot, contentRoot,
                copyContent, name, version, description, iconBytes,
                iconExtension, minecraftVersion, loaderType, loaderVersion,
                loaderVersionKnown, components, newCandidates,
                modCount, configCount, worldCount, fileCount, totalBytes,
                remoteFileCount, overrideFileCount, optionalSkippedCount,
                serverOverridesPresent, warnings, criticalErrors);
    }
}
