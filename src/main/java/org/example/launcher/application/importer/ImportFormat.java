package org.example.launcher.application.importer;

/**
 * Формат источника импорта. Определяется по фактическому содержимому
 * (манифестам, метаданным лаунчеров), а не только по расширению файла.
 */
public enum ImportFormat {
    MODRINTH_MRPACK("Modrinth .mrpack", true),
    PRISM_INSTANCE("Prism Launcher / MultiMC", false),
    MODRINTH_APP("Modrinth App", false),
    CURSEFORGE_MANIFEST("CurseForge / manifest.json", false),
    GENERIC_ZIP("ZIP archive", false),
    GENERIC_FOLDER("Instance folder", false);

    private final String displayName;
    private final boolean archiveWithRemoteFiles;

    ImportFormat(String displayName, boolean archiveWithRemoteFiles) {
        this.displayName = displayName;
        this.archiveWithRemoteFiles = archiveWithRemoteFiles;
    }

    public String displayName() {
        return displayName;
    }

    /** Нужно ли скачивать файлы по внешним ссылкам манифеста. */
    public boolean archiveWithRemoteFiles() {
        return archiveWithRemoteFiles;
    }
}
