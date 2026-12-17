package org.example.launcher.application.importer;

import org.example.launcher.domain.model.ModLoaderType;

/**
 * Краткое описание найденного корня сборки внутри архива или папки.
 * Нужно, когда в одном источнике несколько независимых сборок.
 *
 * @param root            путь корня относительно рабочей папки сессии
 *                        (пустая строка — сам корень источника)
 * @param name            предполагаемое имя
 * @param format          определённый формат
 * @param minecraftVersion найденная версия Minecraft (может быть пустой)
 * @param loaderType      найденный загрузчик (может быть {@code null})
 * @param loaderVersion   найденная версия загрузчика (может быть пустой)
 */
public record ImportCandidate(
        String root,
        String name,
        ImportFormat format,
        String minecraftVersion,
        ModLoaderType loaderType,
        String loaderVersion) {

    public ImportCandidate {
        root = root == null ? "" : root;
        name = name == null || name.isBlank() ? "Minecraft" : name;
        format = format == null ? ImportFormat.GENERIC_FOLDER : format;
        minecraftVersion = minecraftVersion == null ? "" : minecraftVersion;
        loaderVersion = loaderVersion == null ? "" : loaderVersion;
    }

    public boolean needsManualLoader() {
        if (loaderType == null) {
            return true;
        }
        return loaderType != ModLoaderType.VANILLA
                && (loaderVersion.isBlank());
    }

    public String summary() {
        String loader = loaderType == null
                ? "загрузчик неизвестен"
                : loaderType == ModLoaderType.VANILLA
                        ? "Vanilla"
                        : loaderType.displayName()
                                + (loaderVersion.isBlank()
                                        ? "" : " " + loaderVersion);
        String mc = minecraftVersion.isBlank() ? "MC ?" : "MC " + minecraftVersion;
        return name + " — " + mc + ", " + loader;
    }
}
