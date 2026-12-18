package org.example.launcher.application.importer;

import java.io.IOException;

/**
 * Ошибка чтения/проверки источника импорта (повреждённый архив,
 * недопустимый путь, пустая папка и т.п.).
 */
public class ImportException extends IOException {

    public ImportException(String message) {
        super(message);
    }

    public ImportException(String message, Throwable cause) {
        super(message, cause);
    }
}
