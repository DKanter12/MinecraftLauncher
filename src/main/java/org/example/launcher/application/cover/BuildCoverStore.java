package org.example.launcher.application.cover;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import org.example.launcher.domain.model.ModdedProfile;

/**
 * Назначает и хранит обложки сборок в {@code launcher-cover.txt} внутри
 * игрового каталога сборки. Маркер переезжает вместе с каталогом при
 * переименовании, поэтому выбранная обложка сохраняется после перезапуска.
 * <p>
 * Новые и мигрируемые сборки получают обложку по смыслу: Vanilla — по
 * версии Minecraft, мод-сборки — по названию и загрузчику. Внутри
 * выбранного набора соблюдается равномерность и запрет повторов с
 * соседними карточками. Если у сборки уже есть своя иконка, она
 * используется автоматически. Если запись маркера не удалась, назначение
 * остаётся в памяти, чтобы обновление интерфейса не выбирало новую обложку.
 */
public final class BuildCoverStore {

    public static final String MARKER_FILE = "launcher-cover.txt";
    public static final String CUSTOM = "custom";

    /** Кандидаты пользовательской картинки в каталоге сборки. */
    private static final List<String> CUSTOM_ICON_CANDIDATES = List.of(
            "launcher-icon.png", "launcher-icon.jpg", "launcher-icon.jpeg",
            "icon.png", "icon.jpg", "icon.jpeg", "pack.png",
            "resources/icon.png");

    private final Function<ModdedProfile, Path> gameDirResolver;
    private final Random random;
    /** Назначения, которые не удалось записать на диск. */
    private final Map<String, String> fallbackMarkers =
            new ConcurrentHashMap<>();

    public BuildCoverStore(Function<ModdedProfile, Path> gameDirResolver) {
        this(gameDirResolver, new Random());
    }

    public BuildCoverStore(Function<ModdedProfile, Path> gameDirResolver,
                           Random random) {
        if (gameDirResolver == null) {
            throw new IllegalArgumentException("gameDirResolver");
        }
        this.gameDirResolver = gameDirResolver;
        this.random = random == null ? new Random() : random;
    }

    /**
     * Гарантирует обложку каждой сборке из упорядоченного списка (порядок
     * карточек). Существующие валидные маркеры и пользовательские картинки
     * сохраняются; устаревшие и пустые мигрируют на библиотечные обложки.
     * Возвращает карту {@code id сборки -> маркер обложки}.
     */
    public Map<String, String> ensureAll(List<ModdedProfile> orderedProfiles) {
        Map<String, String> resolved = new LinkedHashMap<>();
        Map<String, Integer> usage = new HashMap<>();
        if (orderedProfiles == null || orderedProfiles.isEmpty()) {
            return resolved;
        }

        // Сначала фиксируем всё, что уже задано: библиотечные маркеры,
        // старые пейзажи, валидные свои картинки и несохранённые назначения.
        for (ModdedProfile profile : orderedProfiles) {
            String raw = readMarker(profile);
            String libraryId = BuildCoverCatalog.libraryId(raw);
            if (libraryId == null) {
                libraryId = BuildCoverCatalog.legacyPhotoId(raw);
            }
            boolean staleLibrary = libraryId != null
                    && isStaleForVersion(profile, libraryId);
            if (libraryId != null && !staleLibrary) {
                resolved.put(profile.id(),
                        BuildCoverCatalog.markerForId(libraryId));
                usage.merge(libraryId, 1, Integer::sum);
                continue;
            }
            if (CUSTOM.equals(raw) && customIcon(profile).isPresent()) {
                resolved.put(profile.id(), CUSTOM);
                continue;
            }
            String fallback = fallbackMarkers.get(profile.id());
            if (CUSTOM.equals(fallback) && customIcon(profile).isPresent()) {
                resolved.put(profile.id(), CUSTOM);
                continue;
            }
            String fallbackId = BuildCoverCatalog.libraryId(fallback);
            if (fallbackId != null
                    && !isStaleForVersion(profile, fallbackId)) {
                resolved.put(profile.id(), fallback);
                usage.merge(fallbackId, 1, Integer::sum);
                continue;
            }
            // Сборка без выбранной обложки (или с устаревшей обложкой
            // другого обновления), но со своей иконкой: используем её.
            if ((isMarkerless(raw) || staleLibrary)
                    && customIcon(profile).isPresent()) {
                resolved.put(profile.id(), CUSTOM);
                persist(profile, CUSTOM);
            }
        }

        // Затем распределяем оставшиеся сборки по порядку: минимальная
        // частота использования и запрет совпадения с соседями.
        for (int i = 0; i < orderedProfiles.size(); i++) {
            ModdedProfile profile = orderedProfiles.get(i);
            if (resolved.containsKey(profile.id())) {
                continue;
            }
            Set<String> neighbors = new HashSet<>();
            if (i > 0) {
                addLibraryId(neighbors, resolved.get(orderedProfiles.get(i - 1).id()));
            }
            if (i + 1 < orderedProfiles.size()) {
                addLibraryId(neighbors, resolved.get(orderedProfiles.get(i + 1).id()));
            }

            String picked = BuildCoverSelector.pick(profile, usage, neighbors,
                    random);
            String marker = BuildCoverCatalog.markerForId(picked);
            resolved.put(profile.id(), marker);
            usage.merge(picked, 1, Integer::sum);
            persist(profile, marker);
        }
        return resolved;
    }

