package org.example.launcher.presentation.ui;

import javafx.animation.ScaleTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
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
 * Карточка сборки в галерее «Мои сборки»: обложка, название, версия,
 * загрузчик, количество модов, звезда и круглая кнопка запуска.
 */
public final class BuildCardView extends StackPane {

    public BuildCardView(String id, String name, String info, String loader,
                         Image cover, boolean selected, boolean favorite,
                         Runnable onSelect, Runnable onPlay, Runnable onFavorite,
                         Runnable onOpenFolder) {
        setUserData(id);
        getStyleClass().add("build-card");
        setMinHeight(160);
        setPrefHeight(160);
        setMaxHeight(160);
        if (selected) {
            getStyleClass().add("build-card-selected");
        }

        Region coverRegion = new Region();
        coverRegion.getStyleClass().add("build-cover");
        coverRegion.setMouseTransparent(true);
        UiImages.cover(coverRegion, cover);
        getChildren().add(coverRegion);

        javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
        clip.setArcWidth(28);
        clip.setArcHeight(28);
        clip.widthProperty().bind(widthProperty());
        clip.heightProperty().bind(heightProperty());
        setClip(clip);

        Region shade = new Region();
        shade.getStyleClass().add("build-shade");
        shade.setMouseTransparent(true);

        if (selected) {
            Region stripe = new Region();
            stripe.getStyleClass().add("build-selected-stripe");
            stripe.setMouseTransparent(true);
            StackPane.setAlignment(stripe, Pos.CENTER_LEFT);
            getChildren().add(stripe);
        }

        Label loaderBadge = new Label(loader);
        loaderBadge.getStyleClass().add("build-loader-badge");
        loaderBadge.setMouseTransparent(true);

        Button star = new Button();
        star.setGraphic(Icons.of("star", 15,
                favorite ? Color.web("#F2C94C") : Color.web("#D7DCE1")));
        star.getStyleClass().add("build-star");
        if (favorite) {
            star.getStyleClass().add("build-star-active");
        }
        star.setTooltip(new Tooltip(Lang.tr("home.favorite")));
        star.setOnAction(e -> {
            if (onFavorite != null) onFavorite.run();
        });
        star.setOnMouseClicked(e -> e.consume());

        Region topSpacer = new Region();
        HBox.setHgrow(topSpacer, Priority.ALWAYS);
        HBox top = new HBox(8, loaderBadge, topSpacer, star);
        top.setAlignment(Pos.CENTER_LEFT);
        top.setPadding(new Insets(12, 12, 0, 14));
        top.setMouseTransparent(false);

        Label nameLabel = new Label(name);
        nameLabel.getStyleClass().add("build-name");
        nameLabel.setMaxWidth(Double.MAX_VALUE);
        nameLabel.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
        nameLabel.setTooltip(new Tooltip(name));

        Label infoLabel = new Label(info);
        infoLabel.getStyleClass().add("build-info");
        infoLabel.setMaxWidth(Double.MAX_VALUE);
        infoLabel.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);

        VBox text = new VBox(3, nameLabel, infoLabel);
        text.setAlignment(Pos.BOTTOM_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);

        Button play = new Button();
        play.setGraphic(Icons.of("play", 15, Color.web("#65E99A")));
        play.getStyleClass().add("build-play");
        play.setMinSize(42, 42);
        play.setPrefSize(42, 42);
        play.setMaxSize(42, 42);
        play.setTooltip(new Tooltip(Lang.tr("button.play")));
        play.setOnAction(e -> {
            if (onPlay != null) onPlay.run();
        });
        play.setOnMouseClicked(e -> e.consume());

        HBox bottom = new HBox(10, text, play);
        bottom.setAlignment(Pos.BOTTOM_LEFT);
        bottom.setPadding(new Insets(0, 12, 12, 14));

        VBox content = new VBox(top, bottom);
        VBox.setVgrow(bottom, Priority.ALWAYS);
        getChildren().addAll(shade, content);

        setOnMouseClicked(e -> {
            if (e.getTarget() instanceof Button) return;
            if (e.getClickCount() == 1 && onSelect != null) {
                onSelect.run();
            }
            if (e.getClickCount() == 2 && onPlay != null) {
                onPlay.run();
            }
        });
        setOnMouseEntered(e -> animateScale(1.02));
        setOnMouseExited(e -> animateScale(1.0));
    }

    private void animateScale(double target) {
        ScaleTransition transition = new ScaleTransition(
                Duration.millis(150), this);
        transition.setToX(target);
        transition.setToY(target);
        transition.play();
    }
}
