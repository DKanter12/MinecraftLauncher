package org.example.launcher.presentation.ui;

import javafx.animation.ScaleTransition;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.util.Duration;

import org.example.launcher.i18n.Lang;

/** Панель быстрых действий: папка, импорт, сервер, настройки. */
public final class QuickActionsWidget extends VBox {

    public QuickActionsWidget(Runnable openFolder, Runnable importBuild,
                              Runnable server, Runnable settings) {
        getStyleClass().add("quick-widget");
        setMinHeight(180);
        setPrefHeight(180);
        setMaxHeight(180);

        HBox head = new HBox(9);
        head.setAlignment(Pos.CENTER_LEFT);
        head.getChildren().add(Icons.of("zap", 17, Color.web("#65E99A")));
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
        grid.add(action("download", "home.quick.import", importBuild), 1, 0);
        grid.add(action("server", "home.quick.server", server), 0, 1);
        grid.add(action("settings", "home.quick.settings", settings), 1, 1);

        getChildren().addAll(head, grid);
        setSpacing(10);
        setPadding(new Insets(14, 18, 14, 18));
    }

    private Button action(String icon, String key, Runnable action) {
        Label iconLabel = new Label();
        iconLabel.setGraphic(Icons.of(icon, 18, Color.web("#65E99A")));
        StackPane iconWrap = new StackPane(iconLabel);
        iconWrap.getStyleClass().add("quick-action-icon");
        iconWrap.setMinSize(34, 34);
        iconWrap.setPrefSize(34, 34);
        iconWrap.setMaxSize(34, 34);

        Label text = new Label(Lang.tr(key));
        text.getStyleClass().add("quick-action-text");
        HBox content = new HBox(10, iconWrap, text);
        content.setAlignment(Pos.CENTER_LEFT);

        Button button = new Button();
        button.setGraphic(content);
        button.getStyleClass().add("quick-action-btn");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setPrefHeight(52);
        button.setMinHeight(52);
        HBox.setHgrow(button, Priority.ALWAYS);
        button.setOnAction(e -> {
            if (action != null) action.run();
        });
        button.setOnMouseEntered(e -> animate(button, 1.025));
        button.setOnMouseExited(e -> animate(button, 1.0));
        return button;
    }

    private void animate(Button button, double scale) {
        ScaleTransition transition = new ScaleTransition(
                Duration.millis(120), button);
        transition.setToX(scale);
        transition.setToY(scale);
        transition.play();
    }
}