    /**
     * Текущий канонический маркер обложки: {@code library:<id>}, {@code custom}
     * или пустая строка, если обложка ещё не назначена. Старые
     * {@code photo:<name>} возвращаются как соответствующий {@code library:<id>}.
     */
    public String coverMarker(ModdedProfile profile) {
        String raw = readMarker(profile);
        String libraryId = BuildCoverCatalog.libraryId(raw);
        boolean staleLibrary = libraryId != null
                && isStaleForVersion(profile, libraryId);
        if (libraryId != null && !staleLibrary) {
            return BuildCoverCatalog.markerForId(libraryId);
        }
        String legacyId = BuildCoverCatalog.legacyPhotoId(raw);
        boolean staleLegacy = legacyId != null
                && isStaleForVersion(profile, legacyId);
        if (legacyId != null && !staleLegacy) {
            return BuildCoverCatalog.markerForId(legacyId);
        }
        if (CUSTOM.equals(raw) && customIcon(profile).isPresent()) {
            return CUSTOM;
        }
        String fallback = fallbackMarkers.get(profile.id());
        if (CUSTOM.equals(fallback) && customIcon(profile).isPresent()) {
            return CUSTOM;
        }
        String fallbackId = BuildCoverCatalog.libraryId(fallback);
        if (fallbackId != null
                && !isStaleForVersion(profile, fallbackId)) {
            return fallback;
        }
        if ((isMarkerless(raw) || staleLibrary || staleLegacy)
                && customIcon(profile).isPresent()) {
            return CUSTOM;
        }
        return "";
    }

    /** Id библиотечной обложки текущей сборки либо {@code null}. */
    public String coverLibraryId(ModdedProfile profile) {
        return BuildCoverCatalog.libraryId(coverMarker(profile));
    }

    /** Путь к пользовательской картинке сборки, если она существует. */
    public Optional<Path> customIcon(ModdedProfile profile) {
        try {
            Path dir = gameDirResolver.apply(profile);
            if (dir == null) {
                return Optional.empty();
            }
            for (String name : CUSTOM_ICON_CANDIDATES) {
                Path candidate = dir.resolve(name);
                if (Files.isRegularFile(candidate)) {
                    return Optional.of(candidate);
                }
            }
        } catch (RuntimeException ignored) {
            // недоступный каталог — считаем, что своей картинки нет
        }
        return Optional.empty();
    }

    /** Явно выбирает библиотечную обложку и сохраняет маркер. */
    public void selectLibrary(ModdedProfile profile, String id)
            throws IOException {
        String marker = BuildCoverCatalog.markerForId(id);
        if (marker == null) {
            throw new IllegalArgumentException("Unknown cover id: " + id);
        }
        try {
            writeMarker(profile, marker);
            fallbackMarkers.remove(profile.id());
        } catch (RuntimeException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    /** Помечает обложку как пользовательскую картинку и сохраняет маркер. */
    public void selectCustom(ModdedProfile profile) throws IOException {
        try {
            writeMarker(profile, CUSTOM);
            fallbackMarkers.remove(profile.id());
        } catch (RuntimeException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    /** Сохраняет назначение, оставляя его в памяти при ошибке записи. */
    private void persist(ModdedProfile profile, String marker) {
        try {
            writeMarker(profile, marker);
            fallbackMarkers.remove(profile.id());
        } catch (IOException | RuntimeException e) {
            fallbackMarkers.put(profile.id(), marker);
        }
    }

    /** Обложка относится к обновлению новее версии Vanilla-сборки. */
    private static boolean isStaleForVersion(ModdedProfile profile,
                                             String libraryId) {
        return profile.isVanilla()
                && BuildCoverSelector.isAnachronistic(
                        profile.minecraftVersion(), libraryId);
    }

    /** Маркер пуст или не распознан: обложку можно выбрать автоматически. */
    private static boolean isMarkerless(String raw) {
        return raw == null || raw.isBlank()
                || (!CUSTOM.equals(raw)
                && BuildCoverCatalog.libraryId(raw) == null
                && BuildCoverCatalog.legacyPhotoId(raw) == null);
    }

    private static void addLibraryId(Set<String> target, String marker) {
        String id = BuildCoverCatalog.libraryId(marker);
        if (id != null) {
            target.add(id);
        }
    }

    private Path markerPath(ModdedProfile profile) throws IOException {
        try {
            Path dir = gameDirResolver.apply(profile);
            if (dir == null) {
                throw new IOException("Game directory is unavailable");
            }
            return dir.resolve(MARKER_FILE);
        } catch (RuntimeException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    private String readMarker(ModdedProfile profile) {
        try {
            Path marker = markerPath(profile);
            if (Files.isRegularFile(marker)) {
                return Files.readString(marker, StandardCharsets.UTF_8).trim();
            }
        } catch (IOException | RuntimeException ignored) {
            // недоступный каталог — маркера нет
        }
        return "";
    }

    private void writeMarker(ModdedProfile profile, String value)
            throws IOException {
        Path marker = markerPath(profile);
        Files.createDirectories(marker.getParent());
        Files.writeString(marker, value, StandardCharsets.UTF_8);
    }
}
