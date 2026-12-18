package org.example.launcher.application.importer;

import java.util.Objects;

/**
 * Замечание или ошибка импорта. Критические ошибки делают импорт
 * неуспешным, некритические (WARNING/INFO) сохраняются в отчёте и
 * позволяют продолжить импорт всего, что удалось перенести.
 */
public record ImportIssue(Severity severity, String message, String path) {

    public enum Severity {
        INFO,
        WARNING,
        CRITICAL
    }

    public ImportIssue {
        Objects.requireNonNull(severity, "severity");
        message = message == null ? "" : message;
        path = path == null ? "" : path;
    }

    public static ImportIssue info(String message) {
        return new ImportIssue(Severity.INFO, message, "");
    }

    public static ImportIssue warning(String message) {
        return new ImportIssue(Severity.WARNING, message, "");
    }

    public static ImportIssue warning(String path, String message) {
        return new ImportIssue(Severity.WARNING, message, path);
    }

    public static ImportIssue critical(String message) {
        return new ImportIssue(Severity.CRITICAL, message, "");
    }

    public static ImportIssue critical(String path, String message) {
        return new ImportIssue(Severity.CRITICAL, message, path);
    }

    public boolean isCritical() {
        return severity == Severity.CRITICAL;
    }
}
