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
        setMinHeight(196);
        setPrefHeight(196);
        setMaxHeight(196);
        if (selected) {
            getStyleClass().add("build-card-selected");
        }

        Region coverRegion = new Region();
        coverRegion.getStyleClass().add("build-cover");
        coverRegion.setMouseTransparent(true);
        UiImages.cover(coverRegion, cover);
        getChildren().add(coverRegion);

        javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
        clip.setArcWidth(32);
        clip.setArcHeight(32);
        clip.widthProperty().bind(widthProperty());
        clip.heightProperty().bind(heightProperty());
        setClip(clip);

        Region shade = new Region();
        shade.getStyleClass().add("build-shade");
        shade.setMouseTransparent(true);

        Region topShade = new Region();
        topShade.getStyleClass().add("build-top-shade");
        topShade.setMouseTransparent(true);

        getChildren().addAll(shade, topShade);

        if (selected) {
            Region tint = new Region();
            tint.getStyleClass().add("build-selected-tint");
            tint.setMouseTransparent(true);
            getChildren().add(tint);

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
        star.setGraphic(Icons.of("star", 16,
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
        top.setPadding(new Insets(14, 14, 0, 16));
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

        VBox text = new VBox(4, nameLabel, infoLabel);
        text.setAlignment(Pos.BOTTOM_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);

        Button play = new Button();
        play.setGraphic(Icons.of("play", 16, Color.web("#0B1A12")));
        play.getStyleClass().add("build-play");
        play.setMinSize(46, 46);
        play.setPrefSize(46, 46);
        play.setMaxSize(46, 46);
        play.setTooltip(new Tooltip(Lang.tr("button.play")));
        play.setOnAction(e -> {
            if (onPlay != null) onPlay.run();
        });
        play.setOnMouseClicked(e -> e.consume());
        play.setOnMouseEntered(e -> animatePlay(play, 1.08));
        play.setOnMouseExited(e -> animatePlay(play, 1.0));

        HBox bottom = new HBox(12, text, play);
        bottom.setAlignment(Pos.BOTTOM_LEFT);
        bottom.setPadding(new Insets(0, 14, 14, 16));

        VBox content = new VBox(top, bottom);
        VBox.setVgrow(bottom, Priority.ALWAYS);
        getChildren().add(content);

        setOnMouseClicked(e -> {
            if (e.getTarget() instanceof Button) return;
            if (e.getClickCount() == 1 && onSelect != null) {
                onSelect.run();
            }
            if (e.getClickCount() == 2 && onPlay != null) {
                onPlay.run();
            }
        });
        setOnMouseEntered(e -> animateScale(1.015));
        setOnMouseExited(e -> animateScale(1.0));
    }

    private void animateScale(double target) {
        ScaleTransition transition = new ScaleTransition(
                Duration.millis(160), this);
        transition.setToX(target);
        transition.setToY(target);
        transition.play();
    }

    private void animatePlay(Button play, double target) {
        ScaleTransition transition = new ScaleTransition(
                Duration.millis(130), play);
        transition.setToX(target);
        transition.setToY(target);
        transition.play();
    }
}
