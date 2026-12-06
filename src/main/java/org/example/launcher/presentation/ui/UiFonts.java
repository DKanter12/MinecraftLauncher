package org.example.launcher.presentation.ui;

import java.io.InputStream;
import java.util.List;

import javafx.scene.text.Font;

/**
 * Регистрирует шрифт Inter из ресурсов приложения, чтобы типографика
 * выглядела одинаково на любой системе и не зависела от набора шрифтов ОС.
 */
public final class UiFonts {

    private static final List<String> FILES = List.of(
            "/fonts/Inter-Regular.ttf",
            "/fonts/Inter-Medium.ttf",
            "/fonts/Inter-SemiBold.ttf",
            "/fonts/Inter-Bold.ttf",
            "/fonts/Inter-ExtraBold.ttf");

    private static boolean loaded;

    private UiFonts() {
    }

    /** Загружает начертания Inter (повторный вызов ничего не делает). */
    public static synchronized void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        for (String file : FILES) {
            try (InputStream in = UiFonts.class.getResourceAsStream(file)) {
                if (in != null) {
                    Font.loadFont(in, 13);
                }
            } catch (Exception ignored) {
                // при отсутствии ресурса останется системный шрифт
            }
        }
    }
}
