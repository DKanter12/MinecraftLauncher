package org.example.launcher.presentation.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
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

/** Виджет друзей онлайн (демонстрационные данные). */
public final class FriendsWidget extends VBox {

    public FriendsWidget(Runnable onAllFriends) {
        getStyleClass().add("friends-widget");
        setMinWidth(288);
        setPrefWidth(300);
        setMaxWidth(316);
        setMinHeight(320);
        setPrefHeight(320);
        setMaxHeight(320);

        Label title = new Label(Lang.tr("home.friends.online"));
        title.getStyleClass().add("friends-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Region dot = new Region();
        dot.getStyleClass().add("friends-online-dot");
        HBox header = new HBox(8, title, spacer, dot);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox rows = new VBox(0,
                row("/images/avatars/steve.png", "TheRealPlayer",
                        Lang.tr("home.friends.status.server"), "globe"),
                separator(),
                row("/images/avatars/alex.png", "PixelCraft",
                        Lang.tr("home.friends.status.menu"), "home"));
        rows.getStyleClass().add("friends-rows");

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

        getChildren().addAll(header, rows, grow, all);
        setSpacing(12);
        setPadding(new Insets(18, 18, 16, 18));
    }

    private Region separator() {
        Region line = new Region();
        line.getStyleClass().add("friends-separator");
        VBox.setMargin(line, new Insets(2, 0, 2, 58));
        return line;
    }

    private HBox row(String avatarPath, String name, String status,
                     String statusIcon) {
        Image image = UiImages.resource(avatarPath);
        ImageView avatar = new ImageView(image);
        avatar.setFitWidth(48);
        avatar.setFitHeight(48);
        avatar.setPreserveRatio(true);
        avatar.setSmooth(true);
        Rectangle clip = new Rectangle(48, 48);
        clip.setArcWidth(12);
        clip.setArcHeight(12);
        avatar.setClip(clip);
        StackPane avatarWrap = new StackPane(avatar);
        avatarWrap.getStyleClass().add("friend-avatar");
        avatarWrap.setMinSize(50, 50);
        avatarWrap.setPrefSize(50, 50);
        avatarWrap.setMaxSize(50, 50);

        Region presence = new Region();
        presence.getStyleClass().add("friend-presence");
        StackPane.setAlignment(presence, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(presence, new Insets(0, 1, 1, 0));
        avatarWrap.getChildren().add(presence);

        Label nameLabel = new Label(name);
        nameLabel.getStyleClass().add("friend-name");
        Node statusIconView = Icons.of(statusIcon, 12, Color.web("#8D959E"));
        Label statusLabel = new Label(status);
        statusLabel.getStyleClass().add("friend-status");
        HBox statusRow = new HBox(5, statusIconView, statusLabel);
        statusRow.setAlignment(Pos.CENTER_LEFT);
        VBox text = new VBox(3, nameLabel, statusRow);
        text.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);

        HBox row = new HBox(12, avatarWrap, text);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("friend-row");
        return row;
    }
}
