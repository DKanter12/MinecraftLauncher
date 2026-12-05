package org.example.launcher.presentation.ui;

import javafx.animation.ScaleTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

import org.example.launcher.i18n.Lang;

/**
 * Большая карточка выбранной сборки: иконка, название, метка «Последняя»,
 * информация о загрузчике и кнопки «Играть» / настройки.
 */
public final class FeaturedBuildCard extends StackPane {

    public FeaturedBuildCard(String name, String info, String badge,
                             Image art, boolean launching,
                             Runnable onPlay, Runnable onSettings,
                             Runnable onChoose) {
        getStyleClass().add("featured-card");
        setMinSize(520, 190);
        setPrefSize(550, 190);
        setMaxSize(600, 190);

        Image icon = art != null ? art
                : UiImages.resource("/images/brand/grass-block.png");
        ImageView artView = new ImageView(icon);
        artView.setFitWidth(62);
        artView.setFitHeight(62);
        artView.setPreserveRatio(true);
        StackPane artWrap = new StackPane(artView);
        artWrap.getStyleClass().add("featured-art");
        artWrap.setMinSize(70, 70);
        artWrap.setPrefSize(70, 70);
        artWrap.setMaxSize(70, 70);

        Label nameLabel = new Label(name);
        nameLabel.getStyleClass().add("featured-name");
        nameLabel.setMaxWidth(Double.MAX_VALUE);

        HBox nameRow = new HBox(8, nameLabel);
        nameRow.setAlignment(Pos.CENTER_LEFT);
        if (badge != null && !badge.isBlank()) {
            Label badgeLabel = new Label(badge);
            badgeLabel.getStyleClass().add("featured-badge");
            nameRow.getChildren().add(badgeLabel);
        }

        Label infoLabel = new Label(info);
        infoLabel.getStyleClass().add("featured-info");

        VBox text = new VBox(5, nameRow, infoLabel);
        text.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);

        Button choose = new Button();
        choose.setGraphic(Icons.of("chevron-down", 18, Color.web("#A4ABB3")));
        choose.getStyleClass().add("featured-choose");
        choose.setTooltip(new Tooltip(Lang.tr("home.choosebuild")));
        choose.setOnAction(e -> {
            if (onChoose != null) onChoose.run();
        });

        HBox top = new HBox(14, artWrap, text, choose);
        top.setAlignment(Pos.CENTER_LEFT);

        Label playText = new Label(launching
                ? Lang.tr("home.launching") : Lang.tr("home.play"));
        playText.getStyleClass().add("featured-play-text");
        Button play = new Button();
        play.setGraphic(playText);
        play.getStyleClass().add("featured-play");
        play.setMaxWidth(Double.MAX_VALUE);
        play.setMinHeight(62);
        play.setPrefHeight(62);
        play.setMaxHeight(62);
        play.setDisable(launching);
        play.setOnAction(e -> {
            if (onPlay != null) onPlay.run();
        });

        Button settings = new Button();
        settings.setGraphic(Icons.of("settings", 20, Color.web("#F2F4F5")));
        settings.getStyleClass().add("featured-settings");
        settings.setMinSize(62, 62);
        settings.setPrefSize(62, 62);
        settings.setMaxSize(62, 62);
        settings.setTooltip(new Tooltip(Lang.tr("button.settings")));
        settings.setOnAction(e -> {
            if (onSettings != null) onSettings.run();
        });

        HBox bottom = new HBox(10, play, settings);
        bottom.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(play, Priority.ALWAYS);

        ProgressBar progress = new ProgressBar();
        progress.getStyleClass().add("featured-progress");
        progress.setMaxWidth(Double.MAX_VALUE);
        progress.setPrefHeight(3);
        progress.setVisible(launching);
        progress.setManaged(launching);

        VBox content = new VBox(11, top, bottom, progress);
        content.setPadding(new Insets(18, 20, 15, 20));
        getChildren().add(content);

        setOnMouseEntered(e -> animateScale(1.012));
        setOnMouseExited(e -> animateScale(1.0));
    }

    private void animateScale(double target) {
        ScaleTransition transition = new ScaleTransition(
                Duration.millis(160), this);
        transition.setToX(target);
        transition.setToY(target);
        transition.play();
    }
}
