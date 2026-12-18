package org.example.launcher.presentation.ui;

import java.util.Locale;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

/**
 * Генеративный арт для обложек сборок: детерминированный градиент,
 * крупный водяной знак-монограмма, название сборки и строка с версией и
 * загрузчиком. Не требует внешних картинок и не зависит от сети.
 *
 * <p>Варианты оформления:
 * <ul>
 *   <li>{@code auto} — цвет берётся из id/названия сборки;</li>
 *   <li>{@code theme} — цвет привязан к версии Minecraft;</li>
 *   <li>{@code plain} — спокойная тёмно-изумрудная обложка с версией
 *       и загрузчиком по центру.</li>
 * </ul>
 */
public final class BuildCoverArt {

    private static final String DEFAULT_TITLE_COLOR = "#F4FAF6";
    private static final String DEFAULT_META_COLOR = "#8BF3B6";

    private BuildCoverArt() {
    }

    /** Небольшой превью-тайл для диалога выбора обложки. */
    public static Node preview(String name, String version, String loader,
                               String seed, String variant,
                               double width, double height) {
        return createCover(name, version, loader, seed, variant,
                width, height, 9, height, true);
    }

    /** Обложка карточки сборки: заполняет родительский StackPane. */
    public static Node card(String name, String version, String loader,
                            String seed, String variant, double radius) {
        return createCover(name, version, loader, seed, variant,
                -1, -1, radius, 196, false);
    }

    /** Баннер инстанса: заполняет верхнюю область карточки. */
    public static Node banner(String name, String version, String loader,
                              String seed, String variant, double radius) {
        return createCover(name, version, loader, seed, variant,
                -1, -1, radius, 140, false);
    }

    /** Квадратный аватар-монограмма для большой карточки на главной. */
    public static Node avatar(String name, String seed, double size,
                              double radius) {
        double side = Math.max(16, size);
        StackPane root = new StackPane();
        root.getStyleClass().add("build-cover-avatar");
        root.setMinSize(side, side);
        root.setPrefSize(side, side);
        root.setMaxSize(side, side);
        root.setMouseTransparent(true);

        int hash = stableHash(safe(seed) + "|" + safe(name));
        double hue = 130 + Math.floorMod(hash, 100);
        Color top = Color.hsb(hue, 0.52, 0.44);
        Color bottom = Color.hsb((hue + 28) % 360, 0.58, 0.17);
        root.setStyle("-fx-background-color: linear-gradient(to bottom right, "
                + hex(top) + " 0%, " + hex(bottom) + " 100%);");

        double arc = Math.max(0, Math.min(radius, side / 2.0));
        if (arc > 0) {
            Rectangle clip = new Rectangle();
            clip.setArcWidth(arc * 2);
            clip.setArcHeight(arc * 2);
            clip.widthProperty().bind(root.widthProperty());
            clip.heightProperty().bind(root.heightProperty());
            root.setClip(clip);
        }

        String letters = initials(name);
        Label label = new Label(letters);
        label.getStyleClass().add("build-cover-avatar-text");
        label.setTextFill(Color.web(DEFAULT_TITLE_COLOR));
        label.setAlignment(Pos.CENTER);
        double factor = letters.codePointCount(0, letters.length()) > 1
                ? 0.34 : 0.44;
        label.setFont(Font.font("Inter", FontWeight.EXTRA_BOLD,
                Math.max(9, side * factor)));
        root.getChildren().add(label);
        return root;
    }

