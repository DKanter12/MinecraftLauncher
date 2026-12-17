package org.example.launcher.presentation;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.StringConverter;

import org.example.launcher.application.importer.ImportAnalysis;
import org.example.launcher.application.importer.ImportCandidate;
import org.example.launcher.application.importer.ImportFormat;
import org.example.launcher.application.importer.ImportIssue;
import org.example.launcher.application.importer.ImportOptions;
import org.example.launcher.application.importer.ImportProgressListener;
import org.example.launcher.application.importer.ImportReport;
import org.example.launcher.application.importer.ImportService;
import org.example.launcher.application.importer.ImportSession;
import org.example.launcher.application.importer.ImportStage;
import org.example.launcher.domain.model.MinecraftVersion;
import org.example.launcher.domain.model.ModLoaderType;
import org.example.launcher.domain.model.ModLoaderVersion;
import org.example.launcher.domain.model.ModdedProfile;
import org.example.launcher.i18n.Lang;
import org.example.launcher.infrastructure.download.DownloadResult;
import org.example.launcher.infrastructure.download.DownloadTask;
import org.example.launcher.infrastructure.download.InstallationProgress;
import org.example.launcher.infrastructure.download.InstallationResult;
import org.example.launcher.infrastructure.filesystem.FileSystemBuildRepository;
import org.example.launcher.infrastructure.loaders.ModLoaderRegistry;
import org.example.launcher.infrastructure.loaders.ModLoaderVersionProvider;

/**
 * Modal universal-import window: source selection, background analysis,
 * editable preview (name/icon/install folder/Minecraft/loader/components),
 * progress with cancellation, and final report. All file/network/build logic
 * lives in {@link ImportService}/{@link ImportSession}; this class only
 * renders state and delegates user decisions.
 */
public class ImportDialog extends Stage {

    /** Outcome returned to the main window when the dialog closes. */
    public record Result(ImportReport report, boolean openBuild) {
    }

    private enum UiState {
        SOURCE, ANALYZING, PREVIEW, IMPORTING, RESULT
    }

    private record OpenedAnalysis(ImportSession session, ImportAnalysis analysis) {
    }

    private final ImportService importService;
    private final ModLoaderRegistry registry;
    private final FileSystemBuildRepository buildRepository;
    private final List<MinecraftVersion> manifestVersions;
    private final Path initialSource;
    private final Set<String> existingNames = new HashSet<>();

    private UiState state = UiState.SOURCE;
    private volatile ImportSession session;
    private volatile boolean closed;
    private ImportAnalysis analysis;
    private ImportReport report;
    private Result dialogResult;
    private long analysisGeneration;
    private int analysisTasksInFlight;
    private int loaderFetchGeneration;
    private boolean fetchingLoaderVersions;
    private boolean buildingPreview;
    private boolean switchingCandidate;
    private boolean candidateChosen;
    private boolean analysisInFlight;

    private final VBox card = new VBox(14);
    private final HBox stepper = new HBox(6);
    private final List<Label> stepLabels = new ArrayList<>();
    private final VBox contentHost = new VBox(12);
    private final HBox footer = new HBox(10);
    private Button closeButton;

    // Source stage
    private Label sourcePathLabel;
    private Label sourceErrorLabel;
    private VBox sourceDropzone;
    private Path lastDirectory;

    // Preview stage
    private TextField nameField;
    private ComboBox<ImportCandidate> candidateCombo;
    private ComboBox<String> mcCombo;
    private ComboBox<ModLoaderType> loaderCombo;
    private ComboBox<ModLoaderVersion> loaderVersionCombo;
    private VBox loaderVersionBox;
    private Label loaderVersionStatus;
    private Label installFolderLabel;
    private Label componentsLabel;
    private Label duplicateHint;
    private CheckBox autoRenameCheck;
    private Label detectedMcHint;
    private Label loaderUnknownHint;
    private Label candidateRequiredHint;
    private Button importButton;

    // Import stage
    private ProgressBar importProgressBar;
    private Label importStageLabel;
    private Label importDetailLabel;
    private Label importFilesLabel;
    private Button cancelImportButton;
    private int currentTotalTasks;
    private int currentCompletedTasks;

    private ImportDialog(Stage owner, ImportService importService,
                         ModLoaderRegistry registry,
                         FileSystemBuildRepository buildRepository,
                         List<MinecraftVersion> manifestVersions,
                         Path initialSource) {
        this.importService = importService;
        this.registry = registry;
        this.buildRepository = buildRepository;
        this.manifestVersions = manifestVersions == null
                ? List.of() : List.copyOf(manifestVersions);
        this.initialSource = initialSource;
        loadExistingNames();

        initStyle(StageStyle.TRANSPARENT);
        initModality(Modality.APPLICATION_MODAL);
        initOwner(owner);
        setResizable(false);
        if (owner != null) {
            setWidth(owner.getWidth());
            setHeight(owner.getHeight());
            setX(owner.getX());
            setY(owner.getY());
        }
        setTitle(Lang.tr("import.dialog.title"));
        setOnCloseRequest(event -> {
            if (state == UiState.IMPORTING) {
                event.consume();
                return;
            }
            markClosed();
        });

        buildScene(owner);
        renderSourceView(null, null);
    }

    /**
     * Opens the modal dialog. Returns {@code null} when the user closes it
     * before an import was attempted or completed.
     */
    public static Result show(Stage owner, ImportService importService,
                              ModLoaderRegistry registry,
                              FileSystemBuildRepository buildRepository,
                              List<MinecraftVersion> manifestVersions,
                              Path initialSource) {
        ImportDialog dialog = new ImportDialog(owner, importService, registry,
                buildRepository, manifestVersions, initialSource);
        if (initialSource != null) {
            Platform.runLater(() -> dialog.beginAnalysis(initialSource));
        }
        dialog.showAndWait();
        return dialog.dialogResult;
    }

    private void buildScene(Stage owner) {
        Label title = new Label(Lang.tr("import.dialog.title"));
        title.getStyleClass().add("modal-title");
        Label subtitle = new Label(Lang.tr("import.dialog.subtitle"));
        subtitle.getStyleClass().add("import-subtitle");
        subtitle.setWrapText(true);
        VBox titles = new VBox(3, title, subtitle);
        HBox.setHgrow(titles, Priority.ALWAYS);
        closeButton = new Button("\u2715");
        closeButton.getStyleClass().add("modal-close");
        closeButton.setOnAction(e -> close());
        HBox header = new HBox(12, titles, closeButton);
        header.setAlignment(Pos.TOP_LEFT);

        stepper.setAlignment(Pos.CENTER_LEFT);
        stepper.getStyleClass().add("import-stepper");
        String[] stepKeys = {
                "import.dialog.step.source", "import.dialog.step.analysis",
                "import.dialog.step.preview", "import.dialog.step.import",
                "import.dialog.step.result"};
        for (int i = 0; i < stepKeys.length; i++) {
            Label step = new Label((i + 1) + ". " + Lang.tr(stepKeys[i]));
            step.getStyleClass().add("import-step");
            step.setMaxWidth(Double.MAX_VALUE);
            step.setAlignment(Pos.CENTER);
            HBox.setHgrow(step, Priority.ALWAYS);
            stepLabels.add(step);
            stepper.getChildren().add(step);
        }

        ScrollPane scroll = new ScrollPane(contentHost);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(420);
        scroll.setMaxHeight(450);
        scroll.getStyleClass().add("import-scroll");
        contentHost.getStyleClass().add("import-content");

        footer.setAlignment(Pos.CENTER_RIGHT);
        footer.setPadding(new Insets(4, 0, 0, 0));

        card.getStyleClass().add("modal-card");
        card.setPrefWidth(760);
        card.setMaxWidth(760);
        card.setMaxHeight(Region.USE_PREF_SIZE);
        card.getChildren().addAll(header, stepper, scroll, footer);

        StackPane overlay = new StackPane();
        NewInstanceDialog.addBlurBackdrop(overlay, owner);
        HBox centered = new HBox(card);
        centered.setAlignment(Pos.CENTER);
        overlay.getChildren().add(centered);
        installDropHandlers(overlay);

        Scene scene = new Scene(overlay);
        scene.setFill(Color.TRANSPARENT);
        ThemeManager.apply(scene);
        setScene(scene);
        AppIcon.apply(this);
    }

