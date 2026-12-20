package org.example.launcher.application.cover;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Каталог встроенных обложек сборок: 40 подготовленных Minecraft-пейзажей
 * с шейдерами в {@code /images/covers/library/} — 35 чистых пейзажей и
 * 5 тематических обложек загрузчиков (Forge, NeoForge, Fabric, Quilt,
 * Modrinth). Идентификатор обложки хранится в маркере сборки как
 * {@code library:<id>}; старые {@code photo:<name>} по возможности
 * сопоставляются с подходящей библиотечной обложкой.
 */
public final class BuildCoverCatalog {

    /** Префикс маркера библиотечной обложки в {@code launcher-cover.txt}. */
    public static final String LIBRARY_PREFIX = "library:";
    /** Префикс ресурсного пути библиотечных обложек. */
    public static final String RESOURCE_PREFIX = "/images/covers/library/";

    /** Библиотечная обложка: id, путь к ресурсу и ключ подписи. */
    public record Cover(String id, String resourcePath, String labelKey) {
    }

    private static final String[] IDS = {
            "sakura-summit", "cherry-ridge", "autumn-lake", "autumn-peaks",
            "golden-valley", "sunlit-forest", "deep-forest", "spruce-forest",
            "firefly-forest", "misty-jungle", "jungle-lagoon",
            "terraced-meadow", "golden-hills", "rainbow-hills",
            "misty-hills", "misty-canopy", "sky-islands", "misty-summit",
            "rocky-peaks", "canyon-river", "mesa-canyon", "badlands-coast",
            "sunlit-valley", "lake-sunrise", "golden-lake", "foggy-lake",
            "cavern-falls", "ocean-sunset", "coral-reef", "dusk-ridge",
            "castle-sunset", "castle-lake", "sunlit-village", "aurora-night",
            "crimson-forest",
            "forge-anvil", "neoforge-fox", "fabric-loom",
            "quilt-patchwork", "modrinth-grove"};

    private static final List<Cover> COVERS;
    private static final Map<String, Cover> BY_ID;
    private static final Map<String, String> LEGACY_PHOTOS;

    static {
        java.util.ArrayList<Cover> covers = new java.util.ArrayList<>(IDS.length);
        Map<String, Cover> byId = new LinkedHashMap<>();
        for (String id : IDS) {
            Cover cover = new Cover(id, RESOURCE_PREFIX + id + ".jpg",
                    "cover.photo." + id);
            covers.add(cover);
            byId.put(id, cover);
        }
        COVERS = Collections.unmodifiableList(covers);
        BY_ID = Collections.unmodifiableMap(byId);

        Map<String, String> legacy = new LinkedHashMap<>();
        legacy.put("castle", "castle-sunset");
        legacy.put("vanilla", "sunlit-valley");
        legacy.put("skyblock", "sky-islands");
        legacy.put("forest", "sunlit-forest");
        legacy.put("sunset", "golden-hills");
        legacy.put("cherry", "cherry-ridge");
        legacy.put("night", "aurora-night");
        legacy.put("autumn", "autumn-lake");
        legacy.put("mountain", "misty-summit");
        legacy.put("hero", "lake-sunrise");
        LEGACY_PHOTOS = Collections.unmodifiableMap(legacy);
    }

    private BuildCoverCatalog() {
    }

    /** Все обложки библиотеки в стабильном порядке. */
    public static List<Cover> covers() {
        return COVERS;
    }

    /** Есть ли обложка с таким id в библиотеке. */
    public static boolean isLibraryId(String id) {
        return id != null && BY_ID.containsKey(id);
    }

    /** Обложка по id либо {@code null}, если id неизвестен. */
    public static Cover byId(String id) {
        return id == null ? null : BY_ID.get(id);
    }

    /** Ресурсный путь обложки по id; {@code null} для неизвестного id. */
    public static String resourcePath(String id) {
        Cover cover = byId(id);
        return cover == null ? null : cover.resourcePath();
    }

    /** Ключ локализации подписи обложки; {@code null} для неизвестного id. */
    public static String labelKey(String id) {
        Cover cover = byId(id);
        return cover == null ? null : cover.labelKey();
    }

    /** Маркер для сохранения библиотечной обложки. */
    public static String markerForId(String id) {
        return isLibraryId(id) ? LIBRARY_PREFIX + id : null;
    }

    /** Id библиотечной обложки из маркера {@code library:<id>} или {@code null}. */
    public static String libraryId(String marker) {
        if (marker == null || !marker.startsWith(LIBRARY_PREFIX)) {
            return null;
        }
        String id = marker.substring(LIBRARY_PREFIX.length());
        return isLibraryId(id) ? id : null;
    }

    /**
     * Преобразует устаревший маркер {@code photo:<name>} в id библиотечной
     * обложки. Для {@code hardcore}/{@code update} и неизвестных имён
     * возвращает {@code null}: они получают случайную библиотечную обложку.
     */
    public static String legacyPhotoId(String marker) {
        if (marker == null || !marker.startsWith("photo:")) {
            return null;
        }
        String name = marker.substring("photo:".length());
        return LEGACY_PHOTOS.get(name);
    }
}
