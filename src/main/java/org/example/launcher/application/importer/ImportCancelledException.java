package org.example.launcher.application.importer;

/**
 * Внутренний сигнал отмены импорта: прерывает циклы копирования/загрузки
 * и разворачивается в отчёт со статусом CANCELLED.
 */
final class ImportCancelledException extends RuntimeException {

    ImportCancelledException() {
        super("Import cancelled");
    }
}
