package org.example.launcher.presentation;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.RotateTransition;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.MenuItem;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundImage;
import javafx.scene.layout.BackgroundPosition;
import javafx.scene.layout.BackgroundRepeat;
import javafx.scene.layout.BackgroundSize;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;
import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;

import org.example.launcher.infrastructure.server.BuildSummary;
import org.example.launcher.infrastructure.server.DistributionSources;
import org.example.launcher.infrastructure.server.ServerAuthService;
import org.example.launcher.infrastructure.server.ServerSession;
import org.example.launcher.infrastructure.server.api.LauncherServerApi;
import org.example.launcher.infrastructure.server.api.OfflineLauncherServerApi;
import org.example.launcher.infrastructure.filesystem.GameDirectory;
import org.example.launcher.infrastructure.download.DownloadResult;
import org.example.launcher.infrastructure.download.DownloadTask;
import org.example.launcher.infrastructure.download.InstallationProgress;
import org.example.launcher.infrastructure.download.InstallationResult;
import org.example.launcher.application.build.ModpackImporter;
import org.example.launcher.application.build.ServerBuildInstaller;
import org.example.launcher.domain.model.GameProfile;
import org.example.launcher.domain.model.MinecraftVersion;
import org.example.launcher.domain.model.ModLoaderVersion;
import org.example.launcher.domain.model.ModdedProfile;
import org.example.launcher.infrastructure.http.UrlFetcher;
import org.example.launcher.infrastructure.java.DefaultJavaFinder;
import org.example.launcher.infrastructure.elyby.ElyAuthService;
import org.example.launcher.infrastructure.java.JavaFinder;
import org.example.launcher.domain.model.LauncherPreferences;
import org.example.launcher.infrastructure.settings.FileSettingsRepository;
import org.example.launcher.infrastructure.filesystem.FileSystemBuildRepository;
import org.example.launcher.infrastructure.filesystem.ProfileService;
import org.example.launcher.infrastructure.skins.SkinService;
import org.example.launcher.infrastructure.mojang.VersionManifestCache;
import org.example.launcher.infrastructure.mojang.VersionService;
import org.example.launcher.infrastructure.loaders.ModLoaderRegistry;
import org.example.launcher.domain.model.ModLoaderType;
import org.example.launcher.application.build.Build;
import org.example.launcher.application.build.CreateBuildUseCase;
import org.example.launcher.application.build.BuildRequest;
import org.example.launcher.application.account.AccountManager;
import org.example.launcher.application.build.ModScanner;
import org.example.launcher.application.java.JavaEnvironmentManager;
import org.example.launcher.application.launch.BuildLaunchListener;
import org.example.launcher.application.launch.BuildLaunchManager;
import org.example.launcher.application.launch.CrashReport;
import org.example.launcher.application.launch.LaunchStage;
import org.example.launcher.core.LauncherContext;
import org.example.launcher.infrastructure.loaders.ModdedVersionService;
import org.example.launcher.infrastructure.updater.AppVersion;
import org.example.launcher.infrastructure.updater.LauncherUpdate;
import org.example.launcher.infrastructure.updater.PortableUpdateInstaller;
import org.example.launcher.infrastructure.updater.UpdateService;
import org.example.launcher.i18n.Lang;
import org.example.launcher.presentation.ui.BuildCardView;
import org.example.launcher.presentation.ui.FeaturedBuildCard;
import org.example.launcher.presentation.ui.Icons;
import org.example.launcher.presentation.ui.NewsWidget;
import org.example.launcher.presentation.ui.UiImages;
import org.example.launcher.domain.model.VersionType;

/**
 * Строит главное окно лаунчера и управляет им.
 * <p>
 * Раскладка (BorderPane):
 * <pre>
 * +--------+--------------------------------------------------+
 * | Навиг. | Верхняя панель: заголовок + поиск + пилюля ак-та |
 * | панель +--------------------------------------------------+
 * | Инст.  | Виды (центральный стек):                          |
 * | Проф.  |  Мои инстансы — чипы фильтров + карточки          |
 * | Настр. |  Профили — управление аккаунтами                  |
 * |        |  Настройки — папки, Java, сервер, о программе     |
 * |        +--------------------------------------------------+
 * |        | Подвал: статус + информация о лаунчере            |
 * +--------+--------------------------------------------------+
 * </pre>
 * <p>
 * Всё — это инстанс (ванильный или модовый), у каждого свой
 * игровой каталог. Новые инстансы создаются через один простой
 * диалог (имя → чипы загрузчиков → список версий → список версий
 * загрузчика); манифест Mojang подгружается лишь в фоне,
 * чтобы питать этот диалог.
 */
public class MainView {

    private static final Logger LOG = Logger.getLogger(MainView.class.getName());

    /** Пул обложек сборок: каждой сборке назначается своя картинка. */
    private static final String[] COVER_POOL = {
            "castle", "vanilla", "hardcore", "skyblock", "forest",
            "sunset", "cherry", "night", "autumn", "mountain",
            "hero", "update"};

    /** Файл-маркер выбранной обложки в каталоге сборки. */
    private static final String COVER_MARKER = "launcher-cover.txt";

    private final VersionService versionService;
    private final JavaFinder javaFinder;
    private final JavaEnvironmentManager javaEnvironmentManager;
    private final ProfileService profileService;
    private final FileSettingsRepository preferences;
    private final ElyAuthService elyAuthService;
    private final SkinService skinService;
    private final ModLoaderRegistry modLoaderRegistry;
    private final FileSystemBuildRepository buildRepository;
    private final CreateBuildUseCase createBuildUseCase;
    private final AccountManager accountManager;
    private final BuildLaunchManager buildLaunchManager;
    private final ModpackImporter modpackImporter;

    private BorderPane root;
    private StackPane sceneRoot;
    private StackPane accountMenuOverlay;
    private StackPane dropOverlay;
    private Label statusLabel;
    private boolean versionsLoadFailed = false;

    // Боковая навигация + виды
    private enum View {
        HOME, INSTANCES, MODS, RESOURCEPACKS, PROFILES, SERVER,
        IMPORT, CREATE, SETTINGS
    }

    private View currentView = View.HOME;
    /** Табы Header: текстовые + иконочные (профили, настройки). */
    private final List<Button> headerTabs = new ArrayList<>();
    private StackPane viewStack;
    private TextField instanceSearchField;

    // Виды «Импорт» и «Создать»
    private VBox importView;
    private VBox createView;
    private Label importStatusLabel;
    private HBox importDropzone;

    // Вид инстансов (сетка карточек)
    private FlowPane instanceCards;
    private ScrollPane instancesScroll;
    private HBox instanceFilterChips;
    private Label instanceCountLabel;
    private ToggleGroup instanceFilterGroup;
    private String selectedInstanceId;
    private String instanceSearchText = "";
    private ModLoaderType instanceLoaderFilter;
    /** Сортировка библиотеки: запуск / имя / создание / версия / моды. */
    private ComboBox<String> instanceSortCombo;
    /** Сколько карточек сборок в строке: 0 — автоматически по ширине. */
    private int instanceCardsPerRow = 0;
    private ComboBox<String> instancePerRowCombo;
    /** Постоянная обложка каждой сборки (id → индекс пула, -1 — заглушка). */
    private final Map<String, Integer> instanceCoverIndex = new HashMap<>();
    /** Сохранённые привязки обложек: id сборки → имя картинки или "plain". */
    private final Map<String, String> coverAssignments = new HashMap<>();
    private boolean coverAssignmentsLoaded;
    /** Показывать заглушку загрузки, пока список сборок не прочитан. */
    private boolean instancesLoading = true;
    /** Текст ошибки чтения списка сборок, если загрузка не удалась. */
    private String instancesLoadError;
    /** Сборка, у которой последний запуск упал: красное состояние карточки. */
    private String lastFailedProfileId;

    // Новый главный экран, боковая навигация и общая шапка
    private VBox homeView;
    private VBox modsView;
    private VBox resourcePacksView;
    private StackPane mainBackdrop;
    private ScrollPane homeScroll;
    private StackPane homeLastBuildSlot;
    private GridPane homeBuildsGrid;
    private int homeGridColumns = 4;
    private Label homeBuildCountLabel;
    private Region topbarNotificationDot;
    private Label sidebarAccountName;
    private Label sidebarAccountStatus;
    private Region sidebarOnlineDot;
    private Button sidebarProfilesButton;
    private VBox sidebarAccountCard;
    private javafx.scene.Node sidebarAccountArrow;
    private Region sidebarActivePill;
    private final List<Button> sidebarNavButtons = new ArrayList<>();
    private final Map<String, Image> imageCache = new HashMap<>();
    private final Set<String> favoriteInstanceIds = new HashSet<>();

    // Остальные виды
    private VBox instancesView;
    private VBox profilesView;
    private VBox profilesBox;
    private ScrollPane settingsView;
    private ComboBox<Lang.Language> languageCombo;
    private ColorPicker themeBgPicker;
    private ColorPicker themeAccentPicker;
    private HBox themePreview;
    private TextField javaPathField;
    private Label serverSessionLabel;
    private Label footerVersionLabel;
    private Label currentVersionLabel;
    private Label updateStatusLabel;
    /** Идёт автоматическая установка обновления (скачивание/применение). */
    private volatile boolean automaticUpdateRunning;
    private TextField buildsGitField;
    private Label buildsStatusLabel;
    private ComboBox<DistributionSources.BuildsSource> buildsModeCombo;
    private TextField yandexLinkField;
    private TextField buildsTokenField;
    private VBox buildsGitBox;
    private VBox buildsYandexBox;

    // Защита от повторного запуска: попытка запуска блокирует все кнопки «Играть»
    private boolean versionPlayInFlight = false;
    /** Инстанс, проходящий запуск, если есть (одиночный запуск). */
    private String launchingProfileId;
    private String launchingStatusText = Lang.tr("launch.launching");

    /** Этап запуска выбранной сборки — управляет видом кнопки и прогрессом. */
    private enum LaunchUiState {
        NONE, VERIFYING, REPAIRING, INSTALLING_JAVA, STARTING, RUNNING
    }

    private LaunchUiState launchingUiState = LaunchUiState.NONE;
    /** Прогресс восстановления/установки 0..1; -1 — неизвестен. */
    private double launchingProgress = -1;
    private int launchingTotalTasks;
    /** Текущий файл/действие для подробностей в подвале. */
    private String launchingDetail = "";
    /** Ссылки на элементы активной карточки для точечного обновления. */
    private Button launchingCardButton;
    private ProgressBar launchingCardBar;
    private ProgressBar footerProgressBar;

    // Режим массового выбора сборок на карточках
    private boolean bulkMode = false;
    private final Set<String> bulkSelected = new java.util.LinkedHashSet<>();
    private HBox bulkBar;
    private Label bulkCountLabel;
    private Button bulkDeleteButton;

    // Инстансы (сетка карточек)
    private List<ModdedProfile> moddedProfiles = List.of();
    /** Сборки, реально показанные после фильтра и поиска. */
    private List<ModdedProfile> shownInstances = List.of();

    // Бэкенд распространения сборок для входа на сервер. Локальный
    // UI сборок удалён; библиотека distribution под ним остаётся для
    // переиспользования (см. org.example.launcher.distribution).
    private ServerAuthService serverAuthService;
    private ServerSession serverSession;

    // Вкладка «Сборки от Админа»: текущий бэкенд + установщик серверных сборок
    private LauncherServerApi buildsBackend;
    private ServerBuildInstaller serverBuildInstaller;
    private VBox serverView;
    private VBox serverBuildsList;
    private Label serverModeLabel;
    private List<BuildSummary> serverBuilds = List.of();
    private boolean serverBuildsLoading = false;

    // Магазин сборок (по референсу): счётчик, поиск, фильтры-чипы, сортировка
    private Label serverCountLabel;
    private TextField serverSearchField;
    private String serverSearchText = "";
    private ComboBox<String> serverSortCombo;
    private HBox serverMcChips;
    private ToggleGroup serverMcChipGroup;
    private String serverMcFilter;
    private VBox serverLoaderBox;
    private final List<CheckBox> serverLoaderChecks = new ArrayList<>();
    private FlowPane serverCardsFlow;

    // Секция «Рекомендуем»: рисуется только когда источник даёт
    // рекомендованные сборки (метаданные рекомендаций — будущая функция)
    private VBox serverRecommendedBox;

    // Плашка Crash Analyzer: последний краш запуска (живёт до закрытия)
    private VBox serverCrashBar;
    private Label serverCrashTextLabel;
    private CrashReport serverLastCrash;
    private ModdedProfile serverLastCrashProfile;

    // Состояние запуска инстанса

    // Аккаунт
    private ComboBox<GameProfile> accountCombo;
    private Button addAccountButton;
    private ImageView avatarView;
    private Label avatarPlaceholder;
    private StackPane avatarRing;
    private GameProfile selectedProfile;
    private boolean suppressSelectionListener = false;
    private Timer elyRefreshTimer;

    /** Версии манифеста Mojang — питают диалог создания. */
    private List<MinecraftVersion> manifestVersions = List.of();

    public MainView(LauncherContext context) {
        this.versionService = context.versionService();
        this.javaFinder = context.javaFinder();
        this.javaEnvironmentManager = context.javaEnvironmentManager();
        this.profileService = context.profileService();
        this.preferences = context.preferences();
        try {
            this.instanceCardsPerRow = this.preferences.loadInstancesPerRow();
        } catch (IOException | RuntimeException ignored) {
            this.instanceCardsPerRow = 0;
        }
        this.elyAuthService = context.elyAuthService();
        this.skinService = context.skinService();
        this.modLoaderRegistry = context.modLoaderRegistry();
        this.buildRepository = context.buildRepository();
        this.createBuildUseCase = context.createBuildUseCase();
        this.accountManager = context.accountManager();
        this.buildLaunchManager = context.buildLaunchManager();
        this.modpackImporter = new ModpackImporter(createBuildUseCase,
                modLoaderRegistry, buildRepository, new UrlFetcher());
        serverSession = null;
        applyDistributionSettings();
        serverSession = serverAuthService.restoreSession().orElse(null);
        buildView();
    }

    public javafx.scene.Parent getView() {
        return sceneRoot;
    }

    /**
     * (Пере)привязывает бэкенд сборок из настроек: git-бэкенд, когда
     * задана ссылка на репозиторий сборок, иначе локальный режим.
     * Смена бэкенда сбрасывает прошлую серверную сессию — её
     * токен принадлежит другому бэкенду.
     */
    private void applyDistributionSettings() {
        String mode = "YANDEX";
        String gitUrl = null;
        String yandexLink = DistributionSources.YANDEX_BUILDS_LINK_DEFAULT;
        String token = "";
        try {
            LauncherPreferences saved = preferences.loadPreferences();
            mode = saved.buildsSourceMode() != null ? saved.buildsSourceMode() : "YANDEX";
            gitUrl = saved.buildsGitUrl();
            String savedLink = saved.yandexDiskLink();
            if (savedLink != null && !savedLink.isBlank()) {
                yandexLink = savedLink;
            }
            token = saved.buildsToken() != null ? saved.buildsToken() : "";
        } catch (IOException ignored) {
            // оставляем умолчания: yandex со встроенной ссылкой
        }
        LauncherServerApi backend;
        if ("GITHUB".equalsIgnoreCase(mode)) {
            backend = DistributionSources.createBuildsBackend(gitUrl);
        } else if ("LOCAL".equalsIgnoreCase(mode)) {
            backend = new OfflineLauncherServerApi();
        } else {
            backend = DistributionSources.createYandexBackend(token, yandexLink);
        }
        buildsBackend = backend;
        serverBuildInstaller = new ServerBuildInstaller(backend,
                modLoaderRegistry, createBuildUseCase, buildRepository);
        serverAuthService = new ServerAuthService(backend,
                GameDirectory.defaultDirectory().root()
                        .resolve(ServerAuthService.SESSION_FILE_NAME));
        if (serverSession != null) {
            try {
                serverAuthService.logout();
            } catch (IOException ignored) {
                // файл токена уже удалён — нормально
            }
            serverSession = null;
        }
    }

    // ------------------------------------------------------------------
    //  Построение UI
    // ------------------------------------------------------------------

    private void buildView() {
        root = new BorderPane();
        root.getStyleClass().add("root-pane");

        homeView = buildHomeView();
        instancesView = buildInstancesView();
        modsView = buildPlaceholderView(
                "nav.mods", "placeholder.mods.title", "placeholder.mods.text",
                "placeholder.mods.open", "mods");
        resourcePacksView = buildPlaceholderView(
                "nav.resourcepacks", "placeholder.packs.title",
                "placeholder.packs.text", "placeholder.packs.open",
                "resourcepacks");
        profilesView = buildProfilesView();
        settingsView = buildSettingsView();
        serverView = buildServerView();
        importView = buildImportView();
        createView = buildCreateView();
        viewStack = new StackPane(homeView, instancesView, modsView,
                resourcePacksView, profilesView, serverView, importView,
                createView, settingsView);
        viewStack.getStyleClass().add("content-stack");

        mainBackdrop = buildMainBackdrop();
        StackPane content = new StackPane(mainBackdrop, viewStack);
        BorderPane main = new BorderPane(content);
        main.setBottom(buildFooter());
        main.getStyleClass().add("main-shell");

        root.setLeft(buildAppSidebar());
        root.setCenter(main);

        // Прозрачный слой поверх всего окна для выпадающего меню аккаунта:
        // меню живёт в сцене, а не в отдельном popup, поэтому выглядит
        // частью интерфейса и корректно попадает на скриншоты.
        sceneRoot = new StackPane(root);
        sceneRoot.getStyleClass().add("scene-root");
        accountMenuOverlay = new StackPane();
        accountMenuOverlay.getStyleClass().add("account-menu-layer");
        accountMenuOverlay.setPickOnBounds(true);
        accountMenuOverlay.setVisible(false);
        accountMenuOverlay.setMouseTransparent(true);
        accountMenuOverlay.setOnMouseClicked(e -> hideAccountMenu());
        sceneRoot.getChildren().add(accountMenuOverlay);

        // Глобальный drag & drop: файл или папку сборки можно бросить в любое
        // место окна. Показываем подсказку поверх интерфейса и переходим на
        // страницу «Импорт», чтобы прогресс и диалоги были сразу видны.
        Label dropHint = new Label(Lang.tr("import.drop.hint"));
        dropHint.getStyleClass().add("scene-drop-hint");
        dropOverlay = new StackPane(dropHint);
        dropOverlay.getStyleClass().add("scene-drop-overlay");
        dropOverlay.setVisible(false);
        dropOverlay.setMouseTransparent(true);
        sceneRoot.getChildren().add(dropOverlay);
        sceneRoot.addEventFilter(DragEvent.DRAG_OVER, this::onSceneDragOver);
        sceneRoot.addEventFilter(DragEvent.DRAG_EXITED, this::onSceneDragExited);
        sceneRoot.addEventFilter(DragEvent.DRAG_DROPPED, this::onSceneDragDropped);

        showView(initialView());
        if ("account".equals(System.getProperty("mdd.debugAccountMenu"))) {
            Platform.runLater(() -> {
                Timeline t = new Timeline(new KeyFrame(
                        javafx.util.Duration.seconds(3),
                        e -> showAccountMenu(sidebarAccountCard)));
                t.play();
            });
        }
    }

    /**
     * Стартовая вкладка: «Главная», либо вкладка из системного
     * свойства mdd.openView (для проверки интерфейса, напр.
     * -Dmdd.openView=SERVER). Некорректное значение игнорируется.
     */
    private static View initialView() {
        String flag = System.getProperty("mdd.openView");
        if (flag != null) {
            try {
                return View.valueOf(flag.trim().toUpperCase(
                        java.util.Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // неизвестная вкладка — открываем главную
            }
        }
        return View.HOME;
    }

    // ------------------------------------------------------------------
    //  Новый каркас: боковая навигация, шапка, фон и главный экран
    // ------------------------------------------------------------------

    /** Левая тёмная панель: бренд, разделы и карточка профиля. */
    private VBox buildAppSidebar() {
        ImageView creeper = imageView("/images/decor/creeper.png", 32, 32);
        if (creeper != null) {
            creeper.setSmooth(true);
        }
        StackPane brandIcon = new StackPane();
        brandIcon.getStyleClass().add("sidebar-brand-icon");
        brandIcon.setMinSize(44, 44);
        brandIcon.setPrefSize(44, 44);
        brandIcon.setMaxSize(44, 44);
        if (creeper != null) {
            brandIcon.getChildren().add(creeper);
        }

        Label brandName = new Label("DKanter");
        brandName.getStyleClass().add("sidebar-brand-name");
        Label brandSub = new Label("LAUNCHER");
        brandSub.getStyleClass().add("sidebar-brand-sub");
        VBox brandText = new VBox(1, brandName, brandSub);
        brandText.setAlignment(Pos.CENTER_LEFT);
        HBox brand = new HBox(12, brandIcon, brandText);
        brand.setAlignment(Pos.CENTER_LEFT);
        brand.getStyleClass().add("sidebar-brand");

        Label section = new Label(Lang.tr("sidebar.section"));
        section.getStyleClass().add("sidebar-section");

        VBox nav = new VBox(5,
                sidebarNavItem("home", "nav.home", View.HOME),
                sidebarNavItem("builds", "nav.builds", View.INSTANCES),
                sidebarNavItem("mods", "nav.mods", View.MODS),
                sidebarNavItem("packs", "nav.resourcepacks",
                        View.RESOURCEPACKS),
                sidebarNavItem("settings", "nav.settings", View.SETTINGS));
        nav.getStyleClass().add("sidebar-nav");

        sidebarActivePill = new Region();
        sidebarActivePill.getStyleClass().add("sidebar-nav-pill");
        sidebarActivePill.setMouseTransparent(true);
        sidebarActivePill.setMaxWidth(Double.MAX_VALUE);
        sidebarActivePill.setMinHeight(56);
        sidebarActivePill.setPrefHeight(56);
        sidebarActivePill.setMaxHeight(56);
        StackPane navStack = new StackPane(sidebarActivePill, nav);
        StackPane.setAlignment(sidebarActivePill, Pos.TOP_LEFT);
        navStack.setMaxHeight(Region.USE_PREF_SIZE);

        VBox navBlock = new VBox(8, section, navStack);
        navBlock.getStyleClass().add("sidebar-nav-block");

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        VBox accountCard = buildSidebarAccount();
        VBox bottomBlock = new VBox(10, buildSidebarUtilities(), accountCard);

        VBox sidebar = new VBox(20, brand, navBlock, spacer, bottomBlock);
        sidebar.getStyleClass().add("app-sidebar");
        sidebar.setPrefWidth(244);
        sidebar.setMinWidth(244);
        sidebar.setMaxWidth(244);
        return sidebar;
    }

    /** Профиль внизу sidebar: аватар, ник, статус и меню аккаунтов. */
    private VBox buildSidebarAccount() {
        avatarView = new ImageView();
        avatarView.setFitWidth(46);
        avatarView.setFitHeight(46);
        avatarView.setPreserveRatio(true);
        avatarView.setSmooth(true);
        Rectangle avatarMask = new Rectangle(46, 46);
        avatarMask.setArcWidth(12);
        avatarMask.setArcHeight(12);
        avatarView.setClip(avatarMask);
        avatarView.setVisible(false);

        avatarPlaceholder = new Label();
        avatarPlaceholder.getStyleClass().add("avatar-placeholder");
        setPlaceholderAvatar(false);
        avatarRing = new StackPane(avatarPlaceholder, avatarView);
        avatarRing.getStyleClass().add("avatar-ring");

        sidebarAccountName = new Label(Lang.tr("account.none"));
        sidebarAccountName.getStyleClass().add("sidebar-account-name");
        sidebarAccountName.setMaxWidth(126);
        sidebarAccountStatus = new Label(Lang.tr("sidebar.account.hint"));
        sidebarAccountStatus.getStyleClass().add("sidebar-account-status");

        Region onlineDot = new Region();
        onlineDot.getStyleClass().add("sidebar-online-dot");
        sidebarOnlineDot = onlineDot;
        HBox statusRow = new HBox(6, onlineDot, sidebarAccountStatus);
        statusRow.setAlignment(Pos.CENTER_LEFT);

        VBox accountText = new VBox(3, sidebarAccountName, statusRow);
        accountText.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(accountText, Priority.ALWAYS);

        sidebarAccountArrow = Icons.of("chevron-down", 17,
                Color.web("#8B939C"));
        HBox row = new HBox(11, avatarRing, accountText, sidebarAccountArrow);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("sidebar-profile-row");

        // Скрытый ComboBox остаётся источником аккаунтов для остальной логики.
        accountCombo = new ComboBox<>();
        accountCombo.setPromptText(Lang.tr("account.none"));
        accountCombo.setVisible(false);
        accountCombo.setManaged(false);
        accountCombo.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(GameProfile profile) {
                if (profile == null) return "";
                String type = profile.isElyBy() ? Lang.tr("account.type.ely")
                        : Lang.tr("account.type.offline");
                return profile.name() + type;
            }

            @Override
            public GameProfile fromString(String string) {
                return null;
            }
        });
        accountCombo.getSelectionModel().selectedItemProperty().addListener(
                (obs, old, val) -> {
                    if (suppressSelectionListener) return;
                    if (val != null) {
                        selectedProfile = val;
                        saveLastSelectedAccount(val.name());
                    }
                    updateAvatar(val);
                    updateSidebarAccount();
                });
        accountCombo.setTooltip(new Tooltip(Lang.tr("account.tip")));

        addAccountButton = new Button();
        addAccountButton.getStyleClass().add("header-icon-button");
        addAccountButton.setOnAction(e -> onAddAccount());
        addAccountButton.setTooltip(new Tooltip(Lang.tr("account.add.tip")));

        sidebarProfilesButton = new Button();
        sidebarProfilesButton.getStyleClass().add("sidebar-account-button");
        sidebarProfilesButton.setOnAction(e -> showView(View.PROFILES));

        VBox accountCard = new VBox(2, row, accountCombo);
        accountCard.getStyleClass().add("sidebar-account");
        accountCard.setOnMouseClicked(e -> showAccountMenu(accountCard));
        sidebarAccountCard = accountCard;
        return accountCard;
    }

    /** Выпадающее меню профиля: аккаунты и действия. */
    private void showAccountMenu(javafx.scene.Node anchor) {
        if (accountMenuOverlay == null) {
            return;
        }
        if (accountMenuOverlay.isVisible()) {
            hideAccountMenu();
            return;
        }

        VBox menu = new VBox(2);
        menu.getStyleClass().add("account-menu");
        // Меню не выходит за пределы боковой панели и не перекрывает карточки
        menu.setMinWidth(216);
        menu.setPrefWidth(216);
        menu.setMaxWidth(216);
        menu.setMaxHeight(Region.USE_PREF_SIZE);
        menu.setPadding(new Insets(7));

        if (accountCombo != null && !accountCombo.getItems().isEmpty()) {
            for (GameProfile profile : accountCombo.getItems()) {
                boolean current = selectedProfile != null
                        && Objects.equals(
                                profile.uuid().orElse(profile.name()),
                                selectedProfile.uuid()
                                        .orElse(selectedProfile.name()));
                menu.getChildren().add(accountMenuRow(profile, current));
            }
            Region separator = new Region();
            separator.getStyleClass().add("account-menu-separator");
            VBox.setMargin(separator, new Insets(5, 4, 5, 4));
            menu.getChildren().add(separator);
        }

        menu.getChildren().addAll(
                accountMenuAction("plus", Lang.tr("account.add.short"),
                        this::onAddAccount),
                accountMenuAction("users", Lang.tr("nav.profiles"),
                        () -> showView(View.PROFILES)),
                accountMenuAction("settings", Lang.tr("nav.settings"),
                        () -> showView(View.SETTINGS)));

        StackPane.setAlignment(menu, Pos.BOTTOM_LEFT);
        StackPane.setMargin(menu, new Insets(0, 0, 94, 16));

        accountMenuOverlay.getChildren().setAll(menu);
        accountMenuOverlay.setOpacity(1);
        accountMenuOverlay.setMouseTransparent(false);
        accountMenuOverlay.setVisible(true);
        setAccountMenuOpen(true);

        menu.setOpacity(0);
        menu.setTranslateY(10);
        FadeTransition fade = new FadeTransition(
                javafx.util.Duration.millis(150), menu);
        fade.setToValue(1);
        fade.play();
        TranslateTransition slide = new TranslateTransition(
                javafx.util.Duration.millis(160), menu);
        slide.setToY(0);
        slide.setInterpolator(Interpolator.EASE_OUT);
        slide.play();
    }

    /** Скрывает выпадающее меню аккаунтов и возвращает стрелку на место. */
    private void hideAccountMenu() {
        if (accountMenuOverlay == null || !accountMenuOverlay.isVisible()) {
            return;
        }
        accountMenuOverlay.getChildren().clear();
        accountMenuOverlay.setMouseTransparent(true);
        accountMenuOverlay.setVisible(false);
        setAccountMenuOpen(false);
    }

    /** Строка аккаунта в выпадающем меню: голова, ник, тип и галочка. */
    private HBox accountMenuRow(GameProfile profile, boolean current) {
        StackPane headWrap = new StackPane();
        headWrap.getStyleClass().add("account-menu-head");
        headWrap.setMinSize(30, 30);
        headWrap.setPrefSize(30, 30);
        headWrap.setMaxSize(30, 30);
        if (profile.isElyBy()) {
            ImageView head = new ImageView(defaultHead());
            head.setFitWidth(30);
            head.setFitHeight(30);
            head.setPreserveRatio(true);
            head.setSmooth(true);
            Rectangle clip = new Rectangle(30, 30);
            clip.setArcWidth(8);
            clip.setArcHeight(8);
            head.setClip(clip);
            loadMenuHead(profile, head);
            headWrap.getChildren().add(head);
        } else {
            // У офлайн-аккаунта скина нет: вместо чужой головы — значок офлайна.
            headWrap.getStyleClass().add("account-menu-head-offline");
            headWrap.getChildren().add(offlineGlyph(16));
        }

        Label name = new Label(profile.name());
        name.getStyleClass().add("account-menu-name");
        Label type = new Label(profile.isElyBy()
                ? "Ely.by" : Lang.tr("account.offline"));
        type.getStyleClass().add("account-menu-type");
        VBox text = new VBox(1, name, type);
        text.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(10, headWrap, text, spacer);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("account-menu-row");
        if (current) {
            row.getStyleClass().add("account-menu-row-current");
            row.getChildren().add(Icons.of("check", 16,
                    Color.web("#65E99A")));
        }
        row.setOnMouseClicked(e -> {
            e.consume();
            if (accountCombo != null) {
                accountCombo.getSelectionModel().select(profile);
            }
            hideAccountMenu();
        });
        return row;
    }

    /** Действие выпадающего меню аккаунта с иконкой. */
    private HBox accountMenuAction(String icon, String text, Runnable action) {
        Label label = new Label(text);
        label.getStyleClass().add("account-menu-action-text");
        HBox row = new HBox(12,
                Icons.of(icon, 17, Color.web("#A4ABB3")), label);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("account-menu-action");
        row.setOnMouseClicked(e -> {
            e.consume();
            hideAccountMenu();
            if (action != null) {
                action.run();
            }
        });
        return row;
    }

    /** Запоминает состояние меню: поворот стрелки и подсветка карточки. */
    private void setAccountMenuOpen(boolean open) {
        if (sidebarAccountArrow != null) {
            RotateTransition rotate = new RotateTransition(
                    javafx.util.Duration.millis(170), sidebarAccountArrow);
            rotate.setToAngle(open ? 180 : 0);
            rotate.setInterpolator(Interpolator.EASE_BOTH);
            rotate.play();
        }
        if (sidebarAccountCard != null) {
            if (open) {
                if (!sidebarAccountCard.getStyleClass()
                        .contains("sidebar-account-open")) {
                    sidebarAccountCard.getStyleClass()
                            .add("sidebar-account-open");
                }
            } else {
                sidebarAccountCard.getStyleClass()
                        .remove("sidebar-account-open");
            }
        }
    }

    /** Голова по умолчанию (Стив) — у аккаунтов без скина. */
    private static Image defaultHead() {
        return UiImages.resource("/images/avatars/steve.png");
    }

