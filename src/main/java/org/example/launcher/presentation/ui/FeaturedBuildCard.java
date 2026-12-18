package org.example.launcher.presentation.ui;

import javafx.animation.ScaleTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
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
        setMinSize(600, 164);
        setPrefSize(620, 164);
        setMaxSize(660, 164);

        Image icon = art;
        Node artNode;
        if (icon != null && !icon.isError()) {
            ImageView artView = new ImageView(icon);
            artView.setFitWidth(60);
            artView.setFitHeight(60);
            artView.setPreserveRatio(true);
            artView.setSmooth(true);
            artNode = artView;
        } else {
            artNode = BuildCoverArt.avatar(name, name, 60, 12);
        }
        StackPane artWrap = new StackPane(artNode);
        artWrap.getStyleClass().add("featured-art");
        artWrap.setMinSize(66, 66);
        artWrap.setPrefSize(66, 66);
        artWrap.setMaxSize(66, 66);

        Label nameLabel = new Label(name);
        nameLabel.getStyleClass().add("featured-name");
        nameLabel.setMaxWidth(Double.MAX_VALUE);
        nameLabel.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
        nameLabel.setTooltip(new Tooltip(name));

        HBox nameRow = new HBox(9, nameLabel);
        nameRow.setAlignment(Pos.CENTER_LEFT);
        if (badge != null && !badge.isBlank()) {
            Label badgeLabel = new Label(badge);
            badgeLabel.getStyleClass().add("featured-badge");
            nameRow.getChildren().add(badgeLabel);
        }

        Label infoLabel = new Label(info);
        infoLabel.getStyleClass().add("featured-info");
        infoLabel.setMaxWidth(Double.MAX_VALUE);

        VBox text = new VBox(5, nameRow, infoLabel);
        text.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);

        Button choose = new Button();
        choose.setGraphic(Icons.of("chevron-down", 18, Color.web("#C9CFD5")));
        choose.getStyleClass().add("featured-choose");
        choose.setTooltip(new Tooltip(Lang.tr("home.choosebuild")));
        choose.setOnAction(e -> {
            if (onChoose != null) onChoose.run();
        });

        HBox top = new HBox(13, artWrap, text, choose);
        top.setAlignment(Pos.CENTER_LEFT);

        Region divider = new Region();
        divider.getStyleClass().add("featured-divider");

        Label playText = new Label(launching
                ? Lang.tr("home.launching") : Lang.tr("home.play"));
        playText.getStyleClass().add("featured-play-text");
        Button play = new Button();
        play.setGraphic(playText);
        play.getStyleClass().add("featured-play");
        play.setMaxWidth(Double.MAX_VALUE);
        play.setMinHeight(52);
        play.setPrefHeight(52);
        play.setMaxHeight(52);
        play.setDisable(launching);
        play.setOnAction(e -> {
            if (onPlay != null) onPlay.run();
        });

        Button settings = new Button();
        settings.setGraphic(Icons.of("settings", 20, Color.web("#F2F4F5")));
        settings.getStyleClass().add("featured-settings");
        settings.setMinSize(52, 52);
        settings.setPrefSize(52, 52);
        settings.setMaxSize(52, 52);
        settings.setTooltip(new Tooltip(Lang.tr("button.settings")));
        settings.setOnAction(e -> {
            if (onSettings != null) onSettings.run();
        });

        HBox bottom = new HBox(9, play, settings);
        bottom.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(play, Priority.ALWAYS);

        ProgressBar progress = new ProgressBar();
        progress.getStyleClass().add("featured-progress");
        progress.setMaxWidth(Double.MAX_VALUE);
        progress.setPrefHeight(4);
        progress.setVisible(launching);
        progress.setManaged(launching);

        VBox content = new VBox(8, top, divider, bottom, progress);
        content.setPadding(new Insets(12, 18, 11, 18));
        content.setAlignment(Pos.CENTER_LEFT);
        getChildren().add(content);

        setOnMouseEntered(e -> animateScale(1.008));
        setOnMouseExited(e -> animateScale(1.0));
    }

    private void animateScale(double target) {
        ScaleTransition transition = new ScaleTransition(
                Duration.millis(170), this);
        transition.setToX(target);
        transition.setToY(target);
        transition.play();
    }
}
