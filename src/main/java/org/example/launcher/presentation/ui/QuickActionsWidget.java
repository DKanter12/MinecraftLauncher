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

/** Панель быстрых действий: папка, импорт сборки, настройки. */
public final class QuickActionsWidget extends VBox {

    public QuickActionsWidget(Runnable openFolder, Runnable importBuild,
                              Runnable settings) {
        getStyleClass().add("quick-widget");
        setMinHeight(196);
        setPrefHeight(196);
        setMaxHeight(196);

        HBox head = new HBox(9);
        head.setAlignment(Pos.CENTER_LEFT);
        head.getChildren().add(Icons.of("zap", 17, Color.web("#65E99A")));
        Label title = new Label(Lang.tr("home.quick"));
        title.getStyleClass().add("widget-title");
        head.getChildren().add(title);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(12);
        ColumnConstraints left = new ColumnConstraints();
        left.setPercentWidth(50);
        left.setHalignment(HPos.LEFT);
        ColumnConstraints right = new ColumnConstraints();
        right.setPercentWidth(50);
        right.setHalignment(HPos.LEFT);
        grid.getColumnConstraints().addAll(left, right);

        // Действия со сборками стоят рядом, настройки — отдельной
        // широкой строкой ниже, чтобы не оставалось пустой ячейки.
        grid.add(action("folder", "home.quick.folder", openFolder), 0, 0);
        grid.add(action("download", "home.quick.import", importBuild), 1, 0);
        grid.add(action("settings", "home.quick.settings", settings), 0, 1, 2, 1);

        getChildren().addAll(head, grid);
        setSpacing(12);
        setPadding(new Insets(15, 18, 14, 18));
    }

    private Button action(String icon, String key, Runnable action) {
        Label iconLabel = new Label();
        iconLabel.setGraphic(Icons.of(icon, 18, Color.web("#65E99A")));
        StackPane iconWrap = new StackPane(iconLabel);
        iconWrap.getStyleClass().add("quick-action-icon");
        iconWrap.setMinSize(36, 36);
        iconWrap.setPrefSize(36, 36);
        iconWrap.setMaxSize(36, 36);

        Label text = new Label(Lang.tr(key));
        text.getStyleClass().add("quick-action-text");
        HBox content = new HBox(11, iconWrap, text);
        content.setAlignment(Pos.CENTER_LEFT);

        Button button = new Button();
        button.setGraphic(content);
        button.getStyleClass().add("quick-action-btn");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setPrefHeight(60);
        button.setMinHeight(60);
        HBox.setHgrow(button, Priority.ALWAYS);
        button.setOnAction(e -> {
            if (action != null) action.run();
        });
        button.setOnMouseEntered(e -> animate(button, 1.02, -1));
        button.setOnMouseExited(e -> animate(button, 1.0, 0));
        return button;
    }

    private void animate(Button button, double scale, double lift) {
        ScaleTransition transition = new ScaleTransition(
                Duration.millis(130), button);
        transition.setToX(scale);
        transition.setToY(scale);
        javafx.animation.TranslateTransition move =
                new javafx.animation.TranslateTransition(
                        Duration.millis(130), button);
        move.setToY(lift);
        javafx.animation.ParallelTransition both =
                new javafx.animation.ParallelTransition(transition, move);
        both.play();
    }
}
