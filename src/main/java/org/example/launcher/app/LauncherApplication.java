package org.example.launcher.app;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;

import java.util.logging.Level;
import java.util.logging.Logger;

import org.example.launcher.application.launch.LauncherWindowManager;
import org.example.launcher.core.LauncherContext;
import org.example.launcher.domain.model.LauncherPreferences;
import org.example.launcher.i18n.Lang;
import org.example.launcher.infrastructure.filesystem.GameDirectory;
import org.example.launcher.infrastructure.os.WindowsWindowTheme;
import org.example.launcher.infrastructure.settings.FileSettingsRepository;
import org.example.launcher.presentation.MainView;
import org.example.launcher.presentation.ThemeManager;
import org.example.launcher.presentation.ui.UiFonts;

/**
 * Точка входа JavaFX-приложения Minecraft Launcher.
 * <p>
 * Инициализирует JavaFX, получает готовый контекст приложения из
 * {@link LauncherCompositionRoot}, создаёт главное представление,
 * настраивает сцену и окно и запускает первоначальную загрузку данных.
 * Бизнес-процессов здесь нет — только запуск.
 */ 
public class LauncherApplication extends Application {

    @Override
    public void start(Stage stage) {
        LauncherLogger.init();
        Logger.getGlobal().info("Launcher starting, log file: "
                + LauncherLogger.logFile());

        // Непойманные исключения (в т.ч. из FX-потока, мимо Task-обработчиков)
        // уходят в тот же лог — иначе они терялись бы бесследно.
        Thread.setDefaultUncaughtExceptionHandler((thread, thrown) ->
                Logger.getLogger("org.example.launcher")
                        .log(Level.SEVERE,
                                "Uncaught exception on " + thread.getName(),
                                thrown));

        Platform.setImplicitExit(false);

        LauncherWindowManager windows = new LauncherWindowManager() {
            @Override
            public void hide() {
                Platform.runLater(stage::hide);
            }

            @Override
            public void show() {
                Platform.runLater(stage::show);
            }

            @Override
            public void minimize() {
                Platform.runLater(() -> stage.setIconified(true));
            }
        };
        LauncherContext context = LauncherCompositionRoot.createContext(windows);
        Lang.load(context.preferences());
        UiFonts.load();

        // Тема: до создания первой сцены, чтобы окно открылось уже в ней.
        ThemeManager.initialize(GameDirectory.defaultDirectory().root());
        applySavedTheme(context.preferences());

        MainView view = new MainView(context);

        Scene scene = new Scene(view.getView(), 1648, 928);
        ThemeManager.apply(scene);

        // Обычное окно Windows с системной рамкой: свернуть, развернуть
        // и закрыть обрабатывает сама операционная система.
        stage.setTitle("DKanter Launcher");
        stage.setMinWidth(1100);
        stage.setMinHeight(700);
        stage.setScene(scene);
        org.example.launcher.presentation.AppIcon.apply(stage);
        stage.setOnCloseRequest(e -> Platform.exit());

        // F11 переключает полноэкранный режим окна лаунчера.
        stage.setFullScreenExitHint("");
        scene.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.F11) {
                stage.setFullScreen(!stage.isFullScreen());
                e.consume();
            }
        });

        stage.show();
        // Изменения на диске (удалённая папка сборки) подхватываются,
        // как только окно снова получает фокус.
        stage.focusedProperty().addListener((obs, wasFocused, focused) -> {
            if (focused) {
                view.onWindowFocused();
            }
        });
        // Тёмная системная рамка окна независимо от темы Windows.
        WindowsWindowTheme.applyDarkToLauncher("DKanter Launcher");
        Platform.runLater(() ->
                WindowsWindowTheme.applyDarkToLauncher("DKanter Launcher"));

        // Отладочная вёрстка-проверка: -Dmdd.snapshot=<файл> снимет
        // интерфейс в PNG и закроет приложение (см. DebugSnapshot).
        String snapshotPath = System.getProperty("mdd.snapshot");
        if (snapshotPath != null) {
            // Скриншот всегда снимаем в эталонном размере 1648×928.
            // Окно уводим за пределы экрана, чтобы оно не мешало работе
            // и случайные клики не меняли проверяемое состояние.
            if (stage.isMaximized()) {
                stage.setMaximized(false);
            }
            stage.setWidth(1648);
            stage.setHeight(928);
            stage.setX(-12000);
            stage.setY(-12000);
            org.example.launcher.presentation.DebugSnapshot.schedule(
                    scene.getRoot(), snapshotPath, 12000);
        }

        view.loadVersions();
    }

    public static void main(String[] args) {
        launch(args);
    }

    /** Восстанавливает сохранённую тему до открытия окна. */
    private static void applySavedTheme(FileSettingsRepository prefs) {
        try {
            LauncherPreferences saved = prefs.loadPreferences();
            boolean custom = "CUSTOM".equalsIgnoreCase(saved.theme())
                    && saved.customThemeBg() != null
                    && saved.customThemeAccent() != null;
            if (custom) {
                ThemeManager.setCustom(saved.customThemeBg(),
                        saved.customThemeAccent());
            } else {
                ThemeManager.setStandard();
            }
        } catch (Exception e) {
            ThemeManager.setStandard();
        }
    }
}