    private static Node createCover(String name, String version, String loader,
                                    String seed, String variant,
                                    double fixedWidth, double fixedHeight,
                                    double radius, double fallbackHeight,
                                    boolean preview) {
        String mode = normalizeVariant(variant);
        boolean plain = "plain".equals(mode);
        String safeName = safe(name).isEmpty() ? "Build" : name.trim();
        String safeVersion = safe(version);
        String safeLoader = safe(loader);

        String titleText;
        String metaText;
        if (plain) {
            titleText = safeVersion.isEmpty() ? safeName : safeVersion;
            metaText = safeLoader;
        } else {
            titleText = safeName;
            metaText = metaText(safeVersion, safeLoader);
        }

        StackPane root = new StackPane();
        root.getStyleClass().add("build-cover-art");
        if (preview) {
            root.getStyleClass().add("cover-tile-preview");
        }
        root.setMouseTransparent(true);

        boolean fixed = fixedWidth > 0 && fixedHeight > 0;
        if (fixed) {
            root.setMinSize(fixedWidth, fixedHeight);
            root.setPrefSize(fixedWidth, fixedHeight);
            root.setMaxSize(fixedWidth, fixedHeight);
        } else {
            root.setMinSize(0, 0);
            root.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        }

        Palette palette = palette(mode, seed, safeName, safeVersion);
        root.setStyle("-fx-background-color: linear-gradient(to bottom right, "
                + hex(palette.top) + " 0%, " + hex(palette.mid) + " 55%, "
                + hex(palette.bottom) + " 100%);");

        // Мягкие световые пятна, придающие обложке глубину.
        Circle glowTop = new Circle();
        glowTop.setFill(new RadialGradient(0, 0, 0.5, 0.5, 0.5, true,
                CycleMethod.NO_CYCLE,
                new Stop(0, Color.hsb((palette.hue + 18) % 360,
                        0.62, 0.82, 0.24)),
                new Stop(1, Color.hsb((palette.hue + 18) % 360,
                        0.62, 0.82, 0.0))));
        glowTop.radiusProperty().bind(root.heightProperty().multiply(0.62));
        StackPane.setAlignment(glowTop, Pos.TOP_RIGHT);
        glowTop.translateXProperty().bind(root.heightProperty().multiply(0.20));
        glowTop.translateYProperty().bind(root.heightProperty().multiply(-0.22));
        glowTop.setMouseTransparent(true);

        Circle glowBottom = new Circle();
        glowBottom.setFill(new RadialGradient(0, 0, 0.5, 0.5, 0.5, true,
                CycleMethod.NO_CYCLE,
                new Stop(0, Color.hsb((palette.hue + 70) % 360,
                        0.55, 0.60, 0.16)),
                new Stop(1, Color.hsb((palette.hue + 70) % 360,
                        0.55, 0.60, 0.0))));
        glowBottom.radiusProperty().bind(root.heightProperty().multiply(0.48));
        StackPane.setAlignment(glowBottom, Pos.BOTTOM_LEFT);
        glowBottom.translateXProperty().bind(root.heightProperty().multiply(-0.18));
        glowBottom.translateYProperty().bind(root.heightProperty().multiply(0.24));
        glowBottom.setMouseTransparent(true);

        Region shade = new Region();
        shade.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        shade.setMouseTransparent(true);
        shade.setStyle("-fx-background-color: linear-gradient(to bottom, "
                + "rgba(4, 7, 9, 0.0) 0%, rgba(4, 7, 9, 0.16) 55%, "
                + "rgba(4, 7, 9, 0.50) 100%);");

        Label monogram = new Label(initials(safeName));
        monogram.getStyleClass().add("build-cover-monogram");
        monogram.setTextFill(Color.rgb(255, 255, 255, 0.12));
        monogram.setMouseTransparent(true);
        StackPane.setAlignment(monogram, Pos.CENTER_RIGHT);
        monogram.translateXProperty().bind(root.widthProperty().multiply(0.06));

        Label title = new Label(titleText);
        title.getStyleClass().add("build-cover-title");
        title.setTextFill(Color.web(DEFAULT_TITLE_COLOR));
        title.setWrapText(true);
        title.setTextAlignment(TextAlignment.CENTER);
        title.setAlignment(Pos.CENTER);
        title.setMaxWidth(Double.MAX_VALUE);
        title.setMinHeight(Region.USE_PREF_SIZE);

        Label meta = new Label(metaText);
        meta.getStyleClass().add("build-cover-meta");
        meta.setTextFill(Color.web(DEFAULT_META_COLOR));
        meta.setWrapText(false);
        meta.setTextOverrun(OverrunStyle.ELLIPSIS);
        meta.setAlignment(Pos.CENTER);
        meta.setMaxWidth(Double.MAX_VALUE);
        meta.setVisible(!metaText.isEmpty());
        meta.setManaged(!metaText.isEmpty());

        VBox textBox = new VBox();
        textBox.setAlignment(Pos.CENTER);
        textBox.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        textBox.setMouseTransparent(true);
        textBox.getChildren().add(title);
        if (!metaText.isEmpty()) {
            textBox.getChildren().add(meta);
        }

        root.getChildren().addAll(glowTop, glowBottom, shade, monogram, textBox);

        if (radius > 0) {
            Rectangle clip = new Rectangle();
            clip.setArcWidth(radius * 2);
            clip.setArcHeight(radius * 2);
            clip.widthProperty().bind(root.widthProperty());
            clip.heightProperty().bind(root.heightProperty());
            root.setClip(clip);
        }

        Runnable updateType = () -> applyResponsiveType(
                root, textBox, title, meta, monogram, titleText,
                fallbackHeight);
        updateType.run();
        root.heightProperty().addListener((obs, was, now) -> updateType.run());
        return root;
    }

