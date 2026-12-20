package org.example.launcher.presentation.ui;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelReader;
import javafx.scene.layout.StackPane;

import org.example.launcher.domain.model.ModLoaderType;

/**
 * Настоящие логотипы загрузчиков (Fabric, Forge, NeoForge, Quilt и
 * 3D-блок травы для Vanilla) для карточек, баннеров и фильтров.
 * Прозрачные поля обрезаются по фактическим границам непрозрачных
 * пикселей, поэтому все логотипы выглядят одинаково крупными.
 */
public final class LoaderArt {

    private static final Map<String, Rectangle2D> BOUNDS_CACHE =
            new ConcurrentHashMap<>();

    private LoaderArt() {
    }

    /** Ресурсный путь логотипа для типа загрузчика. */
    public static String resourcePath(ModLoaderType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case VANILLA -> "/images/brand/grass-block.png";
            case FABRIC -> "/icons/loader/fabric.png";
            case FORGE -> "/icons/loader/forge.png";
            case NEOFORGE -> "/icons/loader/neoforge.png";
            case QUILT -> "/icons/loader/quilt.png";
            case MODRINTH -> null;
        };
    }

    /**
     * Логотип без подложки, вписанный в квадрат {@code size x size}.
     * Для неизвестного типа возвращает {@code null}.
     */
    public static ImageView logo(ModLoaderType type, double size) {
        String path = resourcePath(type);
        if (path == null) {
            return null;
        }
        Image image = UiImages.resource(path);
        if (image == null || image.isError()) {
            return null;
        }
        ImageView view = new ImageView(image);
        Rectangle2D content = contentBounds(path, image);
        if (content != null) {
            view.setViewport(content);
        }
        view.setFitWidth(size);
        view.setFitHeight(size);
        view.setPreserveRatio(true);
        view.setSmooth(true);
        return view;
    }

    /**
     * Тёмная скруглённая плашка с логотипом загрузчика внутри. Если
     * ресурс логотипа недоступен, показывает короткую текстовую метку.
     */
    public static StackPane badge(ModLoaderType type, double boxSize,
                                  double logoSize) {
        StackPane badge = new StackPane();
        badge.getStyleClass().add("loader-badge");
        badge.setMinSize(boxSize, boxSize);
        badge.setPrefSize(boxSize, boxSize);
        badge.setMaxSize(boxSize, boxSize);
        Node art = logo(type, logoSize);
        if (art != null) {
            badge.getChildren().add(art);
        } else {
            Label fallback = new Label(fallbackText(type));
            fallback.getStyleClass().add("loader-badge-text");
            badge.getChildren().add(fallback);
        }
        return badge;
    }

    private static String fallbackText(ModLoaderType type) {
        if (type == null) {
            return "?";
        }
        return type.displayName().substring(0, 1).toUpperCase();
    }

    /** Границы непрозрачных пикселей логотипа (кэшируются). */
    private static Rectangle2D contentBounds(String path, Image image) {
        Rectangle2D cached = BOUNDS_CACHE.get(path);
        if (cached != null) {
            return cached;
        }
        try {
            int width = (int) Math.round(image.getWidth());
            int height = (int) Math.round(image.getHeight());
            PixelReader reader = image.getPixelReader();
            if (reader == null || width <= 0 || height <= 0) {
                return null;
            }
            int minX = width;
            int minY = height;
            int maxX = -1;
            int maxY = -1;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (reader.getArgb(x, y) >>> 24 > 16) {
                        if (x < minX) minX = x;
                        if (y < minY) minY = y;
                        if (x > maxX) maxX = x;
                        if (y > maxY) maxY = y;
                    }
                }
            }
            if (maxX < minX || maxY < minY) {
                return null;
            }
            Rectangle2D bounds = new Rectangle2D(minX, minY,
                    maxX - minX + 1, maxY - minY + 1);
            BOUNDS_CACHE.put(path, bounds);
            return bounds;
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
