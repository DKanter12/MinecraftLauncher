package org.example.launcher.presentation.ui;

import java.util.List;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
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
import javafx.util.Duration;

import org.example.launcher.i18n.Lang;

/**
 * Новостной виджет главного экрана с небольшой каруселью: несколько
 * демонстрационных новостей переключаются стрелками или точками.
 */
public final class NewsWidget extends VBox {

    /** Одна новость: картинка из resources, заголовок, текст и дата. */
    public record NewsItem(String imagePath, String title, String text,
                           String date) {
    }

    private final List<NewsItem> items;
    private final ImageView thumb;
    private final Label titleLabel;
    private final Label textLabel;
    private final Label dateLabel;
    private final HBox dots;
    private final HBox content;
    private int index;

    public NewsWidget(List<NewsItem> items, Runnable onAllNews) {
        this.items = items == null || items.isEmpty()
                ? List.of(new NewsItem("/images/news/update-hd.jpg",
                        Lang.tr("home.news"), "", ""))
                : List.copyOf(items);
        getStyleClass().add("news-widget");
        setMinHeight(196);
        setPrefHeight(196);
        setMaxHeight(196);

        HBox head = new HBox(9);
        head.setAlignment(Pos.CENTER_LEFT);
        head.getChildren().add(Icons.of("newspaper", 17, Color.web("#65E99A")));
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

        thumb = new ImageView();
        thumb.setFitWidth(228);
        thumb.setFitHeight(134);
        thumb.setPreserveRatio(false);
        thumb.setSmooth(true);
        Rectangle clip = new Rectangle(228, 134);
        clip.setArcWidth(16);
        clip.setArcHeight(16);
        thumb.setClip(clip);
        StackPane thumbWrap = new StackPane(thumb);
        thumbWrap.getStyleClass().add("news-thumb");
        thumbWrap.setMinSize(228, 134);
        thumbWrap.setPrefSize(228, 134);
        thumbWrap.setMaxSize(228, 134);

        titleLabel = new Label();
        titleLabel.getStyleClass().add("news-title");
        titleLabel.setWrapText(true);
        titleLabel.setMaxWidth(Double.MAX_VALUE);
        textLabel = new Label();
        textLabel.getStyleClass().add("news-text");
        textLabel.setWrapText(true);
        textLabel.setMaxWidth(Double.MAX_VALUE);
        dateLabel = new Label();
        dateLabel.getStyleClass().add("news-date");

        Button prev = navButton("chevron-left", () -> switchTo(index - 1));
        Button next = navButton("chevron-right", () -> switchTo(index + 1));

        dots = new HBox(5);
        dots.setAlignment(Pos.CENTER_LEFT);
        dots.getStyleClass().add("news-dots");

        HBox footer = new HBox(7, dateLabel, dots, prev, next);
        footer.setAlignment(Pos.CENTER_LEFT);
        Region footerSpacer = new Region();
        HBox.setHgrow(footerSpacer, Priority.ALWAYS);
        footer.getChildren().add(1, footerSpacer);

        VBox body = new VBox(6, titleLabel, textLabel, footer);
        body.setAlignment(Pos.CENTER_LEFT);
        body.setPadding(new Insets(1, 0, 0, 2));
        body.setMinWidth(0);
        HBox.setHgrow(body, Priority.ALWAYS);

        content = new HBox(18, thumbWrap, body);
        content.setAlignment(Pos.CENTER_LEFT);
        content.getStyleClass().add("news-body");
        content.setOnMouseClicked(e -> {
            if (onAllNews != null) onAllNews.run();
        });

        getChildren().addAll(head, content);
        setSpacing(12);
        setPadding(new Insets(15, 18, 15, 18));

        render();
    }

    private Button navButton(String icon, Runnable action) {
        Button button = new Button();
        button.setGraphic(Icons.of(icon, 15, Color.web("#C9CFD5")));
        button.getStyleClass().add("news-nav");
        button.setOnAction(e -> action.run());
        return button;
    }

    private void switchTo(int target) {
        int size = items.size();
        int next = Math.floorMod(target, size);
        if (next == index) {
            return;
        }
        FadeTransition out = new FadeTransition(Duration.millis(80), content);
        out.setFromValue(1);
        out.setToValue(0.25);
        out.setInterpolator(Interpolator.EASE_BOTH);
        out.setOnFinished(e -> {
            index = next;
            render();
            FadeTransition in = new FadeTransition(
                    Duration.millis(140), content);
            in.setFromValue(0.25);
            in.setToValue(1);
            in.setInterpolator(Interpolator.EASE_BOTH);
            in.play();
        });
        out.play();
    }

    private void render() {
        NewsItem item = items.get(index);
        Image image = UiImages.resource(item.imagePath());
        if (image != null && !image.isError()) {
            thumb.setImage(image);
        }
        titleLabel.setText(item.title());
        textLabel.setText(item.text());
        dateLabel.setText(item.date());

        dots.getChildren().clear();
        for (int i = 0; i < items.size(); i++) {
            Button dot = new Button();
            dot.getStyleClass().add("news-dot");
            if (i == index) {
                dot.getStyleClass().add("news-dot-active");
            }
            final int target = i;
            dot.setOnAction(e -> switchTo(target));
            dots.getChildren().add(dot);
        }
    }
}
