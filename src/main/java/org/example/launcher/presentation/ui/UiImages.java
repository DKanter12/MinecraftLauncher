package org.example.launcher.presentation.ui;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javafx.scene.image.Image;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundImage;
import javafx.scene.layout.BackgroundPosition;
import javafx.scene.layout.BackgroundRepeat;
import javafx.scene.layout.BackgroundSize;
import javafx.scene.layout.Region;

/** Загрузка и аккуратная отрисовка изображений интерфейса. */
public final class UiImages {

    private static final Map<String, Image> CACHE = new ConcurrentHashMap<>();

    private UiImages() {
    }

    /** Картинка из resources (кэшируется, грузится в фоне). */
    public static Image resource(String path) {
        if (path == null) return null;
        return CACHE.computeIfAbsent(path, p -> {
            var url = UiImages.class.getResource(p);
            if (url == null) return null;
            Image image = new Image(url.toExternalForm(), false);
            return image.isError() ? null : image;
        });
    }

    /**
     * Накладывает картинку как фон с заполнением (cover) и сохранением
     * пропорций. Скругление задаётся CSS-классом региона.
     */
    public static void cover(Region region, Image image) {
        if (image == null || image.isError()) return;
        region.setBackground(new Background(new BackgroundImage(
                image,
                BackgroundRepeat.NO_REPEAT,
                BackgroundRepeat.NO_REPEAT,
                BackgroundPosition.CENTER,
                new BackgroundSize(100, 100, true, true, false, true))));
    }
}
