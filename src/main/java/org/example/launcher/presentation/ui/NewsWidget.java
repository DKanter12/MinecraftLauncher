package org.example.launcher.presentation.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

import org.example.launcher.i18n.Lang;

/** Новостная карточка главного экрана. */
public final class NewsWidget extends VBox {

    public NewsWidget(String title, String text, String date,
                      Runnable onAllNews, Runnable onOpen) {
        getStyleClass().add("news-widget");
        setMinHeight(160);
        setPrefHeight(160);
        setMaxHeight(160);

        HBox head = new HBox(8);
        head.setAlignment(Pos.CENTER_LEFT);
        head.getChildren().add(Icons.of("newspaper", 16, Color.web("#65E99A")));
        Label headLabel = new Label(Lang.tr("home.news"));
        headLabel.getStyleClass().add("widget-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button all = new Button(Lang.tr("home.news.all"));
        all.setGraphic(Icons.of("arrow-right", 14, Color.web("#65E99A")));
        all.setContentDisplay(javafx.scene.control.ContentDisplay.RIGHT);
        all.getStyleClass().add("link-button");
        all.setOnAction(e -> {
            if (onAllNews != null) onAllNews.run();
        });
        head.getChildren().addAll(headLabel, spacer, all);

        Image image = UiImages.resource("/images/news/update-hd.jpg");
        ImageView thumb = new ImageView(image);
        thumb.setFitWidth(150);
        thumb.setFitHeight(98);
        thumb.setPreserveRatio(false);
        Rectangle clip = new Rectangle(150, 98);
        clip.setArcWidth(14);
        clip.setArcHeight(14);
        thumb.setClip(clip);
        StackPane thumbWrap = new StackPane(thumb);
        thumbWrap.getStyleClass().add("news-thumb");
        thumbWrap.setMinSize(150, 98);
        thumbWrap.setPrefSize(150, 98);
        thumbWrap.setMaxSize(150, 98);

        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("news-title");
        titleLabel.setWrapText(true);
        titleLabel.setMaxWidth(Double.MAX_VALUE);
        Label textLabel = new Label(text);
        textLabel.getStyleClass().add("news-text");
        textLabel.setWrapText(true);
        textLabel.setMaxWidth(Double.MAX_VALUE);
        Label dateLabel = new Label(date);
        dateLabel.getStyleClass().add("news-date");

        VBox body = new VBox(3, titleLabel, textLabel, dateLabel);
        body.setAlignment(Pos.CENTER_LEFT);
        body.setPadding(new Insets(2, 0, 2, 4));
        HBox.setHgrow(body, Priority.ALWAYS);

        HBox content = new HBox(14, thumbWrap, body);
        content.setAlignment(Pos.CENTER_LEFT);
        content.getStyleClass().add("news-body");
        content.setOnMouseClicked(e -> {
            if (onOpen != null) onOpen.run();
        });

        getChildren().addAll(head, content);
        setSpacing(8);
        setPadding(new Insets(13, 16, 13, 16));
    }
}