    private static void applyResponsiveType(Region root, VBox textBox,
                                            Label title, Label meta,
                                            Label monogram, String titleText,
                                            double fallbackHeight) {
        double height = root.getHeight() > 1 ? root.getHeight() : fallbackHeight;

        double titleBase = clamp(height * 0.125, 12, 26);
        int length = Math.max(1, titleText.codePointCount(0, titleText.length()));
        double lengthFactor = length > 32 ? 0.62
                : length > 22 ? 0.75
                : length > 14 ? 0.88 : 1.0;
        double titleSize = titleBase * lengthFactor;
        double metaSize = clamp(height * 0.062, 8.5, 13);
        double monogramSize = clamp(height * 0.58, 34, 118);

        title.setFont(Font.font("Inter", FontWeight.EXTRA_BOLD, titleSize));
        meta.setFont(Font.font("Inter", FontWeight.BOLD, metaSize));
        monogram.setFont(Font.font("Inter", FontWeight.EXTRA_BOLD,
                monogramSize));

        double padX = clamp(height * 0.085, 8, 16);
        double padY = clamp(height * 0.07, 6, 14);
        textBox.setPadding(new Insets(padY, padX, padY, padX));
        textBox.setSpacing(clamp(height * 0.025, 2, 6));
    }

    private static String normalizeVariant(String variant) {
        String value = variant == null ? "" : variant.trim().toLowerCase(Locale.ROOT);
        if ("plain".equals(value)) return "plain";
        if ("theme".equals(value)) return "theme";
        return "auto";
    }

    private static Palette palette(String mode, String seed, String name,
                                   String version) {
        if ("plain".equals(mode)) {
            return new Palette(152,
                    Color.web("#17241C"),
                    Color.web("#11161A"),
                    Color.web("#0C0F12"));
        }
        int hash;
        int baseHue;
        int hueSpan;
        if ("theme".equals(mode)) {
            String key = version == null || version.isBlank() ? name : version;
            hash = stableHash(key);
            baseHue = 120;
            hueSpan = 120;
        } else {
            hash = stableHash(safe(seed) + "|" + safe(name));
            baseHue = 130;
            hueSpan = 100;
        }
        double hue = baseHue + Math.floorMod(hash, hueSpan);
        double sat = 0.38 + Math.floorMod(hash >>> 8, 4) * 0.06;
        double topValue = 0.36 + Math.floorMod(hash >>> 12, 3) * 0.03;
        Color top = Color.hsb(hue, sat, topValue);
        Color mid = Color.hsb((hue + 16) % 360,
                Math.min(0.75, sat + 0.06), topValue * 0.56);
        Color bottom = Color.hsb((hue + 34) % 360,
                Math.min(0.80, sat + 0.10), 0.075);
        return new Palette(hue, top, mid, bottom);
    }

    private static String metaText(String version, String loader) {
        if (version.isEmpty()) return loader;
        if (loader.isEmpty()) return version;
        return version + "  \u2022  " + loader;
    }

    private static String initials(String name) {
        String value = safe(name);
        if (value.isEmpty()) return "M";
        String[] words = value.split("[\\s\\-_./\\\\]+");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) continue;
            result.appendCodePoint(Character.toUpperCase(word.codePointAt(0)));
            if (result.codePointCount(0, result.length()) >= 2) break;
        }
        if (result.length() == 0) {
            result.appendCodePoint(Character.toUpperCase(value.codePointAt(0)));
        }
        return result.toString();
    }

    private static int stableHash(String value) {
        if (value == null) return 0;
        int hash = 0x811C9DC5;
        for (int i = 0; i < value.length(); i++) {
            hash ^= value.charAt(i);
            hash *= 0x01000193;
        }
        return hash;
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static String hex(Color color) {
        return String.format(Locale.ROOT, "#%02X%02X%02X",
                (int) Math.round(color.getRed() * 255),
                (int) Math.round(color.getGreen() * 255),
                (int) Math.round(color.getBlue() * 255));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static final class Palette {
        final double hue;
        final Color top;
        final Color mid;
        final Color bottom;

        Palette(double hue, Color top, Color mid, Color bottom) {
            this.hue = hue;
            this.top = top;
            this.mid = mid;
            this.bottom = bottom;
        }
    }
}
