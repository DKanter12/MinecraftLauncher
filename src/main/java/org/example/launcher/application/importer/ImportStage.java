package org.example.launcher.application.importer;

/**
 * Этап импорта, о котором уведомляется окно импорта.
 */
public enum ImportStage {
    SOURCE,
    ANALYZING,
    PREVIEW,
    INSTALLING_VERSION,
    DOWNLOADING,
    COPYING,
    COMPLETE,
    CANCELLED,
    ERROR
}
