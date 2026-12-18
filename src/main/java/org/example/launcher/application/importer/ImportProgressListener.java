package org.example.launcher.application.importer;

/**
 * Уведомления о смене этапа импорта (для окна импорта).
 */
@FunctionalInterface
public interface ImportProgressListener {

    ImportProgressListener NONE = (stage, message) -> { };

    void onStage(ImportStage stage, String message);

    default void onDetail(String message) {
        onStage(null, message);
    }
}
