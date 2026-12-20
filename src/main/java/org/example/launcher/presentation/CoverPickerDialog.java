package org.example.launcher.presentation;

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

import org.example.launcher.application.cover.BuildCoverCatalog;
import org.example.launcher.domain.model.ModdedProfile;
import org.example.launcher.i18n.Lang;
import org.example.launcher.presentation.ui.Icons;
import org.example.launcher.presentation.ui.UiImages;

/**
 * Диалог выбора обложки сборки из библиотеки Minecraft-пейзажей.
 * Возвращает маркер {@code library:<id>} или {@code custom} для выбора
 * собственного изображения; {@code null} — отмена.
 */
public final class CoverPickerDialog extends Stage {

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

        Label libraryTitle = sectionTitle(Lang.tr("cover.section.library"));
        FlowPane libraryTiles = new FlowPane(10, 10);
        for (BuildCoverCatalog.Cover cover : BuildCoverCatalog.covers()) {
            libraryTiles.getChildren().add(coverTile(cover, current));
        }

        VBox body = new VBox(14, header, libraryTitle, libraryTiles);
        body.setPadding(new Insets(0, 4, 8, 0));

        ScrollPane scroll = new ScrollPane(body);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPrefViewportHeight(520);
        scroll.setPrefViewportWidth(700);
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
        root.setPrefWidth(750);

        Scene scene = new Scene(root);
        ThemeManager.apply(scene);
        setScene(scene);
        AppIcon.apply(this);
    }

    /** Возвращает выбранный маркер обложки или {@code null} при отмене. */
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

    private Node coverTile(BuildCoverCatalog.Cover cover, String current) {
        String marker = BuildCoverCatalog.markerForId(cover.id());
        Image image = UiImages.resource(cover.resourcePath());
        Node preview = image != null && !image.isError()
                ? imageView(image)
                : defaultPreview();
        VBox tile = tile(Lang.tr(cover.labelKey()), preview,
                marker.equals(current));
        tile.setOnMouseClicked(e -> {
            result = marker;
            close();
        });
        return tile;
    }

    private VBox tile(String label, Node preview, boolean selected) {
        Label caption = new Label(label);
        caption.getStyleClass().add("cover-tile-label");
        caption.setMaxWidth(TILE_W);
        VBox tile = new VBox(6, preview, caption);
        tile.setAlignment(Pos.TOP_CENTER);
        tile.getStyleClass().add("cover-tile");
        if (selected) {
            tile.getStyleClass().add("cover-tile-selected");
        }
        return tile;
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

    private static Node defaultPreview() {
        StackPane wrap = new StackPane();
        wrap.getStyleClass().add("cover-tile-preview");
        wrap.setMinSize(TILE_W, TILE_H);
        wrap.setPrefSize(TILE_W, TILE_H);
        wrap.setMaxSize(TILE_W, TILE_H);
        return wrap;
    }
}
