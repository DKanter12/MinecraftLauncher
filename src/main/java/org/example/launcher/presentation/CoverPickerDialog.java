package org.example.launcher.presentation;

import java.util.Objects;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import org.example.launcher.domain.model.ModdedProfile;
import org.example.launcher.i18n.Lang;
import org.example.launcher.presentation.ui.Icons;
import org.example.launcher.presentation.ui.UiImages;

/**
 * Диалог выбора обложки сборки. Возвращает строковый режим для
 * {@code launcher-cover.txt}: {@code auto}, {@code plain}, {@code theme},
 * {@code photo:<имя>} или {@code custom} (выбор своего файла).
 */
public final class CoverPickerDialog extends Stage {

    /** Должен совпадать с пулом обложек MainView. */
    private static final String[] PHOTOS = {
            "castle", "vanilla", "hardcore", "skyblock", "forest",
            "sunset", "cherry", "night", "autumn", "mountain",
            "hero", "update"};

    private static final double TILE_W = 152;
    private static final double TILE_H = 86;

    private String result;

    private CoverPickerDialog(Stage owner, ModdedProfile profile,
                              String current) {
        initStyle(StageStyle.UTILITY);
        initModality(Modality.APPLICATION_MODAL);
        initOwner(owner);
        setResizable(false);
        setTitle(Lang.tr("cover.title", profile.name()));

        Label headerTitle = new Label(Lang.tr("cover.title", profile.name()));
        headerTitle.getStyleClass().add("modal-title");
        Label headerText = new Label(Lang.tr("cover.hint"));
        headerText.getStyleClass().add("settings-value");
        headerText.setWrapText(true);
        VBox header = new VBox(6, headerTitle, headerText);

        Label styleTitle = sectionTitle(Lang.tr("cover.section.style"));
        FlowPane styleTiles = new FlowPane(10, 10,
                optionTile("auto", Lang.tr("cover.auto"), autoPreview(profile),
                        current),
                optionTile("plain", Lang.tr("cover.plain"),
                        plainPreview(profile), current),
                optionTile("theme", Lang.tr("cover.theme"),
                        themePreview(profile), current));

        Label photoTitle = sectionTitle(Lang.tr("cover.section.photos"));
        FlowPane photoTiles = new FlowPane(10, 10);
        for (String photo : PHOTOS) {
            photoTiles.getChildren().add(photoTile(photo, current));
        }

        VBox body = new VBox(16, header, styleTitle, styleTiles,
                photoTitle, photoTiles);
        body.setPadding(new Insets(0, 4, 8, 0));

        ScrollPane scroll = new ScrollPane(body);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPrefViewportHeight(520);
        scroll.setPrefViewportWidth(690);
        scroll.getStyleClass().add("settings-scroll");

        Button own = new Button(Lang.tr("cover.own"));
        own.getStyleClass().add("modal-button-ghost");
        own.setGraphic(Icons.of("folder", 14, Color.web("#C9D0D6")));
        own.setOnAction(e -> {
            result = "custom";
            close();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button cancel = new Button(Lang.tr("button.cancel"));
        cancel.getStyleClass().add("modal-button-ghost");
        cancel.setCancelButton(true);
        cancel.setOnAction(e -> close());

        HBox footer = new HBox(8, own, spacer, cancel);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(12, 0, 0, 0));

        VBox root = new VBox(12, scroll, footer);
        root.getStyleClass().add("window-dark");
        root.setPadding(new Insets(18));
        root.setPrefWidth(720);

        Scene scene = new Scene(root);
        ThemeManager.apply(scene);
        setScene(scene);
        AppIcon.apply(this);
    }

    /** Возвращает выбранный режим или {@code null} при отмене. */
    public static String show(Stage owner, ModdedProfile profile,
                              String current) {
        CoverPickerDialog dialog = new CoverPickerDialog(owner, profile,
                current);
        dialog.showAndWait();
        return dialog.result;
    }

    private static Label sectionTitle(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("section-title");
        return label;
    }

    private Node optionTile(String value, String label, Node preview,
                            String current) {
        VBox tile = tile(label, preview, value.equals(current));
        tile.setOnMouseClicked(e -> {
            result = value;
            close();
        });
        return tile;
    }

    private Node photoTile(String photo, String current) {
        Image image = photoImage(photo);
        Node preview = image != null ? imageView(image) : autoPreview(null);
        VBox tile = tile(photoLabel(photo), preview,
                ("photo:" + photo).equals(current));
        tile.setOnMouseClicked(e -> {
            result = "photo:" + photo;
            close();
        });
        return tile;
    }

    private VBox tile(String label, Node preview, boolean selected) {
        Label caption = new Label(label);
        caption.getStyleClass().add("cover-tile-label");
        VBox tile = new VBox(6, preview, caption);
        tile.setAlignment(Pos.TOP_CENTER);
        tile.getStyleClass().add("cover-tile");
        if (selected) {
            tile.getStyleClass().add("cover-tile-selected");
        }
        return tile;
    }

    private static String photoLabel(String photo) {
        return Lang.tr("cover.photo." + photo);
    }

    private static Node imageView(Image image) {
        ImageView view = new ImageView(image);
        view.setFitWidth(TILE_W);
        view.setFitHeight(TILE_H);
        view.setPreserveRatio(false);
        view.setSmooth(true);
        Rectangle clip = new Rectangle(TILE_W, TILE_H);
        clip.setArcWidth(18);
        clip.setArcHeight(18);
        view.setClip(clip);
        StackPane wrap = new StackPane(view);
        wrap.getStyleClass().add("cover-tile-preview");
        return wrap;
    }

    private static Node autoPreview(ModdedProfile profile) {
        int index = profile == null ? 0
                : Math.floorMod(Objects.hash(profile.id(), profile.name()),
                        PHOTOS.length);
        Image image = photoImage(PHOTOS[index]);
        if (image == null) {
            return placeholderPreview("?");
        }
        return imageView(image);
    }

    private static Node themePreview(ModdedProfile profile) {
        String key = profile == null || profile.minecraftVersion() == null
                ? "" : profile.minecraftVersion();
        Image image = photoImage(PHOTOS[Math.floorMod(key.hashCode(),
                PHOTOS.length)]);
        if (image == null) {
            return placeholderPreview("V");
        }
        StackPane view = (StackPane) imageView(image);
        Label badge = new Label(profile == null
                ? "V" : profile.minecraftVersion());
        badge.getStyleClass().add("cover-theme-badge");
        view.getChildren().add(badge);
        return view;
    }

    private static Node plainPreview(ModdedProfile profile) {
        Label version = new Label(profile == null
                ? "1.21" : profile.minecraftVersion());
        version.getStyleClass().add("cover-plain-version");
        Label caption = new Label(profile == null || profile.isVanilla()
                ? "Vanilla" : profile.loaderType().displayName());
        caption.getStyleClass().add("cover-plain-sub");
        VBox text = new VBox(3, version, caption);
        text.setAlignment(Pos.CENTER);
        StackPane plain = new StackPane(text);
        plain.getStyleClass().addAll("cover-tile-preview",
                "cover-plain-preview");
        plain.setMinSize(TILE_W, TILE_H);
        plain.setPrefSize(TILE_W, TILE_H);
        plain.setMaxSize(TILE_W, TILE_H);
        return plain;
    }

    private static Node placeholderPreview(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("cover-plain-version");
        StackPane pane = new StackPane(label);
        pane.getStyleClass().addAll("cover-tile-preview",
                "cover-plain-preview");
        pane.setMinSize(TILE_W, TILE_H);
        pane.setPrefSize(TILE_W, TILE_H);
        pane.setMaxSize(TILE_W, TILE_H);
        return pane;
    }

    private static Image photoImage(String name) {
        return UiImages.resource("/images/covers/" + name + "-hd.jpg");
    }
}