    private void loadExistingNames() {
        existingNames.clear();
        try {
            for (ModdedProfile profile : buildRepository.loadProfiles()) {
                if (profile != null && profile.name() != null) {
                    existingNames.add(profile.name().trim()
                            .toLowerCase(Locale.ROOT));
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // UI hint only; the service still validates duplicates.
        }
    }

    // ------------------------------------------------------------------
    //  Drag & drop / source selection
    // ------------------------------------------------------------------

    private void installDropHandlers(StackPane overlay) {
        overlay.addEventFilter(DragEvent.DRAG_OVER, event -> {
            if (state == UiState.SOURCE && event.getDragboard().hasFiles()) {
                if (sourceDropzone != null
                        && !sourceDropzone.getStyleClass()
                                .contains("dropzone-active")) {
                    sourceDropzone.getStyleClass().add("dropzone-active");
                }
                event.acceptTransferModes(TransferMode.COPY);
            }
            event.consume();
        });
        overlay.addEventFilter(DragEvent.DRAG_EXITED, event -> {
            if (sourceDropzone != null) {
                sourceDropzone.getStyleClass().remove("dropzone-active");
            }
        });
        overlay.addEventFilter(DragEvent.DRAG_DROPPED, event -> {
            if (sourceDropzone != null) {
                sourceDropzone.getStyleClass().remove("dropzone-active");
            }
            boolean handled = false;
            if (state == UiState.SOURCE) {
                Path picked = pickDroppedPath(event.getDragboard());
                if (picked != null) {
                    beginAnalysis(picked);
                    handled = true;
                } else if (sourceErrorLabel != null) {
                    sourceErrorLabel.setText(
                            Lang.tr("import.dialog.source.invalid"));
                    sourceErrorLabel.setVisible(true);
                    sourceErrorLabel.setManaged(true);
                }
            }
            event.setDropCompleted(handled);
            event.consume();
        });
    }

    private static Path pickDroppedPath(Dragboard board) {
        if (board == null || !board.hasFiles()) {
            return null;
        }
        java.io.File first = board.getFiles().isEmpty()
                ? null : board.getFiles().get(0);
        if (first == null) {
            return null;
        }
        if (first.isDirectory()) {
            return first.toPath();
        }
        String name = first.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(".mrpack") || name.endsWith(".zip")) {
            return first.toPath();
        }
        return null;
    }

    private void renderSourceView(Path selected, String errorMessage) {
        state = UiState.SOURCE;
        analysisInFlight = false;
        analysis = null;
        report = null;
        updateStepper();
        contentHost.getChildren().clear();

        Label hint = new Label(Lang.tr("import.dialog.source.hint"));
        hint.getStyleClass().add("import-text");
        hint.setWrapText(true);
        hint.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);

        Label dropIcon = new Label("\uD83D\uDCE5");
        dropIcon.getStyleClass().add("import-drop-icon");
        Label dropText = new Label(Lang.tr("import.dialog.source.drop"));
        dropText.getStyleClass().add("import-action-title");

        Button chooseArchive = new Button(Lang.tr("import.dialog.choose.archive"));
        chooseArchive.getStyleClass().add("modal-button-primary");
        chooseArchive.setOnAction(e -> chooseArchive());
        Button chooseFolder = new Button(Lang.tr("import.dialog.choose.folder"));
        chooseFolder.getStyleClass().add("modal-button-ghost");
        chooseFolder.setOnAction(e -> chooseFolder());
        HBox buttons = new HBox(10, chooseArchive, chooseFolder);
        buttons.setAlignment(Pos.CENTER);

        sourceDropzone = new VBox(10, dropIcon, dropText, buttons);
        sourceDropzone.setAlignment(Pos.CENTER);
        sourceDropzone.setMinHeight(190);
        sourceDropzone.getStyleClass().addAll("import-dropzone",
                "import-dialog-dropzone");

        sourcePathLabel = new Label(selected == null
                ? Lang.tr("import.dialog.source.no.path")
                : Lang.tr("import.dialog.source.path", selected));
        sourcePathLabel.getStyleClass().add("import-muted");
        sourcePathLabel.setWrapText(true);

        sourceErrorLabel = new Label(errorMessage == null ? "" : errorMessage);
        sourceErrorLabel.getStyleClass().add("import-error-text");
        sourceErrorLabel.setWrapText(true);
        sourceErrorLabel.setVisible(errorMessage != null
                && !errorMessage.isBlank());
        sourceErrorLabel.setManaged(sourceErrorLabel.isVisible());

        contentHost.getChildren().addAll(hint, sourceDropzone,
                sourcePathLabel, sourceErrorLabel);
        renderFooter();
    }