    /** Значок офлайн-аккаунта: игрок без входа на сервер и без скина. */
    private static javafx.scene.Node offlineGlyph(double size) {
        return Icons.of("user-off", size, Color.web("#98A1AA"));
    }

    /**
     * Подменяет голову в строке меню на настоящую из скина профиля,
     * как только она загрузится (из кэша или сети). Для офлайн-аккаунтов
     * без скина остаётся стандартная голова.
     */
    private void loadMenuHead(GameProfile profile, ImageView head) {
        if (profile.skinUrl().isEmpty()) return;
        skinService.loadAvatarAsync(profile, 64)
                .thenAccept(optImg -> Platform.runLater(() -> optImg.ifPresent(img -> {
                    head.setImage(img);
                    // Скин — пиксель-арт 8×8: без сглаживания лицо остаётся
                    // чётким, как в Minecraft, и не «мылится» при уменьшении.
                    head.setSmooth(false);
                })));
    }

    /** Пункт боковой навигации (активное состояние — в {@code showView}). */
    private Button sidebarNavItem(String iconName, String key, View view) {
        javafx.scene.Node icon = Icons.of(iconName, 20,
                Color.web("#A4ABB3"));
        Label text = new Label(Lang.tr(key));
        text.getStyleClass().add("sidebar-nav-text");
        HBox content = new HBox(13, icon, text);
        content.setAlignment(Pos.CENTER_LEFT);
        Button button = new Button();
        button.setGraphic(content);
        button.getStyleClass().add("sidebar-nav-item");
        button.setUserData(view);
        button.setMaxWidth(Double.MAX_VALUE);
        button.setAlignment(Pos.CENTER_LEFT);
        button.setMinHeight(56);
        button.setPrefHeight(56);
        button.setMaxHeight(56);
        button.setOnAction(e -> showView(view));
        headerTabs.add(button);
        sidebarNavButtons.add(button);
        return button;
    }

    /**
     * Утилиты, которые раньше жили в верхней панели: уведомления и
     * Discord. Перенесены в сайдбар, чтобы не держать пустую шапку.
     */
    private HBox buildSidebarUtilities() {
        Button notifications = topbarIconButton("bell", "home.notifications");
        topbarNotificationDot = new Region();
        topbarNotificationDot.getStyleClass().add("topbar-dot");
        StackPane.setAlignment(topbarNotificationDot, Pos.TOP_RIGHT);
        StackPane.setMargin(topbarNotificationDot, new Insets(7, 7, 0, 0));
        StackPane bellWrap = new StackPane(notifications, topbarNotificationDot);
        bellWrap.getStyleClass().add("topbar-bell-wrap");
        notifications.setOnAction(e -> {
            if (topbarNotificationDot != null) {
                topbarNotificationDot.setVisible(false);
                topbarNotificationDot.setManaged(false);
            }
            showNotifications(bellWrap);
        });

        Button discord = topbarIconButton("discord", "home.discord");
        discord.getStyleClass().add("topbar-icon-discord");
        discord.setOnAction(e -> openLink("https://discord.gg/minecraft"));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox row = new HBox(8, bellWrap, discord, spacer);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("sidebar-utilities");
        return row;
    }

    /** Компактная иконочная кнопка сайдбара. */
    private Button topbarIconButton(String icon, String tooltipKey) {
        Button button = new Button();
        button.setGraphic(Icons.of(icon, 18, Color.web("#A4ABB3")));
        button.getStyleClass().add("topbar-icon");
        button.setTooltip(new Tooltip(Lang.tr(tooltipKey)));
        return button;
    }

    /** Меню уведомлений на основе тех же новостей, что и на главной. */
    private void showNotifications(javafx.scene.Node anchor) {
        ContextMenu menu = new ContextMenu();
        MenuItem first = new MenuItem(Lang.tr("home.news.new.title"));
        first.setOnAction(e -> showView(View.HOME));
        MenuItem second = new MenuItem(Lang.tr("home.news.two.title"));
        second.setOnAction(e -> showView(View.HOME));
        menu.getItems().addAll(first, second);
        menu.setOnShowing(e -> {
            if (menu.getScene() != null) {
                ThemeManager.apply(menu.getScene());
            }
        });
        menu.show(anchor, javafx.geometry.Side.BOTTOM, 0, 6);
    }

    /** Открывает ссылку в системном браузере. */
    private void openLink(String url) {
        try {
            java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
        } catch (Exception ex) {
            statusLabel.setText(Lang.tr("settings.open.failed",
                    ex.getMessage()));
        }
    }

    /** Затемняющая подложка под контентом (градиент + декор Creeper). */
    private StackPane buildMainBackdrop() {
        StackPane backdrop = new StackPane();
        backdrop.getStyleClass().add("main-backdrop");
        Region shade = new Region();
        shade.getStyleClass().add("main-backdrop-shade");
        backdrop.getChildren().add(shade);

        Image creeperImage = UiImages.resource("/images/decor/creeper.png");
        if (creeperImage != null) {
            ImageView creeper = new ImageView(creeperImage);
            creeper.setPreserveRatio(true);
            creeper.setFitWidth(420);
            creeper.setOpacity(0.2);
            creeper.setMouseTransparent(true);
            creeper.setEffect(new javafx.scene.effect.GaussianBlur(1.2));
            StackPane.setAlignment(creeper, Pos.BOTTOM_RIGHT);
            StackPane.setMargin(creeper, new Insets(0, -70, -90, 0));
            backdrop.getChildren().add(creeper);
        }

        backdrop.setVisible(false);
        backdrop.setMouseTransparent(true);
        return backdrop;
    }

    /** Главный экран: hero, выбранная сборка, друзья, сборки, новости, действия. */
    private VBox buildHomeView() {
        // --- Hero-баннер с атмосферным Minecraft-пейзажем ---
        StackPane hero = new StackPane();
        hero.getStyleClass().add("home-hero");
        hero.setMinHeight(324);
        hero.setPrefHeight(330);
        hero.setMaxHeight(360);

        Region heroBg = new Region();
        heroBg.getStyleClass().add("home-hero-bg");
        UiImages.cover(heroBg, UiImages.resource("/images/home/hero-hd.jpg"));
        heroBg.setMouseTransparent(true);

        Region heroShade = new Region();
        heroShade.getStyleClass().add("home-hero-shade");
        heroShade.setMouseTransparent(true);

        Label eyebrow = new Label(Lang.tr("home.eyebrow"));
        eyebrow.getStyleClass().add("hero-eyebrow");
        Label title = new Label(Lang.tr("home.title"));
        title.getStyleClass().add("hero-title");
        title.setWrapText(true);
        title.setMaxWidth(640);
        Label subtitle = new Label(Lang.tr("home.subtitle"));
        subtitle.getStyleClass().add("hero-subtitle");
        subtitle.setWrapText(true);
        subtitle.setMaxWidth(580);

        VBox heroText = new VBox(8, eyebrow, title, subtitle);
        heroText.setAlignment(Pos.TOP_LEFT);
        heroText.getStyleClass().add("home-hero-text");

        homeLastBuildSlot = new StackPane();
        homeLastBuildSlot.getStyleClass().add("hero-featured-slot");
        homeLastBuildSlot.setAlignment(Pos.TOP_LEFT);
        homeLastBuildSlot.setMinWidth(600);
        homeLastBuildSlot.setPrefWidth(620);
        homeLastBuildSlot.setMaxWidth(660);

        VBox heroLeft = new VBox(14, heroText, homeLastBuildSlot);
        heroLeft.setAlignment(Pos.TOP_LEFT);
        heroLeft.setMinWidth(600);
        heroLeft.setPrefWidth(620);
        heroLeft.setMaxWidth(660);

        HBox heroRow = new HBox(heroLeft);
        heroRow.setAlignment(Pos.TOP_LEFT);
        heroRow.setFillHeight(true);
        heroRow.setPadding(new Insets(22, 30, 20, 34));
        heroRow.getStyleClass().add("home-hero-row");

        hero.getChildren().addAll(heroBg, heroShade, heroRow);

        Rectangle heroClip = new Rectangle();
        heroClip.setArcWidth(44);
        heroClip.setArcHeight(44);
        heroClip.widthProperty().bind(hero.widthProperty());
        heroClip.heightProperty().bind(hero.heightProperty());
        hero.setClip(heroClip);
        VBox.setVgrow(hero, Priority.ALWAYS);

        // --- «Мои сборки»: адаптивная сетка из четырёх карточек ---
        homeBuildCountLabel = new Label();
        homeBuildCountLabel.getStyleClass().add("section-count");
        HBox buildsTitleRow = new HBox(10);
        buildsTitleRow.setAlignment(Pos.CENTER_LEFT);
        buildsTitleRow.getChildren().addAll(
                Icons.of("cube", 18, Color.web("#65E99A")),
                sectionTitle(Lang.tr("home.mybuilds")),
                homeBuildCountLabel);
        Region buildsSpacer = new Region();
        HBox.setHgrow(buildsSpacer, Priority.ALWAYS);
        Button all = new Button(Lang.tr("home.allbuilds"));
        all.setGraphic(Icons.of("arrow-right", 15,
                Color.web("#65E99A")));
        all.setContentDisplay(javafx.scene.control.ContentDisplay.RIGHT);
        all.getStyleClass().add("link-button");
        all.setOnAction(e -> showView(View.INSTANCES));
        HBox buildsHeader = new HBox(10, buildsTitleRow, buildsSpacer, all);
        buildsHeader.setAlignment(Pos.CENTER_LEFT);

        homeBuildsGrid = new GridPane();
        homeBuildsGrid.setHgap(16);
        homeBuildsGrid.setVgap(16);
        homeBuildsGrid.getStyleClass().add("home-builds-grid");

        VBox buildsSection = new VBox(12, buildsHeader, homeBuildsGrid);
        buildsSection.getStyleClass().add("home-section");

        // --- Новости и быстрые действия ---
        List<NewsWidget.NewsItem> newsItems = List.of(
                new NewsWidget.NewsItem("/images/news/update-hd.jpg",
                        Lang.tr("home.news.new.title"),
                        Lang.tr("home.news.new.text"),
                        Lang.tr("home.news.new.date")),
                new NewsWidget.NewsItem("/images/covers/cherry-hd.jpg",
                        Lang.tr("home.news.one.title"),
                        Lang.tr("home.news.one.text"),
                        Lang.tr("home.news.one.date")),
                new NewsWidget.NewsItem("/images/covers/night-hd.jpg",
                        Lang.tr("home.news.two.title"),
                        Lang.tr("home.news.two.text"),
                        Lang.tr("home.news.two.date")));
        NewsWidget news = new NewsWidget(newsItems,
                () -> showView(View.INSTANCES));
        HBox.setHgrow(news, Priority.ALWAYS);

        // Новости занимают всю ширину. Отдельный блок «Быстрые действия»
        // дублировал пункты бокового меню и ничего не добавлял.
        VBox newsSection = new VBox(news);
        newsSection.getStyleClass().add("home-section");

        VBox content = new VBox(16, hero, buildsSection, newsSection);
        content.setPadding(new Insets(14, 28, 18, 28));
        content.getStyleClass().add("home-content");

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().addAll("cards-scroll", "home-scroll");
        homeScroll = scroll;
        // Свободная высота окна уходит в hero: на больших экранах он
        // становится заметно крупнее, а нижние блоки не «висят» в пустоте.
        content.minHeightProperty().bind(
                javafx.beans.binding.Bindings.createDoubleBinding(
                        () -> scroll.getViewportBounds().getHeight(),
                        scroll.viewportBoundsProperty()));

        VBox view = new VBox(scroll);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        view.getStyleClass().addAll("page-view", "home-view");

        // Сетка сборок: 4 → 2 → 1 колонка по мере сужения окна.
        homeBuildsGrid.widthProperty().addListener((obs, old, width) -> {
            double w = width.doubleValue();
            int columns = w >= 1120 ? 4 : w >= 700 ? 2 : 1;
            if (columns != homeGridColumns) {
                homeGridColumns = columns;
                applyHomeGridColumns();
                refreshHomeView();
            }
        });
        applyHomeGridColumns();
        return view;
    }

    /** Перестраивает колонки сетки сборок под текущую ширину. */
    private void applyHomeGridColumns() {
        if (homeBuildsGrid == null) return;
        homeBuildsGrid.getColumnConstraints().clear();
        for (int i = 0; i < homeGridColumns; i++) {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(100.0 / homeGridColumns);
            column.setHgrow(Priority.ALWAYS);
            homeBuildsGrid.getColumnConstraints().add(column);
        }
    }

    private Label sectionTitle(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("section-title");
        return label;
    }

    /** Заглушка раздела, который ещё не реализован (моды/ресурспаки). */
    private VBox buildPlaceholderView(String navKey, String titleKey,
                                      String textKey, String openKey,
                                      String folderName) {
        String iconName = navKey.contains("mods") ? "mods" : "packs";

        // Крупная иконка раздела в мягком зелёном ореоле.
        StackPane iconWrap = new StackPane(
                Icons.of(iconName, 46, Color.web("#7DF0AC")));
        iconWrap.getStyleClass().add("placeholder-icon-wrap");
        iconWrap.setMinSize(104, 104);
        iconWrap.setPrefSize(104, 104);
        iconWrap.setMaxSize(104, 104);

        Label soon = new Label(Lang.tr("placeholder.soon"));
        soon.getStyleClass().add("placeholder-badge");
        soon.setGraphic(Icons.of("clock", 13, Color.web("#7DF0AC")));
        soon.setGraphicTextGap(7);

        Label title = new Label(Lang.tr(titleKey));
        title.getStyleClass().add("placeholder-title");

        Label text = new Label(Lang.tr(textKey));
        text.getStyleClass().add("placeholder-text");
        text.setWrapText(true);
        text.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        text.setMaxWidth(520);

        Button open = new Button(Lang.tr(openKey));
        open.getStyleClass().addAll("accent-button", "placeholder-open");
        open.setGraphic(Icons.of("folder", 16, Color.web("#07130C")));
        open.setGraphicTextGap(9);
        open.setOnAction(e -> openRootFolder(folderName));

        VBox card = new VBox(16, soon, iconWrap, title, text, open);
        card.setAlignment(Pos.CENTER);
        card.getStyleClass().add("placeholder-card");
        card.setMaxWidth(700);
        card.setMinWidth(560);

        VBox view = new VBox(card);
        view.setAlignment(Pos.CENTER);
        view.setPadding(new Insets(48));
        view.getStyleClass().addAll("page-view", "placeholder-view");
        VBox.setVgrow(card, Priority.NEVER);
        return view;
    }

    /** Перестраивает главный экран по актуальному списку сборок. */
    private void refreshHomeView() {
        if (homeBuildsGrid == null) return;
        homeBuildsGrid.getChildren().clear();
        List<ModdedProfile> sorted = sortedHomeProfiles();
        if (homeBuildCountLabel != null) {
            homeBuildCountLabel.setText(String.valueOf(moddedProfiles.size()));
        }

        ModdedProfile featured = featuredProfile(sorted);
        int shown = 0;
        for (ModdedProfile profile : sorted) {
            if (shown >= 4) break;
            boolean selected = featured != null
                    && profile.id().equals(featured.id());
            homeBuildsGrid.add(buildHomeCard(profile, selected),
                    shown % homeGridColumns, shown / homeGridColumns);
            shown++;
        }
        if (sorted.isEmpty()) {
            Label empty = new Label(Lang.tr("home.nobuilds"));
            empty.getStyleClass().add("empty-hint");
            homeBuildsGrid.add(empty, 0, 0);
        }

        if (homeLastBuildSlot != null) {
            homeLastBuildSlot.getChildren().clear();
            if (featured != null) {
                boolean launching = featured.id().equals(launchingProfileId);
                boolean latest = !sorted.isEmpty()
                        && featured.id().equals(sorted.get(0).id());
                homeLastBuildSlot.getChildren().add(new FeaturedBuildCard(
                        featured.name(),
                        homeInfo(featured),
                        Lang.tr(latest ? "home.latest" : "home.selected"),
                        UiImages.resource("/images/brand/grass-block.png"),
                        launching,
                        () -> {
                            selectInstance(featured.id());
                            startInstanceLaunch(featured);
                        },
                        () -> onEditProfile(featured),
                        this::showBuildChooser));
            } else {
                homeLastBuildSlot.getChildren().add(buildEmptyFeaturedCard());
            }
        }
        updateSidebarAccount();
    }

    /**
     * Карточка выбранной сборки, когда сборок ещё нет: вместо кнопки
     * «Играть» предлагает сразу создать первую сборку.
     */
    private StackPane buildEmptyFeaturedCard() {
        Label art = new Label();
        art.setGraphic(Icons.of("builds", 30, Color.web("#7DF0AC")));
        StackPane artWrap = new StackPane(art);
        artWrap.getStyleClass().add("featured-art");
        artWrap.setMinSize(66, 66);
        artWrap.setPrefSize(66, 66);
        artWrap.setMaxSize(66, 66);

        Label name = new Label(Lang.tr("home.mybuilds"));
        name.getStyleClass().add("featured-name");
        Label info = new Label(Lang.tr("home.nobuilds"));
        info.getStyleClass().add("featured-info");
        info.setWrapText(true);
        VBox text = new VBox(5, name, info);
        text.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);

        HBox top = new HBox(13, artWrap, text);
        top.setAlignment(Pos.CENTER_LEFT);

        Region divider = new Region();
        divider.getStyleClass().add("featured-divider");

        Label createText = new Label(Lang.tr("instances.create"));
        createText.getStyleClass().add("featured-play-text");
        Button create = new Button();
        create.setGraphic(createText);
        create.getStyleClass().add("featured-play");
        create.setMaxWidth(Double.MAX_VALUE);
        create.setMinHeight(52);
        create.setPrefHeight(52);
        create.setMaxHeight(52);
        create.setOnAction(e -> onNewInstance());

        VBox content = new VBox(8, top, divider, create);
        content.setPadding(new Insets(12, 18, 11, 18));
        content.setAlignment(Pos.CENTER_LEFT);

