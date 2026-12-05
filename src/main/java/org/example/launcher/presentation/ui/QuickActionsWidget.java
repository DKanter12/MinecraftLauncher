package org.example.launcher.presentation.ui;

import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import org.example.launcher.i18n.Lang;

/** Панель быстрых действий: папка, импорт, сервер, настройки. */
public final class QuickActionsWidget extends VBox {

    public QuickActionsWidget(Runnable openFolder, Runnable importBuild,
                              Runnable server, Runnable settings) {
        getStyleClass().add("quick-widget");
        setMinHeight(160);
        setPrefHeight(160);
        setMaxHeight(160);

        HBox head = new HBox(8);
        head.setAlignment(Pos.CENTER_LEFT);
        head.getChildren().add(Icons.of("zap", 16, Color.web("#65E99A")));
        Label title = new Label(Lang.tr("home.quick"));
        title.getStyleClass().add("widget-title");
        head.getChildren().add(title);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        ColumnConstraints left = new ColumnConstraints();
        left.setPercentWidth(50);
        left.setHalignment(HPos.LEFT);
        ColumnConstraints right = new ColumnConstraints();
        right.setPercentWidth(50);
        right.setHalignment(HPos.LEFT);
        grid.getColumnConstraints().addAll(left, right);

        grid.add(action("folder", "home.quick.folder", openFolder), 0, 0);
        grid.add(action("file", "home.quick.import", importBuild), 1, 0);
        grid.add(action("globe", "home.quick.server", server), 0, 1);
        grid.add(action("wrench", "home.quick.settings", settings), 1, 1);

        getChildren().addAll(head, grid);
        setSpacing(10);
        setPadding(new Insets(13, 16, 14, 16));
    }

    private Button action(String icon, String key, Runnable action) {
        Label iconLabel = new Label();
        iconLabel.setGraphic(Icons.of(icon, 17, Color.web("#65E99A")));
        StackPane iconWrap = new StackPane(iconLabel);
        iconWrap.getStyleClass().add("quick-action-icon");
        iconWrap.setMinSize(30, 30);
        iconWrap.setPrefSize(30, 30);
        iconWrap.setMaxSize(30, 30);

        Label text = new Label(Lang.tr(key));
        text.getStyleClass().add("quick-action-text");
        HBox content = new HBox(9, iconWrap, text);
        content.setAlignment(Pos.CENTER_LEFT);

        Button button = new Button();
        button.setGraphic(content);
        button.getStyleClass().add("quick-action-btn");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setPrefHeight(46);
        button.setMinHeight(46);
        HBox.setHgrow(button, Priority.ALWAYS);
        button.setOnAction(e -> {
            if (action != null) action.run();
        });
        return button;
    }
}