    private void chooseArchive() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(Lang.tr("import.chooser.title"));
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter(
                        Lang.tr("import.chooser.filter"), "*.mrpack", "*.zip"),
                new FileChooser.ExtensionFilter("All files", "*.*"));
        if (lastDirectory != null && Files.isDirectory(lastDirectory)) {
            chooser.setInitialDirectory(lastDirectory.toFile());
        }
        java.io.File file = chooser.showOpenDialog(this);
        if (file != null) {
            lastDirectory = file.toPath().getParent();
            beginAnalysis(file.toPath());
        }
    }

    private void chooseFolder() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(Lang.tr("import.folder.chooser"));
        if (lastDirectory != null && Files.isDirectory(lastDirectory)) {
            chooser.setInitialDirectory(lastDirectory.toFile());
        }
        java.io.File folder = chooser.showDialog(this);
        if (folder != null) {
            lastDirectory = folder.toPath().getParent();
            beginAnalysis(folder.toPath());
        }
    }

    // ------------------------------------------------------------------
    //  Analysis
    // ------------------------------------------------------------------

    private void beginAnalysis(Path source) {
        if (source == null || state == UiState.IMPORTING) {
            return;
        }
        closeSessionQuietly();
        analysis = null;
        report = null;
        candidateChosen = false;
        long generation = ++analysisGeneration;
        renderAnalyzingView(source, null);
        analysisTasksInFlight++;
        Task<OpenedAnalysis> task = new Task<>() {
            @Override
            protected OpenedAnalysis call() throws Exception {
                ImportSession opened = importService.open(source);
                if (closed || generation != analysisGeneration) {
                    opened.close();
                    return null;
                }
                ImportAnalysis result = opened.analyze();
                return new OpenedAnalysis(opened, result);
            }
        };
        task.setOnSucceeded(e -> {
            OpenedAnalysis opened = task.getValue();
            analysisTasksInFlight = Math.max(0, analysisTasksInFlight - 1);
            if (opened == null) {
                if (closed) {
                    closeSessionQuietly();
                }
                return;
            }
            if (closed || generation != analysisGeneration) {
                opened.session().close();
                if (closed) {
                    closeSessionQuietly();
                }
                return;
            }
            session = opened.session();
            analysis = opened.analysis();
            renderPreview();
        });
        task.setOnFailed(e -> {
            analysisTasksInFlight = Math.max(0, analysisTasksInFlight - 1);
            if (closed) {
                closeSessionQuietly();
                return;
            }
            if (generation != analysisGeneration) {
                return;
            }
            Throwable cause = task.getException();
            renderSourceView(source, Lang.tr("import.dialog.analysis.failed",
                    messageOf(cause)));
        });
        FxTasks.run("import-analyze", task);
    }

    private void switchCandidate(ImportCandidate candidate) {
        if (candidate == null || session == null || state != UiState.PREVIEW) {
            return;
        }
        String root = candidate.root();
        if (analysis != null && analysis.packRoot().equals(root)) {
            return;
        }
        switchingCandidate = true;
        long generation = ++analysisGeneration;
        analysisTasksInFlight++;
        Task<ImportAnalysis> task = new Task<>() {
            @Override
            protected ImportAnalysis call() throws Exception {
                return session.analyze(root);
            }
        };
        task.setOnSucceeded(e -> {
            analysisTasksInFlight = Math.max(0, analysisTasksInFlight - 1);
            switchingCandidate = false;
            if (closed) {
                closeSessionQuietly();
                return;
            }
            if (generation != analysisGeneration) {
                return;
            }
            ImportAnalysis next = task.getValue();
            if (next == null) {
                return;
            }
            analysis = next;
            renderPreview();
        });
        task.setOnFailed(e -> {
            analysisTasksInFlight = Math.max(0, analysisTasksInFlight - 1);
            switchingCandidate = false;
            if (closed) {
                closeSessionQuietly();
                return;
            }
            if (generation != analysisGeneration) {
                return;
            }
            String message = LangHelperMessage.messageOf(task.getException());
            candidateChosen = false;
            closeSessionQuietly();
            session = null;
            analysis = null;
            renderSourceView(null, Lang.tr("import.dialog.analysis.failed",
                    message));
        });
        renderAnalyzingView(analysis == null ? null : analysis.source(),
                Lang.tr("import.dialog.preview.reanalyzing"));
        FxTasks.run("import-candidate-analyze", task);
    }

    private void renderAnalyzingView(Path source, String detail) {
        state = UiState.ANALYZING;
        updateStepper();
        contentHost.getChildren().clear();
        ProgressIndicator spinner = new ProgressIndicator();
        spinner.setPrefSize(38, 38);
        Label title = new Label(detail == null
                ? Lang.tr("import.dialog.analysis.title") : detail);
        title.getStyleClass().add("import-section-title");
        title.setWrapText(true);
        Label path = new Label(source == null ? ""
                : Lang.tr("import.dialog.source.path", source));
        path.getStyleClass().add("import-muted");
        path.setWrapText(true);
        HBox row = new HBox(16, spinner, new VBox(4, title, path));
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(40, 0, 40, 0));
        contentHost.getChildren().add(row);
        renderFooter();
    }

    // ------------------------------------------------------------------
    //  Preview
    // ------------------------------------------------------------------

    private void renderPreview() {
        if (analysis == null) {
            renderSourceView(null, null);
            return;
        }
        state = UiState.PREVIEW;
        buildingPreview = true;
        candidateRequiredHint = null;
        candidateCombo = null;
        fetchingLoaderVersions = false;
        loaderFetchGeneration++;
        updateStepper();
        contentHost.getChildren().clear();
        importButton = null;
        analysisInFlight = false;

        // --- Summary header: icon + name + format/version/description ---
        StackPane iconBox = new StackPane();
        iconBox.getStyleClass().add("import-icon-box");
        iconBox.setMinSize(78, 78);
        iconBox.setPrefSize(78, 78);
        iconBox.setMaxSize(78, 78);
        Node iconNode = packIconNode();
        if (iconNode != null) {
            iconBox.getChildren().add(iconNode);
        } else {
            Label placeholder = new Label("\uD83E\uDDE9");
            placeholder.getStyleClass().add("import-icon-placeholder");
            iconBox.getChildren().add(placeholder);
        }

        Label nameLabel = new Label(Lang.tr("import.dialog.preview.name"));
        nameLabel.getStyleClass().add("import-field-label");
        nameField = new TextField(analysis.name());
        nameField.getStyleClass().add("modal-input");
        nameField.setPromptText(Lang.tr("import.dialog.preview.name"));
        nameField.setMaxWidth(Double.MAX_VALUE);
        VBox nameBox = new VBox(4, nameLabel, nameField);

        Label metaLabel = new Label(Lang.tr("import.dialog.preview.format",
                formatDisplayName(analysis.format())));
        metaLabel.getStyleClass().add("import-muted");
        metaLabel.setWrapText(true);
        VBox headerMeta = new VBox(4, metaLabel);
        if (!analysis.version().isBlank()) {
            Label versionLabel = new Label(Lang.tr(
                    "import.dialog.preview.version", analysis.version()));
            versionLabel.getStyleClass().add("import-muted");
            versionLabel.setWrapText(true);
            headerMeta.getChildren().add(versionLabel);
        }
        if (!analysis.description().isBlank()) {
            Label desc = new Label(analysis.description());
            desc.getStyleClass().add("import-description");
            desc.setWrapText(true);
            headerMeta.getChildren().add(desc);
        }
        VBox headerRight = new VBox(8, nameBox, headerMeta);
        HBox.setHgrow(headerRight, Priority.ALWAYS);
        HBox summaryRow = new HBox(16, iconBox, headerRight);
        summaryRow.setAlignment(Pos.TOP_LEFT);

        // --- Candidate selection for nested archives/folders ---
        VBox candidateBox = null;
        if (analysis.candidates().size() > 1) {
            Label candidateLabel = new Label(
                    Lang.tr("import.dialog.analysis.candidate"));
            candidateLabel.getStyleClass().add("import-field-label");
            candidateCombo = new ComboBox<>();
            candidateCombo.getStyleClass().add("import-combo");
            candidateCombo.setMaxWidth(Double.MAX_VALUE);
            candidateCombo.setConverter(new StringConverter<>() {
                @Override
                public String toString(ImportCandidate item) {
                    return item == null ? "" : candidateSummary(item);
                }

                @Override
                public ImportCandidate fromString(String string) {
                    return null;
                }
            });
            candidateCombo.setItems(FXCollections.observableArrayList(
                    analysis.candidates()));
            candidateCombo.setPromptText(
                    Lang.tr("import.dialog.preview.candidate.prompt"));
            candidateCombo.setCellFactory(list -> new ListCell<>() {
                @Override
                protected void updateItem(ImportCandidate item,
                                          boolean empty) {
                    super.updateItem(item, empty);
                    setText(empty || item == null ? null
                            : candidateSummary(item));
                }
            });
            if (candidateChosen) {
                for (ImportCandidate candidate : analysis.candidates()) {
                    if (candidate.root().equals(analysis.packRoot())) {
                        candidateCombo.setValue(candidate);
                        break;
                    }
                }
            }
            candidateCombo.valueProperty().addListener((obs, old, value) -> {
                if (buildingPreview || switchingCandidate || value == null) {
                    return;
                }
                candidateChosen = true;
                if (analysis != null
                        && value.root().equals(analysis.packRoot())) {
                    updatePreviewValidation();
                    return;
                }
                switchCandidate(value);
            });
            Label candidateHint = new Label(
                    Lang.tr("import.dialog.preview.candidate.required"));
            candidateHint.getStyleClass().add("import-warning-text");
            candidateHint.setWrapText(true);
            setShown(candidateHint, !candidateChosen);
            candidateRequiredHint = candidateHint;
            candidateBox = new VBox(4, candidateLabel, candidateCombo,
                    candidateHint);
        }

        // --- Minecraft version / loader / loader version ---
        Label mcLabel = new Label(Lang.tr("import.dialog.preview.minecraft"));
        mcLabel.getStyleClass().add("import-field-label");
        mcCombo = new ComboBox<>();
        mcCombo.getStyleClass().add("import-combo");
        mcCombo.setMaxWidth(Double.MAX_VALUE);
        mcCombo.setPromptText(Lang.tr("import.dialog.preview.minecraft.prompt"));
        List<String> mcIds = new ArrayList<>();
        for (MinecraftVersion version : manifestVersions) {
            if (version != null && version.id() != null
                    && !mcIds.contains(version.id())) {
                mcIds.add(version.id());
            }
        }
        mcCombo.setItems(FXCollections.observableArrayList(mcIds));
        if (!analysis.minecraftVersion().isBlank()
                && mcIds.contains(analysis.minecraftVersion())) {
            mcCombo.setValue(analysis.minecraftVersion());
        }
        detectedMcHint = new Label();
        detectedMcHint.getStyleClass().add("import-warning-text");
        detectedMcHint.setWrapText(true);
        boolean detectedMissing = !analysis.minecraftVersion().isBlank()
                && mcCombo.getValue() == null;
        detectedMcHint.setText(detectedMissing
                ? Lang.tr("import.dialog.preview.minecraft.detected",
                        analysis.minecraftVersion()) : "");
        setShown(detectedMcHint, detectedMissing);
        VBox mcBox = new VBox(4, mcLabel, mcCombo, detectedMcHint);
        HBox.setHgrow(mcBox, Priority.ALWAYS);

        Label loaderLabel = new Label(Lang.tr("import.dialog.preview.loader"));
        loaderLabel.getStyleClass().add("import-field-label");
        loaderCombo = new ComboBox<>();
        loaderCombo.getStyleClass().add("import-combo");
        loaderCombo.setMaxWidth(Double.MAX_VALUE);
        loaderCombo.setPromptText(Lang.tr("import.dialog.preview.loader.prompt"));
        List<ModLoaderType> loaderTypes = supportedLoaders();
        loaderCombo.setItems(FXCollections.observableArrayList(loaderTypes));
        loaderCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(ModLoaderType type) {
                return type == null ? "" : type.displayName();
            }

            @Override
            public ModLoaderType fromString(String string) {
                return null;
            }
        });
        if (analysis.loaderType() != null
                && loaderTypes.contains(analysis.loaderType())) {
            loaderCombo.setValue(analysis.loaderType());
        }
        loaderUnknownHint = new Label();
        loaderUnknownHint.getStyleClass().add("import-warning-text");
        loaderUnknownHint.setWrapText(true);
        boolean loaderMissing = analysis.loaderType() == null;
        loaderUnknownHint.setText(loaderMissing
                ? Lang.tr("import.dialog.preview.loader.unknown") : "");
        setShown(loaderUnknownHint, loaderMissing);
        VBox loaderBox = new VBox(4, loaderLabel, loaderCombo, loaderUnknownHint);
        HBox.setHgrow(loaderBox, Priority.ALWAYS);
        HBox selectorsRow = new HBox(12, mcBox, loaderBox);

        Label lvLabel = new Label(Lang.tr(
                "import.dialog.preview.loader.version"));
        lvLabel.getStyleClass().add("import-field-label");
        loaderVersionCombo = new ComboBox<>();
        loaderVersionCombo.getStyleClass().add("import-combo");
        loaderVersionCombo.setMaxWidth(Double.MAX_VALUE);
        loaderVersionCombo.setPromptText(Lang.tr(
                "import.dialog.preview.loader.version.prompt"));
        loaderVersionCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(ModLoaderVersion item) {
                return item == null ? "" : item.loaderVersion();
            }

            @Override
            public ModLoaderVersion fromString(String string) {
                return null;
            }
        });
        loaderVersionCombo.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(ModLoaderVersion item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.loaderVersion());
            }
        });
        loaderVersionCombo.setDisable(true);
        loaderVersionStatus = new Label();
        loaderVersionStatus.getStyleClass().add("import-muted");
        loaderVersionStatus.setWrapText(true);
        loaderVersionBox = new VBox(4, lvLabel, loaderVersionCombo,
                loaderVersionStatus);
        HBox.setHgrow(loaderVersionBox, Priority.ALWAYS);

        Label folderLabel = new Label(Lang.tr("import.dialog.preview.folder"));
        folderLabel.getStyleClass().add("import-field-label");
        installFolderLabel = new Label();
        installFolderLabel.getStyleClass().add("import-folder-value");
        installFolderLabel.setWrapText(true);
        VBox folderBox = new VBox(4, folderLabel, installFolderLabel);
        HBox.setHgrow(folderBox, Priority.ALWAYS);
        HBox loaderRow = new HBox(12, loaderVersionBox, folderBox);

        Label componentsLabelTitle = new Label(
                Lang.tr("import.dialog.preview.components"));
        componentsLabelTitle.getStyleClass().add("import-field-label");
        componentsLabel = new Label();
        componentsLabel.getStyleClass().add("import-muted");
        componentsLabel.setWrapText(true);
        VBox componentsBox = new VBox(4, componentsLabelTitle, componentsLabel);

        // --- Counters and warnings ---
        VBox statsCard = new VBox(5);
        statsCard.getStyleClass().add("import-summary-card");
        statsCard.getChildren().add(labelWithClass(Lang.tr(
                "import.dialog.preview.files", analysis.fileCount(),
                analysis.modCount(), analysis.configCount(),
                analysis.worldCount()), "import-summary-line"));
        statsCard.getChildren().add(labelWithClass(Lang.tr(
                "import.dialog.preview.remote", analysis.remoteFileCount(),
                analysis.overrideFileCount(),
                formatBytes(analysis.totalBytes())), "import-summary-line"));
        if (analysis.serverOverridesPresent()) {
            statsCard.getChildren().add(labelWithClass(
                    Lang.tr("import.dialog.preview.server_overrides"),
                    "import-warning-text"));
        }

        VBox issuesPanel = new VBox(8);
        if (!analysis.criticalErrors().isEmpty()) {
            issuesPanel.getChildren().add(issuePanel(
                    Lang.tr("import.dialog.preview.errors",
                            analysis.criticalErrors().size()),
                    analysis.criticalErrors(), "import-issues-error"));
        }
        if (!analysis.warnings().isEmpty()) {
            issuesPanel.getChildren().add(issuePanel(
                    Lang.tr("import.dialog.preview.warnings",
                            analysis.warnings().size()),
                    analysis.warnings(), "import-issues-warning"));
        }

        // --- Duplicate name handling: default FAIL, opt-in rename ---
        duplicateHint = new Label();
        duplicateHint.getStyleClass().add("import-warning-text");
        duplicateHint.setWrapText(true);
        setShown(duplicateHint, false);
        autoRenameCheck = new CheckBox(Lang.tr(
                "import.dialog.preview.rename"));
        autoRenameCheck.getStyleClass().add("import-checkbox");
        autoRenameCheck.setWrapText(true);

        VBox duplicateBox = new VBox(6, duplicateHint, autoRenameCheck);
        duplicateBox.getStyleClass().add("import-duplicate-box");

        // --- Listeners & dynamic refresh ---
        nameField.textProperty().addListener((obs, old, value) -> {
            if (!buildingPreview) {
                updatePreviewValidation();
            }
        });
        autoRenameCheck.selectedProperty().addListener((obs, old, value) -> {
            if (!buildingPreview) {
                updatePreviewValidation();
            }
        });
        mcCombo.valueProperty().addListener((obs, old, value) -> {
            if (buildingPreview) {
                return;
            }
            refreshLoaderVersions();
        });
        loaderCombo.valueProperty().addListener((obs, old, value) -> {
            if (buildingPreview) {
                return;
            }
            updateLoaderHints();
            refreshLoaderVersions();
        });
        loaderVersionCombo.valueProperty().addListener((obs, old, value) -> {
            if (!buildingPreview) {
                updatePreviewValidation();
            }
        });

        contentHost.getChildren().addAll(summaryRow);
        if (candidateBox != null) {
            contentHost.getChildren().add(candidateBox);
        }
        contentHost.getChildren().addAll(selectorsRow, loaderRow,
                componentsBox, statsCard, issuesPanel, duplicateBox);

        buildingPreview = false;
        renderFooter();
        updateLoaderHints();
        refreshLoaderVersions();
    }

    private Node packIconNode() {
        if (analysis == null || !analysis.hasIcon()) {
            return null;
        }
        try {
            Image image = new Image(new ByteArrayInputStream(
                    analysis.iconBytes()));
            if (image.isError()) {
                return null;
            }
            ImageView view = new ImageView(image);
            view.setFitWidth(64);
            view.setFitHeight(64);
            view.setPreserveRatio(true);
            view.setSmooth(true);
            return view;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Label labelWithClass(String text, String styleClass) {
        Label label = new Label(text);
        label.getStyleClass().add(styleClass);
        label.setWrapText(true);
        return label;
    }

    private VBox issuePanel(String title, List<String> messages,
                            String styleClass) {
        Label heading = new Label(title);
        heading.getStyleClass().add("import-issues-title");
        VBox panel = new VBox(5, heading);
        panel.getStyleClass().addAll("import-issues-card", styleClass);
        for (String message : messages) {
            Label line = new Label("\u2022 " + message);
            line.getStyleClass().add("import-issue-line");
            line.setWrapText(true);
            panel.getChildren().add(line);
        }
        return panel;
    }

    private static void setShown(Node node, boolean shown) {
        if (node == null) {
            return;
        }
        node.setVisible(shown);
        node.setManaged(shown);
    }

    private List<ModLoaderType> supportedLoaders() {
        List<ModLoaderType> types = new ArrayList<>();
        types.add(ModLoaderType.VANILLA);
        for (ModLoaderType type : ModLoaderType.values()) {
            if (type != ModLoaderType.VANILLA
                    && registry.get(type).isPresent()) {
                types.add(type);
            }
        }
        return types;
    }

    private void updateLoaderHints() {
        if (loaderUnknownHint == null || analysis == null) {
            return;
        }
        boolean missing = loaderCombo != null
                && loaderCombo.getValue() == null;
        loaderUnknownHint.setText(missing
                ? Lang.tr("import.dialog.preview.loader.unknown") : "");
        setShown(loaderUnknownHint, missing);
    }

    private void refreshLoaderVersions() {
        if (state != UiState.PREVIEW || buildingPreview
                || loaderCombo == null || loaderVersionCombo == null) {
            return;
        }
        int generation = ++loaderFetchGeneration;
        ModLoaderType loader = loaderCombo.getValue();
        String mc = mcCombo.getValue();
        fetchingLoaderVersions = false;
        loaderVersionCombo.getItems().clear();
        loaderVersionCombo.setValue(null);
        loaderVersionCombo.setDisable(true);
        loaderVersionStatus.setText("");

        if (loader == null) {
            setShown(loaderVersionBox, false);
            updatePreviewValidation();
            return;
        }
        if (loader == ModLoaderType.VANILLA) {
            setShown(loaderVersionBox, false);
            updatePreviewValidation();
            return;
        }
        setShown(loaderVersionBox, true);
        if (mc == null) {
            loaderVersionStatus.setText(Lang.tr(
                    "import.dialog.preview.loader.select_version"));
            updatePreviewValidation();
            return;
        }
        ModLoaderVersionProvider provider = registry.get(loader)
                .map(ModLoaderRegistry.Entry::provider).orElse(null);
        if (provider == null) {
            loaderVersionStatus.setText(Lang.tr(
                    "import.error.loader_unsupported",
                    loader.displayName()));
            updatePreviewValidation();
            return;
        }

        fetchingLoaderVersions = true;
        loaderVersionStatus.setText(Lang.tr(
                "import.dialog.preview.loader.loading"));
        updatePreviewValidation();

        String desired = analysis != null
                && analysis.loaderType() == loader
                && mc.equals(analysis.minecraftVersion())
                ? analysis.loaderVersion() : "";
        String fetchMc = mc;
        ModLoaderType fetchLoader = loader;
        Task<List<ModLoaderVersion>> task = new Task<>() {
            @Override
            protected List<ModLoaderVersion> call() throws Exception {
                List<ModLoaderVersion> result = provider.fetchVersions(fetchMc);
                return result == null ? List.of() : result;
            }
        };
        task.setOnSucceeded(e -> {
            if (closed || state != UiState.PREVIEW
                    || generation != loaderFetchGeneration
                    || loaderVersionCombo == null) {
                return;
            }
            fetchingLoaderVersions = false;
            List<ModLoaderVersion> filtered = new ArrayList<>();
            for (ModLoaderVersion version : task.getValue()) {
                if (version != null
                        && version.loaderType() == fetchLoader
                        && fetchMc.equals(version.minecraftVersion())) {
                    filtered.add(version);
                }
            }
            boolean wasBuilding = buildingPreview;
            buildingPreview = true;
            loaderVersionCombo.setItems(
                    FXCollections.observableArrayList(filtered));
            loaderVersionCombo.setDisable(filtered.isEmpty());
            boolean selectedDesired = false;
            if (!desired.isBlank()) {
                for (ModLoaderVersion version : filtered) {
                    if (version.loaderVersion().equalsIgnoreCase(desired)) {
                        loaderVersionCombo.setValue(version);
                        selectedDesired = true;
                        break;
                    }
                }
            }
            buildingPreview = wasBuilding;
            if (filtered.isEmpty() && !desired.isBlank()) {
                loaderVersionStatus.setText(Lang.tr(
                        "import.dialog.preview.loader.unavailable",
                        desired, fetchLoader.displayName(), fetchMc));
            } else if (filtered.isEmpty()) {
                loaderVersionStatus.setText(Lang.tr(
                        "import.dialog.preview.loader.failed",
                        Lang.tr("import.error.loader_version_unavailable",
                                fetchLoader.displayName(), "?", fetchMc)));
            } else if (!desired.isBlank() && !selectedDesired) {
                loaderVersionStatus.setText(Lang.tr(
                        "import.dialog.preview.loader.unavailable",
                        desired, fetchLoader.displayName(), fetchMc));
            } else {
                loaderVersionStatus.setText("");
            }
            updatePreviewValidation();
        });
        task.setOnFailed(e -> {
            if (closed || state != UiState.PREVIEW
                    || generation != loaderFetchGeneration) {
                return;
            }
            fetchingLoaderVersions = false;
            String message = messageOf(task.getException());
            if (loaderVersionStatus != null) {
                loaderVersionStatus.setText(Lang.tr(
                        "import.dialog.preview.loader.failed", message));
            }
            if (loaderVersionCombo != null) {
                loaderVersionCombo.setDisable(true);
            }
            updatePreviewValidation();
        });
        FxTasks.run("import-loader-versions", task);
    }

    private void updatePreviewValidation() {
        if (state != UiState.PREVIEW || analysis == null
                || nameField == null) {
            return;
        }
        String name = nameField.getText() == null
                ? "" : nameField.getText().trim();
        ModLoaderType loader = loaderCombo == null
                ? null : loaderCombo.getValue();
        String mc = mcCombo == null ? null : mcCombo.getValue();
        ModLoaderVersion loaderVersion = loaderVersionCombo == null
                ? null : loaderVersionCombo.getValue();

        if (mc != null && loader != null && !name.isBlank()) {
            installFolderLabel.setText(ImportService.proposedInstallFolder(
                    loader, mc, name));
        } else {
            installFolderLabel.setText(Lang.tr(
                    "import.dialog.preview.folder.pending"));
        }

        List<String> components = new ArrayList<>();
        if (mc != null) {
            components.add("minecraft:" + mc);
        }
        if (loader != null && loader != ModLoaderType.VANILLA
                && loaderVersion != null) {
            components.add(loader.name().toLowerCase(Locale.ROOT) + ":"
                    + loaderVersion.loaderVersion());
        }
        componentsLabel.setText(components.isEmpty() ? "\u2014"
                : String.join(", ", components));

        boolean duplicate = !name.isEmpty() && isDuplicate(name);
        boolean rename = autoRenameCheck != null
                && autoRenameCheck.isSelected();
        if (duplicateHint != null) {
            if (!duplicate) {
                duplicateHint.setText("");
                setShown(duplicateHint, false);
            } else if (rename) {
                duplicateHint.setText(Lang.tr(
                        "import.dialog.preview.duplicate.rename",
                        uniqueName(name)));
                duplicateHint.getStyleClass().remove("import-warning-text");
                if (!duplicateHint.getStyleClass()
                        .contains("import-success-text")) {
                    duplicateHint.getStyleClass().add("import-success-text");
                }
                setShown(duplicateHint, true);
            } else {
                duplicateHint.setText(Lang.tr(
                        "import.dialog.preview.duplicate", name));
                duplicateHint.getStyleClass().remove("import-success-text");
                if (!duplicateHint.getStyleClass()
                        .contains("import-warning-text")) {
                    duplicateHint.getStyleClass().add("import-warning-text");
                }
                setShown(duplicateHint, true);
            }
        }

        boolean candidateMissing = analysis.ambiguous() && !candidateChosen;
        if (candidateRequiredHint != null) {
            candidateRequiredHint.setText(candidateMissing
                    ? Lang.tr("import.dialog.preview.candidate.required")
                    : "");
            setShown(candidateRequiredHint, candidateMissing);
        }

        boolean ready = !analysis.hasCriticalErrors()
                && !fetchingLoaderVersions
                && !switchingCandidate
                && !candidateMissing
                && !name.isEmpty()
                && mc != null
                && loader != null
                && (loader == ModLoaderType.VANILLA || loaderVersion != null)
                && (!duplicate || rename);
        if (importButton != null) {
            importButton.setDisable(!ready);
        }
    }

    private boolean isDuplicate(String name) {
        return existingNames.contains(name.trim().toLowerCase(Locale.ROOT));
    }

    private String uniqueName(String base) {
        String trimmed = base.trim();
        for (int i = 2; i < 100000; i++) {
            String candidate = trimmed + " (" + i + ")";
            if (!isDuplicate(candidate)) {
                return candidate;
            }
        }
        return trimmed + " (" + System.currentTimeMillis() + ")";
    }

    private String candidateSummary(ImportCandidate item) {
        String loader;
        if (item.loaderType() == null) {
            loader = Lang.tr("import.warn.loader_unknown");
        } else if (item.loaderType() == ModLoaderType.VANILLA) {
            loader = "Vanilla";
        } else {
            loader = item.loaderType().displayName()
                    + (item.loaderVersion().isBlank()
                            ? "" : " " + item.loaderVersion());
        }
        String mc = item.minecraftVersion().isBlank()
                ? "MC ?" : "MC " + item.minecraftVersion();
        return item.name() + " \u2014 " + mc + ", " + loader;
    }

    private String formatDisplayName(ImportFormat format) {
        if (format == null) {
            return Lang.tr("import.dialog.format.folder");
        }
        return switch (format) {
            case MODRINTH_MRPACK -> Lang.tr("import.dialog.format.modrinth");
            case PRISM_INSTANCE -> Lang.tr("import.dialog.format.prism");
            case MODRINTH_APP -> Lang.tr("import.dialog.format.modrinth_app");
            case CURSEFORGE_MANIFEST -> Lang.tr("import.dialog.format.curseforge");
            case GENERIC_ZIP -> Lang.tr("import.dialog.format.zip");
            case GENERIC_FOLDER -> Lang.tr("import.dialog.format.folder");
        };
    }

    // ------------------------------------------------------------------
    //  Import progress / cancellation
    // ------------------------------------------------------------------

    private void startImport() {
        if (state != UiState.PREVIEW || analysis == null || session == null
                || nameField == null || mcCombo == null || loaderCombo == null) {
            return;
        }
        ModLoaderType loader = loaderCombo.getValue();
        String mc = mcCombo.getValue();
        String name = nameField.getText() == null
                ? "" : nameField.getText().trim();
        ModLoaderVersion loaderVersion = loaderVersionCombo == null
                ? null : loaderVersionCombo.getValue();
        if (loader == null || mc == null || name.isEmpty()
                || (loader != ModLoaderType.VANILLA && loaderVersion == null)
                || (analysis.ambiguous() && !candidateChosen)
                || analysis.hasCriticalErrors()) {
            return;
        }
        boolean rename = autoRenameCheck != null
                && autoRenameCheck.isSelected();
        ImportOptions options = new ImportOptions(
                name,
                analysis.packRoot(),
                loader,
                loader == ModLoaderType.VANILLA
                        ? "" : loaderVersion.loaderVersion(),
                mc,
                rename ? ImportOptions.DuplicatePolicy.AUTO_RENAME
                        : ImportOptions.DuplicatePolicy.FAIL);

        showImportingView();
        AtomicBoolean cancel = new AtomicBoolean(false);
        if (cancelImportButton != null) {
            cancelImportButton.setOnAction(e -> {
                cancel.set(true);
                cancelImportButton.setDisable(true);
                cancelImportButton.setText(
                        Lang.tr("import.dialog.import.cancelling"));
            });
        }

        ImportProgressListener listener = (stage, message) ->
                Platform.runLater(() -> updateImportProgress(stage, message));
        InstallationProgress installationProgress = new InstallationProgress() {
            @Override
            public void onStart(int totalTasks, long totalBytes) {
                Platform.runLater(() -> {
                    currentTotalTasks = totalTasks;
                    currentCompletedTasks = 0;
                    if (importProgressBar != null) {
                        importProgressBar.setProgress(totalTasks <= 0
                                ? ProgressBar.INDETERMINATE_PROGRESS : 0);
                    }
                    if (importFilesLabel != null) {
                        importFilesLabel.setText(Lang.tr(
                                "import.dialog.import.files", 0, totalTasks));
                    }
                });
            }

            @Override
            public void onFileStart(int taskIndex, DownloadTask task) {
                // Detail lines are delivered by ImportProgressListener.
            }

            @Override
            public void onFileComplete(int taskIndex, DownloadResult result) {
                Platform.runLater(() -> {
                    currentCompletedTasks = Math.max(currentCompletedTasks,
                            taskIndex + 1);
                    if (importProgressBar != null) {
                        double progress = currentTotalTasks <= 0
                                ? ProgressBar.INDETERMINATE_PROGRESS
                                : Math.min(1.0, currentCompletedTasks
                                        / (double) currentTotalTasks);
                        importProgressBar.setProgress(progress);
                    }
                    if (importFilesLabel != null) {
                        importFilesLabel.setText(Lang.tr(
                                "import.dialog.import.files",
                                currentCompletedTasks, currentTotalTasks));
                    }
                });
            }

            @Override
            public void onComplete(InstallationResult result) {
                Platform.runLater(() -> {
                    if (importProgressBar != null) {
                        importProgressBar.setProgress(1);
                    }
                    if (importFilesLabel != null && result != null) {
                        importFilesLabel.setText(Lang.tr(
                                "import.dialog.import.files",
                                result.totalTasks(), result.totalTasks()));
                    }
                });
            }
        };

        ImportSession activeSession = session;
        Task<ImportReport> task = new Task<>() {
            @Override
            protected ImportReport call() {
                return activeSession.execute(options, manifestVersions,
                        listener, installationProgress, cancel::get);
            }
        };
        task.setOnSucceeded(e -> {
            if (closed) {
                return;
            }
            ImportReport result = task.getValue();
            if (result == null) {
                result = ImportReport.failed(ImportStage.ERROR,
                        analysis == null ? null : analysis.source(),
                        analysis == null ? null : analysis.format(),
                        name, Lang.tr("import.error.generic"), List.of());
            }
            report = result;
            renderResultView(result);
        });
        task.setOnFailed(e -> {
            if (closed) {
                return;
            }
            Throwable cause = task.getException();
            ImportReport failed = ImportReport.failed(ImportStage.ERROR,
                    analysis == null ? null : analysis.source(),
                    analysis == null ? null : analysis.format(),
                    name, Lang.tr("import.error.generic")
                            + (cause == null || cause.getMessage() == null
                                    ? "" : ": " + cause.getMessage()),
                    List.of());
            report = failed;
            renderResultView(failed);
        });
        FxTasks.run("import-build", task);
    }

    private void showImportingView() {
        state = UiState.IMPORTING;
        updateStepper();
        updateHeaderControls();
        contentHost.getChildren().clear();
        Label title = new Label(Lang.tr("import.dialog.import.title"));
        title.getStyleClass().add("import-section-title");
        importStageLabel = new Label(Lang.tr("import.stage.analyzing"));
        importStageLabel.getStyleClass().add("import-stage-line");
        importStageLabel.setWrapText(true);
        importDetailLabel = new Label(Lang.tr("import.dialog.stage.analyzing"));
        importDetailLabel.getStyleClass().add("import-muted");
        importDetailLabel.setWrapText(true);
        importProgressBar = new ProgressBar(ProgressBar.INDETERMINATE_PROGRESS);
        importProgressBar.setMaxWidth(Double.MAX_VALUE);
        importProgressBar.setPrefHeight(18);
        importFilesLabel = new Label(Lang.tr("import.dialog.import.files",
                0, 0));
        importFilesLabel.getStyleClass().add("import-muted");
        VBox box = new VBox(10, title, importStageLabel, importProgressBar,
                importFilesLabel, importDetailLabel);
        box.setPadding(new Insets(24, 0, 24, 0));
        contentHost.getChildren().add(box);
        renderFooter();
    }

    private void updateImportProgress(ImportStage stage, String message) {
        if (state != UiState.IMPORTING) {
            return;
        }
        if (stage != null && importStageLabel != null) {
            importStageLabel.setText(stageDisplayName(stage));
        }
        if (message != null && !message.isBlank()
                && importDetailLabel != null) {
            importDetailLabel.setText(message);
        }
    }

    private String stageDisplayName(ImportStage stage) {
        if (stage == null) {
            return "";
        }
        return switch (stage) {
            case SOURCE -> Lang.tr("import.dialog.step.source");
            case ANALYZING -> Lang.tr("import.stage.analyzing");
            case PREVIEW -> Lang.tr("import.dialog.step.preview");
            case INSTALLING_VERSION -> Lang.tr("import.dialog.stage.installing");
            case DOWNLOADING -> Lang.tr("import.dialog.stage.downloading");
            case COPYING -> Lang.tr("import.dialog.stage.copying");
            case COMPLETE -> Lang.tr("import.dialog.stage.done");
            case CANCELLED -> Lang.tr("import.dialog.stage.cancelled");
            case ERROR -> Lang.tr("import.dialog.stage.error");
        };
    }

    // ------------------------------------------------------------------
    //  Result / report
    // ------------------------------------------------------------------

    private void renderResultView(ImportReport result) {
        state = UiState.RESULT;
        updateStepper();
        updateHeaderControls();
        contentHost.getChildren().clear();

        boolean cancelled = result.cancelled();
        boolean success = result.success();
        boolean partial = result.partial();
        String headingKey;
        String text;
        String icon;
        String iconStyle;
        if (cancelled) {
            headingKey = "import.dialog.result.cancelled";
            text = Lang.tr("import.dialog.result.cancelled.text");
            icon = "\u25A0";
            iconStyle = "import-result-icon-cancelled";
        } else if (success) {
            headingKey = partial
                    ? "import.dialog.result.partial"
                    : "import.dialog.result.success";
            text = partial
                    ? Lang.tr("import.dialog.result.partial.text",
                            result.packName())
                    : Lang.tr("import.dialog.result.success.text",
                            result.packName());
            icon = partial ? "!" : "\u2713";
            iconStyle = partial
                    ? "import-result-icon-warning"
                    : "import-result-icon-success";
        } else {
            headingKey = "import.dialog.result.failed";
            text = result.profile() != null
                    ? Lang.tr("import.dialog.result.partial.failed")
                    : Lang.tr("import.dialog.result.failed.text");
            icon = "!";
            iconStyle = "import-result-icon-error";
        }

        Label iconLabel = new Label(icon);
        iconLabel.getStyleClass().addAll("import-result-icon", iconStyle);
        Label title = new Label(Lang.tr(headingKey));
        title.getStyleClass().add("import-section-title");
        Label textLabel = new Label(text);
        textLabel.getStyleClass().add("import-muted");
        textLabel.setWrapText(true);
        VBox titleBox = new VBox(4, title, textLabel);
        HBox.setHgrow(titleBox, Priority.ALWAYS);
        HBox header = new HBox(14, iconLabel, titleBox);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox content = new VBox(8,
                labelWithClass(Lang.tr("import.dialog.result.stats",
                        result.downloaded(), result.copied(), result.skipped(),
                        result.failed()), "import-summary-line"),
                labelWithClass(Lang.tr("import.dialog.result.content",
                        result.mods(), result.configs(), result.worlds(),
                        formatBytes(result.bytes())), "import-summary-line"));
        if (result.profile() != null) {
            ModdedProfile profile = result.profile();
            Label profileLine = labelWithClass(profile.name() + " \u00B7 "
                    + profile.summary() + " \u00B7 " + profile.gameDirPath(),
                    "import-folder-value");
            content.getChildren().add(profileLine);
        }
        if (!result.errorMessage().isBlank() && !success && !cancelled) {
            Label error = labelWithClass(result.errorMessage(),
                    "import-error-text");
            content.getChildren().add(error);
        }
        VBox summaryCard = new VBox(content);
        summaryCard.getStyleClass().add("import-summary-card");

        Label reportTitle = new Label(Lang.tr("import.dialog.result.issues",
                result.issues().size()));
        reportTitle.getStyleClass().add("import-field-label");
        VBox issuesBox = new VBox(6);
        if (result.issues().isEmpty()) {
            Label none = new Label(Lang.tr("import.dialog.result.no.issues"));
            none.getStyleClass().add("import-muted");
            issuesBox.getChildren().add(none);
        } else {
            for (ImportIssue issue : result.issues()) {
                String message = issue.path().isBlank()
                        ? issue.message()
                        : issue.path() + " \u2014 " + issue.message();
                String prefixKey = switch (issue.severity()) {
                    case CRITICAL -> "import.dialog.issue.error";
                    case WARNING -> "import.dialog.issue.warning";
                    case INFO -> "import.dialog.issue.info";
                };
                Label line = new Label(Lang.tr(prefixKey, message));
                line.setWrapText(true);
                line.getStyleClass().add("import-issue-line");
                if (issue.isCritical()) {
                    line.getStyleClass().add("import-error-text");
                } else if (issue.severity() == ImportIssue.Severity.WARNING) {
                    line.getStyleClass().add("import-warning-text");
                } else {
                    line.getStyleClass().add("import-muted");
                }
                issuesBox.getChildren().add(line);
            }
        }
        VBox reportCard = new VBox(6, reportTitle, issuesBox);
        reportCard.getStyleClass().add("import-summary-card");

        contentHost.getChildren().addAll(header, summaryCard, reportCard);
        renderFooter();
    }

    // ------------------------------------------------------------------
    //  Footer / stepper / lifecycle
    // ------------------------------------------------------------------

    private void renderFooter() {
        footer.getChildren().clear();
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        switch (state) {
            case SOURCE -> {
                Button close = ghostButton(Lang.tr("import.dialog.close"));
                close.setOnAction(e -> close());
                footer.getChildren().addAll(spacer, close);
            }
            case ANALYZING -> {
                Button close = ghostButton(Lang.tr("import.dialog.close"));
                close.setOnAction(e -> close());
                footer.getChildren().addAll(spacer, close);
            }
            case PREVIEW -> {
                importButton = primaryButton(Lang.tr("import.dialog.step.import"));
                importButton.setOnAction(e -> startImport());
                Button back = ghostButton(Lang.tr("import.dialog.back"));
                back.setOnAction(e -> {
                    closeSessionQuietly();
                    session = null;
                    renderSourceView(analysis == null ? null
                            : analysis.source(), null);
                });
                footer.getChildren().addAll(spacer, back, importButton);
                updatePreviewValidation();
            }
            case IMPORTING -> {
                cancelImportButton = ghostButton(
                        Lang.tr("import.dialog.import.cancel"));
                footer.getChildren().addAll(spacer, cancelImportButton);
            }
            case RESULT -> {
                ImportReport result = report;
                Button close = ghostButton(Lang.tr("import.dialog.close"));
                close.setOnAction(e -> {
                    if (report != null && dialogResult == null) {
                        dialogResult = new Result(report, false);
                    }
                    close();
                });
                if (result != null && result.profile() != null) {
                    Button open = primaryButton(Lang.tr(
                            "import.dialog.result.open"));
                    open.setOnAction(e -> {
                        dialogResult = new Result(result, true);
                        close();
                    });
                    footer.getChildren().addAll(spacer, close, open);
                } else if (result != null && analysis != null
                        && !analysis.hasCriticalErrors()) {
                    Button edit = primaryButton(Lang.tr(
                            "import.dialog.result.edit"));
                    edit.setOnAction(e -> {
                        report = null;
                        renderPreview();
                    });
                    Button other = ghostButton(Lang.tr(
                            "import.dialog.result.retry"));
                    other.setOnAction(e -> resetToSource());
                    footer.getChildren().addAll(spacer, close, other, edit);
                } else {
                    Button other = primaryButton(Lang.tr(
                            "import.dialog.result.retry"));
                    other.setOnAction(e -> resetToSource());
                    footer.getChildren().addAll(spacer, close, other);
                }
            }
        }
    }

    private void resetToSource() {
        closeSessionQuietly();
        session = null;
        analysis = null;
        report = null;
        candidateChosen = false;
        dialogResult = null;
        renderSourceView(null, null);
    }

    private Button primaryButton(String text) {
        Button button = new Button(text);
        button.getStyleClass().add("modal-button-primary");
        return button;
    }

    private Button ghostButton(String text) {
        Button button = new Button(text);
        button.getStyleClass().add("modal-button-ghost");
        return button;
    }

    private void updateHeaderControls() {
        if (closeButton != null) {
            closeButton.setDisable(state == UiState.IMPORTING);
        }
    }

    private void updateStepper() {
        int active = switch (state) {
            case SOURCE -> 0;
            case ANALYZING -> 1;
            case PREVIEW -> 2;
            case IMPORTING -> 3;
            case RESULT -> 4;
        };
        for (int i = 0; i < stepLabels.size(); i++) {
            Label step = stepLabels.get(i);
            step.getStyleClass().removeAll("import-step-active",
                    "import-step-done", "import-step-error",
                    "import-step-cancelled");
            if (i < active) {
                step.getStyleClass().add("import-step-done");
            } else if (i == active) {
                if (state == UiState.RESULT && report != null) {
                    if (report.cancelled()) {
                        step.getStyleClass().add("import-step-cancelled");
                    } else if (!report.success()) {
                        step.getStyleClass().add("import-step-error");
                    } else {
                        step.getStyleClass().add("import-step-active");
                    }
                } else {
                    step.getStyleClass().add("import-step-active");
                }
            }
        }
    }

    private void markClosed() {
        if (state == UiState.RESULT && report != null
                && dialogResult == null) {
            dialogResult = new Result(report, false);
        }
        closed = true;
        if (analysisTasksInFlight == 0) {
            closeSessionQuietly();
        }
    }

    private void closeSessionQuietly() {
        ImportSession current = session;
        session = null;
        if (current != null) {
            try {
                current.close();
            } catch (RuntimeException ignored) {
                // Temporary workspace cleanup must not block closing.
            }
        }
    }

    @Override
    public void close() {
        if (state == UiState.IMPORTING) {
            return;
        }
        markClosed();
        super.close();
    }

    private static String messageOf(Throwable error) {
        if (error == null) {
            return "";
        }
        String message = error.getMessage();
        if (message == null || message.isBlank()) {
            return error.getClass().getSimpleName();
        }
        return message;
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        }
        if (bytes < 1024L * 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.1f MB",
                    bytes / (1024.0 * 1024.0));
        }
        return String.format(Locale.ROOT, "%.2f GB",
                bytes / (1024.0 * 1024.0 * 1024.0));
    }

    /** Small indirection so nested task classes can reuse message extraction. */
    private static final class LangHelperMessage {
        private LangHelperMessage() {
        }

        static String messageOf(Throwable error) {
            return ImportDialog.messageOf(error);
        }
    }
}
