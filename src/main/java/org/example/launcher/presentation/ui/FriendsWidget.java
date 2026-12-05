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

/** Компактный виджет друзей онлайн (демонстрационные данные). */
public final class FriendsWidget extends VBox {

    public FriendsWidget(Runnable onAllFriends) {
        getStyleClass().add("friends-widget");
        setMinWidth(264);
        setPrefWidth(276);
        setMaxWidth(300);
        setMinHeight(300);
        setPrefHeight(300);
        setMaxHeight(300);

        Label title = new Label(Lang.tr("home.friends.online"));
        title.getStyleClass().add("friends-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Region dot = new Region();
        dot.getStyleClass().add("friends-online-dot");
        HBox header = new HBox(8, title, spacer, dot);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox rows = new VBox(8,
                row("/images/avatars/steve.png", "TheRealPlayer",
                        Lang.tr("home.friends.status.server")),
                row("/images/avatars/alex.png", "PixelCraft",
                        Lang.tr("home.friends.status.menu")));

        Label note = new Label(Lang.tr("home.friends.note"));
        note.getStyleClass().add("friends-note");
        note.setWrapText(true);

        Button all = new Button(Lang.tr("home.friends.all"));
        all.setGraphic(Icons.of("arrow-right", 15, Color.web("#65E99A")));
        all.setContentDisplay(javafx.scene.control.ContentDisplay.RIGHT);
        all.getStyleClass().add("friends-all");
        all.setMaxWidth(Double.MAX_VALUE);
        all.setOnAction(e -> {
            if (onAllFriends != null) onAllFriends.run();
        });

        Region grow = new Region();
        VBox.setVgrow(grow, Priority.ALWAYS);

        getChildren().addAll(header, rows, note, grow, all);
        setSpacing(12);
        setPadding(new Insets(16, 16, 14, 16));
    }

    private HBox row(String avatarPath, String name, String status) {
        Image image = UiImages.resource(avatarPath);
        ImageView avatar = new ImageView(image);
        avatar.setFitWidth(38);
        avatar.setFitHeight(38);
        avatar.setPreserveRatio(true);
        Rectangle clip = new Rectangle(38, 38);
        clip.setArcWidth(10);
        clip.setArcHeight(10);
        avatar.setClip(clip);
        StackPane avatarWrap = new StackPane(avatar);
        avatarWrap.getStyleClass().add("friend-avatar");
        avatarWrap.setMinSize(40, 40);
        avatarWrap.setPrefSize(40, 40);
        avatarWrap.setMaxSize(40, 40);

        Label nameLabel = new Label(name);
        nameLabel.getStyleClass().add("friend-name");
        Label statusLabel = new Label(status);
        statusLabel.getStyleClass().add("friend-status");
        VBox text = new VBox(2, nameLabel, statusLabel);
        text.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);

        Region online = new Region();
        online.getStyleClass().add("friend-online-dot");

        HBox row = new HBox(10, avatarWrap, text, online);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("friend-row");
        return row;
    }
}
