package org.example.launcher.presentation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import org.example.launcher.domain.model.ModdedProfile;
import org.example.launcher.i18n.Lang;

/**
 * Диалог «удалить все, кроме выбранных»: пользователь отмечает сборки,
 * которые нужно сохранить, а остальные удаляются разом.
 */
public final class BulkDeleteDialog extends Stage {

    private List<ModdedProfile> toDelete;

    private BulkDeleteDialog(Stage owner, List<ModdedProfile> profiles) {
        initStyle(StageStyle.UTILITY);
        initModality(Modality.APPLICATION_MODAL);
        initOwner(owner);
        setResizable(false);
        setTitle(Lang.tr("bulk.keep.title"));

        Label title = new Label(Lang.tr("bulk.keep.title"));
        title.getStyleClass().add("modal-title");
        Label hint = new Label(Lang.tr("bulk.keep.hint"));
        hint.getStyleClass().add("settings-value");
        hint.setWrapText(true);
        VBox header = new VBox(6, title, hint);

        VBox rows = new VBox(4);
        Map<ModdedProfile, CheckBox> checks = new LinkedHashMap<>();
        for (ModdedProfile profile : profiles) {
            CheckBox check = new CheckBox(profile.name() + "  \u00b7  "
                    + profile.summary());
            check.getStyleClass().add("bulk-check");
            check.setMaxWidth(Double.MAX_VALUE);
            checks.put(profile, check);
            rows.getChildren().add(check);
        }

        ScrollPane scroll = new ScrollPane(rows);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPrefViewportHeight(320);
        scroll.getStyleClass().add("settings-scroll");

        Button cancel = new Button(Lang.tr("button.cancel"));
        cancel.getStyleClass().add("modal-button-ghost");
        cancel.setCancelButton(true);
        cancel.setOnAction(e -> close());

        Button confirm = new Button();
        confirm.getStyleClass().add("card-danger-button");

        Label count = new Label();
        count.getStyleClass().add("settings-value");

        Runnable refresh = () -> {
            long kept = checks.values().stream()
                    .filter(CheckBox::isSelected).count();
            int deleting = profiles.size() - (int) kept;
            confirm.setText(Lang.tr("bulk.keep.action", deleting));
            confirm.setDisable(kept == 0 || deleting <= 0);
            count.setText(Lang.tr("bulk.keep.selected", kept,
                    profiles.size()));
        };
        checks.values().forEach(check ->
                check.selectedProperty().addListener(
                        (obs, old, val) -> refresh.run()));
        refresh.run();

        confirm.setOnAction(e -> {
            List<ModdedProfile> result = new ArrayList<>();
            checks.forEach((profile, check) -> {
                if (!check.isSelected()) {
                    result.add(profile);
                }
            });
            toDelete = result;
            close();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(10, count, spacer, cancel, confirm);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(12, 0, 0, 0));

        VBox root = new VBox(14, header, scroll, footer);
        root.getStyleClass().add("window-dark");
        root.setPadding(new Insets(18));
        root.setPrefWidth(520);

        Scene scene = new Scene(root);
        ThemeManager.apply(scene);
        setScene(scene);
        AppIcon.apply(this);
    }

    /**
     * Показывает диалог и возвращает сборки, которые нужно удалить
     * (все неотмеченные), либо {@code null} при отмене.
     */
    public static List<ModdedProfile> showKeep(Stage owner,
                                               List<ModdedProfile> profiles) {
        if (profiles == null || profiles.isEmpty()) {
            return List.of();
        }
        BulkDeleteDialog dialog = new BulkDeleteDialog(owner, profiles);
        dialog.showAndWait();
        return dialog.toDelete;
    }
}