        StackPane card = new StackPane(content);
        card.getStyleClass().add("featured-card");
        card.setMinSize(600, 164);
        card.setPrefSize(620, 164);
        card.setMaxSize(660, 164);
        return card;
    }

    /** Сортировка «последний запуск, затем имя». */
    private List<ModdedProfile> sortedHomeProfiles() {
        List<ModdedProfile> sorted = new ArrayList<>(moddedProfiles);
        sorted.sort(Comparator
                .comparing((ModdedProfile p) -> p.lastPlayedTime()
                        .orElse(null),
                        Comparator.nullsFirst(Comparator.naturalOrder()))
                .reversed()
                .thenComparing(p -> p.name().toLowerCase()));
        return sorted;
    }

    /** Выбранная сборка, иначе последняя запущенная, иначе первая в списке. */
    private ModdedProfile featuredProfile(List<ModdedProfile> sorted) {
        ModdedProfile selected = selectedInstance();
        if (selected != null) return selected;
        return sorted.isEmpty() ? null : sorted.get(0);
    }

    /** Карточка галереи «Мои сборки» с реальными действиями. */
    private BuildCardView buildHomeCard(ModdedProfile profile, boolean selected) {
        return new BuildCardView(
                profile.id(),
                profile.name(),
                buildCardInfo(profile),
                profile.isVanilla()
                        ? "Vanilla" : profile.loaderType().displayName(),
                profile.minecraftVersion(),
                homeCover(profile),
                selected,
                favoriteInstanceIds.contains(profile.id()),
                () -> {
                    selectInstance(profile.id());
                    refreshHomeView();
                },
                () -> {
                    selectInstance(profile.id());
                    startInstanceLaunch(profile);
                },
                () -> {
                    if (!favoriteInstanceIds.remove(profile.id())) {
                        favoriteInstanceIds.add(profile.id());
                    }
                    refreshHomeView();
                },
                () -> openInstanceFolder(profile));
    }

    /** Строка «Fabric 1.21.11 • 42 мода» для карточки выбранной сборки. */
    private String homeInfo(ModdedProfile profile) {
        int mods = modsCount(profile);
        String version = profile.minecraftVersion();
        String loader = profile.isVanilla()
                ? "Vanilla" : profile.loaderType().displayName();
        String base = loader + " " + version;
        return mods > 0 ? base + " \u2022 " + modsText(mods) : base;
    }

    /** Строка карточки галереи: версия и моды (загрузчик — в метке). */
    private String buildCardInfo(ModdedProfile profile) {
        int mods = modsCount(profile);
        String version = profile.minecraftVersion();
        return mods > 0
                ? version + " \u2022 " + modsText(mods) : version;
    }

    /** Правильная форма «1 мод / 2 мода / 5 модов». */
    private String modsText(int mods) {
        if (mods == 1) {
            return Lang.tr("home.mods.one");
        }
        int tail = mods % 10;
        int tail2 = mods % 100;
        boolean few = tail >= 2 && tail <= 4 && (tail2 < 12 || tail2 > 14);
        return Lang.tr(few ? "home.mods.few" : "home.mods.many", mods);
    }

    /** Обложка сборки: своя иконка, иначе назначенная стабильная картинка. */
    private Image homeCover(ModdedProfile profile) {
        Path custom = customInstanceIcon(profile);
        if (custom != null) {
            Image image = loadImage(custom.toUri().toString());
            if (image != null && !image.isError()) {
                return image;
            }
        }
        Integer index = instanceCoverIndex.get(profile.id());
        if (index == null || index < 0) {
            return null;
        }
        return coverAt(index);
    }

    /** Обложка из пула по индексу: соседние карточки не повторяются. */
    private Image coverAt(int index) {
        int slot = Math.floorMod(index, COVER_POOL.length);
        return UiImages.resource(
                "/images/covers/" + COVER_POOL[slot] + "-hd.jpg");
    }

    /** Небольшой выбор сборки из карточки «Играть» на главной. */
    private void showBuildChooser() {
        List<ModdedProfile> sorted = sortedHomeProfiles();
        if (sorted.isEmpty()) {
            onNewInstance();
            return;
        }
        ContextMenu menu = new ContextMenu();
        for (ModdedProfile profile : sorted) {
            MenuItem item = new MenuItem(profile.name() + "   "
                    + homeInfo(profile));
            item.setOnAction(e -> {
                selectInstance(profile.id());
                refreshHomeView();
            });
            menu.getItems().add(item);
        }
        menu.getItems().add(new SeparatorMenuItem());
        MenuItem all = new MenuItem(Lang.tr("home.allbuilds"));
        all.setOnAction(e -> showView(View.INSTANCES));
        menu.getItems().add(all);
        menu.setOnShowing(e -> {
            if (menu.getScene() != null) {
                ThemeManager.apply(menu.getScene());
            }
        });
        if (root != null && root.getScene() != null) {
            menu.show(root.getScene().getWindow());
        }
    }

    /** Открывает игровую папку конкретной сборки. */
    private void openInstanceFolder(ModdedProfile profile) {
        try {
            Path dir = buildRepository.resolveGameDir(profile);
            FileSystemBuildRepository.ensureProfileFolders(dir);
            java.awt.Desktop.getDesktop().open(dir.toFile());
            statusLabel.setText(Lang.tr("folder.opened", dir));
        } catch (Exception ex) {
            statusLabel.setText(
                    Lang.tr("settings.open.failed", ex.getMessage()));
        }
    }

    private void updateSidebarAccount() {
        if (sidebarAccountName == null) return;
        GameProfile profile = selectedProfile;
        sidebarAccountName.setText(profile == null
                ? Lang.tr("account.none") : profile.name());
        // У офлайн-аккаунта нет серверной авторизации — статус не «онлайн».
        String status;
        if (profile == null) {
            status = Lang.tr("sidebar.account.hint");
        } else if (profile.isElyBy()) {
            status = Lang.tr("account.online");
        } else {
            status = Lang.tr("account.offline");
        }
        sidebarAccountStatus.setText(status);
        if (sidebarOnlineDot != null) {
            sidebarOnlineDot.setVisible(profile != null);
            sidebarOnlineDot.setManaged(profile != null);
            boolean offline = profile != null && !profile.isElyBy();
            sidebarOnlineDot.getStyleClass().remove("sidebar-online-dot-offline");
            if (offline) {
                sidebarOnlineDot.getStyleClass().add("sidebar-online-dot-offline");
            }
        }
    }

    private ImageView imageView(String path, double width, double height) {
        Image image = image(path);
        if (image == null || image.isError()) return null;
        ImageView view = new ImageView(image);
        if (width > 0) view.setFitWidth(width);
        if (height > 0) view.setFitHeight(height);
        view.setPreserveRatio(width <= 0 || height <= 0);
        return view;
    }

    private Image image(String path) {
        return imageCache.computeIfAbsent(path, p -> {
            var url = MainView.class.getResource(p);
            return url == null ? null : new Image(url.toExternalForm(), false);
        });
    }

    private static Image loadImage(String uri) {
        try {
            Image image = new Image(uri, false);
            return image.isError() ? null : image;
        } catch (Exception ignored) {
            return null;
        }
    }

    /** Открывает корневую папку лаунчера или её подкаталог. */
    private void openRootFolder() {
        openRootFolder(null);
    }

    private void openRootFolder(String subfolder) {
        try {
            Path dir = GameDirectory.defaultDirectory().root();
            if (subfolder != null && !subfolder.isBlank()) {
                dir = dir.resolve(subfolder);
                Files.createDirectories(dir);
            }
            java.awt.Desktop.getDesktop().open(dir.toFile());
            statusLabel.setText(Lang.tr("folder.opened", dir));
        } catch (Exception ex) {
            statusLabel.setText(
                    Lang.tr("folder.open.failed", ex.getMessage()));
        }
    }

    // --- Вид «Импорт»: .mrpack / .zip в новый изолированный инстанс ---

    /** Hero-вид импорта: drop-zone, выбор файла, статус и подсказки. */
    private VBox buildImportView() {
        Label dropIcon = new Label("\uD83D\uDCE5");
        dropIcon.getStyleClass().add("import-drop-icon");

        Label dropTitle = new Label(Lang.tr("import.title"));
        dropTitle.getStyleClass().add("import-title");

        Label dropText = new Label(Lang.tr("import.drop.text"));
        dropText.getStyleClass().add("import-text");
        dropText.setWrapText(true);
        dropText.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);

        Button choose = new Button(Lang.tr("import.drop.button"));
        choose.getStyleClass().add("pack-install");
        choose.setMaxWidth(Region.USE_PREF_SIZE);
        choose.setOnAction(e -> chooseImportFile());

        VBox dropContent = new VBox(10, dropIcon, dropTitle, dropText,
                choose);
        dropContent.setAlignment(Pos.CENTER);

        importStatusLabel = new Label();
        importStatusLabel.getStyleClass().add("alert-text");
        importStatusLabel.setWrapText(true);
        importStatusLabel.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);

        // Карточка перетаскивания: вся ширина рабочей зоны, центрировано
        importDropzone = new HBox(dropContent);
        importDropzone.setAlignment(Pos.CENTER);
        importDropzone.getStyleClass().add("import-dropzone");
        importDropzone.setMaxWidth(Double.MAX_VALUE);
        importDropzone.setMinHeight(230);

        // Drag & drop: файлы из проводника можно тянуть прямо в лаунчер.
        // Сброс обрабатывает общий фильтр на sceneRoot (работает в любом
        // месте окна), здесь только подсветка самой drop-зоны.
        importDropzone.setOnDragOver(this::onImportDragOver);
        importDropzone.setOnDragExited(e -> importDropzone
                .getStyleClass().remove("dropzone-active"));

        // Дополнительные источники импорта: папка сборки и датапак.
        VBox folderAction = importActionCard("folder",
                Lang.tr("import.folder.button"),
                Lang.tr("import.folder.hint"),
                this::chooseImportFolder);
        VBox datapackAction = importActionCard("file",
                Lang.tr("import.datapack.button"),
                Lang.tr("import.datapack.hint"),
                this::chooseImportDatapack);
        HBox actions = new HBox(16, folderAction, datapackAction);
        for (var child : actions.getChildren()) {
            HBox.setHgrow(child, Priority.ALWAYS);
        }
        actions.setMaxWidth(Double.MAX_VALUE);

        // --- Инфо-панель: как экспортировать и импортировать сборки ---
        Label guideTitle = new Label(Lang.tr("import.guide.title"));
        guideTitle.getStyleClass().add("import-guide-title");
        Label step1 = new Label(Lang.tr("import.guide.step1"));
        Label step2 = new Label(Lang.tr("import.guide.step2"));
        Label step3 = new Label(Lang.tr("import.guide.step3"));
        Label safety = new Label(Lang.tr("import.guide.safety"));
        step1.getStyleClass().add("import-guide-step");
        step2.getStyleClass().add("import-guide-step");
        step3.getStyleClass().add("import-guide-step");
        safety.getStyleClass().add("import-guide-note");
        safety.setWrapText(true);
        VBox guideCard = new VBox(8, guideTitle, step1, step2, step3,
                safety);
        guideCard.getStyleClass().add("import-guide-card");

        Label tipsTitle = new Label(Lang.tr("import.tips.title"));
        tipsTitle.getStyleClass().add("import-guide-title");
        Label formats = new Label(Lang.tr("import.tips.formats"));
        Label paths = new Label(Lang.tr("import.tips.paths"));
        Label custom = new Label(Lang.tr("import.tips.custom"));
        formats.getStyleClass().add("import-guide-step");
        paths.getStyleClass().add("import-guide-step");
        custom.getStyleClass().add("import-guide-step");
        VBox tipsCard = new VBox(8, tipsTitle, formats, paths, custom);
        tipsCard.getStyleClass().add("import-guide-card");

        // Две колонки 1:1 на всю ширину — страница не смотрится пустой
        HBox info = new HBox(16, guideCard, tipsCard);
        for (var child : info.getChildren()) {
            HBox.setHgrow(child, Priority.ALWAYS);
        }
        info.setMaxWidth(Double.MAX_VALUE);

        VBox view = new VBox(20, importDropzone, actions,
                importStatusLabel, info);
        view.setPadding(new Insets(32));
        return view;
    }

    /** Кликабельная карточка дополнительного способа импорта. */
    private VBox importActionCard(String iconName, String title,
                                  String hint, Runnable action) {
        Label icon = new Label();
        icon.setGraphic(Icons.of(iconName, 22, Color.web("#7DF0AC")));
        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("import-action-title");
        Label hintLabel = new Label(hint);
        hintLabel.getStyleClass().add("import-action-hint");
        hintLabel.setWrapText(true);
        VBox card = new VBox(7, icon, titleLabel, hintLabel);
        card.getStyleClass().add("import-action-card");
        card.setMaxWidth(Double.MAX_VALUE);
        card.setOnMouseClicked(e -> action.run());
        return card;
    }

    private void onImportDragOver(DragEvent event) {
        Dragboard board = event.getDragboard();
        if (board.hasFiles()) {
            importDropzone.getStyleClass()
                    .add("dropzone-active");
            event.acceptTransferModes(TransferMode.COPY);
        }
        event.consume();
    }

    /** Подходит ли перетаскиваемый объект под импорт сборки. */
    private static boolean isBuildDrop(java.io.File file) {
        if (file.isDirectory()) {
            return true;
        }
        String name = file.getName().toLowerCase(java.util.Locale.ROOT);
        return name.endsWith(".mrpack") || name.endsWith(".zip");
    }

    private void onSceneDragOver(DragEvent event) {
        Dragboard board = event.getDragboard();
        boolean accepts = board.hasFiles()
                && board.getFiles().stream().anyMatch(MainView::isBuildDrop);
        if (accepts) {
            dropOverlay.setVisible(true);
            event.acceptTransferModes(TransferMode.COPY);
        } else {
            dropOverlay.setVisible(false);
        }
    }

    private void onSceneDragExited(DragEvent event) {
        if (dropOverlay != null) {
            dropOverlay.setVisible(false);
        }
        if (importDropzone != null) {
            importDropzone.getStyleClass().remove("dropzone-active");
        }
    }

    private void onSceneDragDropped(DragEvent event) {
        Dragboard board = event.getDragboard();
        dropOverlay.setVisible(false);
        if (importDropzone != null) {
            importDropzone.getStyleClass().remove("dropzone-active");
        }
        boolean handled = false;
        if (board.hasFiles()) {
            for (java.io.File file : board.getFiles()) {
                if (!isBuildDrop(file)) {
                    continue;
                }
                Path path = file.toPath();
                // Импорт живёт на своей странице: переключаемся, чтобы
                // пользователь сразу увидел диалог и прогресс.
                showView(View.IMPORT);
                if (file.isDirectory()) {
                    importFolderAsBuild(path);
                } else {
                    routeImportFile(path);
                }
                handled = true;
                break;
            }
            if (!handled) {
                importStatusLabel.setText(Lang.tr("import.wrong.type"));
            }
        }
        event.setDropCompleted(handled);
        event.consume();
    }

    /** Диалог выбора архива модпака (.mrpack / .zip). */
    private void chooseImportFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(Lang.tr("import.chooser.title"));
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter(
                        Lang.tr("import.chooser.filter"),
                        "*.mrpack", "*.zip"),
                new FileChooser.ExtensionFilter("All files", "*.*"));
        Stage owner = (Stage) root.getScene().getWindow();
        java.io.File file = chooser.showOpenDialog(owner);
        if (file != null) {
            routeImportFile(file.toPath());
        }
    }

    /** Выбор обычной папки существующей сборки. */
    private void chooseImportFolder() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(Lang.tr("import.folder.chooser"));
        Path profiles = GameDirectory.defaultDirectory().root().resolve("profiles");
        if (Files.isDirectory(profiles)) {
            chooser.setInitialDirectory(profiles.toFile());
        }
        Stage owner = (Stage) root.getScene().getWindow();
        java.io.File folder = chooser.showDialog(owner);
        if (folder != null) {
            importFolderAsBuild(folder.toPath());
        }
    }

    /** Выбор .zip датапака для установки в выбранную сборку. */
    private void chooseImportDatapack() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(Lang.tr("import.datapack.chooser"));
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Datapack (*.zip)", "*.zip"));
        Stage owner = (Stage) root.getScene().getWindow();
        java.io.File file = chooser.showOpenDialog(owner);
        if (file != null) {
            installDatapack(file.toPath());
        }
    }

    /** Определяет тип архива: Modrinth-пак, датапак или обычная папка сборки. */
    private void routeImportFile(Path pack) {
        String name = pack.getFileName().toString()
                .toLowerCase(java.util.Locale.ROOT);
        if (name.endsWith(".mrpack") || isModrinthPack(pack)) {
            startImport(pack);
        } else if (isDatapackPack(pack)) {
            installDatapack(pack);
        } else {
            startPlainArchiveImport(pack);
        }
    }

    private static boolean isModrinthPack(Path pack) {
        return zipContains(pack, "modrinth.index.json");
    }

    private static boolean isDatapackPack(Path pack) {
        return zipContains(pack, "pack.mcmeta");
    }

    private static boolean zipContains(Path pack, String entryName) {
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            return zip.getEntry(entryName) != null;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /**
     * Обычный ZIP без манифеста Modrinth: распаковываем во временную папку
     * и добавляем как сборку из папки (старый способ импорта).
     */
    private void startPlainArchiveImport(Path pack) {
        importStatusLabel.setText(Lang.tr("import.zip.plain"));
        Task<Path> task = new Task<>() {
            @Override
            protected Path call() throws Exception {
                Path extracted = extractArchive(pack);
                return unwrapSingleRoot(extracted);
            }
        };
        task.setOnSucceeded(e -> {
            Path folder = task.getValue();
            LOG.info(() -> "Archive unpacked for folder import: " + folder);
            importFolderAsBuild(folder);
        });
        task.setOnFailed(e -> {
            Throwable cause = task.getException();
            LOG.log(Level.WARNING, "Archive import failed", cause);
            importStatusLabel.setText(Lang.tr("import.failed",
                    cause == null ? "" : cause.getMessage()));
        });
        FxTasks.run("import-unzip", task);
    }

    /** Безопасная распаковка ZIP (защита от zip-slip). */
    private static Path extractArchive(Path pack) throws IOException {
        Path temp = Files.createTempDirectory("mdd-import-");
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName().replace('\\', '/');
                if (name.isBlank() || name.startsWith("/")
                        || name.contains("..") || name.contains(":")) {
                    throw new IOException("Unsafe path in archive: " + name);
                }
                Path target = temp.resolve(name).normalize();
                if (!target.startsWith(temp)) {
                    throw new IOException("Unsafe path in archive: " + name);
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    try (InputStream in = zip.getInputStream(entry)) {
                        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                    target.toFile().deleteOnExit();
                }
            }
        }
        temp.toFile().deleteOnExit();
        return temp;
    }

    /** Если архив содержит одну корневую папку — импортируем её содержимое. */
    private static Path unwrapSingleRoot(Path dir) throws IOException {
        try (var children = Files.list(dir)) {
            List<Path> entries = children.toList();
            if (entries.size() == 1 && Files.isDirectory(entries.get(0))) {
                return entries.get(0);
            }
        }
        return dir;
    }

    /**
     * Импорт сборки из обычной папки: пользователь выбирает загрузчик и
     * версию, после создания инстанса содержимое папки копируется в него.
     */
    private void importFolderAsBuild(Path source) {
        if (manifestVersions.isEmpty()) {
            importStatusLabel.setText(
                    versionsLoadFailed ? Lang.tr("versions.retry")
                            : Lang.tr("versions.wait"));
            if (versionsLoadFailed) {
                loadVersions();
            }
            return;
        }
        Stage owner = (Stage) root.getScene().getWindow();
        NewInstanceDialog.Result result = NewInstanceDialog.show(
                owner, modLoaderRegistry, manifestVersions);
        if (result == null) {
            return;
        }
        importStatusLabel.setText(Lang.tr("import.folder.running",
                source.getFileName() == null ? source.toString()
                        : source.getFileName().toString()));
        LOG.info(() -> "Folder import started: " + source
                + " -> " + result.name());
        createInstance(result, false, source);
    }

    /**
     * Установка датапака (.zip с pack.mcmeta) в миры выбранной сборки.
     * Если миров ещё нет, архив кладётся в папку datapacks сборки.
     */
    private void installDatapack(Path pack) {
        if (!isDatapackPack(pack)) {
            importStatusLabel.setText(Lang.tr("import.datapack.invalid"));
            return;
        }
        if (moddedProfiles.isEmpty()) {
            importStatusLabel.setText(Lang.tr("import.datapack.no.builds"));
            return;
        }
        Stage owner = (Stage) root.getScene().getWindow();
        List<ModdedProfile> options = new ArrayList<>(moddedProfiles);
        List<String> labels = new ArrayList<>();
        for (ModdedProfile p : options) {
            labels.add(p.name() + " \u2014 " + p.minecraftVersion() + " \u00b7 "
                    + (p.isVanilla() ? "Vanilla"
                            : p.loaderType().displayName()));
        }
        ChoiceDialog<String> dialog = new ChoiceDialog<>(labels.get(0), labels);
        dialog.initOwner(owner);
        dialog.setTitle(Lang.tr("import.datapack.title"));
        dialog.setHeaderText(Lang.tr("import.datapack.header"));
        dialog.setContentText(Lang.tr("import.datapack.build"));
        Optional<String> chosen = dialog.showAndWait();
        if (chosen.isEmpty()) {
            return;
        }
        int index = labels.indexOf(chosen.get());
        ModdedProfile target = options.get(Math.max(0, index));

        String fileName = pack.getFileName().toString();
        try {
            Path gameDir = buildRepository.resolveGameDir(target);
            List<Path> worlds = new ArrayList<>();
            Path saves = gameDir.resolve("saves");
            if (Files.isDirectory(saves)) {
                try (var children = Files.list(saves)) {
                    children.filter(Files::isDirectory)
                            .filter(w -> Files.isRegularFile(w.resolve("level.dat")))
                            .forEach(worlds::add);
                }
            }
            if (worlds.isEmpty()) {
                Path targetDir = gameDir.resolve("datapacks");
                Files.createDirectories(targetDir);
                Files.copy(pack, targetDir.resolve(fileName),
                        StandardCopyOption.REPLACE_EXISTING);
                importStatusLabel.setText(
                        Lang.tr("import.datapack.no.worlds", fileName));
            } else {
                for (Path world : worlds) {
                    Path targetDir = world.resolve("datapacks");
                    Files.createDirectories(targetDir);
                    Files.copy(pack, targetDir.resolve(fileName),
                            StandardCopyOption.REPLACE_EXISTING);
                }
                importStatusLabel.setText(Lang.tr("import.datapack.done",
                        fileName, worlds.size()));
            }
            statusLabel.setText(Lang.tr("import.datapack.status",
                    fileName, target.name()));
            LOG.info(() -> "Datapack installed: " + fileName + " -> "
                    + target.id() + " (" + worlds.size() + " worlds)");
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.WARNING, "Datapack install failed", e);
            importStatusLabel.setText(Lang.tr("import.failed",
                    e.getMessage() == null ? "" : e.getMessage()));
        }
    }

    /** Копирует содержимое папки в игровой каталог созданной сборки. */
    private static void copyDirectoryContents(Path source, Path target)
            throws IOException {
        Path src = source.toAbsolutePath().normalize();
        Path dst = target.toAbsolutePath().normalize();
        if (dst.startsWith(src) || src.startsWith(dst)) {
            throw new IOException("Source and target folders overlap: "
                    + src + " / " + dst);
        }
        try (var stream = Files.walk(src)) {
            for (Path path : (Iterable<Path>) stream::iterator) {
                if (path.equals(src)) {
                    continue;
                }
                Path out = dst.resolve(src.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(out);
                } else {
                    Files.createDirectories(out.getParent());
                    Files.copy(path, out, StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.COPY_ATTRIBUTES);
                }
            }
        }
    }

    /**
     * Запускает фоновый импорт: версии Mojang должны быть загружены
     * (манифест нужен для подбора версии игры из .mrpack).
     */
    private void startImport(Path pack) {
        if (manifestVersions.isEmpty()) {
            importStatusLabel.setText(
                    versionsLoadFailed ? Lang.tr("versions.retry")
                            : Lang.tr("versions.wait"));
            if (versionsLoadFailed) {
                loadVersions();
            }
            return;
        }
        importStatusLabel.setText(Lang.tr("import.running"));
        LOG.info(() -> "Import started: " + pack);
        Stage owner = (Stage) root.getScene().getWindow();
        InstallProgressDialog progressDialog = new InstallProgressDialog(owner);
        progressDialog.setTitle(Lang.tr("import.progress.title"));

        Task<ModpackImporter.Result> task = new Task<>() {
            @Override
            protected ModpackImporter.Result call() throws Exception {
                return modpackImporter.importPack(pack, manifestVersions,
                        progressDialog);
            }
        };
        // Прогресс-окно видно сразу: скачивание и распаковка
        // отображаются полосой, файлом и статистикой — не мелкой строкой
        progressDialog.show();
        task.setOnSucceeded(e -> {
            ModpackImporter.Result result = task.getValue();
            LOG.info(() -> "Import finished: " + result.packName()
                    + " — downloaded=" + result.downloaded()
                    + ", unpacked=" + result.unpacked()
                    + ", skipped=" + result.skipped()
                    + ", failed=" + result.failed());
            importStatusLabel.setText(Lang.tr("import.done",
                    result.packName(), result.downloaded(),
                    result.unpacked(), result.failed()));
            statusLabel.setText(Lang.tr("import.done.status",
                    result.packName()));
            jumpToInstance(result.profile());
        });
        task.setOnFailed(e -> {
            Throwable cause = task.getException();
            if (cause instanceof ModpackImporter.DuplicatePackException dup) {
                LOG.info(() -> "Import rejected: duplicate pack "
                        + dup.packName());
                importStatusLabel.setText(Lang.tr("import.duplicate",
                        dup.packName()));
                statusLabel.setText(Lang.tr("import.duplicate.short"));
            } else {
                LOG.log(Level.WARNING, "Modpack import failed", cause);
                importStatusLabel.setText(Lang.tr("import.failed",
                        cause == null ? "" : cause.getMessage()));
                statusLabel.setText(Lang.tr("import.failed.short"));
            }
            progressDialog.onComplete(new InstallationResult(
                    0, 0, 0, 1, 0, List.of()));
        });
        FxTasks.run("import-pack", task);
    }

    // --- Вид «Создать»: hero-панель мастера + умные бандлы (быстрый старт) ---

    /** Hero-вид создания сборки: мастер + превью умных бандлов. */
    private VBox buildCreateView() {
        Label heroTitle = new Label(Lang.tr("create.hero.title"));
        heroTitle.getStyleClass().add("create-hero-title");
        heroTitle.setWrapText(true);

        Label heroText = new Label(Lang.tr("create.hero.text"));
        heroText.getStyleClass().add("create-hero-text");
        heroText.setWrapText(true);

        Button openWizard = new Button(Lang.tr("instances.create"));
        openWizard.getStyleClass().addAll("pack-install",
                "create-hero-cta");
        openWizard.setTooltip(new Tooltip(Lang.tr("instances.create.tip")));
        openWizard.setMaxWidth(Region.USE_PREF_SIZE);
        openWizard.setOnAction(e -> onNewInstance());

        VBox hero = new VBox(12, heroTitle, heroText, openWizard);
        hero.getStyleClass().add("create-hero");
        hero.setMaxWidth(Double.MAX_VALUE);

        Label bundlesTitle = new Label(Lang.tr("create.bundles.title"));
        bundlesTitle.getStyleClass().add("create-section-title");

        // Ровная сетка «3 колонки» на всю ширину: каждый бандл
        // получает свою треть свободного места (эквивалент 1fr)
        HBox bundles = new HBox(16,
                buildBundleCard("create.bundle.fps.name",
                        "create.bundle.fps.desc", "\u26A1",
                        ModLoaderType.FABRIC),
                buildBundleCard("create.bundle.shader.name",
                        "create.bundle.shader.desc", "\uD83C\uDF0C",
                        ModLoaderType.FABRIC),
                buildBundleCard("create.bundle.network.name",
                        "create.bundle.network.desc", "\uD83D\uDC9C",
                        ModLoaderType.FORGE));
        for (var child : bundles.getChildren()) {
            HBox.setHgrow(child, Priority.ALWAYS);
        }
        bundles.setMaxWidth(Double.MAX_VALUE);

        VBox view = new VBox(24, hero, bundlesTitle, bundles);
        VBox.setMargin(bundlesTitle, new Insets(8, 0, 0, 0));
        view.setPadding(new Insets(32));
        return view;
    }

    /**
     * Карточка умного бандла: рабочий ярлык мастера создания сборки —
     * клик открывает окно создания с предвыбранным загрузчиком, бейдж
     * показывает целевое семейство (Fabric / Forge).
     */
    private VBox buildBundleCard(String nameKey, String descKey,
                                 String icon, ModLoaderType loader) {
        Label iconLabel = new Label(icon);
        iconLabel.getStyleClass().add("bundle-icon");

        Label name = new Label(Lang.tr(nameKey));
        name.getStyleClass().add("bundle-name");
        Label loaderBadge = new Label(loader.displayName());
        loaderBadge.getStyleClass().add("bundle-badge");

        // Бандл ещё в разработке: нейтральная метка «Скоро»,
        // карточка не кликается
        Label soonBadge = new Label(Lang.tr("create.bundle.soon"));
        soonBadge.getStyleClass().add("bundle-badge-soon");
        soonBadge.setGraphic(Icons.of("clock", 11, Color.web("#7DF0AC")));
        soonBadge.setGraphicTextGap(5);

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);

        // Шапка карточки: иконка + название + бейдж загрузчика + «Скоро»
        HBox header = new HBox(10, iconLabel, name, headerSpacer,
                loaderBadge, soonBadge);
        header.setAlignment(Pos.CENTER_LEFT);

        Label description = new Label(Lang.tr(descKey));
        description.getStyleClass().add("pack-desc");
        description.setWrapText(true);

        VBox card = new VBox(10, header, description);
        card.getStyleClass().addAll("bundle-card", "bundle-card-soon");
        card.setPrefWidth(300);
        card.setPadding(new Insets(16));
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    // --- Подвал (статус слева, информация о лаунчере справа) ---

    private HBox buildFooter() {
        statusLabel = new Label(Lang.tr("status.loading"));
        statusLabel.getStyleClass().add("status-label");
        statusLabel.setMaxWidth(Double.MAX_VALUE);

        Region statusDot = new Region();
        statusDot.getStyleClass().add("footer-status-dot");

        // Тонкий индикатор фоновой операции (восстановление сборки).
        footerProgressBar = new ProgressBar(-1);
        footerProgressBar.getStyleClass().add("footer-progress");
        footerProgressBar.setPrefWidth(150);
        footerProgressBar.setMinWidth(90);
        footerProgressBar.setMaxWidth(220);
        footerProgressBar.setTooltip(new Tooltip(""));
        footerProgressBar.setVisible(false);
        footerProgressBar.setManaged(false);

        HBox status = new HBox(8, statusDot, statusLabel, footerProgressBar);
        status.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(status, Priority.ALWAYS);

        footerVersionLabel = new Label(Lang.tr("footer.version", AppVersion.current()));
        footerVersionLabel.getStyleClass().add("footer-version");

        Region separator = new Region();
        separator.getStyleClass().add("footer-separator");
        HBox right = new HBox(10, separator, footerVersionLabel);
        right.setAlignment(Pos.CENTER_LEFT);

        HBox footer = new HBox(14, status, right);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(7, 20, 7, 20));
        footer.getStyleClass().add("footer");
        return footer;
    }

    // --- Вид инстансов: двухколоночный (фильтры слева + сетка справа) ---

    private VBox buildInstancesView() {
        // Поиск по сборкам: иконка слева, очистка справа
        instanceSearchField = new TextField();
        instanceSearchField.setPromptText(Lang.tr("search.instances"));
        instanceSearchField.getStyleClass().add("search-field");
        instanceSearchField.setPadding(new Insets(9, 36, 9, 38));
        instanceSearchField.setMaxWidth(Double.MAX_VALUE);
        instanceSearchField.textProperty().addListener((obs, old, val) -> {
            instanceSearchText = val == null ? "" : val.trim().toLowerCase();
            refreshInstanceCards();
        });

        javafx.scene.Node searchIcon = Icons.of("search", 15,
                Color.web("#8B939C"));
        searchIcon.setMouseTransparent(true);
        StackPane.setMargin(searchIcon, new Insets(0, 0, 0, 13));
        StackPane.setAlignment(searchIcon, Pos.CENTER_LEFT);
        Button searchClear = new Button();
        searchClear.setGraphic(Icons.of("x", 12, Color.web("#9AA3AB")));
        searchClear.getStyleClass().add("search-clear");
        searchClear.setTooltip(new Tooltip(Lang.tr("search.clear")));
        searchClear.setVisible(false);
        searchClear.setManaged(false);
        StackPane.setMargin(searchClear, new Insets(0, 10, 0, 0));
        StackPane.setAlignment(searchClear, Pos.CENTER_RIGHT);
        searchClear.setOnAction(e -> instanceSearchField.clear());
        instanceSearchField.textProperty().addListener((obs, old, val) -> {
            boolean has = val != null && !val.isEmpty();
            searchClear.setVisible(has);
            searchClear.setManaged(has);
        });
        StackPane searchWrap = new StackPane(instanceSearchField, searchIcon,
                searchClear);
        searchWrap.getStyleClass().add("search-wrap");
        searchWrap.setPrefWidth(330);
        searchWrap.setMinWidth(180);
        searchWrap.setMaxWidth(340);

        // --- Заголовок страницы: «Сборки» + счётчик ---
        Label libraryTitle = new Label(Lang.tr("nav.builds"));
        libraryTitle.getStyleClass().add("page-title");
        libraryTitle.setMinWidth(Region.USE_PREF_SIZE);
        instanceCountLabel = new Label();
        instanceCountLabel.getStyleClass().add("store-count");
        instanceCountLabel.setMinWidth(Region.USE_PREF_SIZE);
        instanceCountLabel.setTooltip(new Tooltip(Lang.tr("instances.count.tip")));
        HBox titleRow = new HBox(12, libraryTitle, instanceCountLabel);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        titleRow.setMinWidth(Region.USE_PREF_SIZE);

        Button createBuildButton = iconButton("plus",
                Lang.tr("instances.create"), "accent-button");
        createBuildButton.setGraphic(Icons.of("plus", 15, Color.web("#07130C")));
        createBuildButton.setTooltip(new Tooltip(Lang.tr("instances.create.tip")));
        createBuildButton.setMinWidth(Region.USE_PREF_SIZE);
        createBuildButton.setOnAction(e -> onNewInstance());

        Button catalogButton = iconButton("globe",
                Lang.tr("nav.catalog"), "ghost-button");
        catalogButton.setMinWidth(Region.USE_PREF_SIZE);
        catalogButton.setOnAction(e -> showView(View.SERVER));

        // Импорт — рядом с остальными действиями над библиотекой сборок:
        // это такая же операция над сборками, как «Создать».
        Button importBuildButton = iconButton("download",
                Lang.tr("instances.import"), "ghost-button");
        importBuildButton.setTooltip(new Tooltip(
                Lang.tr("instances.import.tip")));
        importBuildButton.setMinWidth(Region.USE_PREF_SIZE);
        importBuildButton.setOnAction(e -> showView(View.IMPORT));

        Button bulkButton = iconButton("dots",
                Lang.tr("instances.bulk"), "ghost-button");
        bulkButton.setTooltip(new Tooltip(Lang.tr("instances.bulk.tip")));
        bulkButton.setMinWidth(Region.USE_PREF_SIZE);
        bulkButton.setOnAction(e -> showBulkMenu(bulkButton));

        Region topSpacer = new Region();
        HBox.setHgrow(topSpacer, Priority.ALWAYS);
        // Слева — название раздела; справа — поиск, переход в каталог
        // и главное действие «Создать». Массовый выбор вынесен во
        // вторую строку, чтобы его нельзя было нажать случайно.
        HBox topRow = new HBox(12, titleRow, topSpacer, searchWrap,
                catalogButton, importBuildButton, createBuildButton);
        topRow.setAlignment(Pos.CENTER_LEFT);
        topRow.getStyleClass().add("page-toolbar");

        // --- Фильтры по загрузчикам: одна строка с горизонтальной прокруткой ---
        instanceFilterChips = new HBox(8);
        instanceFilterChips.setAlignment(Pos.CENTER_LEFT);
        instanceFilterChips.getStyleClass().add("chip-row");
        instanceFilterGroup = new ToggleGroup();
        addInstanceFilterChip(Lang.tr("filter.all"), null);
        for (ModLoaderType loader : ModLoaderType.values()) {
            addInstanceFilterChip(loader.displayName(), loader);
        }
        ScrollPane loaderScroll = chipScroll(instanceFilterChips);

        // --- Сортировка и число карточек в строке: вторая строка ---
        instanceSortCombo = new ComboBox<>();
        instanceSortCombo.getItems().addAll(
                Lang.tr("sort.lastplayed"),
                Lang.tr("sort.created"),
                Lang.tr("sort.name"),
                Lang.tr("sort.version"),
                Lang.tr("sort.mods"));
        instanceSortCombo.getSelectionModel().select(0);
        instanceSortCombo.getStyleClass().add("sort-combo");
        instanceSortCombo.setPrefWidth(216);
        instanceSortCombo.setMinWidth(216);
        instanceSortCombo.setMaxWidth(216);
        instanceSortCombo.valueProperty().addListener(
                (obs, old, val) -> refreshInstanceCards());

        Label sortLabel = new Label(Lang.tr("sort.title"));
        sortLabel.getStyleClass().add("sort-label");
        sortLabel.setMinWidth(Region.USE_PREF_SIZE);
        HBox sortBox = new HBox(8, sortLabel, instanceSortCombo);
        sortBox.setAlignment(Pos.CENTER_RIGHT);
        sortBox.setMinWidth(Region.USE_PREF_SIZE);

        // Сколько карточек в строке: «Авто» или фиксированное число.
        instancePerRowCombo = new ComboBox<>();
        instancePerRowCombo.getItems().add(Lang.tr("grid.auto"));
        for (int i = 1; i <= 6; i++) {
            instancePerRowCombo.getItems().add(String.valueOf(i));
        }
        instancePerRowCombo.getSelectionModel().select(
                instanceCardsPerRow <= 0 ? 0
                        : Math.min(instanceCardsPerRow, 6));
        instancePerRowCombo.getStyleClass().add("sort-combo");
        instancePerRowCombo.setPrefWidth(96);
        instancePerRowCombo.setMinWidth(96);
        instancePerRowCombo.setMaxWidth(96);
        instancePerRowCombo.valueProperty().addListener((obs, old, val) -> {
            int perRow = 0;
            if (val != null && !val.equals(Lang.tr("grid.auto"))) {
                try {
                    perRow = Integer.parseInt(val);
                } catch (NumberFormatException ignored) {
                    perRow = 0;
                }
            }
            instanceCardsPerRow = Math.max(0, perRow);
            try {
                preferences.saveInstancesPerRow(instanceCardsPerRow);
            } catch (IOException | RuntimeException ignored) {
                // настройка не критична — сетка всё равно перестроится
            }
            layoutInstanceCards();
        });

        Label perRowLabel = new Label(Lang.tr("grid.perrow"));
        perRowLabel.getStyleClass().add("sort-label");
        perRowLabel.setMinWidth(Region.USE_PREF_SIZE);
        HBox perRowBox = new HBox(8, perRowLabel, instancePerRowCombo);
        perRowBox.setAlignment(Pos.CENTER_RIGHT);
        perRowBox.setMinWidth(Region.USE_PREF_SIZE);

        Region statusSpacer = new Region();
        HBox.setHgrow(statusSpacer, Priority.ALWAYS);
        HBox statusRow = new HBox(12, statusSpacer, perRowBox, sortBox,
                bulkButton);
        statusRow.setAlignment(Pos.CENTER_LEFT);
        statusRow.getStyleClass().add("filter-toolbar");

        VBox filterArea = new VBox(8, loaderScroll, statusRow);
        filterArea.setAlignment(Pos.CENTER_LEFT);

        // Панель режима массового выбора: появляется только по запросу.
        bulkBar = buildBulkBar();
        bulkBar.setVisible(false);
        bulkBar.setManaged(false);

        instanceCards = new FlowPane();
        instanceCards.setHgap(14);
        instanceCards.setVgap(16);
        instanceCards.setAlignment(Pos.TOP_LEFT);
        instanceCards.setPadding(new Insets(2, 2, 24, 0));
        instanceCards.getStyleClass().add("cards-flow");

        instancesScroll = new ScrollPane(instanceCards);
        instancesScroll.setFitToWidth(true);
        instancesScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        instancesScroll.getStyleClass().add("cards-scroll");
        instancesScroll.viewportBoundsProperty().addListener(
                (obs, old, bounds) -> layoutInstanceCards());
        VBox.setVgrow(instancesScroll, Priority.ALWAYS);

        VBox view = new VBox(14, topRow, filterArea, bulkBar, instancesScroll);
        view.setPadding(new Insets(22, 28, 0, 28));
        view.getStyleClass().add("page-view");
        VBox.setVgrow(view, Priority.ALWAYS);
        return view;
    }

    /** Кнопка с SVG-иконкой и текстом в общем стиле страницы. */
    private Button iconButton(String icon, String text, String styleClass) {
        Button button = new Button(text);
        button.setGraphic(Icons.of(icon, 15, Color.web("#F2F4F5")));
        button.setGraphicTextGap(8);
        button.getStyleClass().add(styleClass);
        return button;
    }

    /** Горизонтальная лента чипов без переноса строк. */
    private ScrollPane chipScroll(HBox chips) {
        ScrollPane pane = new ScrollPane(chips);
        pane.getStyleClass().add("chip-scroll");
        pane.setFitToHeight(true);
        pane.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        pane.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        pane.setPannable(true);
        pane.setMinHeight(34);
        pane.setMinWidth(0);
        return pane;
    }

    /**
     * Строка фильтра в боковой навигации: иконка загрузчика (или глиф
     * «все»), название и счётчик сборок на правом краю.
     */
    private ToggleButton makeInstanceFilterChip(String text,
                                                 ModLoaderType loader) {
        long count = loader == null ? moddedProfiles.size()
                : moddedProfiles.stream().filter(
                        p -> p.loaderType() == loader).count();

        javafx.scene.Node icon;
        if (loader == null) {
            icon = Icons.of("builds", 15, Color.web("#A4ABB3"));
        } else {
            ImageView loaderIcon = loaderImage(loader);
            if (loaderIcon != null) {
                loaderIcon.setFitWidth(15);
                loaderIcon.setFitHeight(15);
                icon = loaderIcon;
            } else {
                icon = Icons.of("cube", 15, Color.web("#A4ABB3"));
            }
        }
        StackPane iconBox = filterIconBox(icon);

        Label nameLabel = new Label(text);
        nameLabel.getStyleClass().add("filter-chip-text");
        nameLabel.setMouseTransparent(true);

        Label countBadge = new Label(String.valueOf(count));
        countBadge.getStyleClass().add("count-badge");
        countBadge.setMouseTransparent(true);

        HBox content = new HBox(7, iconBox, nameLabel, countBadge);
        content.setAlignment(Pos.CENTER_LEFT);

        ToggleButton chip = new ToggleButton();
        chip.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
        chip.setGraphic(content);
        chip.getStyleClass().add("filter-chip");
        chip.setToggleGroup(instanceFilterGroup);
        chip.setUserData(loader);
        chip.setSelected(loader == null);
        chip.setAlignment(Pos.CENTER_LEFT);
        chip.setOnAction(e -> {
            // Фильтр с одиночным выбором не бывает пустым: повторный клик
            // по активному чипу сохраняет его
            if (!chip.isSelected()) {
                chip.setSelected(true);
                return;
            }
            instanceLoaderFilter = (ModLoaderType) chip.getUserData();
            refreshInstanceCards();
        });
        return chip;
    }

    /** Квадратная ячейка иконки, чтобы все чипы были одной высоты. */
    private static StackPane filterIconBox(javafx.scene.Node icon) {
        StackPane box = new StackPane(icon);
        box.getStyleClass().add("filter-chip-icon");
        box.setMinSize(17, 17);
        box.setPrefSize(17, 17);
        box.setMaxSize(17, 17);
        return box;
    }

    private void addInstanceFilterChip(String text, ModLoaderType loader) {
        instanceFilterChips.getChildren().add(
                makeInstanceFilterChip(text, loader));
    }

    /**
     * Перестраивает чипы фильтров с иконками загрузчиков и счётчиками
     * инстансов (иконка — буквы буквы, счётчик — число инстансов).
     */
    private void rebuildInstanceFilterChips() {
        if (instanceFilterChips == null) return;
        ModLoaderType keep = instanceLoaderFilter;
        instanceFilterGroup = new ToggleGroup();
        List<ToggleButton> chips = new ArrayList<>();
        chips.add(makeInstanceFilterChip(Lang.tr("filter.all"), null));
        for (ModLoaderType loader : ModLoaderType.values()) {
            chips.add(makeInstanceFilterChip(loader.displayName(), loader));
        }
        instanceFilterChips.getChildren().setAll(chips);
        instanceLoaderFilter = keep;
        syncInstanceFilterChips();
    }

    /**
     * Переключает центральный вид: header-табы подсвечиваются,
     * статичные виды (Импорт/Создать) просто показываются.
     */
    private void showView(View view) {
        // Сборки читаются с диска при каждом открытии: удалённая вручную
        // папка сборки сразу пропадает из интерфейса.
        if (view == View.HOME || view == View.INSTANCES) {
            refreshModdedProfiles(null);
        }
        currentView = view;
        setViewVisible(homeView, view == View.HOME);
        setViewVisible(instancesView, view == View.INSTANCES);
        setViewVisible(modsView, view == View.MODS);
        setViewVisible(resourcePacksView, view == View.RESOURCEPACKS);
        setViewVisible(profilesView, view == View.PROFILES);
        setViewVisible(serverView, view == View.SERVER);
        setViewVisible(importView, view == View.IMPORT);
        setViewVisible(createView, view == View.CREATE);
        setViewVisible(settingsView, view == View.SETTINGS);

        for (Button tab : headerTabs) {
            boolean active = tab.getUserData() == view;
            if (active) {
                if (!tab.getStyleClass().contains("sidebar-nav-item-active")) {
                    tab.getStyleClass().add("sidebar-nav-item-active");
                }
            } else {
                tab.getStyleClass().remove("sidebar-nav-item-active");
            }
            Icons.recolor(tab.getGraphic(),
                    Color.web(active ? "#65E99A" : "#A4ABB3"));
        }
        updateSidebarPill(view);
        if (mainBackdrop != null) {
            mainBackdrop.setVisible(view == View.HOME);
        }
        // Плавное появление страницы (быстрый fade, не мешает работе)
        animateViewIn(switch (view) {
            case HOME -> homeView;
            case INSTANCES -> instancesView;
            case MODS -> modsView;
            case RESOURCEPACKS -> resourcePacksView;
            case PROFILES -> profilesView;
            case SERVER -> serverView;
            case IMPORT -> importView;
            case CREATE -> createView;
            case SETTINGS -> settingsView;
        });
        if (view == View.HOME) {
            refreshHomeView();
            if (homeScroll != null) {
                homeScroll.setVvalue(0);
                Platform.runLater(() -> homeScroll.setVvalue(0));
            }
        } else if (view == View.INSTANCES) {
            // Открываем библиотеку всегда с начала: сохранённое смещение
            // прокрутки обрезало верхний ряд карточек при первом показе.
            if (instancesScroll != null) {
                instancesScroll.setVvalue(0);
            }
            refreshInstanceCards();
            if (instancesScroll != null) {
                Platform.runLater(() -> instancesScroll.setVvalue(0));
            }
        } else if (view == View.PROFILES) {
            refreshProfilesView();
        } else if (view == View.SERVER) {
            refreshServerBuildsView();
        } else if (view == View.SETTINGS) {
            refreshSettingsView();
        }
        // IMPORT/CREATE/MODS/RESOURCEPACKS — статичные виды
    }

    private static void setViewVisible(javafx.scene.Node node, boolean visible) {
        if (node == null) return;
        node.setVisible(visible);
        node.setManaged(visible);
    }

    /** Двигает зелёную подложку к активному пункту боковой навигации. */
    private void updateSidebarPill(View view) {
        if (sidebarActivePill == null) return;
        int index = -1;
        for (int i = 0; i < sidebarNavButtons.size(); i++) {
            if (sidebarNavButtons.get(i).getUserData() == view) {
                index = i;
                break;
            }
        }
        if (index < 0) {
            sidebarActivePill.setVisible(false);
            sidebarActivePill.setManaged(false);
            return;
        }
        double target = index * 61.0;
        if (!sidebarActivePill.isVisible()) {
            sidebarActivePill.setVisible(true);
            sidebarActivePill.setManaged(true);
            sidebarActivePill.setTranslateY(target);
            return;
        }
        if (Math.abs(sidebarActivePill.getTranslateY() - target) < 0.5) {
            return;
        }
        TranslateTransition move = new TranslateTransition(
                javafx.util.Duration.millis(190), sidebarActivePill);
        move.setToY(target);
        move.setInterpolator(Interpolator.EASE_BOTH);
        move.play();
    }

    /** Быстрое затухание вида: opacity 0 → 1 за 130 мс. */
    private void animateViewIn(javafx.scene.Node view) {
        view.setOpacity(0);
        FadeTransition fade = new FadeTransition(
                javafx.util.Duration.millis(130), view);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.setCycleCount(1);
        fade.play();
    }

    /**
     * Плавный hover-lift: карточка мягко приподнимается при наведении
     * и опускается при уходе курсора (короткие Timelines, ~100 мс).
     */
    private static void hoverLift(javafx.scene.layout.Region node,
                                  double lift) {
        node.setOnMouseEntered(e -> {
            Timeline liftIn = new Timeline(new KeyFrame(
                    javafx.util.Duration.millis(90),
                    new KeyValue(node.translateYProperty(), lift)));
            liftIn.setCycleCount(1);
            liftIn.play();
        });
        node.setOnMouseExited(e -> {
            Timeline liftOut = new Timeline(new KeyFrame(
                    javafx.util.Duration.millis(120),
                    new KeyValue(node.translateYProperty(), 0)));
            liftOut.setCycleCount(1);
            liftOut.play();
        });
    }

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("dd MMM yyyy");

    /** Выбранный инстанс (сетка карточек) или null. */
    private ModdedProfile selectedInstance() {
        if (selectedInstanceId == null) return null;
        for (ModdedProfile p : moddedProfiles) {
            if (p.id().equals(selectedInstanceId)) return p;
        }
        return null;
    }

    /**
     * Переходит к свежесозданному инстансу: перезагружает список, двигает
     * фильтр загрузчиков к его семейству (чтобы карточка была видна, даже
     * если было отфильтровано другое семейство), очищает поиск, открывает
     * вид инстансов и раскрывает карточку.
     */
    private void jumpToInstance(ModdedProfile profile) {
        // После установки новой сборки показываем «Все»: карточка
        // точно видна независимо от того, какие чипы фильтра стояли
        instanceLoaderFilter = null;
        syncInstanceFilterChips();
        if (!instanceSearchField.getText().isEmpty()) {
            instanceSearchField.clear();
        }
        showView(View.INSTANCES);
        refreshModdedProfiles(profile.id());
        scrollInstanceIntoView();
    }

    /**
     * Прокручивает список инстансов к выделенной карточке, чтобы после
     * установки/импорта новой сборки пользователь сразу видел её в
     * окне (карточка «прыгает» в центр видимой области).
     */
    private void scrollInstanceIntoView() {
        if (instancesScroll == null || selectedInstanceId == null) {
            return;
        }
        Platform.runLater(() -> {
            instanceCards.applyCss();
            instanceCards.layout();
            javafx.scene.Node target = null;
            for (javafx.scene.Node node : instanceCards.getChildren()) {
                if (selectedInstanceId.equals(node.getUserData())) {
                    target = node;
                    break;
                }
            }
            if (target == null) return;
            javafx.geometry.Bounds b = target.getBoundsInParent();
            double content = instanceCards.getHeight();
            double viewport = instancesScroll.getViewportBounds().getHeight();
            if (content <= viewport || (b.getMinY() > 0
                    && b.getMaxY() < viewport)) {
                return;
            }
            double fraction = (b.getMinY() + b.getHeight() / 2
                    - viewport / 2) / (content - viewport);
            instancesScroll.setVvalue(Math.max(0,
                    Math.min(1, fraction)));
            if (target instanceof javafx.scene.Parent parent
                    && !parent.getStyleClass()
                            .contains("instance-card-selected")) {
                parent.getStyleClass().add("instance-card-selected");
            }
        });
    }

    /** Отражает {@link #instanceLoaderFilter} в чипах фильтров. */
    private void syncInstanceFilterChips() {
        if (instanceFilterChips == null) return;
        for (var node : instanceFilterChips.getChildren()) {
            if (node instanceof ToggleButton chip) {
                Object family = chip.getUserData();
                chip.setSelected(family == null
                        ? instanceLoaderFilter == null
                        : family == instanceLoaderFilter);
            }
        }
    }

    /**
     * Выбирает карточку на месте (без перестройки, чтобы дабл-клик для игры
     * продолжал работать); полные перестройки — после изменения данных.
     */
    private void selectInstance(String id) {
        if (id != null && id.equals(selectedInstanceId)) return;
        selectedInstanceId = id;
        if (instanceCards == null) return;
        for (javafx.scene.Node node : instanceCards.getChildren()) {
            Object key = node.getUserData();
            if (!(key instanceof String)) continue;
            boolean sel = key.equals(selectedInstanceId);
            if (sel) {
                if (!node.getStyleClass().contains("instance-card-selected")) {
                    node.getStyleClass().add("instance-card-selected");
                }
            } else {
                node.getStyleClass().remove("instance-card-selected");
            }
        }
    }

    /**
     * Вновь включает все кнопки «Играть» после выхода попытки запуска в
     * терминальное состояние (запущено, ошибка, починка или выход из игры).
     */
    private void refreshLaunchButtons() {
        versionPlayInFlight = false;
        launchingProfileId = null;
        launchingUiState = LaunchUiState.NONE;
        launchingProgress = -1;
        launchingTotalTasks = 0;
        launchingDetail = "";
        launchingCardButton = null;
        launchingCardBar = null;
        hideFooterProgress();
        refreshInstanceCards();
    }

    /**
     * Показывает стадию запуска на карточке инстанса (все вызовы —
     * в потоке FX).
     */
    private void setLaunchStatus(String profileId, String text) {
        setLaunchStatus(profileId, text, LaunchUiState.NONE);
    }

    private void setLaunchStatus(String profileId, String text,
                                 LaunchUiState state) {
        launchingProfileId = profileId;
        launchingStatusText = text;
        launchingUiState = state;
        launchingCardButton = null;
        launchingCardBar = null;
        refreshInstanceCards();
    }

    /** Текст на кнопке активной сборки в зависимости от этапа. */
    private String launchButtonText() {
        boolean known = launchingProgress >= 0;
        int percent = known ? (int) Math.round(launchingProgress * 100) : -1;
        return switch (launchingUiState) {
            case REPAIRING -> known
                    ? Lang.tr("card.repair.percent", percent)
                    : Lang.tr("launch.repairing");
            case INSTALLING_JAVA -> known
                    ? Lang.tr("card.install.percent", percent)
                    : Lang.tr("launch.installing");
            case VERIFYING -> Lang.tr("launch.verifying");
            case STARTING -> Lang.tr("launch.launching");
            case RUNNING -> Lang.tr("card.running");
            default -> launchingStatusText;
        };
    }

    /** Точечно обновляет кнопку, полосу и подвал активной сборки. */
    private void updateLaunchingCard() {
        if (launchingCardButton != null) {
            if (launchingProgress >= 0
                    || launchingUiState == LaunchUiState.RUNNING) {
                Object dots = launchingCardButton.getProperties()
                        .get("launchDots");
                if (dots instanceof javafx.animation.Timeline timeline) {
                    timeline.stop();
                }
            }
            launchingCardButton.setText(launchButtonText());
        }
        boolean hasProgress = launchingProgress >= 0;
        if (launchingCardBar != null) {
            boolean visible = hasProgress
                    && (launchingUiState == LaunchUiState.REPAIRING
                    || launchingUiState == LaunchUiState.INSTALLING_JAVA
                    || launchingUiState == LaunchUiState.VERIFYING);
            launchingCardBar.setVisible(visible);
            launchingCardBar.setManaged(visible);
            launchingCardBar.setProgress(hasProgress
                    ? Math.min(1, launchingProgress) : -1);
        }
        if (footerProgressBar != null) {
            boolean visible = versionPlayInFlight && hasProgress
                    && launchingUiState != LaunchUiState.NONE;
            footerProgressBar.setVisible(visible);
            footerProgressBar.setManaged(visible);
            footerProgressBar.setProgress(hasProgress
                    ? Math.min(1, launchingProgress) : -1);
            if (footerProgressBar.getTooltip() != null) {
                footerProgressBar.getTooltip().setText(
                        launchingDetail == null ? "" : launchingDetail);
            }
        }
    }

    private void hideFooterProgress() {
        if (footerProgressBar != null) {
            footerProgressBar.setVisible(false);
            footerProgressBar.setManaged(false);
            footerProgressBar.setProgress(-1);
        }
    }

    /**
     * Прокси прогресса установки: делегирует в диалог и одновременно
     * обновляет кнопку карточки и подвал лаунчера.
     */
    private final class CardRepairProgress implements InstallationProgress {
        private final InstallationProgress delegate;

        CardRepairProgress(InstallationProgress delegate) {
            this.delegate = delegate == null
                    ? InstallationProgress.NONE : delegate;
        }

        @Override
        public void onStart(int totalTasks, long totalBytes) {
            delegate.onStart(totalTasks, totalBytes);
            Platform.runLater(() -> {
                launchingTotalTasks = Math.max(0, totalTasks);
                launchingProgress = launchingTotalTasks == 0 ? -1 : 0;
                launchingDetail = Lang.tr("card.progress.start", totalTasks);
                updateLaunchingCard();
            });
        }

        @Override
        public void onFileStart(int taskIndex, DownloadTask task) {
            delegate.onFileStart(taskIndex, task);
            Platform.runLater(() -> {
                launchingDetail = task == null ? "" : task.name();
                if (launchingTotalTasks > 0) {
                    launchingProgress = Math.min(1,
                            (double) taskIndex / launchingTotalTasks);
                }
                updateLaunchingCard();
            });
        }

        @Override
        public void onFileComplete(int taskIndex, DownloadResult result) {
            delegate.onFileComplete(taskIndex, result);
            Platform.runLater(() -> {
                if (launchingTotalTasks > 0) {
                    launchingProgress = Math.min(1,
                            (double) (taskIndex + 1) / launchingTotalTasks);
                }
                updateLaunchingCard();
            });
        }

        @Override
        public void onComplete(InstallationResult result) {
            delegate.onComplete(result);
            Platform.runLater(() -> {
                launchingProgress = 1.0;
                updateLaunchingCard();
            });
        }
    }

    /** Перестраивает сетку карточек по текущим фильтру + поиску. */
    private void refreshInstanceCards() {
        if (instanceCards == null) return;
        if (instanceCountLabel != null) {
            instanceCountLabel.setText(moddedProfiles.isEmpty() ? ""
                    : Lang.tr("instances.count", moddedProfiles.size()));
        }
        double scroll = instancesScroll != null
                ? instancesScroll.getVvalue() : 0;
        instanceCards.getChildren().clear();

        // Загрузка / ошибка / пустая библиотека / нет результатов поиска
        if (instancesLoading && moddedProfiles.isEmpty()) {
            instanceCards.getChildren().add(buildInstancesState(
                    loadingSpinner(), Lang.tr("instances.loading.title"),
                    Lang.tr("instances.loading.text"), null, null));
            layoutInstanceCardsLater();
            return;
        }
        if (instancesLoadError != null && moddedProfiles.isEmpty()) {
            instanceCards.getChildren().add(buildInstancesState(
                    stateIcon("x", "#E45D65"),
                    Lang.tr("instances.error.title"),
                    Lang.tr("instances.error.text", instancesLoadError),
                    Lang.tr("instances.error.retry"), this::reloadInstances));
            layoutInstanceCardsLater();
            return;
        }

        List<ModdedProfile> shown = new ArrayList<>();
        for (ModdedProfile p : moddedProfiles) {
            if (instanceLoaderFilter != null
                    && p.loaderType() != instanceLoaderFilter) {
                continue;
            }
            if (!instanceSearchText.isEmpty()) {
                String haystack = (p.name() + " " + p.minecraftVersion()
                        + " " + p.loaderType().displayName()
                        + " " + p.versionId()).toLowerCase();
                if (!haystack.contains(instanceSearchText)) continue;
            }
            shown.add(p);
        }
        sortShown(shown);
        shownInstances = List.copyOf(shown);
        if (!bulkSelected.isEmpty()) {
            Set<String> alive = new HashSet<>();
            for (ModdedProfile p : moddedProfiles) {
                alive.add(p.id());
            }
            bulkSelected.retainAll(alive);
        }

        if (moddedProfiles.isEmpty()) {
            instanceCards.getChildren().add(buildInstancesState(
                    stateIcon("builds", "#5B6670"),
                    Lang.tr("instances.empty.title"),
                    Lang.tr("instances.empty.text"),
                    Lang.tr("instances.empty.create"), this::onNewInstance));
        } else if (shown.isEmpty()) {
            instanceCards.getChildren().add(buildInstancesState(
                    stateIcon("search", "#5B6670"),
                    Lang.tr("instances.search.empty.title"),
                    Lang.tr("instances.search.empty.text"),
                    Lang.tr("instances.search.reset"), this::resetInstanceFilters));
        } else {
            for (ModdedProfile profile : shown) {
                int cover = instanceCoverIndex.getOrDefault(profile.id(), -1);
                instanceCards.getChildren().add(
                        buildInstanceCard(profile, cover));
            }
            instanceCards.getChildren().add(buildAddInstanceCard());
        }
        if (bulkMode) {
            updateBulkBar();
        }
        layoutInstanceCardsLater();
        if (scroll > 0 && instancesScroll != null) {
            double restore = scroll;
            Platform.runLater(() -> instancesScroll.setVvalue(restore));
        }
    }

    /** Сбрасывает поиск и фильтры, возвращая полный список сборок. */
    private void resetInstanceFilters() {
        instanceLoaderFilter = null;
        instanceSearchText = "";
        if (instanceSearchField != null && !instanceSearchField.getText().isEmpty()) {
            instanceSearchField.clear();
        }
        syncInstanceFilterChips();
        refreshInstanceCards();
    }

    private void reloadInstances() {
        instancesLoading = true;
        instancesLoadError = null;
        refreshInstanceCards();
        Platform.runLater(() -> refreshModdedProfiles(null));
    }

    /** Иконка или спиннер для полноэкранного состояния списка. */
    private StackPane stateIcon(String icon, String color) {
        StackPane wrap = new StackPane(Icons.of(icon, 30, Color.web(color)));
        wrap.getStyleClass().add("instances-state-icon");
        wrap.setMinSize(64, 64);
        wrap.setPrefSize(64, 64);
        wrap.setMaxSize(64, 64);
        return wrap;
    }

    private StackPane loadingSpinner() {
        ProgressIndicator spinner = new ProgressIndicator();
        spinner.setPrefSize(30, 30);
        spinner.getStyleClass().add("instances-state-spinner");
        StackPane wrap = new StackPane(spinner);
        wrap.getStyleClass().add("instances-state-icon");
        wrap.setMinSize(64, 64);
        wrap.setPrefSize(64, 64);
        wrap.setMaxSize(64, 64);
        return wrap;
    }

    /** Поясняющее состояние вместо пустой области. */
    private VBox buildInstancesState(javafx.scene.Node icon, String title,
                                     String text, String actionText,
                                     Runnable action) {
        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("instances-state-title");
        Label textLabel = new Label(text);
        textLabel.getStyleClass().add("instances-state-text");
        textLabel.setWrapText(true);
        textLabel.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        textLabel.setMaxWidth(460);
        VBox box = new VBox(12, icon, titleLabel, textLabel);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("instances-state");
        if (actionText != null && action != null) {
            Button actionButton = new Button(actionText);
            actionButton.getStyleClass().add("ghost-button");
            actionButton.setOnAction(e -> action.run());
            VBox.setMargin(actionButton, new Insets(6, 0, 0, 0));
            box.getChildren().add(actionButton);
        }
        return box;
    }

    /**
     * Сортировка библиотеки по выбору пользователя: последний запуск
     * (умолчание), дата создания, имя, версия Minecraft, количество модов.
     */
    private void sortShown(List<ModdedProfile> shown) {
        int mode = instanceSortCombo == null
                || instanceSortCombo.getValue() == null
                ? 0 : instanceSortCombo.getSelectionModel().getSelectedIndex();
        switch (mode) {
            case 1 -> shown.sort(Comparator.comparing(
                    (ModdedProfile p) -> p.createdTime().orElse(null),
                    Comparator.nullsLast(Comparator.naturalOrder())));
            case 2 -> shown.sort(Comparator.comparing(
                    p -> p.name().toLowerCase()));
            case 3 -> shown.sort(Comparator.comparing(
                    (ModdedProfile p) -> p.minecraftVersion().toLowerCase(),
                    new MinecraftVersionComparator()));
            case 4 -> shown.sort(Comparator
                    .comparingInt((ModdedProfile p) -> Math.max(0, modsCount(p)))
                    .reversed()
                    .thenComparing(p -> p.name().toLowerCase()));
            default -> shown.sort(Comparator
                    .comparing((ModdedProfile p) -> p.lastPlayedTime()
                            .orElse(null),
                            Comparator.nullsFirst(Comparator.naturalOrder()))
                    .reversed()
                    .thenComparing(p -> p.name().toLowerCase()));
        }
    }

    /** Минимальная допустимая ширина карточки, чтобы сетка не переполнялась. */
    private static final double MIN_CARD_WIDTH = 158;

    /** Сколько колонок помещается в доступную ширину сетки. */
    private int instanceColumnsFor(double width) {
        if (instanceCardsPerRow > 0) {
            // Даже при фиксированном выборе не даём карточкам стать уже
            // минимальной ширины — иначе сетка вылезет за пределы экрана.
            int maxFit = Math.max(1, (int) Math.floor(
                    (width + 14) / (MIN_CARD_WIDTH + 14)));
            return Math.max(1, Math.min(instanceCardsPerRow, maxFit));
        }
        // Авто: на целевом разрешении 1648×928 рабочая область даёт 6
        // колонок; дальше — 4/3/2 по мере сужения окна.
        if (width >= 1120) return 6;
        if (width >= 860) return 4;
        if (width >= 600) return 3;
        return 2;
    }

    /** Постоянные обложки: не зависят от сортировки, фильтров и перезапуска. */
    private void assignCoverIndices() {
        loadCoverAssignments();
        Set<String> alive = new HashSet<>();
        for (ModdedProfile p : moddedProfiles) {
            alive.add(p.id());
        }
        instanceCoverIndex.keySet().retainAll(alive);
        coverAssignments.keySet().retainAll(alive);

        // Сначала восстанавливаем сохранённые привязки. Одно изображение
        // не может быть назначено двум сборкам автоматически.
        Set<String> used = new HashSet<>();
        for (ModdedProfile p : moddedProfiles) {
            String saved = coverAssignments.get(p.id());
            if (saved == null) {
                continue;
            }
            if ("plain".equals(saved)) {
                instanceCoverIndex.put(p.id(), -1);
                continue;
            }
            int index = coverPoolIndex(saved);
            if (index < 0 || !used.add(saved)) {
                coverAssignments.remove(p.id());
                continue;
            }
            instanceCoverIndex.put(p.id(), index);
        }

        // Новым сборкам выдаём только свободную картинку. Если пул
        // исчерпан — качественная тематическая заглушка, а не повтор.
        List<ModdedProfile> pending = new ArrayList<>();
        for (ModdedProfile p : moddedProfiles) {
            if (!instanceCoverIndex.containsKey(p.id())) {
                pending.add(p);
            }
        }
        pending.sort(Comparator
                .comparing((ModdedProfile p) -> p.lastPlayedTime().orElse(null),
                        Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(p -> p.createdTime().orElse(null),
                        Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(p -> p.name().toLowerCase()));

        boolean changed = false;
        for (ModdedProfile p : pending) {
            // Явный выбор пользователя или своя картинка — не тратим слот.
            if (hasOwnCover(p)) {
                continue;
            }
            String picked = null;
            for (String name : COVER_POOL) {
                if (!used.contains(name)) {
                    picked = name;
                    break;
                }
            }
            if (picked != null) {
                used.add(picked);
                coverAssignments.put(p.id(), picked);
                instanceCoverIndex.put(p.id(), coverPoolIndex(picked));
            } else {
                coverAssignments.put(p.id(), "plain");
                instanceCoverIndex.put(p.id(), -1);
            }
            changed = true;
        }
        if (changed) {
            saveCoverAssignments();
        }
    }

    /** Есть ли у сборки собственная обложка (маркер или файл картинки). */
    private boolean hasOwnCover(ModdedProfile profile) {
        try {
            if (!"auto".equals(readCoverMode(profile))) {
                return true;
            }
        } catch (RuntimeException ignored) {
            // недоступный каталог — считаем, что своей обложки нет
        }
        return customInstanceIcon(profile) != null;
    }

    private static int coverPoolIndex(String name) {
        for (int i = 0; i < COVER_POOL.length; i++) {
            if (COVER_POOL[i].equals(name)) {
                return i;
            }
        }
        return -1;
    }

    private Path coverAssignmentsPath() {
        return GameDirectory.defaultDirectory().root()
                .resolve("launcher")
                .resolve("cover-assignments.properties");
    }

    /** Читает сохранённые привязки обложек (id сборки → картинка). */
    private void loadCoverAssignments() {
        if (coverAssignmentsLoaded) {
            return;
        }
        coverAssignmentsLoaded = true;
        Path file = coverAssignmentsPath();
        if (!Files.isRegularFile(file)) {
            return;
        }
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            properties.load(in);
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.FINE, "Could not read cover assignments", e);
            return;
        }
        for (String id : properties.stringPropertyNames()) {
            String value = properties.getProperty(id);
            if (value != null && !value.isBlank()) {
                coverAssignments.put(id, value.trim());
            }
        }
    }

    /** Сохраняет привязки, чтобы обложки не менялись после перезапуска. */
    private void saveCoverAssignments() {
        Path file = coverAssignmentsPath();
        Properties properties = new Properties();
        for (Map.Entry<String, String> entry : coverAssignments.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                properties.setProperty(entry.getKey(), entry.getValue());
            }
        }
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream out = Files.newOutputStream(file)) {
                properties.store(out,
                        "DKanter Launcher: stable build cover assignments");
            }
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.WARNING, "Could not save cover assignments", e);
        }
    }

    private void layoutInstanceCardsLater() {
        layoutInstanceCards();
        Platform.runLater(this::layoutInstanceCards);
    }

    /**
     * Раскладывает карточки ровной сеткой 6/4/3/2 колонки: одинаковая
     * ширина, одинаковые промежутки и 16:9 у изображения.
     */
    private void layoutInstanceCards() {
        if (instanceCards == null || instancesScroll == null) return;
        double viewport = instancesScroll.getViewportBounds().getWidth();
        if (viewport <= 1) viewport = instanceCards.getWidth();
        if (viewport <= 1) return;

        // FlowPane имеет внутренние отступы: если считать ширину карточек
        // от полного viewport, сумма строки выходит на несколько пикселей
        // больше доступной области — последняя карточка переносится на
        // новую строку, и справа остаётся пустое место шириной в карточку.
        // Поэтому раскладываем строго по фактической области контента.
        Insets pad = instanceCards.getInsets();
        double contentWidth = viewport - pad.getLeft() - pad.getRight();
        if (contentWidth <= 1) contentWidth = viewport;

        double gap = instanceCards.getHgap();
        int columns = instanceColumnsFor(contentWidth);
        double cardWidth = Math.floor(
                (contentWidth - gap * (columns - 1)) / columns);
        cardWidth = Math.max(cardWidth, MIN_CARD_WIDTH);
        double bannerHeight = Math.round(cardWidth * 9.0 / 16.0);
        double cardHeight = bannerHeight + 138;

        // Подсказываем FlowPane переносить строки ровно по ширине области.
        instanceCards.setPrefWrapLength(viewport);

        for (javafx.scene.Node node : instanceCards.getChildren()) {
            if (node.getStyleClass().contains("instances-state")) {
                if (node instanceof Region region) {
                    region.setMinWidth(viewport);
                    region.setPrefWidth(viewport);
                    region.setMaxWidth(viewport);
                }
                continue;
            }
            if (node instanceof VBox card
                    && node.getStyleClass().contains("instance-card")) {
                card.setMinWidth(cardWidth);
                card.setPrefWidth(cardWidth);
                card.setMaxWidth(cardWidth);
                card.setMinHeight(cardHeight);
                card.setPrefHeight(cardHeight);
                card.setMaxHeight(cardHeight);
                for (javafx.scene.Node child : card.getChildren()) {
                    if (child.getStyleClass().contains("instance-banner")
                            && child instanceof Region banner) {
                        banner.setMinHeight(bannerHeight);
                        banner.setPrefHeight(bannerHeight);
                        banner.setMaxHeight(bannerHeight);
                    }
                }
            }
        }
        for (javafx.scene.Node node : instanceCards.getChildren()) {
            if (node instanceof VBox add
                    && node.getStyleClass().contains("add-instance-card")) {
                add.setMinWidth(cardWidth);
                add.setPrefWidth(cardWidth);
                add.setMaxWidth(cardWidth);
                add.setMinHeight(cardHeight);
                add.setPrefHeight(cardHeight);
                add.setMaxHeight(cardHeight);
            }
        }
    }

    private VBox buildInstanceCard(ModdedProfile profile, int coverIndex) {
        boolean selected = profile.id().equals(selectedInstanceId);
        boolean launching = profile.id().equals(launchingProfileId);
        boolean failed = profile.id().equals(lastFailedProfileId);
        boolean neverPlayed = profile.lastPlayedTime().isEmpty();

        VBox card = new VBox(0);
        card.setPrefWidth(240);
        card.setUserData(profile.id());
        card.getStyleClass().addAll("instance-card",
                accentClass(profile.loaderType()));
        if (selected) {
            card.getStyleClass().add("instance-card-selected");
        }
        if (launching) {
            card.getStyleClass().add("instance-card-launching");
        }
        if (failed && !launching) {
            card.getStyleClass().add("instance-card-error");
        }
        if (neverPlayed) {
            card.getStyleClass().add("instance-card-never");
        }
        if (bulkMode && bulkSelected.contains(profile.id())) {
            card.getStyleClass().add("instance-card-bulk-selected");
        }
        hoverLift(card, -2);

        // Обложка на всю верхнюю область карточки (16:9).
        javafx.scene.Node banner = buildInstanceBanner(profile, coverIndex);
        card.getChildren().add(banner);
        if (bulkMode) {
            Object check = banner.getProperties().get("bulkCheck");
            if (check instanceof CheckBox box) {
                card.getProperties().put("bulkCheck", box);
            }
        }

        // Название: одна строка, троеточие при переполнении,
        // полный текст — в Tooltip при наведении
        Label name = new Label(profile.name());
        name.getStyleClass().add("instance-card-name");
        name.setWrapText(false);
        name.setTextOverrun(OverrunStyle.ELLIPSIS);
        name.setMaxWidth(Double.MAX_VALUE);
        name.setMinHeight(20);
        name.setPrefHeight(20);
        name.setMaxHeight(20);
        name.setTooltip(new Tooltip(profile.name()));

        // Второстепенная строка: «Fabric 1.21.11 • 42 мода»
        Label meta = new Label(cardSubLine(profile));
        meta.getStyleClass().add("instance-card-meta");
        meta.setTextOverrun(OverrunStyle.ELLIPSIS);
        meta.setMaxWidth(Double.MAX_VALUE);
        meta.setMinHeight(17);
        meta.setPrefHeight(17);
        meta.setMaxHeight(17);

        // Дата последнего запуска — приглушённый, но читаемый текст
        Label played = new Label(cardPlayedLine(profile));
        played.getStyleClass().add("instance-card-played");
        played.setTextOverrun(OverrunStyle.ELLIPSIS);
        played.setMaxWidth(Double.MAX_VALUE);
        played.setMinHeight(15);
        played.setPrefHeight(15);
        played.setMaxHeight(15);

        boolean retry = failed && !launching;
        Button play = new Button();
        play.getStyleClass().add("card-play");
        boolean showProgress = launching && launchingProgress >= 0
                && (launchingUiState == LaunchUiState.REPAIRING
                || launchingUiState == LaunchUiState.INSTALLING_JAVA
                || launchingUiState == LaunchUiState.VERIFYING);
        String playText;
        if (launching) {
            playText = launchButtonText();
            if (launchingUiState == LaunchUiState.REPAIRING) {
                play.getStyleClass().add("card-play-repair");
            } else {
                play.getStyleClass().add("card-play-launching");
            }
            launchingCardButton = play;
        } else if (retry) {
            playText = Lang.tr("card.retry").toUpperCase();
            play.getStyleClass().add("card-play-retry");
        } else {
            playText = Lang.tr("button.play").toUpperCase();
            play.setGraphic(Icons.of("play", 11,
                    Color.web(versionPlayInFlight || bulkMode
                            ? "#6F787F" : "#06140B")));
            play.setGraphicTextGap(7);
        }
        play.setText(playText);
        play.setMaxWidth(Double.MAX_VALUE);
        play.setMinHeight(33);
        play.setPrefHeight(33);
        play.setMaxHeight(33);
        play.setFocusTraversable(false);
        play.setDisable(versionPlayInFlight || launching || bulkMode);
        play.setOnAction(e -> {
            if (bulkMode) {
                toggleBulkSelection(profile.id());
                return;
            }
            selectInstance(profile.id());
            startInstanceLaunch(profile);
        });
        hoverLift(play, -1);

        ProgressBar cardBar = new ProgressBar(showProgress
                ? Math.min(1, launchingProgress) : -1);
        cardBar.getStyleClass().add("card-play-progress");
        cardBar.setMaxWidth(Double.MAX_VALUE);
        cardBar.setVisible(showProgress);
        cardBar.setManaged(showProgress);
        if (launching) {
            launchingCardBar = cardBar;
        }
        StackPane playWrap = new StackPane(play, cardBar);
        StackPane.setAlignment(cardBar, Pos.BOTTOM_CENTER);
        playWrap.setMaxWidth(Double.MAX_VALUE);

        if (launching && !showProgress
                && (launchingUiState == LaunchUiState.STARTING
                || launchingUiState == LaunchUiState.VERIFYING
                || launchingUiState == LaunchUiState.NONE)) {
            startLaunchDots(play);
        }

        VBox body = new VBox(6, name, meta, played, playWrap);
        body.getStyleClass().add("instance-card-body");
        VBox.setMargin(playWrap, new Insets(2, 0, 0, 0));
        card.getChildren().add(body);

        card.setOnMouseClicked(e -> {
            if (bulkMode) {
                toggleBulkSelection(profile.id());
                return;
            }
            if (e.getClickCount() == 2) {
                selectInstance(profile.id());
                if (!versionPlayInFlight) {
                    startInstanceLaunch(profile);
                }
            } else {
                selectInstance(profile.id());
            }
        });
        // Контекстное меню правым кликом: Node не имеет setContextMenu
        // (свойство объявлено на Control), поэтому показываем вручную
        ContextMenu contextMenu = buildInstanceContextMenu(profile);
        card.setOnContextMenuRequested(e -> {
            contextMenu.show(card, e.getScreenX(), e.getScreenY());
            e.consume();
        });
        return card;
    }

    /**
     * Контекстное меню карточки сборки (правый клик): настройки,
     * папка игры, смена иконки и удаление.
     */
    private ContextMenu buildInstanceContextMenu(ModdedProfile profile) {
        MenuItem edit = new MenuItem("\u2699  " + Lang.tr("context.edit"));
        edit.setOnAction(e -> onEditProfile(profile));

        MenuItem folder = new MenuItem("\u2750  " + Lang.tr("button.folder"));
        folder.setOnAction(e -> onOpenProfileFolder(profile));

        MenuItem cover = new MenuItem("\uD83D\uDDBC  "
                + Lang.tr("instance.cover.change"));
        cover.setOnAction(e -> chooseCover(profile));

        MenuItem icon = new MenuItem("\uD83D\uDDBC  "
                + Lang.tr("instance.icon.change"));
        icon.setOnAction(e -> changeInstanceIcon(profile));

        MenuItem delete = new MenuItem("\u2716  " + Lang.tr("context.delete"));
        delete.getStyleClass().add("menu-item-danger");
        delete.setOnAction(e -> onDeleteProfile(profile));

        ContextMenu menu = new ContextMenu(edit, folder, cover, icon,
                new SeparatorMenuItem(), delete);
        return menu;
    }

    /**
     * Обложка карточки (16:9): кастомная картинка инстанса на весь баннер,
     * иначе тёмный градиент с логотипом загрузчика по центру. В правом
     * верхнем углу — два иконочных действия, видимые при наведении:
     * открыть папку игры и меню настроек профиля.
     */
    private javafx.scene.Node buildInstanceBanner(ModdedProfile profile,
                                                  int coverIndex) {
        StackPane banner = new StackPane();
        banner.setPrefHeight(140);
        banner.getStyleClass().add("instance-banner");

        // Обложка: выбранный пользователем вариант, иначе своя картинка
        // сборки или уникальная из пула по индексу.
        String coverMode = readCoverMode(profile);
        Path custom = null;
        Image image = null;
        if ("plain".equals(coverMode)) {
            banner.getChildren().add(plainCover(profile));
        } else if (coverMode.startsWith("photo:")) {
            image = coverByName(coverMode.substring("photo:".length()));
        } else if ("theme".equals(coverMode)) {
            image = coverAt(themeCoverIndex(profile));
        } else if ("custom".equals(coverMode)) {
            custom = customInstanceIcon(profile);
            image = custom != null
                    ? loadImage(custom.toUri().toString()) : null;
        } else {
            custom = customInstanceIcon(profile);
            if (custom != null) {
                image = loadImage(custom.toUri().toString());
            } else if (coverIndex >= 0) {
                image = coverAt(coverIndex);
            }
        }
        if (image != null && !image.isError()) {
            // Фон с сохранением пропорций и кадрированием «cover»:
            // без растягивания, полос и низкокачественных миниатюр.
            Region cover = new Region();
            cover.setMinSize(0, 0);
            cover.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
            cover.prefWidthProperty().bind(banner.widthProperty());
            cover.prefHeightProperty().bind(banner.heightProperty());
            UiImages.cover(cover, image);
            banner.getChildren().add(cover);
        } else if ("auto".equals(coverMode)) {
            // Свободных уникальных обложек не осталось — тематическая
            // заглушка вместо повторного использования чужой картинки.
            banner.getChildren().add(plainCover(profile));
        } else if (!"plain".equals(coverMode)) {
            StackPane fallback = new StackPane(
                    Icons.of("cube", 34, Color.web("#4A545E")));
            fallback.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
            banner.getChildren().add(fallback);
        }

        // Компактная полупрозрачная метка загрузчика
        Label loaderTag = new Label(profile.isVanilla()
                ? "Vanilla" : profile.loaderType().displayName());
        loaderTag.getStyleClass().add("instance-loader-tag");
        StackPane.setAlignment(loaderTag, Pos.TOP_LEFT);
        StackPane.setMargin(loaderTag, new Insets(8));
        banner.getChildren().add(loaderTag);

        // Быстрые действия в углу обложки: папка игры + настройки
        if (bulkMode) {
            CheckBox check = new CheckBox();
            check.getStyleClass().add("bulk-check");
            check.setSelected(bulkSelected.contains(profile.id()));
            check.setMouseTransparent(true);
            check.setFocusTraversable(false);
            StackPane.setAlignment(check, Pos.TOP_RIGHT);
            StackPane.setMargin(check, new Insets(8));
            banner.getChildren().add(check);
            banner.getProperties().put("bulkCheck", check);
        } else {
            HBox quick = new HBox(4);
            quick.getStyleClass().add("banner-actions");

            Button folder = new Button();
            folder.setGraphic(Icons.of("folder", 14,
                    Color.web("#E7EBEE")));
            folder.getStyleClass().add("banner-action");
            folder.setTooltip(new Tooltip(Lang.tr("button.folder")));
            folder.setOnAction(e -> onOpenProfileFolder(profile));
            folder.setOnMouseClicked(
                    javafx.scene.input.MouseEvent::consume);

            Button settings = new Button();
            settings.setGraphic(Icons.of("settings", 14,
                    Color.web("#E7EBEE")));
            settings.getStyleClass().add("banner-action");
            settings.setTooltip(new Tooltip(Lang.tr("instance.menu.tip")));
            settings.setOnAction(e -> onEditProfile(profile));
            settings.setOnMouseClicked(
                    javafx.scene.input.MouseEvent::consume);

            quick.getChildren().addAll(folder, settings);
            StackPane.setAlignment(quick, Pos.TOP_RIGHT);
            StackPane.setMargin(quick, new Insets(8));
            banner.getChildren().add(quick);
        }

        // Верхнее скругление совпадает с карточкой; снизу изображение
        // переходит в тело карточки без декоративной рамки.
        clipTopRounded(banner, 14);
        return banner;
    }

    /** Путь к пользовательской иконке инстанса, если она есть. */
    private Path customInstanceIcon(ModdedProfile profile) {
        try {
            Path dir = buildRepository.resolveGameDir(profile);
            // Приоритет: своя иконка игрока → картинка из сборки → загрузчик
            for (String name : List.of(
                    "launcher-icon.png", "launcher-icon.jpg",
                    "launcher-icon.jpeg",
                    "icon.png", "icon.jpg", "icon.jpeg",
                    "pack.png", "resources/icon.png")) {
                Path candidate = dir.resolve(name);
                if (Files.isRegularFile(candidate)) {
                    return candidate;
                }
            }
        } catch (Exception ignored) {
            // недоступный каталог — считаем иконки нет
        }
        return null;
    }

    /** Тематическая обложка-заглушка: уникальный оттенок для каждой сборки. */
    private static StackPane plainCover(ModdedProfile profile) {
        int hue = Math.floorMod(profile.id().hashCode(), 360);
        Color top = Color.hsb(hue, 0.42, 0.24);
        Color bottom = Color.hsb((hue + 46) % 360, 0.34, 0.11);

        Label version = new Label(profile.minecraftVersion());
        version.getStyleClass().add("instance-cover-version");
        Label caption = new Label(profile.isVanilla()
                ? "Vanilla" : profile.loaderType().displayName());
        caption.getStyleClass().add("instance-cover-caption");
        VBox text = new VBox(4, version, caption);
        text.setAlignment(Pos.CENTER);

        javafx.scene.Node glyph = Icons.of("cube", 82,
                Color.hsb(hue, 0.55, 0.75, 0.16));
        StackPane.setAlignment(glyph, Pos.CENTER_RIGHT);
        StackPane.setMargin(glyph, new Insets(0, 14, 0, 0));

        StackPane plain = new StackPane(glyph, text);
        plain.getStyleClass().add("instance-cover-plain");
        plain.setStyle("-fx-background-color: linear-gradient(to bottom right, "
                + toHexColor(top) + " 0%, " + toHexColor(bottom)
                + " 64%, #0B0E11 100%);");
        return plain;
    }

    /** Тематическая картинка, привязанная к версии Minecraft. */
    private static int themeCoverIndex(ModdedProfile profile) {
        String key = profile.minecraftVersion() == null
                ? "" : profile.minecraftVersion();
        return Math.floorMod(key.hashCode(), COVER_POOL.length);
    }

    /** Картинка пула по имени; {@code null}, если имени нет в пуле. */
    private Image coverByName(String name) {
        for (int i = 0; i < COVER_POOL.length; i++) {
            if (COVER_POOL[i].equals(name)) {
                return coverAt(i);
            }
        }
        return null;
    }

    /** Читает выбранный режим обложки; по умолчанию {@code auto}. */
    private String readCoverMode(ModdedProfile profile) {
        try {
            Path marker = buildRepository.resolveGameDir(profile)
                    .resolve(COVER_MARKER);
            if (Files.isRegularFile(marker)) {
                String value = Files.readString(marker).trim();
                if (!value.isEmpty()) {
                    return value;
                }
            }
        } catch (Exception ignored) {
            // недоступный каталог — обложка по умолчанию
        }
        return "auto";
    }

    /** Сохраняет выбранный режим обложки в каталог сборки. */
    private void writeCoverMode(ModdedProfile profile, String mode)
            throws IOException {
        Path marker = buildRepository.resolveGameDir(profile)
                .resolve(COVER_MARKER);
        Files.createDirectories(marker.getParent());
        Files.writeString(marker, mode);
    }

    /** Диалог выбора обложки: пейзажи, простой текст или тема версии. */
    private void chooseCover(ModdedProfile profile) {
        Stage owner = (Stage) root.getScene().getWindow();
        String picked = CoverPickerDialog.show(owner, profile,
                readCoverMode(profile));
        if (picked == null) {
            return;
        }
        if ("custom".equals(picked)) {
            changeInstanceIcon(profile);
            return;
        }
        try {
            writeCoverMode(profile, picked);
            statusLabel.setText(Lang.tr("instance.cover.saved", profile.name()));
            refreshInstanceCards();
        } catch (IOException e) {
            statusLabel.setText(
                    Lang.tr("instance.cover.failed", e.getMessage()));
        }
    }

    /**
     * Меню карточки → «Своё изображение»: копирует выбранный файл
     * в папку инстанса как launcher-icon.png и помечает обложку custom.
     */
    private void changeInstanceIcon(ModdedProfile profile) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(Lang.tr("instance.icon.chooser"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                Lang.tr("instance.icon.filter"),
                "*.png", "*.jpg", "*.jpeg"));
        Stage owner = (Stage) root.getScene().getWindow();
        java.io.File file = chooser.showOpenDialog(owner);
        if (file == null) {
            return;
        }
        try {
            Path target = buildRepository.resolveGameDir(profile)
                    .resolve("launcher-icon.png");
            Files.createDirectories(target.getParent());
            Files.copy(file.toPath(), target,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            writeCoverMode(profile, "custom");
            statusLabel.setText(Lang.tr("instance.icon.done", profile.name()));
            refreshInstanceCards();
        } catch (IOException e) {
            statusLabel.setText(
                    Lang.tr("instance.icon.failed", e.getMessage()));
        }
    }

    /**
     * Официальная иконка загрузчика (PNG из ресурсов, источник —
     * Prism Launcher) для баннера карточки; null, если ресурса нет.
     */
    private static ImageView loaderImage(ModLoaderType type) {
        String name = switch (type) {
            case VANILLA -> "vanilla";
            case FABRIC -> "fabric";
            case FORGE -> "forge";
            case NEOFORGE -> "neoforge";
            case QUILT -> "quilt";
            case MODRINTH -> "modrinth";
        };
        var url = MainView.class.getResource(
                "/icons/loader/" + name + ".png");
        if (url == null) {
            return null;
        }
        ImageView view = new ImageView(new Image(url.toExternalForm()));
        view.setFitWidth(64);
        view.setFitHeight(64);
        view.setPreserveRatio(true);
        return view;
    }

    /**
     * Анимация статуса запуска на кнопке «Играть»: текст статуса
     * + бегущие точки (…). Останавливается, когда карточка уходит
     * из сцены (перестройка сетки или закрытие вида).
     */
    private void startLaunchDots(Button play) {
        String base = launchingStatusText;
        final String stem = base.replaceAll("\\.+$", "");
        final int[] tick = {0};
        Timeline dots = new Timeline(new KeyFrame(
                javafx.util.Duration.millis(400), e -> {
            tick[0] = (tick[0] + 1) % 4;
            play.setText(stem + ".".repeat(tick[0] == 0 ? 0 : tick[0]));
        }));
        dots.setCycleCount(javafx.animation.Animation.INDEFINITE);
        dots.playFromStart();
        play.getProperties().put("launchDots", dots);
        play.sceneProperty().addListener((obs, oldScene, scene) -> {
            if (scene == null) {
                dots.stop();
            }
        });
    }

    private VBox buildAddInstanceCard() {
        Label plus = new Label();
        plus.setGraphic(Icons.of("plus", 26, Color.web("#7B848D")));
        plus.getStyleClass().add("add-instance-plus");
        Label text = new Label(Lang.tr("instances.add"));
        text.getStyleClass().add("add-instance-text");
        VBox card = new VBox(8, plus, text);
        card.setAlignment(Pos.CENTER);
        card.setPrefWidth(240);
        card.getStyleClass().add("add-instance-card");
        card.setCursor(javafx.scene.Cursor.HAND);
        hoverLift(card, -2);
        card.setOnMouseClicked(e -> onNewInstance());
        return card;
    }

    /** Акцентный стиль по семейству загрузчиков, как в эталонном макете. */
    private static String accentClass(ModLoaderType type) {
        return switch (type) {
            case VANILLA -> "accent-vanilla";
            case FABRIC -> "accent-fabric";
            case FORGE -> "accent-forge";
            case NEOFORGE -> "accent-neoforge";
            case QUILT -> "accent-quilt";
            case MODRINTH -> "accent-modrinth";
        };
    }

    /**
     * Буквы иконок: первая буква, две там, где коллизия
     * (у Fabric/Forge общая «F»).
     */
    private static String iconText(ModLoaderType type) {
        return switch (type) {
            case VANILLA -> "V";
            case FABRIC -> "Fb";
            case FORGE -> "Fo";
            case NEOFORGE -> "N";
            case QUILT -> "Q";
            case MODRINTH -> "Md";
        };
    }

    private String cardSubLine(ModdedProfile profile) {
        String loader = profile.isVanilla()
                ? "Vanilla" : profile.loaderType().displayName();
        String base = loader + " " + profile.minecraftVersion();
        if (profile.isVanilla()) {
            return base;
        }
        int mods = modsCount(profile);
        if (mods < 0) {
            return base;
        }
        return base + " \u2022 " + modsText(mods);
    }

    private String cardPlayedLine(ModdedProfile profile) {
        if (profile.lastPlayedTime().isPresent()) {
            return Lang.tr("card.played",
                    relativeTime(profile.lastPlayedTime().get()));
        }
        return profile.createdTime()
                .map(t -> Lang.tr("card.created", relativeTime(t)))
                .orElseGet(() -> Lang.tr("card.never"));
    }

    /** Считает jar-моды через {@link ModScanner}. */
    private int modsCount(ModdedProfile profile) {
        return ModScanner.countMods(
                buildRepository.resolveGameDir(profile), profile.isVanilla());
    }

    private static String relativeTime(OffsetDateTime time) {
        Duration age = Duration.between(time, OffsetDateTime.now());
        if (age.isNegative()) {
            age = Duration.ZERO;
        }
        long minutes = age.toMinutes();
        if (minutes < 1) return Lang.tr("time.now");
        if (minutes < 60) {
            return Lang.tr("time.minutes", minutes);
        }
        long hours = age.toHours();
        if (hours < 24) {
            return Lang.tr("time.hours", hours);
        }
        long days = age.toDays();
        if (days == 1) return Lang.tr("time.yesterday");
        if (days < 7) return Lang.tr("time.days", days);
        long weeks = days / 7;
        if (weeks < 5) {
            return Lang.tr("time.weeks", weeks);
        }
        return formatDate(time);
    }

    private static String formatDate(OffsetDateTime time) {
        return DATE_FORMATTER.format(time);
    }

    // ------------------------------------------------------------------
    //  Вид профилей: управление аккаунтами
    // ------------------------------------------------------------------

    private VBox buildProfilesView() {
        Button addAccount = new Button(Lang.tr("account.add"));
        addAccount.getStyleClass().add("quick-select-button");
        addAccount.setTooltip(new Tooltip(Lang.tr("account.add.tip")));
        addAccount.setOnAction(e -> onAddAccount());
        Label manageHint = new Label(Lang.tr("profiles.hint.top"));
        manageHint.getStyleClass().add("quick-select-label");
        HBox buttons = new HBox(8, addAccount, manageHint);
        buttons.setAlignment(Pos.CENTER_LEFT);

        profilesBox = new VBox(10);
        VBox.setVgrow(profilesBox, Priority.ALWAYS);

        Label hint = new Label(Lang.tr("profiles.hint"));
        hint.getStyleClass().add("quick-select-label");
        hint.setWrapText(true);

        VBox view = new VBox(12, buttons, profilesBox, hint);
        view.setPadding(new Insets(16));
        VBox.setVgrow(view, Priority.ALWAYS);
        return view;
    }

    private void refreshProfilesView() {
        if (profilesBox == null) return;
        profilesBox.getChildren().clear();
        List<GameProfile> accounts;
        try {
            accounts = profileService.loadProfiles();
        } catch (IOException e) {
            statusLabel.setText(Lang.tr("profiles.load.failed",
                    e.getMessage()));
            return;
        }

        String serverText = serverSession == null
                ? Lang.tr("profiles.server.offline")
                : Lang.tr("profiles.server.on", serverSession.accountName()
                        + (serverSession.isAdmin()
                                ? " (" + Lang.tr("server.role.admin") + ")"
                                : " (" + Lang.tr("server.role.user") + ")"));
        Label serverLabel = new Label(serverText);
        serverLabel.getStyleClass().add("account-row-sub");
        HBox serverRow = new HBox(10, serverLabel);
        serverRow.setAlignment(Pos.CENTER_LEFT);
        serverRow.getStyleClass().add("account-row");
        profilesBox.getChildren().add(serverRow);

        for (GameProfile account : accounts) {
            boolean active = selectedProfile != null
                    && selectedProfile.equals(account);
            String initial = account.name().isEmpty() ? "?"
                    : account.name().substring(0, 1).toUpperCase();
            Label tile = new Label(initial);
            tile.getStyleClass().addAll("account-tile", account.isElyBy()
                    ? "account-tile-ely" : "account-tile-offline");
            Label name = new Label(account.name()
                    + (active ? Lang.tr("profiles.active") : ""));
            name.getStyleClass().add("account-row-name");
            String sub = account.isElyBy() ? "Ely.by"
                    : Lang.tr("account.offline");
            if (account.uuid().isPresent()) {
                String uuid = account.uuid().get();
                sub += "  ·  " + uuid.substring(0, Math.min(8, uuid.length()));
            }
            Label subLabel = new Label(sub);
            subLabel.getStyleClass().add("account-row-sub");
            VBox texts = new VBox(2, name, subLabel);
            HBox.setHgrow(texts, Priority.ALWAYS);
            Button use = new Button(
                    active ? Lang.tr("profiles.is.active")
                            : Lang.tr("account.menu.use"));
            use.getStyleClass().add("card-ghost-button");
            use.setDisable(active);
            use.setOnAction(e -> onUseAccount(account));
            Button delete = new Button(Lang.tr("button.delete"));
            delete.getStyleClass().add("card-danger-button");
            delete.setOnAction(e -> onDeleteAccount(account));
            HBox row = new HBox(10, tile, texts, use, delete);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("account-row");
            if (active) {
                row.getStyleClass().add("account-row-active");
            }
            // Строка с правым кликом — контекстное меню, как в большинстве лаунчеров
            ContextMenu rowMenu = new ContextMenu();
            MenuItem rowUse = new MenuItem(Lang.tr("profiles.menu.use"));
            rowUse.setDisable(active);
            rowUse.setOnAction(e -> onUseAccount(account));
            MenuItem rowDelete = new MenuItem(
                    Lang.tr("account.menu.delete"));
            rowDelete.getStyleClass().add("menu-item-danger");
            rowDelete.setOnAction(e -> onDeleteAccount(account));
            rowMenu.getItems().addAll(rowUse, rowDelete);
            row.setOnContextMenuRequested(e -> {
                rowMenu.show(row, e.getScreenX(), e.getScreenY());
                e.consume();
            });
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !active) onUseAccount(account);
            });
            profilesBox.getChildren().add(row);
        }
    }

    private void onUseAccount(GameProfile account) {
        selectedProfile = account;
        saveLastSelectedAccount(account.name());
        updateAvatar(account);
        refreshAccounts();
        refreshProfilesView();
        statusLabel.setText(Lang.tr("profiles.status.active", account.name()));
    }

    private void onDeleteAccount(GameProfile account) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(Lang.tr("profiles.delete.title"));
        alert.setHeaderText(
                Lang.tr("profiles.delete.header", account.name()));
        alert.setContentText(Lang.tr("profiles.delete.text"));
        alert.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                try {
                    accountManager.delete(account.name());
                    if (selectedProfile != null
                            && selectedProfile.equals(account)) {
                        selectedProfile = null;
                    }
                    refreshAccounts();
                    refreshProfilesView();
                    statusLabel.setText(Lang.tr("profiles.delete.done",
                            account.name()));
                } catch (IOException e) {
                    statusLabel.setText(Lang.tr("profiles.delete.failed",
                            e.getMessage()));
                }
            }
        });
    }

    // ------------------------------------------------------------------
    //  Вид настроек: папки, переопределение Java, сессия сервера
    // ------------------------------------------------------------------

    private ScrollPane buildSettingsView() {
        Label languageTitle = new Label(Lang.tr("settings.language"));
        languageTitle.getStyleClass().add("section-title");
        languageCombo = new ComboBox<>();
        languageCombo.getItems().setAll(Lang.Language.values());
        languageCombo.getSelectionModel().select(Lang.getLanguage());
        languageCombo.setMaxWidth(Double.MAX_VALUE);
        languageCombo.setOnAction(e -> onApplyLanguage());
        Label languageHint = new Label(Lang.tr("settings.language.hint"));
        languageHint.getStyleClass().add("quick-select-label");
        languageHint.setWrapText(true);
        VBox languageBox = new VBox(6, languageTitle, languageCombo,
                languageHint);
        languageBox.getStyleClass().add("settings-group");

        Label themeTitle = new Label(Lang.tr("settings.theme"));
        themeTitle.getStyleClass().add("section-title");

        Label bgCaption = new Label(Lang.tr("settings.theme.bg"));
        bgCaption.getStyleClass().add("quick-select-label");
        themeBgPicker = new ColorPicker(javafx.scene.paint.Color
                .web(pickValue(ThemeManager.customBg(),
                        ThemeManager.DEFAULT_BG)));
        Label accentCaption = new Label(Lang.tr("settings.theme.accent"));
        accentCaption.getStyleClass().add("quick-select-label");
        themeAccentPicker = new ColorPicker(javafx.scene.paint.Color
                .web(pickValue(ThemeManager.customAccent(),
                        ThemeManager.DEFAULT_ACCENT)));

        VBox bgPickBox = new VBox(4, bgCaption, themeBgPicker);
        bgPickBox.setPrefWidth(220);
        VBox accentPickBox = new VBox(4, accentCaption, themeAccentPicker);
        accentPickBox.setPrefWidth(220);
        HBox pickersRow = new HBox(16, bgPickBox, accentPickBox);
        pickersRow.getStyleClass().add("theme-pickers");

        themePreview = new HBox(6);
        themePreview.getStyleClass().add("theme-preview");
        refreshThemePreview();

        Button applyTheme = new Button(Lang.tr("settings.theme.apply"));
        applyTheme.getStyleClass().add("quick-select-button");
        applyTheme.setOnAction(e -> onApplyCustomTheme());
        Button resetTheme = new Button(Lang.tr("settings.theme.standard"));
        resetTheme.getStyleClass().add("quick-select-button");
        resetTheme.setOnAction(e -> onResetTheme());
        HBox themeButtons = new HBox(8, applyTheme, resetTheme);

        Label themeHint = new Label(Lang.tr("settings.theme.hint"));
        themeHint.getStyleClass().add("quick-select-label");
        themeHint.setWrapText(true);
        VBox themeBox = new VBox(8, themeTitle, pickersRow, themePreview,
                themeButtons, themeHint);
        themeBox.getStyleClass().add("settings-group");

        Label dirTitle = new Label(Lang.tr("settings.dir"));
        dirTitle.getStyleClass().add("section-title");
        Label dirPath = new Label(
                GameDirectory.defaultDirectory().root().toString());
        dirPath.getStyleClass().add("settings-value");
        dirPath.setWrapText(true);
        Button openDir = new Button(Lang.tr("button.openfolder"));
        openDir.getStyleClass().add("quick-select-button");
        openDir.setOnAction(e -> {
            try {
                java.awt.Desktop.getDesktop().open(
                        GameDirectory.defaultDirectory().root().toFile());
            } catch (Exception ex) {
                statusLabel.setText(Lang.tr("settings.open.failed",
                        ex.getMessage()));
            }
        });
        VBox dirBox = new VBox(6, dirTitle, dirPath, openDir);
        dirBox.getStyleClass().add("settings-group");

        Label javaTitle = new Label(Lang.tr("settings.java"));
        javaTitle.getStyleClass().add("section-title");
        javaPathField = new TextField();
        javaPathField.setPromptText(Lang.tr("settings.java.auto"));
        javaPathField.getStyleClass().add("search-field");
        javaPathField.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(javaPathField, Priority.ALWAYS);
        Button browse = new Button(Lang.tr("button.browse"));
        browse.getStyleClass().add("quick-select-button");
        browse.setOnAction(e -> onBrowseJava());
        Button apply = new Button(Lang.tr("button.apply"));
        apply.getStyleClass().add("quick-select-button");
        apply.setOnAction(e -> onApplyJava());
        Button clear = new Button(Lang.tr("button.clear"));
        clear.getStyleClass().add("quick-select-button");
        clear.setOnAction(e -> {
            javaPathField.clear();
            onApplyJava();
        });
        HBox javaRow = new HBox(8, javaPathField, browse, apply, clear);
        javaRow.setAlignment(Pos.CENTER_LEFT);
        Label javaHint = new Label(Lang.tr("settings.java.hint"));
        javaHint.getStyleClass().add("quick-select-label");
        javaHint.setWrapText(true);
        VBox javaBox = new VBox(6, javaTitle, javaRow, javaHint);
        javaBox.getStyleClass().add("settings-group");

        Label serverTitle = new Label(Lang.tr("server.title"));
        serverTitle.getStyleClass().add("section-title");
        serverSessionLabel = new Label();
        serverSessionLabel.getStyleClass().add("settings-value");
        serverSessionLabel.setWrapText(true);
        Button serverButton = new Button(Lang.tr("settings.server.sign"));
        serverButton.getStyleClass().add("quick-select-button");
        serverButton.setOnAction(e -> {
            onServerLogin();
            refreshSettingsView();
        });
        VBox serverBox = new VBox(6, serverTitle, serverSessionLabel,
                serverButton);
        serverBox.getStyleClass().add("settings-group");

        Label updatesTitle = new Label(Lang.tr("settings.updates"));
        updatesTitle.getStyleClass().add("section-title");
        currentVersionLabel = new Label();
        currentVersionLabel.getStyleClass().add("settings-value");
        updateStatusLabel = new Label(Lang.tr("settings.updates.hint"));
        updateStatusLabel.getStyleClass().add("quick-select-label");
        updateStatusLabel.setWrapText(true);
        Button checkNow = new Button(Lang.tr("button.checknow"));
        checkNow.getStyleClass().add("quick-select-button");
        checkNow.setOnAction(e -> onCheckUpdatesNow());
        VBox updatesBox = new VBox(6, updatesTitle, currentVersionLabel,
                updateStatusLabel, checkNow);
        updatesBox.getStyleClass().add("settings-group");

        Label buildsTitle = new Label(Lang.tr("settings.builds"));
        buildsTitle.getStyleClass().add("section-title");
        buildsModeCombo = new ComboBox<>();
        buildsModeCombo.getItems().setAll(
                DistributionSources.BuildsSource.values());
        buildsModeCombo.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(DistributionSources.BuildsSource mode) {
                if (mode == null) return "";
                return switch (mode) {
                    case LOCAL -> Lang.tr("settings.builds.local");
                    case GITHUB -> Lang.tr("settings.builds.github");
                    case YANDEX -> Lang.tr("settings.builds.yandex");
                };
            }

            @Override
            public DistributionSources.BuildsSource fromString(String string) {
                return null;
            }
        });
        buildsModeCombo.setMaxWidth(Double.MAX_VALUE);
        // Источник из настроек сразу при создании: иначе до первого
        // открытия настроек выбор пуст и подписи каталога показывают
        // «локальный режим», хотя работает Яндекс.Диск.
        buildsModeCombo.getSelectionModel().select(savedBuildsSource());
        buildsStatusLabel = new Label();
        buildsStatusLabel.getStyleClass().add("settings-value");
        buildsStatusLabel.setWrapText(true);
        buildsGitField = new TextField();
        buildsGitField.setPromptText(Lang.tr("settings.git.prompt"));
        buildsGitField.getStyleClass().add("search-field");
        buildsGitField.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(buildsGitField, Priority.ALWAYS);
        yandexLinkField = new TextField();
        yandexLinkField.setPromptText(Lang.tr("settings.yandex.prompt"));
        yandexLinkField.getStyleClass().add("search-field");
        yandexLinkField.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(yandexLinkField, Priority.ALWAYS);
        buildsTokenField = new PasswordField();
        buildsTokenField.setPromptText(Lang.tr("settings.token.prompt"));
        buildsTokenField.getStyleClass().add("search-field");
        buildsTokenField.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(buildsTokenField, Priority.ALWAYS);
        Button buildsApply = new Button(Lang.tr("button.apply"));
        buildsApply.getStyleClass().add("quick-select-button");
        buildsApply.setOnAction(e -> onApplyBuildsSource());
        HBox buildsRow = new HBox(8, buildsGitField, buildsApply);
        buildsRow.setAlignment(Pos.CENTER_LEFT);
        HBox yandexRow = new HBox(8, yandexLinkField, buildsTokenField);
        yandexRow.setAlignment(Pos.CENTER_LEFT);
        buildsGitBox = new VBox(6, buildsRow);
        buildsYandexBox = new VBox(6, yandexRow);
        VBox buildsBox = new VBox(6, buildsTitle, buildsModeCombo,
                buildsStatusLabel, buildsGitBox, buildsYandexBox);
        buildsBox.getStyleClass().add("settings-group");
        buildsModeCombo.getSelectionModel().selectedItemProperty()
                .addListener((obs, old, val) -> updateBuildsRows());

        Label aboutTitle = new Label(Lang.tr("settings.about"));
        aboutTitle.getStyleClass().add("section-title");
        Label about = new Label(Lang.tr("settings.about.text", AppVersion.current()));
        about.getStyleClass().add("settings-value");
        about.setWrapText(true);
        VBox aboutBox = new VBox(6, aboutTitle, about);
        aboutBox.getStyleClass().add("settings-group");

        VBox content = new VBox(12, languageBox, themeBox, dirBox, javaBox,
                serverBox, updatesBox, buildsBox, aboutBox);
        content.setPadding(new Insets(16));

        // Настройки не помещаются на низких окнах — даём прокрутку
        ScrollPane view = new ScrollPane(content);
        view.setFitToWidth(true);
        view.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        view.getStyleClass().add("cards-scroll");
        VBox.setVgrow(view, Priority.ALWAYS);
        return view;
    }

    /**
     * Источник сборок из сохранённых настроек. Неизвестное или пустое
     * значение трактуется как значение по умолчанию — Яндекс.Диск,
     * потому что именно он настроен в {@link DistributionSources}.
     */
    private DistributionSources.BuildsSource savedBuildsSource() {
        try {
            String mode = preferences.loadPreferences().buildsSourceMode();
            if (mode != null && !mode.isBlank()) {
                try {
                    return DistributionSources.BuildsSource.valueOf(mode);
                } catch (IllegalArgumentException e) {
                    LOG.warning(() -> "Unknown builds source mode '" + mode
                            + "', falling back to YANDEX");
                }
            }
        } catch (java.io.IOException | RuntimeException e) {
            LOG.log(Level.WARNING, "Failed to load builds source mode", e);
        }
        return DistributionSources.BuildsSource.YANDEX;
    }

    private void refreshSettingsView() {
        if (serverSessionLabel == null) return;
        if (languageCombo != null
                && languageCombo.getSelectionModel().getSelectedItem()
                        != Lang.getLanguage()) {
            languageCombo.getSelectionModel().select(Lang.getLanguage());
        }
        if (themePreview != null) {
            refreshThemePreview();
        }
        serverSessionLabel.setText(serverSession == null
                ? Lang.tr("settings.server.offline")
                : Lang.tr("settings.server.on", serverSession.accountName(),
                        serverSession.isAdmin()
                                ? Lang.tr("server.role.admin")
                                : Lang.tr("server.role.user")));
        if (currentVersionLabel != null) {
            currentVersionLabel.setText(
                    Lang.tr("settings.current", AppVersion.current()));
        }
        if (buildsStatusLabel != null) {
            try {
                LauncherPreferences saved = preferences.loadPreferences();
                String mode = saved.buildsSourceMode() != null
                        ? saved.buildsSourceMode() : "YANDEX";
                DistributionSources.BuildsSource selected;
                try {
                    selected = DistributionSources.BuildsSource
                            .valueOf(mode);
                } catch (IllegalArgumentException e) {
                    selected = DistributionSources.BuildsSource.YANDEX;
                }
                buildsModeCombo.getSelectionModel().select(selected);
                String gitUrl = saved.buildsGitUrl();
                if (buildsGitField != null && gitUrl != null) {
                    buildsGitField.setText(gitUrl);
                }
                String yandexLink = saved.yandexDiskLink() != null
                        ? saved.yandexDiskLink()
                        : DistributionSources.YANDEX_BUILDS_LINK_DEFAULT;
                if (yandexLinkField != null
                        && yandexLinkField.getText().isBlank()) {
                    yandexLinkField.setText(yandexLink);
                }
                updateBuildsRows();
                updateBuildsStatus();
            } catch (IOException e) {
                buildsStatusLabel.setText(
                        Lang.tr("settings.builds.local.full"));
            }
        }
    }

    private void updateBuildsRows() {
        if (buildsModeCombo == null) return;
        DistributionSources.BuildsSource mode = buildsModeCombo
                .getSelectionModel().getSelectedItem();
        boolean git = mode == DistributionSources.BuildsSource.GITHUB;
        boolean yandex = mode == DistributionSources.BuildsSource.YANDEX;
        buildsGitBox.setVisible(git);
        buildsGitBox.setManaged(git);
        buildsYandexBox.setVisible(yandex);
        buildsYandexBox.setManaged(yandex);
    }

    private void updateBuildsStatus() {
        if (buildsStatusLabel == null || buildsModeCombo == null) return;
        DistributionSources.BuildsSource mode = buildsModeCombo
                .getSelectionModel().getSelectedItem();
        if (mode == null) {
            buildsStatusLabel.setText(Lang.tr("settings.builds.local.full"));
        } else {
            switch (mode) {
                case LOCAL -> buildsStatusLabel
                        .setText(Lang.tr("settings.builds.local.full"));
                case GITHUB -> {
                    String url = buildsGitField.getText();
                    buildsStatusLabel.setText(url == null || url.isBlank()
                            ? Lang.tr("settings.builds.git.empty")
                            : Lang.tr("settings.builds.git.on", url.trim()));
                }
                case YANDEX -> {
                    String link = yandexLinkField.getText();
                    buildsStatusLabel.setText(link == null || link.isBlank()
                            ? Lang.tr("settings.builds.yandex.empty")
                            : Lang.tr("settings.builds.yandex.on",
                                    link.trim()));
                }
            }
        }
    }

    /**
     * Перерисовывает все статические тексты на текущем языке (вызывается
     * сразу после переключения в настройках — перезапуск не нужен).
     * Диалоги читают строки при создании, поэтому подхватят язык
     * автоматически при следующем открытии.
     */
    private void applyLanguage() {
        for (Button tab : headerTabs) {
            Object data = tab.getUserData();
            if (!(data instanceof View view)) continue;
            String key = switch (view) {
                case HOME -> "nav.home";
                case INSTANCES -> "nav.builds";
                case MODS -> "nav.mods";
                case RESOURCEPACKS -> "nav.resourcepacks";
                case PROFILES -> "nav.profiles";
                case SERVER -> "nav.catalog";
                case IMPORT -> "nav.import";
                case CREATE -> "nav.create";
                case SETTINGS -> "nav.settings";
            };
            tab.setTooltip(new Tooltip(Lang.tr(key)));
            if (tab.getGraphic() instanceof HBox box) {
                for (javafx.scene.Node node : box.getChildren()) {
                    if (node instanceof Label label
                            && label.getStyleClass()
                                    .contains("sidebar-nav-text")) {
                        label.setText(Lang.tr(key));
                    }
                }
            } else {
                tab.setText(Lang.tr(key));
            }
        }
        if (instanceSearchField != null) {
            instanceSearchField.setPromptText(Lang.tr("search.instances"));
        }
        if (accountCombo != null) {
            accountCombo.setPromptText(Lang.tr("account.none"));
        }
        if (addAccountButton != null) {
            addAccountButton.setText(Lang.tr("account.add"));
            addAccountButton.setTooltip(new Tooltip(Lang.tr("account.add.tip")));
        }
        rebuildInstanceFilterChips();
        updateFooterVersion();
        refreshAccounts();
        updateSidebarAccount();
        if (sidebarProfilesButton != null) {
            sidebarProfilesButton.setText(Lang.tr("nav.profiles"));
        }
        if (viewStack != null && homeView != null) {
            VBox oldHome = homeView;
            VBox freshHome = buildHomeView();
            int index = viewStack.getChildren().indexOf(oldHome);
            if (index >= 0) {
                viewStack.getChildren().set(index, freshHome);
            }
            homeView = freshHome;
        }
        showView(currentView);
        refreshSettingsView();
    }

    private void onApplyLanguage() {
        Lang.Language selected = languageCombo.getSelectionModel()
                .getSelectedItem();
        if (selected == null) {
            return;
        }
        Lang.setLanguage(selected);
        try {
            Lang.save(preferences);
        } catch (IOException e) {
            statusLabel.setText(
                    Lang.tr("settings.save.failed", e.getMessage()));
            return;
        }
        applyLanguage();
        statusLabel.setText(
                Lang.tr("settings.language.done", selected.displayName()));
    }

    /** Красиво превращает Color в hex-строку #RRGGBB. */
    private static String toHexColor(javafx.scene.paint.Color c) {
        if (c == null) {
            return null;
        }
        return String.format("#%02X%02X%02X",
                (int) Math.round(c.getRed() * 255),
                (int) Math.round(c.getGreen() * 255),
                (int) Math.round(c.getBlue() * 255));
    }

    private static String pickValue(String value, String fallback) {
        return value != null && !value.isBlank() ? value : fallback;
    }

    /** Перестраивает полоску превью из текущих цветов пикеров. */
    private void refreshThemePreview() {
        if (themePreview == null || themeBgPicker == null
                || themeAccentPicker == null) {
            return;
        }
        themePreview.getChildren().clear();
        List<String> swatches = ThemeManager.previewSwatches(
                toHexColor(themeBgPicker.getValue()),
                toHexColor(themeAccentPicker.getValue()));
        for (int i = 0; i < swatches.size(); i++) {
            javafx.scene.layout.Region swatch =
                    new javafx.scene.layout.Region();
            swatch.getStyleClass().add("theme-swatch");
            swatch.setStyle("-fx-background-color: " + swatches.get(i)
                    + "; -fx-background-radius: 8;");
            if (i == swatches.size() - 1) {
                // Акцентный образец — чуть шире, это «главный» цвет
                swatch.getStyleClass().add("theme-swatch-accent");
            }
            themePreview.getChildren().add(swatch);
        }
    }

    /** Применяет тему из выбранных цветов и сохраняет её. */
    private void onApplyCustomTheme() {
        String bg = toHexColor(themeBgPicker.getValue());
        String accent = toHexColor(themeAccentPicker.getValue());
        ThemeManager.setCustom(bg, accent);
        refreshThemePreview();
        try {
            LauncherPreferences saved = preferences.loadPreferences();
            preferences.savePreferences(new LauncherPreferences(
                    saved.lastSelectedVersion(),
                    saved.lastSelectedAccount(),
                    saved.buildsGitUrl(), saved.buildsSourceMode(),
                    saved.yandexDiskLink(), saved.buildsToken(),
                    saved.language(), "CUSTOM", bg, accent));
        } catch (IOException e) {
            statusLabel.setText(
                    Lang.tr("settings.save.failed", e.getMessage()));
            return;
        }
        statusLabel.setText(Lang.tr("settings.theme.done"));
    }

    /** Возвращает стандартную тему и очищает пользовательские цвета. */
    private void onResetTheme() {
        ThemeManager.setStandard();
        themeBgPicker.setValue(javafx.scene.paint.Color
                .web(ThemeManager.DEFAULT_BG));
        themeAccentPicker.setValue(javafx.scene.paint.Color
                .web(ThemeManager.DEFAULT_ACCENT));
        refreshThemePreview();
        try {
            LauncherPreferences saved = preferences.loadPreferences();
            preferences.savePreferences(new LauncherPreferences(
                    saved.lastSelectedVersion(),
                    saved.lastSelectedAccount(),
                    saved.buildsGitUrl(), saved.buildsSourceMode(),
                    saved.yandexDiskLink(), saved.buildsToken(),
                    saved.language(), "STANDARD", null, null));
        } catch (IOException e) {
            statusLabel.setText(
                    Lang.tr("settings.save.failed", e.getMessage()));
            return;
        }
        statusLabel.setText(Lang.tr("settings.theme.standard.done"));
    }

    private void onBrowseJava() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(Lang.tr("settings.browse.title"));
        java.io.File picked =
                chooser.showOpenDialog(root.getScene().getWindow());
        if (picked != null) {
            javaPathField.setText(picked.getAbsolutePath());
        }
    }

    private void onApplyJava() {
        String path = javaPathField.getText() == null ? ""
                : javaPathField.getText().trim();
        if (javaFinder instanceof DefaultJavaFinder svc) {
            svc.setCustomJavaPath(path.isEmpty() ? null : Path.of(path));
            statusLabel.setText(path.isEmpty()
                    ? Lang.tr("settings.java.saved.auto")
                    : Lang.tr("settings.java.saved.override", path));
        } else {
            statusLabel.setText(Lang.tr("settings.java.unsupported"));
        }
    }

    /** Ручная проверка обновлений из настроек. */
    private void onCheckUpdatesNow() {
        if (automaticUpdateRunning) {
            updateStatusLabel.setText(Lang.tr("update.busy"));
            return;
        }
        updateStatusLabel.setText(Lang.tr("settings.checking"));
        FxTasks.run("update-check-manual", () -> {
            UpdateService.CheckResult result = checkForUpdates();
            Platform.runLater(() -> {
                updateStatusLabel.setText(result.detail());
                if (result.status() == UpdateService.Status.AVAILABLE
                        || result.status() == UpdateService.Status.STAGED) {
                    UpdateService service = updateService();
                    if (service != null) {
                        LauncherUpdateWindow.show(
                                (Stage) root.getScene().getWindow(), service,
                                result);
                    }
                }
                refreshSettingsView();
            });
        });
    }

    /** Сохраняет ссылку на репозиторий сборок (приходит отдельно). */
    private void onApplyBuildsSource() {
        DistributionSources.BuildsSource mode = buildsModeCombo
                .getSelectionModel().getSelectedItem();
        if (mode == null) {
            mode = DistributionSources.BuildsSource.LOCAL;
        }
        String gitUrl = buildsGitField.getText() == null ? ""
                : buildsGitField.getText().trim();
        String yandexLink = yandexLinkField.getText() == null ? ""
                : yandexLinkField.getText().trim();
        String token = buildsTokenField.getText() == null ? ""
                : buildsTokenField.getText();
        try {
            LauncherPreferences saved = preferences.loadPreferences();
            preferences.savePreferences(new LauncherPreferences(
                    saved.lastSelectedVersion(),
                    saved.lastSelectedAccount(),
                    gitUrl, mode.name(), yandexLink, token,
                    saved.language(), saved.theme(),
                    saved.customThemeBg(), saved.customThemeAccent()));
            applyDistributionSettings();
            updateBuildsStatus();
            statusLabel.setText(Lang.tr("settings.builds.relogin",
                    buildsStatusLabel.getText()));
        } catch (IOException e) {
            statusLabel.setText(
                    Lang.tr("settings.save.failed", e.getMessage()));
        }
    }

    private UpdateService updateService() {
        try {
            return new UpdateService(new UrlFetcher(),
                    DistributionSources.UPDATE_MANIFEST_URL,
                    GameDirectory.defaultDirectory().root());
        } catch (RuntimeException e) {
            return null;
        }
    }

    private UpdateService.CheckResult checkForUpdates() {
        UpdateService service = updateService();
        if (service == null) {
            return new UpdateService.CheckResult(
                    UpdateService.Status.FAILED, null,
                    Lang.tr("update.noservice"));
        }
        return service.check();
    }

    /**
     * Вход на сервер лаунчера (или выход). Диалог выполняет
     * весь процесс; после хранится только токен — принесённая им роль
     * решает, станут ли доступны административные функции (публикация
     * сборок).
     */
    private void onServerLogin() {
        ServerSession result = ServerLoginDialog.show(
                (Stage) root.getScene().getWindow(), serverAuthService, serverSession);
        boolean changed = result != serverSession;
        serverSession = result;
        if (changed) {
            statusLabel.setText(serverSession == null
                    ? Lang.tr("server.signedout.status")
                    : Lang.tr("server.signedin.status",
                            serverSession.accountName(),
                            serverSession.isAdmin()
                                    ? " (" + Lang.tr("server.role.admin")
                                            + ")"
                                    : ""));
        }
        refreshProfilesView();
        refreshSettingsView();
    }

    // ------------------------------------------------------------------
    //  Сборки от Админа: список с сервера + установка одним кликом
    // ------------------------------------------------------------------

    /** Вид «Сборки от Админа»: фильтры слева, карточки, поиск и краш-плашка. */
    private VBox buildServerView() {
        serverModeLabel = new Label();
        serverModeLabel.getStyleClass().add("catalog-source-line");

        // --- Hero-заголовок: «Открой новые миры» + поиск + обновление ---
        Label title = new Label(Lang.tr("catalog.hero.title"));
        title.getStyleClass().add("catalog-hero-title");
        Label subtitle = new Label(Lang.tr("catalog.hero.subtitle"));
        subtitle.getStyleClass().add("catalog-hero-subtitle");
        subtitle.setWrapText(true);
        VBox heroText = new VBox(4, title, subtitle);
        HBox.setHgrow(heroText, Priority.ALWAYS);
        heroText.setMaxWidth(Double.MAX_VALUE);

        serverSearchField = new TextField();
        serverSearchField.setPromptText(Lang.tr("server.builds.search.prompt"));
        serverSearchField.getStyleClass().add("search-field");
        serverSearchField.setPrefWidth(300);
        serverSearchField.textProperty().addListener((obs, old, val) -> {
            serverSearchText = val == null ? "" : val.trim().toLowerCase();
            renderServerBuilds();
        });

        Button refresh = new Button("\u21BB  "
                + Lang.tr("server.builds.refresh"));
        refresh.getStyleClass().add("catalog-refresh-button");
        refresh.setTooltip(new Tooltip(Lang.tr("server.builds.refresh.tip")));
        refresh.setOnAction(e -> {
            serverMcFilter = null;
            refreshServerBuildsView();
        });

        Region heroSpacer = new Region();
        HBox.setHgrow(heroSpacer, Priority.ALWAYS);
        HBox heroRow = new HBox(16, heroText, serverSearchField, refresh);
        heroRow.setAlignment(Pos.CENTER_LEFT);

        // Мета-строка: количество сборок + источник (компактные пилюли)
        serverCountLabel = new Label();
        serverCountLabel.getStyleClass().add("store-count");
        HBox metaRow = new HBox(8, serverCountLabel, serverModeLabel);
        metaRow.setAlignment(Pos.CENTER_LEFT);

        VBox hero = new VBox(10, heroRow, metaRow);
        hero.getStyleClass().add("catalog-hero");

        // --- Боковая панель фильтров ---
        serverSortCombo = new ComboBox<>();
        serverSortCombo.getItems().addAll(
                Lang.tr("server.builds.sort.recommended"),
                Lang.tr("server.builds.sort.newest"),
                Lang.tr("server.builds.sort.name"));
        serverSortCombo.getSelectionModel().select(0);
        serverSortCombo.setMaxWidth(Double.MAX_VALUE);
        serverSortCombo.valueProperty().addListener(
                (obs, old, val) -> renderServerBuilds());

        Label sortTitle = new Label(
                Lang.tr("server.builds.filters.sort").toUpperCase());
        sortTitle.getStyleClass().add("side-nav-title");

        Label mcTitle = new Label(
                Lang.tr("server.builds.filters.mc").toUpperCase());
        mcTitle.getStyleClass().add("side-nav-title");
        serverMcChips = new HBox(6);
        serverMcChips.getStyleClass().add("filter-row");

        Label loaderTitle = new Label(
                Lang.tr("server.builds.filters.loader").toUpperCase());
        loaderTitle.getStyleClass().add("side-nav-title");
        serverLoaderBox = new VBox(4);

        Button resetFilters = new Button(Lang.tr("catalog.filters.reset"));
        resetFilters.getStyleClass().add("catalog-reset-button");
        resetFilters.setMaxWidth(Double.MAX_VALUE);
        resetFilters.setOnAction(e -> resetServerFilters());

        Region navSpacer = new Region();
        VBox.setVgrow(navSpacer, Priority.ALWAYS);
        VBox filters = new VBox(2, sortTitle, serverSortCombo, mcTitle,
                serverMcChips, loaderTitle, serverLoaderBox, navSpacer,
                resetFilters);
        filters.getStyleClass().add("side-nav");
        filters.setPrefWidth(224);
        filters.setMinWidth(224);
        filters.setPadding(new Insets(6, 6, 12, 6));
        VBox.setVgrow(filters, Priority.NEVER);

        // --- Секция «Рекомендуем» (появится, когда появятся данные) ---
        serverRecommendedBox = new VBox(12);
        serverRecommendedBox.getStyleClass().add("catalog-recommended");
        serverRecommendedBox.setVisible(false);
        serverRecommendedBox.setManaged(false);

        // --- Сетка карточек ---
        serverBuildsList = new VBox(0);
        serverCardsFlow = new FlowPane();
        serverCardsFlow.setHgap(14);
        serverCardsFlow.setVgap(14);
        serverCardsFlow.setPadding(new Insets(4));
        serverCardsFlow.getStyleClass().add("cards-flow");
        serverCardsFlow.getChildren().add(serverBuildsList);

        ScrollPane scroll = new ScrollPane(
                new VBox(12, serverRecommendedBox, serverCardsFlow));
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("cards-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        // --- Плашка Crash Analyzer ---
        serverCrashBar = buildServerCrashBar();
        serverCrashBar.setVisible(false);
        serverCrashBar.setManaged(false);

        HBox content = new HBox(20, filters, scroll);
        HBox.setHgrow(scroll, Priority.ALWAYS);

        VBox view = new VBox(14, hero, content, serverCrashBar);
        view.setPadding(new Insets(16, 24, 18, 24));
        VBox.setVgrow(view, Priority.ALWAYS);
        return view;
    }

    private void updateServerModeLabel() {
        if (serverModeLabel == null || buildsModeCombo == null) return;
        DistributionSources.BuildsSource mode = buildsModeCombo
                .getSelectionModel().getSelectedItem();
        String source = switch (mode == null ? DistributionSources.BuildsSource.LOCAL
                : mode) {
            case LOCAL -> Lang.tr("settings.builds.local");
            case GITHUB -> Lang.tr("settings.builds.github");
            case YANDEX -> Lang.tr("settings.builds.yandex");
        };
        serverModeLabel.setText(Lang.tr("server.builds.source", source));
    }

    /** Название активного источника сборок — для карточек каталога. */
    private String buildsSourceName() {
        if (buildsModeCombo == null) {
            return Lang.tr("settings.builds.local");
        }
        DistributionSources.BuildsSource mode = buildsModeCombo
                .getSelectionModel().getSelectedItem();
        return switch (mode == null
                ? DistributionSources.BuildsSource.LOCAL : mode) {
            case LOCAL -> Lang.tr("settings.builds.local");
            case GITHUB -> Lang.tr("settings.builds.github");
            case YANDEX -> Lang.tr("settings.builds.yandex");
        };
    }

    /** Загружает список сборок администратора в фоне и рисует карточки. */
    private void refreshServerBuildsView() {
        updateServerModeLabel();
        if (serverBuildsLoading) {
            return;
        }
        if (buildsBackend == null
                || buildsBackend instanceof OfflineLauncherServerApi) {
            serverBuilds = List.of();
            renderServerBuilds();
            return;
        }
        serverBuildsLoading = true;
        LOG.info(() -> "Server builds refresh via "
                + buildsBackend.getClass().getSimpleName()
                + ", session present: " + (serverSession != null));
        showServerBuildsLoading();
        Task<List<BuildSummary>> task = new Task<>() {
            @Override
            protected List<BuildSummary> call() throws Exception {
                return buildsBackend.listBuilds(serverSession);
            }
        };
        task.setOnSucceeded(e -> {
            serverBuildsLoading = false;
            serverBuilds = task.getValue() == null ? List.of() : task.getValue();
            LOG.info(() -> "Server builds loaded: " + serverBuilds.size());
            refreshServerLoaderChecks();
            renderServerBuilds(true);
        });
        task.setOnFailed(e -> {
            serverBuildsLoading = false;
            serverBuilds = List.of();
            refreshServerLoaderChecks();
            Throwable cause = task.getException();
            LOG.log(Level.WARNING, "Server builds list failed", cause);
            showServerBuildsState("\u26A0",
                    Lang.tr("catalog.state.error.title"),
                    Lang.tr("server.builds.load.failed",
                            cause == null ? "" : cause.getMessage()),
                    Lang.tr("catalog.state.error.retry"),
                    this::refreshServerBuildsView);
        });
        FxTasks.run("server-builds-list", task);
    }

    /** Состояние загрузки каталога: мягкий спиннер по центру. */
    private void showServerBuildsLoading() {
        VBox pane = new VBox(12);
        pane.getStyleClass().add("state-pane");
        pane.setAlignment(Pos.CENTER);
        ProgressIndicator spinner = new ProgressIndicator();
        spinner.getStyleClass().add("state-spinner");
        Label text = new Label(Lang.tr("catalog.state.loading"));
        text.getStyleClass().add("state-title");
        pane.getChildren().addAll(spinner, text);
        StackPane state = new StackPane(pane);
        state.getStyleClass().add("state-wrap");
        animateViewIn(state);
        serverCardsFlow.getChildren().setAll(state);
    }

    /**
     * Чекбоксы загрузчиков с количеством сборок (Forge/Fabric/NeoForge/Quilt).
     * Снимается, когда ни один не выбран — показываются все.
     */
    private void refreshServerLoaderChecks() {
        if (serverLoaderBox == null) return;
        for (CheckBox cb : serverLoaderChecks) {
            ModLoaderType type = (ModLoaderType) cb.getUserData();
            long count = serverBuilds.stream().filter(
                    b -> b.loaderType() == type).count();
            cb.setText(Lang.tr("server.builds.filters.with.count",
                    type.displayName(), count));
        }
        if (serverLoaderChecks.isEmpty()) {
            for (ModLoaderType type : ModLoaderType.values()) {
                if (type == ModLoaderType.VANILLA) continue;
                CheckBox cb = new CheckBox(type.displayName());
                cb.getStyleClass().add("store-loader-check");
                cb.setUserData(type);
                cb.selectedProperty().addListener(
                        (obs, was, sel) -> renderServerBuilds());
                serverLoaderChecks.add(cb);
                serverLoaderBox.getChildren().add(cb);
            }
            refreshServerLoaderChecks();
        }
    }

    /** Активные фильтры загрузчиков; пустое множество = все. */
    private Set<ModLoaderType> activeServerLoaderFilter() {
        Set<ModLoaderType> loaders = new java.util.HashSet<>();
        for (CheckBox cb : serverLoaderChecks) {
            if (cb.isSelected()) {
                loaders.add((ModLoaderType) cb.getUserData());
            }
        }
        return loaders;
    }

    /** Перезаполняет чипы версий Minecraft по тому, что отдают сборки. */
    private void rebuildServerMcChips() {
        if (serverMcChips == null) {
            return;
        }
        List<String> versions = serverBuilds.stream()
                .map(BuildSummary::minecraftVersion)
                .distinct()
                .sorted(new MinecraftVersionComparator())
                .toList();
        if (serverMcFilter != null && !versions.contains(serverMcFilter)) {
            serverMcFilter = null;
        }
        serverMcChipGroup = new ToggleGroup();
        List<ToggleButton> chips = new ArrayList<>();
        chips.add(makeServerMcChip(Lang.tr("server.builds.mc.all"), null));
        for (String version : versions) {
            // Источник не сообщил версию игры — подпись «Не указана»,
            // без «unknown» в интерфейсе
            String text = "unknown".equals(version)
                    ? Lang.tr("catalog.mc.unknown") : version;
            chips.add(makeServerMcChip(text, version));
        }
        serverMcChips.getChildren().setAll(chips);
        if (serverMcFilter == null) {
            chips.get(0).setSelected(true);
        } else {
            for (ToggleButton chip : chips) {
                if (serverMcFilter.equals(chip.getUserData())) {
                    chip.setSelected(true);
                    break;
                }
            }
        }
    }

    /** Один чип версии; {@code version == null} означает «все». */
    private ToggleButton makeServerMcChip(String text, String version) {
        ToggleButton chip = new ToggleButton(text);
        chip.getStyleClass().addAll("filter-button", "filter-mini");
        chip.setToggleGroup(serverMcChipGroup);
        chip.setUserData(version);
        chip.setOnAction(e -> {
            if (!chip.isSelected()) {
                chip.setSelected(true);
                return;
            }
            serverMcFilter = version;
            renderServerBuilds();
        });
        return chip;
    }

    // ------------------------------------------------------------------
    //  Каталог: сброс фильтров, состояния, рекомендации
    // ------------------------------------------------------------------

    /** Полный сброс фильтров каталога к состоянию «показать всё». */
    private void resetServerFilters() {
        serverSearchField.clear();
        serverSearchText = "";
        serverMcFilter = null;
        for (CheckBox cb : serverLoaderChecks) {
            cb.setSelected(false);
        }
        if (serverSortCombo != null) {
            serverSortCombo.getSelectionModel().select(0);
        }
        renderServerBuilds();
    }

    /**
     * Единая вёрстка состояний каталога: загрузка, ошибка, пусто,
     * нет совпадений. Кнопка действия — реальный обработчик.
     */
    private void showServerBuildsState(String icon, String title,
            String subtitle, String actionText, Runnable action) {
        VBox pane = new VBox(10);
        pane.getStyleClass().add("state-pane");
        pane.setAlignment(Pos.CENTER);

        Label iconLabel = new Label(icon);
        iconLabel.getStyleClass().add("state-icon");

        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("state-title");
        titleLabel.setWrapText(true);
        titleLabel.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);

        VBox text = new VBox(6, titleLabel);
        if (subtitle != null && !subtitle.isBlank()) {
            Label sub = new Label(subtitle);
            sub.getStyleClass().add("state-subtitle");
            sub.setWrapText(true);
            sub.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
            sub.setMaxWidth(460);
            text.getChildren().add(sub);
        }

        pane.getChildren().addAll(iconLabel, text);
        if (actionText != null && action != null) {
            Button actionButton = new Button(actionText);
            actionButton.getStyleClass().add("state-button");
            actionButton.setOnAction(e -> action.run());
            pane.getChildren().add(actionButton);
        }

        StackPane state = new StackPane(pane);
        state.getStyleClass().add("state-wrap");
        animateViewIn(state);
        serverCardsFlow.getChildren().setAll(state);
    }

    /**
     * Сборки для секции «Рекомендуем». Механизма рекомендаций в
     * источнике данных пока нет, поэтому список пуст и секция не
     * рисуется: никаких выдуманных сборок. Когда сервер начнёт
     * отдавать метаданные рекомендаций, верните сюда реальные
     * сборки — крупные карточки появятся автоматически.
     */
    private List<BuildSummary> recommendedServerBuilds() {
        return List.of();
    }

    /** Рисует секцию «Рекомендуем», если есть рекомендованные сборки. */
    private void renderRecommended() {
        if (serverRecommendedBox == null) {
            return;
        }
        List<BuildSummary> recommended = serverBuilds.isEmpty()
                ? List.of() : recommendedServerBuilds();
        if (recommended.isEmpty()) {
            serverRecommendedBox.setVisible(false);
            serverRecommendedBox.setManaged(false);
            serverRecommendedBox.getChildren().clear();
            return;
        }
        Label title = new Label(Lang.tr("catalog.recommended"));
        title.getStyleClass().add("section-title");
        HBox cards = new HBox(14);
        for (BuildSummary summary : recommended) {
            cards.getChildren().add(buildRecommendedCard(summary));
        }
        serverRecommendedBox.getChildren().setAll(title, cards);
        serverRecommendedBox.setVisible(true);
        serverRecommendedBox.setManaged(true);
    }

    /**
     * Крупная карточка рекомендации: обложка 16:9 с наложением,
     * название, описание, чипы и кнопка установки.
     */
    private VBox buildRecommendedCard(BuildSummary summary) {
        VBox card = new VBox(0);
        card.getStyleClass().add("pack-card");
        card.setPrefWidth(520);
        hoverLift(card, -2);

        StackPane cover = buildBuildCover(summary, true);

        VBox body = new VBox(8);
        body.getStyleClass().add("pack-card-body");
        Label name = new Label(summary.displayName());
        name.getStyleClass().add("pack-name-title");
        HBox chips = new HBox(6, loaderChip(summary));
        Label mcBadge = mcChip(summary);
        if (mcBadge != null) {
            chips.getChildren().add(mcBadge);
        }
        VBox text = new VBox(6, name, chips);
        if (summary.description() != null
                && !summary.description().isBlank()) {
            Label description = new Label(summary.description());
            description.getStyleClass().add("pack-desc");
            description.setWrapText(true);
            text.getChildren().add(description);
        }
        HBox.setHgrow(text, Priority.ALWAYS);

        Button install = new Button(Lang.tr("server.builds.install"));
        install.getStyleClass().add("pack-install");
        install.setOnAction(e -> installServerBuild(summary));
        VBox bottom = new VBox(install);
        bottom.getStyleClass().add("pack-card-footer");

        body.getChildren().addAll(text, bottom);
        card.getChildren().addAll(cover, body);
        return card;
    }

    /** Сортировка версий по убыванию (наибольшая первой). */
    private static final class MinecraftVersionComparator
            implements Comparator<String> {
        @Override
        public int compare(String a, String b) {
            List<Integer> orderA = versionOrder(a);
            List<Integer> orderB = versionOrder(b);
            int size = Math.min(orderA.size(), orderB.size());
            for (int i = 0; i < size; i++) {
                int diff = orderB.get(i) - orderA.get(i);
                if (diff != 0) {
                    return diff;
                }
            }
            return Integer.compare(orderB.size(), orderA.size());
        }

        private List<Integer> versionOrder(String version) {
            List<Integer> parts = new ArrayList<>();
            for (String part : version.split("[+._-]")) {
                String digits = part.replaceAll("\\D", "");
                if (!digits.isEmpty()) {
                    parts.add(Integer.parseInt(digits));
                }
            }
            return parts;
        }
    }

    /**
     * Фильтрует и сортирует сборки по текущим настройкам и рисует карточки.
     * Фильтры: поиск по имени/описанию, чип версии Minecraft, чекбоксы
     * загрузчиков, категории; сортировка: рекомендованные/новые/по имени.
     */
    private void renderServerBuilds() {
        renderServerBuilds(false);
    }

    private void renderServerBuilds(boolean animateCards) {
        if (serverCountLabel != null) {
            serverCountLabel.setText(!serverBuilds.isEmpty()
                    ? Lang.tr("server.builds.count", serverBuilds.size())
                    : "");
        }
        rebuildServerMcChips();
        renderRecommended();
        List<BuildSummary> visible = filteredServerBuilds();
        if (visible.isEmpty()) {
            if (serverBuilds.isEmpty()) {
                // Каталог пуст: источник не настроен или без сборок
                showServerBuildsState("\u2708",
                        Lang.tr("catalog.state.empty.title"),
                        Lang.tr("server.builds.empty"),
                        Lang.tr("server.builds.refresh"),
                        this::refreshServerBuildsView);
            } else {
                // Есть сборки, но фильтры/поиск ничего не дали
                showServerBuildsState("\u2315",
                        Lang.tr("catalog.state.noresults.title"),
                        Lang.tr("catalog.state.noresults.hint"),
                        Lang.tr("catalog.filters.reset"),
                        this::resetServerFilters);
            }
            return;
        }
        List<VBox> cards = new ArrayList<>();
        for (BuildSummary summary : visible) {
            cards.add(buildServerBuildCard(summary));
        }
        serverCardsFlow.getChildren().setAll(cards);
        if (animateCards) {
            staggerCardsIn(cards);
        }
    }

    /** Плавное каскадное появление карточек (лёгкое, без сдвигов). */
    private void staggerCardsIn(List<VBox> cards) {
        int maxStagger = 12;
        for (int i = 0; i < cards.size() && i < maxStagger; i++) {
            VBox card = cards.get(i);
            card.setOpacity(0);
            FadeTransition fade = new FadeTransition(
                    javafx.util.Duration.millis(140), card);
            fade.setFromValue(0);
            fade.setToValue(1);
            fade.setDelay(javafx.util.Duration.millis(i * 35));
            fade.setCycleCount(1);
            fade.play();
        }
    }

    private List<BuildSummary> filteredServerBuilds() {
        Set<ModLoaderType> loaders = activeServerLoaderFilter();
        List<BuildSummary> result = new ArrayList<>();
        for (BuildSummary summary : serverBuilds) {
            if (serverMcFilter != null
                    && !summary.minecraftVersion().equals(serverMcFilter)) {
                continue;
            }
            if (!loaders.isEmpty() && !loaders.contains(summary.loaderType())) {
                continue;
            }
            if (!serverSearchText.isEmpty()) {
                String haystack = (summary.displayName() + " "
                        + (summary.description() == null ? "" : summary.description()))
                        .toLowerCase();
                if (!haystack.contains(serverSearchText)) {
                    continue;
                }
            }
            result.add(summary);
        }
        int sortMode = serverSortCombo == null || serverSortCombo.getValue() == null
                ? 0 : serverSortCombo.getSelectionModel().getSelectedIndex();
        if (sortMode == 1) {
            // MinecraftVersionComparator уже сортирует по убыванию
            result.sort(java.util.Comparator.comparing(BuildSummary::version,
                    new MinecraftVersionComparator()));
        } else if (sortMode == 2) {
            result.sort(java.util.Comparator.comparing(
                    summary -> summary.displayName().toLowerCase()));
        }
        return result;
    }

    /**
     * Карточка сборки: обложка (icon.png из источника, иначе
     * градиент с названием), чипы загрузчика и Minecraft, название,
     * описание, источник и версия сборки, кнопка «Установить».
     * Компактная вертикальная компоновка: все строки по одной,
     * длинный текст обрезается многоточием.
     */
    private VBox buildServerBuildCard(BuildSummary summary) {
        VBox card = new VBox(0);
        card.getStyleClass().add("pack-card");
        card.setPrefWidth(288);
        hoverLift(card, -3);

        StackPane cover = buildBuildCover(summary, false);

        VBox body = new VBox(6);
        body.getStyleClass().add("pack-card-body");

        HBox chips = new HBox(6, loaderChip(summary));
        Label mcBadge = mcChip(summary);
        if (mcBadge != null) {
            chips.getChildren().add(mcBadge);
        }

        // Название сборки в тексте карточки — независимо от того,
        // что на обложке (icon.png или название)
        Label name = new Label(summary.displayName());
        name.getStyleClass().add("pack-name-title");

        Label description = null;
        if (summary.description() != null
                && !summary.description().isBlank()) {
            description = new Label(summary.description());
            description.getStyleClass().add("pack-desc");
        }

        HBox meta = new HBox(6);
        Label source = new Label(Lang.tr("catalog.card.source",
                buildsSourceName()));
        source.getStyleClass().add("pack-card-source");
        Region metaSpacer = new Region();
        HBox.setHgrow(metaSpacer, Priority.ALWAYS);
        Label buildVersion = new Label("v" + shortVersion(summary.version()));
        buildVersion.getStyleClass().add("pack-card-version");
        meta.getChildren().addAll(source, metaSpacer, buildVersion);

        Button install = new Button(Lang.tr("server.builds.install"));
        install.getStyleClass().add("pack-install");
        install.setMaxWidth(Double.MAX_VALUE);
        install.setOnAction(e -> installServerBuild(summary));

        body.getChildren().addAll(chips, name);
        if (description != null) {
            body.getChildren().add(description);
        }
        body.getChildren().addAll(meta, install);
        card.getChildren().addAll(cover, body);
        return card;
    }

    /** Чип загрузчика модов (цвет по типу, как на карточках инстансов). */
    private Label loaderChip(BuildSummary summary) {
        Label chip = new Label(summary.loaderType().displayName());
        chip.getStyleClass().add("loader-badge-"
                + summary.loaderType().name().toLowerCase(
                        java.util.Locale.ROOT));
        return chip;
    }

    /**
     * Чип версии Minecraft. Для сборок, у которых источник не сообщил
     * версию игры, чип не рисуется — надписей «unknown» в каталоге нет.
     */
    private Label mcChip(BuildSummary summary) {
        if ("unknown".equals(summary.minecraftVersion())) {
            return null;
        }
        Label chip = new Label("MC " + summary.minecraftVersion());
        chip.getStyleClass().add("type-badge-snapshot");
        return chip;
    }

    /** Кэш обложек сборок: одна загрузка icon.png на ссылку. */
    private static final java.util.concurrent.ConcurrentHashMap<
            String, Image> COVER_ICONS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Обложка сборки. Если источник отдал ссылку на icon.png
     * ({@code BuildSummary#iconUrl}) — рисуем её поверх градиента,
     * по центру-кропу; ссылка читается в фоне. Пока картинка грузится
     * или если её нет/не удалось скачать — на градиенте (оттенок
     * выводится из id сборки, у каждой свой) написано название сборки.
     */
    private StackPane buildBuildCover(BuildSummary summary, boolean large) {
        int hash = Math.abs(summary.id().hashCode());
        // Гамма 130..219 — изумрудно-бирюзово-синий фирменный диапазон
        double hue = 130 + (hash % 90);
        double sat = 0.32 + (hash % 4) * 0.07;
        javafx.scene.paint.Color top =
                javafx.scene.paint.Color.hsb(hue, sat, 0.32);
        javafx.scene.paint.Color bottom =
                javafx.scene.paint.Color.hsb(hue, sat + 0.08, 0.11);
        String gradient = String.format(java.util.Locale.ROOT,
                "-fx-background-color: linear-gradient(to bottom right, "
                        + "#%02X%02X%02X 0%%, #%02X%02X%02X 100%%);",
                (int) (top.getRed() * 255),
                (int) (top.getGreen() * 255),
                (int) (top.getBlue() * 255),
                (int) (bottom.getRed() * 255),
                (int) (bottom.getGreen() * 255),
                (int) (bottom.getBlue() * 255));

        double height = large ? 170 : 136;
        double width = (large ? 520 : 288) - 2; // минус граница карточки

        StackPane cover = new StackPane();
        cover.getStyleClass().add("pack-cover");
        cover.setPrefHeight(height);
        cover.setMinHeight(height);
        cover.setMaxHeight(height);
        cover.setStyle(gradient);
        clipTopRounded(cover, 13);

        // Название на обложке: по центру; размер шрифта подбирается
        // по фактической ширине текста — название всегда заполняет
        // обложку крупными буквами (до разумного максимума), для
        // очень длинных имён шрифт плавно ужимается и текст
        // переносится на вторую строку
        Label nameOnCover = new Label(summary.displayName());
        nameOnCover.getStyleClass().add("pack-cover-name");
        nameOnCover.setAlignment(Pos.CENTER);
        nameOnCover.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        nameOnCover.setWrapText(true);
        nameOnCover.maxWidthProperty().bind(
                cover.widthProperty().subtract(20));
        StackPane.setAlignment(nameOnCover, Pos.CENTER);
        double maxFont = large ? 44 : 32;
        Runnable fitCoverFont = () -> {
            double available = cover.getWidth() - 20;
            if (available <= 0) {
                return;
            }
            String text = summary.displayName();
            javafx.scene.text.Font probe = javafx.scene.text.Font.font(
                    nameOnCover.getFont().getFamily(),
                    javafx.scene.text.FontWeight.EXTRA_BOLD, maxFont);
            double measured = measureTextWidth(text, probe);
            double size = measured <= available
                    ? maxFont
                    : Math.max(13, maxFont * available / measured);
            nameOnCover.setFont(javafx.scene.text.Font.font(
                    probe.getFamily(),
                    javafx.scene.text.FontWeight.EXTRA_BOLD, size));
        };
        cover.widthProperty().addListener((obs, was, now) -> fitCoverFont.run());
        fitCoverFont.run();

        Label versionBadge = new Label(
                "v" + shortVersion(summary.version()));
        versionBadge.getStyleClass().add("pack-version-badge");
        StackPane.setAlignment(versionBadge, Pos.TOP_RIGHT);
        StackPane.setMargin(versionBadge, new Insets(8));

        cover.getChildren().addAll(nameOnCover, versionBadge);

        // Реальная обложка из источника: грузится в фоне поверх названия
        String iconUrl = summary.iconUrl();
        if (iconUrl != null && !iconUrl.isBlank()) {
            Image image = COVER_ICONS.computeIfAbsent(iconUrl,
                    url -> new Image(url, 288, height, false, true, true));
            if (!image.isError()) {
                ImageView view = new ImageView(image);
                view.setFitWidth(width);
                view.setFitHeight(height);
                view.setPreserveRatio(false);
                view.setSmooth(true);
                Runnable apply = () -> {
                    if (image.isError()) {
                        view.setVisible(false);
                        return;
                    }
                    // Кроп по центру под пропорции обложки
                    double iw = image.getWidth();
                    double ih = image.getHeight();
                    if (iw <= 0 || ih <= 0) {
                        return;
                    }
                    double targetRatio = width / height;
                    double srcRatio = iw / ih;
                    double vw = srcRatio > targetRatio
                            ? ih * targetRatio : iw;
                    double vh = srcRatio > targetRatio
                            ? ih : iw / targetRatio;
                    view.setViewport(new javafx.geometry.Rectangle2D(
                            (iw - vw) / 2, (ih - vh) / 2, vw, vh));
                    nameOnCover.setVisible(false);
                };
                image.progressProperty().addListener((obs, was, progress) -> {
                    if (progress.doubleValue() >= 1.0) {
                        apply.run();
                    }
                });
                image.errorProperty().addListener((obs, was, failed) -> {
                    if (failed) {
                        apply.run();
                    }
                });
                apply.run();
                cover.getChildren().add(view);
            }
        }
        return cover;
    }

    /** Ширина строки в заданном шрифте (для подбора размера текста). */
    private static double measureTextWidth(String text,
            javafx.scene.text.Font font) {
        javafx.scene.text.Text measure = new javafx.scene.text.Text(text);
        measure.setFont(font);
        return measure.getLayoutBounds().getWidth();
    }

    /**
     * Скругляет верхние углы контейнера обложки (клип по фактическим
     * размерам), чтобы картинка не выходила за скругление карточки.
     */
    private static void clipTopRounded(StackPane cover, double radius) {        javafx.scene.shape.SVGPath clip = new javafx.scene.shape.SVGPath();
        Runnable reshape = () -> {
            double width = cover.getWidth();
            double height = cover.getHeight();
            if (width <= 0 || height <= 0) {
                return;
            }
            clip.setContent("M0 " + radius + " Q0 0 " + radius + " 0 H"
                    + (width - radius) + " Q" + width + " 0 " + width
                    + " " + radius + " V" + height + " H0 Z");
        };
        cover.widthProperty().addListener((obs, was, now) -> reshape.run());
        cover.heightProperty().addListener((obs, was, now) -> reshape.run());
        cover.setClip(clip);
    }

    /**
     * Короткая форма версии для компактных мест: у timestamp-версий
     * вроде 2026.10.04.17.43.40 остаются первые три сегмента; обычные
     * версии (1.0.0) показываются как есть. Без выдумывания данных —
     * только аккуратное усечение с многоточием.
     */
    private static String shortVersion(String version) {
        if (version == null) {
            return "";
        }
        String trimmed = version.trim();
        String[] segments = trimmed.split("\\.");
        if (segments.length > 3) {
            return String.join(".",
                    segments[0], segments[1], segments[2]) + "\u2026";
        }
        return trimmed;
    }

    /**
     * Плашка Crash Analyzer: читаемая причина последнего краша,
     * кнопка «Подробнее» и крестик закрытия.
     */
    private VBox buildServerCrashBar() {
        Label icon = new Label("\u26A0");
        icon.getStyleClass().add("alert-icon");

        Label title = new Label(Lang.tr("server.builds.crash.title"));
        title.getStyleClass().add("alert-title");
        serverCrashTextLabel = new Label();
        serverCrashTextLabel.getStyleClass().add("alert-text");
        serverCrashTextLabel.setWrapText(true);
        VBox text = new VBox(2, title, serverCrashTextLabel);
        HBox.setHgrow(text, Priority.ALWAYS);

        Button details = new Button(Lang.tr("server.builds.crash.details"));
        details.getStyleClass().add("alert-details-button");
        details.setOnAction(e -> {
            if (serverLastCrash != null) {
                CrashWindow.show((Stage) root.getScene().getWindow(),
                        serverLastCrash);
            }
        });

        Button close = new Button("\u2715");
        close.getStyleClass().add("alert-close");
        close.setOnAction(e -> hideServerCrashBar());

        HBox bar = new HBox(12, icon, text, details, close);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("alert-bar");

        VBox wrap = new VBox(bar);
        return wrap;
    }

    /** Показывает плашку после краша; вызывается из слушателей запуска. */
    private void showServerCrashBar(ModdedProfile profile, CrashReport report) {
        if (serverCrashTextLabel == null) {
            return;
        }
        serverLastCrash = report;
        serverLastCrashProfile = profile;
        String suggestion = report.suggestion().orElse("");
        serverCrashTextLabel.setText(report.reason()
                + (suggestion.isBlank() ? "" : "\n" + suggestion));
        serverCrashBar.setVisible(true);
        serverCrashBar.setManaged(true);
    }

    private void hideServerCrashBar() {
        serverLastCrash = null;
        serverLastCrashProfile = null;
        if (serverCrashBar != null) {
            serverCrashBar.setVisible(false);
            serverCrashBar.setManaged(false);
        }
    }

    /**
     * Установка серверной сборки одним кликом: панель прогресса переиспользуется,
     * пайплайн целиком — {@link ServerBuildInstaller#provision}. После успеха
     * открывается созданный инстанс на вкладке «Мои инстансы».
     */
    private void installServerBuild(BuildSummary summary) {
        if (serverBuildInstaller == null) {
            statusLabel.setText(Lang.tr("server.builds.no.backend"));
            return;
        }
        // Версия Minecraft берётся из уже загруженного манифеста Mojang
        String buildId = summary.id();
        MinecraftVersion mcVersion = null;
        for (MinecraftVersion candidate : manifestVersions) {
            if (candidate.id().equals(summary.minecraftVersion())) {
                mcVersion = candidate;
                break;
            }
        }
        if (mcVersion == null) {
            if (manifestVersions.isEmpty()) {
                // Классическая «тихая» блокировка установки: без
                // манифеста Mojang кнопку считать неотзывчивой —
                // повторная загрузка версий запускается сразу
                statusLabel.setText(Lang.tr("versions.retry"));
                LOG.warning("Server build install blocked: no version "
                        + "manifest (" + buildId + "); reloading versions");
                loadVersions();
                return;
            }
            // Сборка без build.json не знает свою версию игры —
            // спрашиваем пользователя, установка от этого не ломается
            Stage chooserOwner = (Stage) root.getScene().getWindow();
            mcVersion = ChooseMcVersionDialog.show(chooserOwner, summary,
                    manifestVersions);
            if (mcVersion == null) {
                LOG.info(() -> "Server build install cancelled: no MC "
                        + "version chosen (" + buildId + ")");
                return;
            }
            final String chosenId = mcVersion.id();
            LOG.info(() -> "MC version chosen for build " + buildId
                    + ": " + chosenId);
            // Показываем пользователю выбор вместо «unknown»
            summary = new BuildSummary(summary.id(), summary.version(),
                    summary.displayName(), summary.description(),
                    summary.loaderType(), mcVersion.id(),
                    summary.loaderVersion(), summary.iconUrl());
        }
        // Показываем пользователю случайный выбор вместо «unknown»:
        // effectiveSummary — effectively-final версия для Task ниже
        BuildSummary effectiveSummary = summary;
        LOG.info(() -> "Server build install requested: "
                + effectiveSummary.id()
                + " (" + effectiveSummary.minecraftVersion() + ")");

        statusLabel.setText(Lang.tr("server.builds.installing",
                effectiveSummary.summaryLine()));
        Stage owner = (Stage) root.getScene().getWindow();
        InstallProgressDialog progressDialog = new InstallProgressDialog(owner);
        progressDialog.setTitle(Lang.tr("server.builds.install.title"));
        progressDialog.show();

        MinecraftVersion finalMcVersion = mcVersion;
        Task<ServerBuildInstaller.Outcome> task = new Task<>() {
            @Override
            protected ServerBuildInstaller.Outcome call() throws Exception {
                return serverBuildInstaller.provision(serverSession,
                        effectiveSummary,
                        effectiveSummary.displayName(), finalMcVersion,
                        progressDialog);
            }
        };
        task.setOnSucceeded(e -> {
            ServerBuildInstaller.Outcome outcome = task.getValue();
            progressDialog.onComplete(new InstallationResult(
                    0, 0, 0, 0, 0, List.of()));
            if (outcome.failed() > 0) {
                // Частичная установка — это ошибка, а не успех: показываем
                // диалог, иначе пользователь видит лишь строку статуса.
                UiErrors.fail(statusLabel, owner,
                        Lang.tr("server.builds.partial", outcome.failed()),
                        Lang.tr("server.builds.install.failed.title"),
                        Lang.tr("server.builds.partial", outcome.failed()));
            } else {
                statusLabel.setText(Lang.tr("server.builds.ready",
                        outcome.profile().name()));
            }
            jumpToInstance(outcome.profile());
        });
        task.setOnFailed(e -> {
            Throwable cause = task.getException();
            LOG.log(Level.WARNING, "Server build install failed: "
                    + effectiveSummary.id(), cause);
            progressDialog.onComplete(new InstallationResult(
                    0, 0, 0, 1, 0, List.of()));
            UiErrors.fail(statusLabel, owner,
                    Lang.tr("server.builds.install.failed",
                            cause == null ? "" : cause.getMessage()),
                    Lang.tr("server.builds.install.failed.title"), cause);
            if (currentView == View.SERVER) {
                refreshServerBuildsView();
            }
        });
        FxTasks.run("server-build-install", task);
    }

    // ------------------------------------------------------------------
    //  Асинхронно: загрузка списка версий (питает диалог «Новый инстанс»)
    // ------------------------------------------------------------------

    public void loadVersions() {
        refreshAccounts();
        // Мгновенная офлайн-поддержка: показываем уже созданные инстансы/сборки
        // сразу, чтобы они были видны, даже если загрузка манифеста позже
        // упрётся в таймаут (15–30 с) без интернета.
        refreshModdedProfiles(null);
        try {
            manifestVersions = loadCachedManifestVersions();
            if (!manifestVersions.isEmpty()) {
                versionsLoadFailed = false;
            }
        } catch (Exception ignored) {
        }
        startElyByRefreshTimer();
        statusLabel.setText(manifestVersions.isEmpty()
                ? Lang.tr("status.loading")
                : Lang.tr("versions.cached.loading",
                        manifestVersions.size()));

        Task<List<MinecraftVersion>> task = new Task<>() {
            @Override
            protected List<MinecraftVersion> call() throws Exception {
                return versionService.fetchVersions();
            }
        };
        task.setOnSucceeded(e -> onVersionsLoaded(task.getValue()));
        task.setOnFailed(e -> onLoadFailed(task.getException()));
        FxTasks.run("version-fetch", task);

        checkForUpdatesOnStartup();
    }

    /**
     * При каждом запуске (с интернетом): спрашивает главную ветку о новой
     * версии лаунчера и, если она есть, сам скачивает и устанавливает её —
     * лаунчер перезапускается уже обновлённым. Окно обновления показывается
     * только когда автоматическая установка невозможна (запуск из IDE/Gradle)
     * или завершилась ошибкой.
     */
    private void checkForUpdatesOnStartup() {
        FxTasks.run("update-check", () -> {
            try {
                UpdateService service = updateService();
                if (service == null) {
                    return;
                }
                UpdateService.CheckResult result = service.check();
                switch (result.status()) {
                    case AVAILABLE -> autoInstallUpdate(service, result);
                    case STAGED -> autoApplyUpdate(service, result);
                    case FAILED -> Platform.runLater(() -> statusLabel.setText(
                            Lang.tr("update.check.failed", result.detail())));
                    default -> {
                        // актуально или офлайн — молчим
                    }
                }
            } catch (RuntimeException ignored) {
                // проверки обновлений не должны ломать старт
            }
        });
    }

    /** Скачивает обновление, готовит его и сразу применяет. */
    private void autoInstallUpdate(UpdateService service,
                                   UpdateService.CheckResult result) {
        LauncherUpdate update = result.update();
        if (update == null) {
            return;
        }
        automaticUpdateRunning = true;
        Platform.runLater(() -> statusLabel.setText(
                Lang.tr("update.downloading", update.version())));
        int[] lastPercent = {Integer.MIN_VALUE};
        try {
            Path stageDir = service.downloadAndStage(update,
                    (downloaded, total) -> {
                        int percent = total > 0
                                ? (int) Math.min(100,
                                        downloaded * 100 / total)
                                : -1;
                        if (percent == lastPercent[0]) {
                            return;
                        }
                        lastPercent[0] = percent;
                        Platform.runLater(() -> statusLabel.setText(
                                progressText(update, downloaded, total)));
                    });
            Platform.runLater(() -> {
                statusLabel.setText(
                        Lang.tr("update.applying", update.version()));
                applyStagedUpdate(service, update, stageDir);
            });
        } catch (IOException | RuntimeException e) {
            automaticUpdateRunning = false;
            String message = Lang.tr("update.failed",
                    LauncherUpdateWindow.friendlyError(e));
            Platform.runLater(() -> {
                statusLabel.setText(message);
                showUpdateWindow(service, result, message);
            });
        }
    }

    /** Применяет обновление, скачанное в этом или прошлом запуске. */
    private void autoApplyUpdate(UpdateService service,
                                 UpdateService.CheckResult result) {
        LauncherUpdate update = result.update();
        if (update == null) {
            return;
        }
        Optional<Path> staged = service.stagedUpdate()
                .map(pending -> pending.stageDir());
        if (staged.isEmpty()) {
            // Подготовка пропала или недокачалась — качаем заново,
            // а не показываем ручной сценарий.
            autoInstallUpdate(service, result);
            return;
        }
        Path stageDir = staged.get();
        automaticUpdateRunning = true;
        Platform.runLater(() -> {
            statusLabel.setText(Lang.tr("update.applying", update.version()));
            applyStagedUpdate(service, update, stageDir);
        });
    }

    /**
     * Применяет подготовленное обновление: на установленной копии —
     * скриптом обновляльщика, а при запуске из IDE/Gradle — раскладывает
     * файлы в портативную копию и перезапускает лаунчер уже из неё.
     * Ручной сценарий остаётся только на случай, если не вышло ни то,
     * ни другое.
     */
    private void applyStagedUpdate(UpdateService service,
                                   LauncherUpdate update, Path stageDir) {
        try {
            if (service.applyStaged().isPresent()) {
                // Установленная копия заменит файлы после нашего выхода.
                Platform.exit();
                return;
            }
            if (PortableUpdateInstaller.isInstallable(stageDir)) {
                Path home = PortableUpdateInstaller.install(
                        stageDir, update.version());
                PortableUpdateInstaller.launch(home);
                // Подготовка больше не нужна: копия установлена и запущена.
                service.clearStagedExcept(home);
                Platform.exit();
                return;
            }
            automaticUpdateRunning = false;
            showUpdateWindow(service, new UpdateService.CheckResult(
                    UpdateService.Status.STAGED, update,
                    Lang.tr("update.staged", update.version())), null);
        } catch (IOException | RuntimeException e) {
            automaticUpdateRunning = false;
            String message = Lang.tr("update.startfailed",
                    e.getMessage() != null ? e.getMessage() : e.toString());
            statusLabel.setText(message);
            showUpdateWindow(service, new UpdateService.CheckResult(
                    UpdateService.Status.STAGED, update,
                    Lang.tr("update.staged", update.version())), message);
        }
    }

    private void showUpdateWindow(UpdateService service,
                                  UpdateService.CheckResult result,
                                  String error) {
        if (root.getScene() == null || root.getScene().getWindow() == null) {
            return;
        }
        Stage owner = (Stage) root.getScene().getWindow();
        if (error == null) {
            LauncherUpdateWindow.show(owner, service, result);
        } else {
            LauncherUpdateWindow.showError(owner, service, result, error);
        }
    }

    private static String progressText(LauncherUpdate update, long downloaded,
                                       long total) {
        String done = LauncherUpdateWindow.formatBytes(downloaded);
        if (total > 0) {
            return Lang.tr("update.progress", update.version(), done,
                    LauncherUpdateWindow.formatBytes(total));
        }
        return Lang.tr("update.downloading", update.version() + " " + done);
    }

    private void startElyByRefreshTimer() {
        if (elyRefreshTimer != null) {
            elyRefreshTimer.cancel();
        }
        elyRefreshTimer = new Timer("ely-refresh-timer", true);
        elyRefreshTimer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                checkAllElyByProfiles();
            }
        }, 0, 30000);
    }

    private void checkAllElyByProfiles() {
        try {
            var profiles = profileService.loadProfiles();
            boolean changed = false;
            String[] nameChange = null;
            var updated = new ArrayList<GameProfile>();

            for (GameProfile p : profiles) {
                if (p.isElyBy() && p.uuid().isPresent()) {
                    GameProfile refreshed = elyAuthService.refreshProfile(p);
                    boolean nameChanged = !refreshed.name().equals(p.name());
                    if (nameChanged) {
                        LOG.fine("Ely.by nick changed: '" + p.name() + "' -> '" + refreshed.name() + "'");
                        nameChange = new String[]{p.name(), refreshed.name()};
                    }
                    if (nameChanged || !Objects.equals(
                            refreshed.skinUrl().orElse(null),
                            p.skinUrl().orElse(null))) {
                        changed = true;
                    }
                    updated.add(refreshed);
                } else {
                    updated.add(p);
                }
            }

            if (changed) {
                profileService.saveProfiles(updated);
                final String[] finalNameChange = nameChange;
                Platform.runLater(() -> {
                    var items = accountCombo.getItems();
                    String selectedUuid = selectedProfile != null
                            ? selectedProfile.uuid().orElse(null) : null;

                    for (int i = 0; i < items.size(); i++) {
                        GameProfile old = items.get(i);
                        for (GameProfile up : updated) {
                            if (old.uuid().isPresent() && up.uuid().isPresent()
                                    && old.uuid().get().equals(up.uuid().get())
                                    && !old.name().equals(up.name())) {
                                LOG.fine("Ely.by combo item " + i + ": "
                                        + old.name() + " -> " + up.name());
                                items.set(i, up);
                                break;
                            }
                        }
                    }

                    if (selectedUuid != null) {
                        for (int i = 0; i < items.size(); i++) {
                            GameProfile p = items.get(i);
                            if (p.uuid().isPresent()
                                    && p.uuid().get().equals(selectedUuid)) {
                                suppressSelectionListener = true;
                                accountCombo.getSelectionModel().clearSelection();
                                accountCombo.getSelectionModel().select(i);
                                selectedProfile = p;
                                accountCombo.setValue(p);
                                suppressSelectionListener = false;
                                LOG.fine("Ely.by re-selected: " + p.name());
                                break;
                            }
                        }
                    }

                    if (selectedProfile != null) {
                        updateAvatar(selectedProfile);
                    }
                    if (finalNameChange != null) {
                        statusLabel.setText(Lang.tr("ely.nick",
                                finalNameChange[0], finalNameChange[1]));
                    }
                });
            }
        } catch (Exception e) {
            LOG.log(Level.FINE, "Ely.by background refresh failed", e);
        }
    }

    private void onVersionsLoaded(List<MinecraftVersion> versions) {
        manifestVersions = versions;
        versionsLoadFailed = false;
        // Файл версий: полный манифест с URL доступен интерфейсу на
        // всех следующих запусках, даже когда сеть недоступна
        if (VersionManifestCache.save(versions)) {
            LOG.info(() -> "Version manifest saved: " + versions.size()
                    + " versions -> " + VersionManifestCache.FILE_NAME);
        }
        footerVersionsCount = manifestVersions.size();
        footerOffline = false;
        statusLabel.setText(
                Lang.tr("versions.loaded", manifestVersions.size()));
        updateFooterVersion();
        refreshModdedProfiles(null);
    }

    private void onLoadFailed(Throwable cause) {
        versionsLoadFailed = true;
        statusLabel.setText(Lang.tr("versions.offline", cause.getMessage()));
        // Офлайн-запасной вариант: показываем уже созданные инстансы и кэшированные
        // установленные версии (например, Forge), чтобы их можно было запускать
        // без интернета. Создание новых инстансов ограничится
        // локально кэшированными версиями.
        try {
            manifestVersions = loadCachedManifestVersions();
        } catch (Exception ignored) {
            manifestVersions = List.of();
        }
        footerVersionsCount = manifestVersions.size();
        footerOffline = true;
        updateFooterVersion();
        refreshModdedProfiles(null);
    }

    /** Перестраивает строку подвала (также используется при смене языка). */
    private void updateFooterVersion() {
        if (footerVersionLabel == null) return;
        if (footerOffline) {
            footerVersionLabel.setText(footerVersionsCount > 0
                    ? Lang.tr("footer.offline.cached", AppVersion.current(),
                            footerVersionsCount)
                    : Lang.tr("footer.offline", AppVersion.current()));
        } else {
            footerVersionLabel.setText(footerVersionsCount >= 0
                    ? Lang.tr("footer.loaded", AppVersion.current(),
                            footerVersionsCount)
                    : Lang.tr("footer.version", AppVersion.current()));
        }
    }

    // Состояние подвала для перерисовок (включая смену языка)
    private int footerVersionsCount = -1;
    private boolean footerOffline = false;

    private List<MinecraftVersion> loadCachedManifestVersions() {
        // Файл версий лаунчера (launcher/versions.json): полноценный
        // манифест с URL метаданных — главный источник офлайн-версий.
        List<MinecraftVersion> cached = new ArrayList<>(
                VersionManifestCache.load());
        if (cached.isEmpty()) {
            cached.addAll(loadInstalledDiscoveryVersions());
        }
        return cached;
    }

    /**
     * Царский одиночный источник первого запуска без интернета: версии,
     * metadata которых уже скачана парой {@code versions/<id>/<id>.json}.
     * Без URL — годятся только как известные id; полноценный путь
     * обеспечивает кэш-файл {@link VersionManifestCache}.
     */
    private List<MinecraftVersion> loadInstalledDiscoveryVersions() {
        List<MinecraftVersion> cached = new ArrayList<>();
        Path versionsDir = GameDirectory.defaultDirectory().versionsDir();
        if (!Files.isDirectory(versionsDir)) return cached;
        try (var stream = Files.list(versionsDir)) {
            for (Path dir : (Iterable<Path>) stream::iterator) {
                if (!Files.isDirectory(dir)) continue;
                String id = dir.getFileName().toString();
                Path json = dir.resolve(id + ".json");
                if (!Files.isRegularFile(json)) continue;
                try {
                    String text = Files.readString(json);
                    JsonObject obj = JsonParser.parseString(text).getAsJsonObject();
                    // Пропускать битые или неванильные? Включаем и модовые для офлайн-видимости
                    String typeStr = obj.has("type") && obj.get("type").isJsonPrimitive()
                            ? obj.get("type").getAsString() : "release";
                    VersionType type = VersionType.fromMojangId(typeStr);
                    cached.add(MinecraftVersion.of(id, type, null, null));
                } catch (Exception ignored) {
                }
            }
        } catch (IOException ignored) {
        }
        return cached;
    }

    private void saveLastSelectedAccount(String accountName) {
        if (preferences == null) return;
        try {
            LauncherPreferences saved = preferences.loadPreferences();
            preferences.savePreferences(new LauncherPreferences(
                    saved.lastSelectedVersion(), accountName,
                    saved.buildsGitUrl(), saved.buildsSourceMode(),
                    saved.yandexDiskLink(), saved.buildsToken(),
                    saved.language(), saved.theme(),
                    saved.customThemeBg(), saved.customThemeAccent()));
        } catch (IOException e) {
            // Некритично
        }
    }

    private final AtomicLong avatarRequestId = new AtomicLong();

    private void updateAvatar(GameProfile profile) {
        long requestId = avatarRequestId.incrementAndGet();
        if (profile == null) {
            avatarView.setVisible(false);
            avatarPlaceholder.setVisible(false);
            return;
        }
        boolean offline = !profile.isElyBy();
        // У офлайн-аккаунта скина нет — в аватаре живёт значок офлайна.
        setPlaceholderAvatar(offline);
        if (profile.skinUrl().isEmpty()) {
            avatarView.setVisible(false);
            avatarPlaceholder.setVisible(true);
            return;
        }
        avatarPlaceholder.setVisible(false);
        skinService.loadAvatarAsync(profile, 64)
                .thenAccept(optImg -> Platform.runLater(() -> {
                    if (requestId != avatarRequestId.get()) {
                        return;
                    }
                    if (optImg.isPresent()) {
                        avatarView.setImage(optImg.get());
                        avatarView.setVisible(true);
                        avatarPlaceholder.setVisible(false);
                    } else if (avatarView.getImage() == null) {
                        avatarView.setVisible(false);
                        avatarPlaceholder.setVisible(true);
                    }
                }));
    }

    /**
     * Заглушка аватара sidebar: значок офлайн-аккаунта либо стандартная
     * голова Стива (её подменит настоящий скин, когда загрузится).
     */
    private void setPlaceholderAvatar(boolean offline) {
        if (avatarPlaceholder == null) return;
        if (offline) {
            avatarPlaceholder.setGraphic(offlineGlyph(22));
            return;
        }
        Image image = defaultHead();
        if (image == null) {
            avatarPlaceholder.setGraphic(
                    Icons.of("users", 20, Color.web("#737B84")));
            return;
        }
        ImageView head = new ImageView(image);
        head.setFitWidth(42);
        head.setFitHeight(42);
        head.setPreserveRatio(true);
        head.setSmooth(true);
        Rectangle clip = new Rectangle(42, 42);
        clip.setArcWidth(10);
        clip.setArcHeight(10);
        head.setClip(clip);
        avatarPlaceholder.setGraphic(head);
    }

    // ------------------------------------------------------------------
    //  Управление аккаунтами
    // ------------------------------------------------------------------

    private void refreshAccounts() {
        try {
            var profiles = accountManager.load();
            suppressSelectionListener = true;
            try {
                accountCombo.getItems().setAll(profiles);

                String selectedUuid = selectedProfile != null
                        ? selectedProfile.uuid().orElse(null) : null;
                String savedName = null;
                if (preferences != null && selectedUuid == null) {
                    savedName = preferences.loadPreferences()
                            .lastSelectedAccount();
                }

                var toSelect = accountManager
                        .resolveSelection(profiles, selectedUuid, savedName)
                        .orElse(null);

                if (toSelect != null) {
                    accountCombo.getSelectionModel().clearSelection();
                    accountCombo.getSelectionModel().select(toSelect);
                    selectedProfile = toSelect;
                }
            } finally {
                suppressSelectionListener = false;
            }
        } catch (IOException e) {
            suppressSelectionListener = false;
        }
        if (selectedProfile != null) {
            updateAvatar(selectedProfile);
        }
        updateSidebarAccount();
    }

    /** Единая точка входа: одна кнопка открывает диалог, где пользователь выбирает Offline или Ely.by. */
    private void onAddAccount() {
        Stage launcherStage = (Stage) root.getScene().getWindow();
        AddAccountDialog.Result res = AddAccountDialog.showDialog(launcherStage);
        if (res == null) return;
        if (res.type() == AddAccountDialog.Type.OFFLINE) {
            createOfflineAccount(res.offlineName());
        } else {
            authenticateElyBy(res.elyUser(), res.elyPass());
        }
    }

    private void createOfflineAccount(String name) {
        if (name == null || name.isBlank()) return;
        Stage launcherStage = (Stage) root.getScene().getWindow();
        try {
            accountManager.createOffline(name);
            refreshAccounts();
            refreshProfilesView();
            for (GameProfile p : accountCombo.getItems()) {
                if (p.name().equals(name.trim())) {
                    accountCombo.getSelectionModel().select(p);
                    selectedProfile = p;
                    saveLastSelectedAccount(p.name());
                    break;
                }
            }
            statusLabel.setText(Lang.tr("account.created", name.trim()));
        } catch (IllegalArgumentException e) {
            ErrorDialog.show(launcherStage, Lang.tr("account.error.title"),
                    e.getMessage());
        } catch (IOException e) {
            ErrorDialog.show(launcherStage, Lang.tr("account.error.title"),
                    Lang.tr("account.create.failed", e.getMessage()));
        }
    }

    private void authenticateElyBy(String user, String pass) {
        Stage launcherStage = (Stage) root.getScene().getWindow();
        statusLabel.setText(Lang.tr("ely.signing"));
        LOG.info(() -> "Ely.by authentication requested for " + user);
        if (addAccountButton != null) addAccountButton.setDisable(true);

        Task<GameProfile> authTask = new Task<>() {
            @Override
            protected GameProfile call() throws Exception {
                return elyAuthService.authenticate(user, pass);
            }
        };
        authTask.setOnSucceeded(e -> {
            GameProfile profile = authTask.getValue();
            try {
                accountManager.saveAuthenticated(profile);
            } catch (IOException ex) {
                // Некритично
            }
            refreshAccounts();
            refreshProfilesView();
            for (GameProfile p : accountCombo.getItems()) {
                if (profile.uuid().isPresent() && p.uuid().isPresent()
                        && p.uuid().get().equals(profile.uuid().get())) {
                    suppressSelectionListener = true;
                    accountCombo.getSelectionModel().select(p);
                    selectedProfile = p;
                    saveLastSelectedAccount(profile.name());
                    suppressSelectionListener = false;
                    break;
                }
            }
            String skinInfo = profile.skinUrl().isPresent()
                    ? Lang.tr("ely.skin", profile.skinModel().orElse("classic"))
                    : Lang.tr("ely.noskin");
            statusLabel.setText(Lang.tr("ely.ok", profile.name(), skinInfo));
            if (addAccountButton != null) addAccountButton.setDisable(false);
        });
        authTask.setOnFailed(e -> {
            String msg = authTask.getException().getMessage();
            if (addAccountButton != null) addAccountButton.setDisable(false);
            UiErrors.fail(statusLabel, launcherStage,
                    Lang.tr("ely.failed", msg),
                    Lang.tr("ely.failed.title"), msg);
        });
        FxTasks.run("ely-auth", authTask);
    }

    // ------------------------------------------------------------------
    //  Панель деталей
    // ------------------------------------------------------------------

    // ------------------------------------------------------------------
    //  Создание инстанса
    // ------------------------------------------------------------------

    /**
     * Открывает диалог «Новый инстанс» — один простой экран с именем
     * инстанса, чипами загрузчиков, списком версий и списком версий
     * загрузчика — и создаёт инстанс при подтверждении.
     * Выбор версии живёт здесь, на главной вкладке.
     */
    private void onNewInstance() {
        onNewInstance(null);
    }

    /**
     * Открывает мастер создания инстанса; источник вызова может
     * предвыбрать загрузчик (клик по «умному бандлу»).
     */
    private void onNewInstance(ModLoaderType initialLoader) {
        if (manifestVersions.isEmpty()) {
            if (versionsLoadFailed) {
                statusLabel.setText(Lang.tr("versions.retry"));
                loadVersions();
            } else {
                statusLabel.setText(Lang.tr("versions.wait"));
            }
            return;
        }
        NewInstanceDialog.Result result = NewInstanceDialog.show(
                (Stage) root.getScene().getWindow(),
                modLoaderRegistry, manifestVersions, initialLoader);
        if (result != null) {
            createInstance(result);
        }
    }

    /**
     * Создаёт инстанс в одной фоновой задаче: устанавливает
     * версию игры/загрузчика, только если она ещё не установлена
     * (пропуск-если-цело: целые файлы не перекачиваются; для уже
     * имеющихся версий сеть вообще не используется) и регистрирует
     * инстанс с собственным игровым каталогом.
     */
    private void createInstance(NewInstanceDialog.Result result) {
        createInstance(result, false);
    }

    /**
     * @param playWhenReady запустить инстанс сразу после создания
     */
    private void createInstance(NewInstanceDialog.Result result,
                                boolean playWhenReady) {
        createInstance(result, playWhenReady, null);
    }

    /**
     * @param playWhenReady запустить инстанс сразу после создания
     * @param copySource    папка, содержимое которой нужно перенести в
     *                      созданную сборку (импорт), либо {@code null}
     */
    private void createInstance(NewInstanceDialog.Result result,
                                boolean playWhenReady,
                                Path copySource) {
        Build build = new Build(
                result.name(),
                result.mcVersion().id(),
                result.type(),
                result.type() == ModLoaderType.VANILLA ? "" : result.loader().loaderVersion());
        BuildRequest request = new BuildRequest(
                build,
                result.mcVersion(),
                result.type() == ModLoaderType.VANILLA ? null : result.loader(),
                List.of());
        String versionId = request.versionId();

        try {
            if (!createBuildUseCase.isBuildAvailable(versionId, request.effectiveName())) {
                statusLabel.setText(Lang.tr("instance.create.failed",
                        "Build already exists: " + request.effectiveName() + " " + versionId));
                ErrorDialog.show((Stage) root.getScene().getWindow(),
                        Lang.tr("instance.create.failed.title"),
                        "Build already exists: " + request.effectiveName()
                                + " (" + versionId + ")");
                return;
            }
        } catch (IOException e) {
            LOG.warning("Build availability check failed, continuing: " + e.getMessage());
        }

        // Несколько инстансов могут делить одну версию (у каждого свои
        // имя, игровой каталог, моды и сборки) — каждое создание
        // делает новый; имя каталога остаётся уникальным
        // автоматически
        statusLabel.setText(Lang.tr("instance.creating",
                request.type() == ModLoaderType.VANILLA ? "vanilla " + request.mcVersion().id()
                        : request.type().displayName() + " " + request.loader().loaderVersion()
                                + " for MC " + request.mcVersion().id()));
        LOG.info(() -> "Creating instance: " + request.effectiveName()
                + " (" + request.versionId() + ")");

        Stage owner = (Stage) root.getScene().getWindow();
        InstallProgressDialog progressDialog = new InstallProgressDialog(owner);
        progressDialog.setTitle(Lang.tr("install.create.title"));
        progressDialog.show();

        Task<ModdedProfile> task = new Task<>() {
            @Override
            protected ModdedProfile call() throws Exception {
                // Весь пайплайн — в CreateBuildUseCase:
                // isVersionDownloaded -> downloadVersion + повторная проверка
                // -> createBuildDirectory + populateBuildDirectories
                ModdedProfile profile = createBuildUseCase.createBuild(
                        request, progressDialog);
                if (copySource != null) {
                    Path gameDir = buildRepository.resolveGameDir(profile);
                    LOG.info(() -> "Copying imported folder " + copySource
                            + " -> " + gameDir);
                    copyDirectoryContents(copySource, gameDir);
                }
                return profile;
            }
        };
        task.setOnSucceeded(e -> {
            ModdedProfile profile = task.getValue();
            progressDialog.onComplete(new InstallationResult(0, 0, 0, 0, 0,
                    List.of()));
            LOG.info(() -> "Instance created: " + profile.name() + " ("
                    + profile.versionId() + ")");
            jumpToInstance(profile);
            statusLabel.setText(Lang.tr("instance.ready", profile.name(),
                    profile.isVanilla() ? ""
                            : Lang.tr("instance.ready.mods")));
            if (playWhenReady) {
                startInstanceLaunch(profile);
            }
        });
        task.setOnFailed(e -> {
            Throwable cause = task.getException();
            progressDialog.onComplete(new InstallationResult(0, 0, 0, 1, 0, List.of()));
            UiErrors.fail(statusLabel, owner,
                    Lang.tr("instance.create.failed", cause.getMessage()),
                    Lang.tr("instance.create.failed.title"), cause);
        });
        FxTasks.run("instance-create", task);
    }

    // ------------------------------------------------------------------
    //  Инстансы: список, запуск, папка, удаление
    // ------------------------------------------------------------------

    /**
     * Перезагружает список инстансов в боковую панель.
     *
     * @param selectId id инстанса для выбора после загрузки, либо null
     */
    private void refreshModdedProfiles(String selectId) {
        instancesLoading = true;
        instancesLoadError = null;
        refreshInstanceCards();
        boolean loaded = false;
        try {
            moddedProfiles = buildRepository.loadProfiles();
            assignCoverIndices();
            if (selectId != null) {
                selectedInstanceId = selectId;
            } else if (selectedInstance() == null) {
                selectedInstanceId = null;
            }
            loaded = true;
        } catch (IOException e) {
            instancesLoadError = e.getMessage() == null
                    ? e.getClass().getSimpleName() : e.getMessage();
            statusLabel.setText(
                    Lang.tr("instances.load.failed", e.getMessage()));
        } finally {
            instancesLoading = false;
            rebuildInstanceFilterChips();
            refreshInstanceCards();
            if (loaded && homeBuildsGrid != null) {
                refreshHomeView();
            }
        }
    }

    /**
     * Окно лаунчера снова активно: перечитывает сборки с диска, чтобы
     * сборка, чью папку удалили в проводнике, исчезла из интерфейса
     * без перезапуска.
     */
    public void onWindowFocused() {
        if (currentView == View.HOME || currentView == View.INSTANCES) {
            refreshModdedProfiles(null);
        }
    }

    /**
     * Открывает игровой каталог выбранного профиля в системном файловом
     * менеджере, чтобы пользователь мог добавить моды, ресурс-паки, шейдеры,
     * миры или вручную проверить логи.
     */
    private void onOpenProfileFolder(ModdedProfile profile) {
        if (profile == null) return;
        try {
            Path dir = buildRepository.resolveGameDir(profile);
            FileSystemBuildRepository.ensureProfileFolders(dir);
            java.awt.Desktop.getDesktop().open(dir.toFile());
            statusLabel.setText(Lang.tr("folder.opened", dir));
        } catch (Exception ex) {
            UiErrors.fail(statusLabel,
                    (Stage) root.getScene().getWindow(),
                    Lang.tr("folder.open.failed", ex.getMessage()),
                    Lang.tr("error.folder.title"), ex);
        }
    }

    /**
     * Открывает диалог редактирования выбранного профиля (отображаемое имя,
     * лимит памяти и доп. JVM-аргументы) и сохраняет изменения.
     * Переименование также переименовывает игровой каталог (моды, сохранения
     * и сборки переезжают вместе); версии остаются фиксированными.
     */
    private void onEditProfile(ModdedProfile profile) {
        if (profile == null) return;

        Path gameDir = buildRepository.resolveGameDir(profile);

        // Модальная панель с вкладками; удаление — через onDeleteProfile
        // (его Alert-подтверждение, как раньше из карточки)
        InstanceSettingsDialog.Result result = InstanceSettingsDialog.show(
                (Stage) root.getScene().getWindow(), profile, gameDir,
                this::onDeleteProfile,
                () -> changeInstanceIcon(profile));
        if (result == null) return;

        try {
            // Переименование также переименовывает папку (моды/сохранения/сборки
            // переезжают вместе), поэтому далее выбираем по новому id
            Optional<ModdedProfile> updated = buildRepository.updateProfile(
                    profile.id(), result.jvmArgs(), result.name(),
                    result.memoryMb());
            if (updated.isPresent()) {
                refreshModdedProfiles(updated.get().id());
                statusLabel.setText(Lang.tr("instance.updated",
                        updated.get().name(),
                        FileSystemBuildRepository.formatMemory(
                                updated.get().memoryMb()),
                        ""));
            }
        } catch (IOException e) {
            UiErrors.fail(statusLabel,
                    (Stage) root.getScene().getWindow(),
                    Lang.tr("instance.update.failed", e.getMessage()),
                    Lang.tr("error.update.title"), e);
        }
    }

    /** Меню массового удаления в шапке страницы сборок. */
    private void showBulkMenu(Button anchor) {
        ContextMenu menu = new ContextMenu();
        MenuItem select = new MenuItem(Lang.tr("bulk.select"));
        select.setOnAction(e -> enterBulkMode());
        MenuItem all = new MenuItem(Lang.tr("bulk.all"));
        all.getStyleClass().add("menu-item-danger");
        all.setOnAction(e -> onDeleteAllBuilds());
        MenuItem keep = new MenuItem(Lang.tr("bulk.keep"));
        keep.setOnAction(e -> onDeleteAllExceptSelected());
        menu.getItems().addAll(select, new SeparatorMenuItem(), all, keep);
        menu.show(anchor, javafx.geometry.Side.BOTTOM, 0, 4);
    }

    /** Панель управления режимом выбора сборок на карточках. */
    private HBox buildBulkBar() {
        Label title = new Label(Lang.tr("bulk.bar.title"));
        title.getStyleClass().add("bulk-bar-title");

        bulkCountLabel = new Label();
        bulkCountLabel.getStyleClass().add("bulk-count");

        Button selectAll = new Button(Lang.tr("bulk.select.all"));
        selectAll.getStyleClass().add("ghost-button");
        selectAll.setOnAction(e -> selectAllVisibleInstances());

        Button clear = new Button(Lang.tr("bulk.clear"));
        clear.getStyleClass().add("ghost-button");
        clear.setOnAction(e -> {
            bulkSelected.clear();
            refreshInstanceCards();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button delete = new Button(Lang.tr("bulk.delete.selected",
                bulkSelected.size()));
        delete.getStyleClass().add("danger-button");
        delete.setId("bulk-delete-button");
        delete.setOnAction(e -> deleteBulkSelected());
        bulkDeleteButton = delete;

        Button exit = new Button(Lang.tr("bulk.exit"));
        exit.getStyleClass().add("ghost-button");
        exit.setOnAction(e -> exitBulkMode());

        HBox bar = new HBox(10, title, bulkCountLabel, selectAll, clear,
                spacer, delete, exit);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("bulk-bar");
        return bar;
    }

    /** Вход в режим выбора: на карточках появляются чекбоксы. */
    private void enterBulkMode() {
        bulkMode = true;
        bulkSelected.clear();
        if (bulkBar != null) {
            bulkBar.setVisible(true);
            bulkBar.setManaged(true);
        }
        refreshInstanceCards();
        updateBulkBar();
    }

    /** Выход из режима выбора без удаления. */
    private void exitBulkMode() {
        bulkMode = false;
        bulkSelected.clear();
        if (bulkBar != null) {
            bulkBar.setVisible(false);
            bulkBar.setManaged(false);
        }
        refreshInstanceCards();
    }

    /** Переключает выбор одной сборки по клику на карточку. */
    private void toggleBulkSelection(String profileId) {
        if (profileId == null) return;
        if (!bulkSelected.remove(profileId)) {
            bulkSelected.add(profileId);
        }
        if (instanceCards != null) {
            for (javafx.scene.Node node : instanceCards.getChildren()) {
                if (profileId.equals(node.getUserData())) {
                    boolean selected = bulkSelected.contains(profileId);
                    node.getStyleClass().remove("instance-card-bulk-selected");
                    if (selected) {
                        node.getStyleClass().add(
                                "instance-card-bulk-selected");
                    }
                    Object check = node.getProperties().get("bulkCheck");
                    if (check instanceof CheckBox box) {
                        box.setSelected(selected);
                    }
                }
            }
        }
        updateBulkBar();
    }

    /** Выбирает все сборки, попадающие под текущий фильтр и поиск. */
    private void selectAllVisibleInstances() {
        for (ModdedProfile profile : shownInstances) {
            bulkSelected.add(profile.id());
        }
        refreshInstanceCards();
    }

    /** Обновляет счётчик и доступность кнопки удаления. */
    private void updateBulkBar() {
        if (bulkCountLabel != null) {
            bulkCountLabel.setText(
                    Lang.tr("bulk.selected.count", bulkSelected.size()));
        }
        if (bulkDeleteButton != null) {
            bulkDeleteButton.setText(Lang.tr("bulk.delete.selected",
                    bulkSelected.size()));
            bulkDeleteButton.setDisable(bulkSelected.isEmpty());
        }
    }

    /** Подтверждение и удаление отмеченных в режиме выбора сборок. */
    private void deleteBulkSelected() {
        if (bulkSelected.isEmpty()) {
            statusLabel.setText(Lang.tr("bulk.none"));
            return;
        }
        List<ModdedProfile> toDelete = new ArrayList<>();
        for (ModdedProfile profile : moddedProfiles) {
            if (bulkSelected.contains(profile.id())) {
                toDelete.add(profile);
            }
        }
        if (toDelete.isEmpty()) {
            statusLabel.setText(Lang.tr("bulk.none"));
            return;
        }
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(Lang.tr("bulk.delete.title"));
        alert.setHeaderText(Lang.tr("bulk.delete.header", toDelete.size()));
        alert.setContentText(Lang.tr("bulk.delete.text"));
        alert.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                deleteProfiles(toDelete);
                exitBulkMode();
            }
        });
    }

    private void onDeleteAllBuilds() {
        if (moddedProfiles.isEmpty()) {
            statusLabel.setText(Lang.tr("bulk.none"));
            return;
        }
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(Lang.tr("bulk.all"));
        alert.setHeaderText(Lang.tr("bulk.all.header", moddedProfiles.size()));
        alert.setContentText(Lang.tr("bulk.all.text"));
        alert.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                deleteProfiles(new ArrayList<>(moddedProfiles));
            }
        });
    }

    private void onDeleteAllExceptSelected() {
        if (moddedProfiles.isEmpty()) {
            statusLabel.setText(Lang.tr("bulk.none"));
            return;
        }
        List<ModdedProfile> toDelete = BulkDeleteDialog.showKeep(
                (Stage) root.getScene().getWindow(),
                new ArrayList<>(moddedProfiles));
        if (toDelete == null) {
            return;
        }
        deleteProfiles(toDelete);
    }

    /** Удаляет переданные сборки и обновляет сетку одним проходом. */
    private void deleteProfiles(List<ModdedProfile> profiles) {
        if (profiles == null || profiles.isEmpty()) {
            return;
        }
        int deleted = 0;
        int failed = 0;
        for (ModdedProfile profile : profiles) {
            try {
                buildRepository.delete(profile.id());
                deleted++;
                if (profile.id().equals(selectedInstanceId)) {
                    selectedInstanceId = null;
                }
            } catch (IOException e) {
                failed++;
                LOG.log(Level.WARNING,
                        "Bulk delete failed: " + profile.name(), e);
            }
        }
        refreshModdedProfiles(null);
        statusLabel.setText(failed == 0
                ? Lang.tr("bulk.done", deleted)
                : Lang.tr("bulk.done.partial", deleted, failed));
    }

    private void onDeleteProfile(ModdedProfile profile) {
        if (profile == null) return;

        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(Lang.tr("instance.delete.title"));
        alert.setHeaderText(
                Lang.tr("instance.delete.header", profile.name()));
        alert.setContentText(
                Lang.tr("instance.delete.text",
                        GameDirectory.defaultDirectory().root()
                                .resolve(profile.gameDirPath())));
        alert.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                try {
                    var keptDir = buildRepository.delete(profile.id());
                    refreshModdedProfiles(null);
                    statusLabel.setText(Lang.tr("instance.delete.done",
                            keptDir.map(d -> Lang.tr("instance.delete.kept", d))
                                    .orElse("")));
                } catch (IOException e) {
                    statusLabel.setText(Lang.tr("instance.delete.failed",
                            e.getMessage()));
                }
            }
        });
    }

    // --- Запуск сборки одним вызовом: BuildLaunchManager владеет
    // проверкой, починкой, Java, командой, процессом и разбором выхода.
    // Здесь только поток, статусы и диалоги.

    /**
     * Общая точка запуска для всех кнопок «Играть» на карточках.
     */
    private void startInstanceLaunch(ModdedProfile profile) {
        // Только одна игра за раз на окно лаунчера — повторная
        // попытка во время запуска игнорируется
        if (versionPlayInFlight) {
            statusLabel.setText(Lang.tr("launch.blocked",
                    launchingStatusText.toLowerCase()));
            return;
        }
        GameProfile account = getOrCreateProfile();
        GameDirectory storage = GameDirectory.defaultDirectory();
        LOG.info(() -> "Launch requested: " + profile.name() + " ("
                + profile.versionId() + ", account="
                + account.name() + (account.isOnline() ? ", online)" : ", offline)"));

        // Попытка запуска сразу блокирует все кнопки «Играть»
        // (до обновления по терминальному колбэку)
        versionPlayInFlight = true;
        lastFailedProfileId = null;
        launchingProgress = -1;
        launchingTotalTasks = 0;
        launchingDetail = "";
        setLaunchStatus(profile.id(), Lang.tr("launch.verifying"),
                LaunchUiState.VERIFYING);
        statusLabel.setText(Lang.tr("launch.verify.status", profile.name()));
        if (account.isElyBy()) {
            statusLabel.setText(Lang.tr("ely.refreshing"));
        }

        Stage owner = (Stage) root.getScene().getWindow();
        // Восстановление не блокирует страницу: диалог немодальный,
        // прогресс дублируется на карточке и в подвале.
        InstallProgressDialog repairDialog = new InstallProgressDialog(
                owner, false);
        repairDialog.setTitle(Lang.tr("install.repair.title", profile.name()));
        InstallationProgress repairProgress =
                new CardRepairProgress(repairDialog);

        Task<Void> launchTask = new Task<>() {
            @Override
            protected Void call() throws Exception {
                buildLaunchManager.launch(profile, account, storage,
                        repairProgress, new BuildLaunchListener() {
                            @Override
                            public void onStage(LaunchStage stage) {
                                Platform.runLater(() -> onLaunchStage(
                                        profile, repairDialog, stage));
                            }

                            @Override
                            public void onFinished() {
                                Platform.runLater(() -> {
                                    refreshLaunchButtons();
                                    statusLabel.setText(Lang.tr(
                                            "launch.exited",
                                            profile.versionId()));
                                });
                            }

                            @Override
                            public void onCrashed(CrashReport report) {
                                LOG.warning(() -> "Game crashed: "
                                        + profile.versionId() + " ("
                                        + report.category() + ", exit "
                                        + report.exitCode() + ")");
                                Platform.runLater(() -> {
                                    lastFailedProfileId = profile.id();
                                    refreshLaunchButtons();
                                    showServerCrashBar(profile, report);
                                    CrashWindow.show(owner, report);
                                });
                            }

                            @Override
                            public void onFailed(String error) {
                                LOG.warning(() -> "Launch failed: "
                                        + profile.versionId() + " — " + error);
                                Platform.runLater(() -> {
                                    lastFailedProfileId = profile.id();
                                    refreshLaunchButtons();
                                    UiErrors.fail(statusLabel, owner, error,
                                            Lang.tr("launch.launch.failed.title"),
                                            error);
                                });
                            }
                        });
                return null;
            }
        };
        launchTask.setOnFailed(e -> {
            lastFailedProfileId = profile.id();
            refreshLaunchButtons();
            Throwable cause = launchTask.getException();
            LOG.log(Level.WARNING, "Launch task failed: "
                    + profile.versionId(), cause);
            UiErrors.fail(statusLabel, owner,
                    Lang.tr("launch.launch.error", cause.getMessage()),
                    Lang.tr("launch.launch.error.title"), cause);
        });
        FxTasks.run("build-launch", launchTask);
    }

    /** Строка статуса и диалог починки по стадии запуска. */
    private void onLaunchStage(ModdedProfile profile,
                               InstallProgressDialog repairDialog,
                               LaunchStage stage) {
        switch (stage) {
            case CHECKING -> {
                launchingProgress = -1;
                setLaunchStatus(profile.id(), Lang.tr("launch.verifying"),
                        LaunchUiState.VERIFYING);
                statusLabel.setText(
                        Lang.tr("launch.verify.status", profile.name()));
            }
            case REPAIRING -> {
                launchingProgress = -1;
                setLaunchStatus(profile.id(), Lang.tr("launch.repairing"),
                        LaunchUiState.REPAIRING);
                statusLabel.setText(
                        Lang.tr("launch.repair.status", profile.name()));
                repairDialog.show();
            }
            case INSTALLING_JAVA -> {
                launchingProgress = -1;
                setLaunchStatus(profile.id(), Lang.tr("launch.installing"),
                        LaunchUiState.INSTALLING_JAVA);
                statusLabel.setText(
                        Lang.tr("launch.java.needed", profile.name()));
            }
            case STARTING -> {
                launchingProgress = -1;
                setLaunchStatus(profile.id(), Lang.tr("launch.launching"),
                        LaunchUiState.STARTING);
                hideFooterProgress();
                statusLabel.setText(
                        Lang.tr("launch.starting", profile.name()));
            }
            case RUNNING -> {
                // Игра успешно стартовала — ошибка прошлой попытки снята
                lastFailedProfileId = null;
                launchingUiState = LaunchUiState.RUNNING;
                launchingStatusText = Lang.tr("card.running");
                launchingProgress = -1;
                hideFooterProgress();
                updateLaunchingCard();
                statusLabel.setText(Lang.tr("launch.running",
                        profile.versionId(), profile.name()));
            }
        }
    }


    private GameProfile getOrCreateProfile() {
        try {
            selectedProfile = accountManager.getOrCreateDefault(selectedProfile);
        } catch (IOException e) {
            // Проваливаемся к профилю в памяти
            selectedProfile = GameProfile.offline("Player");
        }
        return selectedProfile;
    }

    // ------------------------------------------------------------------
    //  Утилиты
    // ------------------------------------------------------------------
}
