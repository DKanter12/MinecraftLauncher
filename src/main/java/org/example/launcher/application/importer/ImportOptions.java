package org.example.launcher.application.importer;

/**
 * Параметры запуска импорта, выбранные в окне предпросмотра.
 *
 * @param name              отображаемое имя новой сборки (пустое — из анализа)
 * @param candidateRoot     выбранный корень при нескольких кандидатах (может быть пустым)
 * @param loaderType        ручной выбор загрузчика (может быть {@code null})
 * @param loaderVersion     ручной выбор версии загрузчика (может быть пустым)
 * @param minecraftVersion  ручной выбор версии Minecraft (может быть пустым)
 * @param duplicatePolicy   что делать при совпадении имени с существующей сборкой
 */
public record ImportOptions(
        String name,
        String candidateRoot,
        org.example.launcher.domain.model.ModLoaderType loaderType,
        String loaderVersion,
        String minecraftVersion,
        DuplicatePolicy duplicatePolicy) {

    public enum DuplicatePolicy {
        /** Не перезаписывать и не создавать: вернуть критическую ошибку. */
        FAIL,
        /** Создать сборку с уникальным именем-суффиксом (только после подтверждения). */
        AUTO_RENAME
    }

    public ImportOptions {
        name = name == null ? "" : name.trim();
        candidateRoot = candidateRoot == null ? "" : candidateRoot.trim();
        loaderVersion = loaderVersion == null ? "" : loaderVersion.trim();
        minecraftVersion = minecraftVersion == null
                ? "" : minecraftVersion.trim();
        duplicatePolicy = duplicatePolicy == null
                ? DuplicatePolicy.FAIL : duplicatePolicy;
    }

    public static ImportOptions defaults() {
        return new ImportOptions("", "", null, "", "", DuplicatePolicy.FAIL);
    }

    public static ImportOptions forName(String name) {
        return new ImportOptions(name, "", null, "", "", DuplicatePolicy.FAIL);
    }
}
