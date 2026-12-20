package org.example.launcher.application.cover;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.example.launcher.domain.model.ModLoaderType;
import org.example.launcher.domain.model.ModdedProfile;

class BuildCoverStoreTest {

    private static ModdedProfile profile(String id) {
        return profile(id, "Build " + id);
    }

    private static ModdedProfile profile(String id, String name) {
        return profile(id, name, ModLoaderType.FABRIC, "1.21.4");
    }

    private static ModdedProfile profile(String id, String name,
                                         ModLoaderType loader,
                                         String minecraftVersion) {
        boolean vanilla = loader == ModLoaderType.VANILLA;
        return new ModdedProfile(id, name, loader,
                vanilla ? minecraftVersion : "0.16.9", minecraftVersion,
                vanilla ? minecraftVersion
                        : "fabric-loader-0.16.9-" + minecraftVersion,
                "profiles/" + id, List.of(), List.of(), 0,
                "2026-01-01T00:00:00Z", null);
    }

    private static BuildCoverStore store(Path root) {
        return new BuildCoverStore(
                p -> root.resolve(p.id()),
                new Random(123456789L));
    }

    private static void writeMarker(Path root, String id, String value)
            throws IOException {
        Path dir = root.resolve(id);
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(BuildCoverStore.MARKER_FILE), value,
                StandardCharsets.UTF_8);
    }

    private static String readMarker(Path root, String id) throws IOException {
        return Files.readString(
                root.resolve(id).resolve(BuildCoverStore.MARKER_FILE),
                StandardCharsets.UTF_8);
    }

    private static void assertLibraryMarker(String marker) {
        assertNotNull(marker);
        assertNotNull(BuildCoverCatalog.libraryId(marker),
                "Expected library marker, got: " + marker);
    }

    @Test
    void catalogContainsFortyDistinctCoversWithLabels() {
        assertEquals(40, BuildCoverCatalog.covers().size());
        Set<String> ids = new HashSet<>();
        Set<String> labels = new HashSet<>();
        for (BuildCoverCatalog.Cover cover : BuildCoverCatalog.covers()) {
            assertTrue(ids.add(cover.id()), cover.id());
            assertTrue(labels.add(cover.labelKey()), cover.labelKey());
            assertEquals("cover.photo." + cover.id(), cover.labelKey());
            assertEquals("/images/covers/library/" + cover.id() + ".jpg",
                    cover.resourcePath());
        }
        assertEquals(ids.size(), BuildCoverCatalog.covers().size());

        List<String> loaderIds = List.of("forge-anvil", "neoforge-fox",
                "fabric-loom", "quilt-patchwork", "modrinth-grove");
        for (String id : loaderIds) {
            assertTrue(BuildCoverCatalog.isLibraryId(id), id);
        }
        long loaderCount = BuildCoverCatalog.covers().stream()
                .filter(cover -> loaderIds.contains(cover.id()))
                .count();
        assertEquals(5, loaderCount);
        assertEquals(35, BuildCoverCatalog.covers().size() - loaderCount);
    }

    @Test
    void catalogCoversAreRealHighResolutionJpegs() throws IOException {
        for (BuildCoverCatalog.Cover cover : BuildCoverCatalog.covers()) {
            try (InputStream in = BuildCoverStoreTest.class
                    .getResourceAsStream(cover.resourcePath())) {
                assertNotNull(in, "Missing cover resource " + cover.resourcePath());
                BufferedImage image = ImageIO.read(in);
                assertNotNull(image, "Not an image: " + cover.resourcePath());
                assertEquals(1280, image.getWidth(), cover.id());
                assertEquals(720, image.getHeight(), cover.id());
                assertTrue(image.getWidth() >= 1200 && image.getHeight() >= 700);
            }
        }
    }

    @Test
    void loaderLogosAndGrassBlockHaveTransparentBackgrounds() throws IOException {
        Map<String, String> assets = Map.of(
                "FABRIC", "/icons/loader/fabric.png",
                "FORGE", "/icons/loader/forge.png",
                "NEOFORGE", "/icons/loader/neoforge.png",
                "QUILT", "/icons/loader/quilt.png",
                "VANILLA", "/images/brand/grass-block.png");
        for (Map.Entry<String, String> entry : assets.entrySet()) {
            try (InputStream in = BuildCoverStoreTest.class
                    .getResourceAsStream(entry.getValue())) {
                assertNotNull(in, entry.getKey());
                BufferedImage image = ImageIO.read(in);
                assertNotNull(image, entry.getKey());
                int transparent = 0;
                int opaque = 0;
                for (int y = 0; y < image.getHeight(); y += 4) {
                    for (int x = 0; x < image.getWidth(); x += 4) {
                        int alpha = (image.getRGB(x, y) >>> 24) & 0xFF;
                        if (alpha <= 16) {
                            transparent++;
                        } else if (alpha >= 200) {
                            opaque++;
                        }
                    }
                }
                assertTrue(image.getWidth() >= 128 && image.getHeight() >= 128,
                        entry.getKey());
                assertTrue(transparent > 0, "No transparent pixels: " + entry.getKey());
                assertTrue(opaque > 0, "No visible logo pixels: " + entry.getKey());
            }
        }
    }

    @Test
    void legacyPhotoNamesMapToLibraryAndUnknownAreDropped() {
        assertEquals("castle-sunset",
                BuildCoverCatalog.legacyPhotoId("photo:castle"));
        assertEquals("lake-sunrise",
                BuildCoverCatalog.legacyPhotoId("photo:hero"));
        assertNull(BuildCoverCatalog.legacyPhotoId("photo:hardcore"));
        assertNull(BuildCoverCatalog.legacyPhotoId("photo:update"));
        assertNull(BuildCoverCatalog.legacyPhotoId("photo:missing"));
        assertNull(BuildCoverCatalog.libraryId("library:missing"));
        assertEquals("autumn-lake", BuildCoverCatalog.libraryId(
                "library:autumn-lake"));
    }

    @Test
    void assignsOncePersistsAndSurvivesRestart(@TempDir Path tempDir)
            throws IOException {
        List<ModdedProfile> profiles = List.of(
                profile("a"), profile("b"), profile("c"));
        BuildCoverStore first = store(tempDir);
        Map<String, String> assigned = first.ensureAll(profiles);

        for (ModdedProfile p : profiles) {
            String marker = assigned.get(p.id());
            assertLibraryMarker(marker);
            assertEquals(marker, readMarker(tempDir, p.id()));
            assertEquals(marker, first.coverMarker(p));
        }

        // Повторный запуск с тем же каталогом не должен менять выбор.
        BuildCoverStore restarted = store(tempDir);
        Map<String, String> again = restarted.ensureAll(profiles);
        assertEquals(assigned, again);
        for (ModdedProfile p : profiles) {
            assertEquals(assigned.get(p.id()), restarted.coverMarker(p));
        }
    }

    @Test
    void newBuildsUseVariedCoversAndAvoidNeighbors(@TempDir Path tempDir) {
        List<ModdedProfile> profiles = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            profiles.add(profile("p" + i));
        }
        Map<String, String> assigned = store(tempDir).ensureAll(profiles);
        Set<String> pool = new HashSet<>(
                BuildCoverSelector.preferred(profiles.get(0)));
        assertTrue(pool.size() >= 16, "Loader pool: " + pool);

        Map<String, Integer> usage = new HashMap<>();
        String previous = null;
        for (ModdedProfile p : profiles) {
            String id = BuildCoverCatalog.libraryId(assigned.get(p.id()));
            assertNotNull(id);
            assertTrue(pool.contains(id),
                    "Cover outside loader pool: " + id);
            usage.merge(id, 1, Integer::sum);
            assertNotEquals(previous, id, "Neighboring builds repeat cover");
            previous = id;
        }
        assertEquals(pool.size(), usage.size(),
                "All loader pool covers should be used");
        int min = usage.values().stream().mapToInt(Integer::intValue).min()
                .orElse(0);
        int max = usage.values().stream().mapToInt(Integer::intValue).max()
                .orElse(0);
        assertTrue(max - min <= 1,
                "Least-used distribution should stay balanced: " + usage);

        // Первые карточки набора получают разные обложки без повторов.
        Set<String> firstRound = new HashSet<>();
        for (int i = 0; i < pool.size(); i++) {
            assertTrue(firstRound.add(
                    BuildCoverCatalog.libraryId(assigned.get("p" + i))));
        }
    }

    @Test
    void pendingBuildAvoidsExistingNeighbors(@TempDir Path tempDir)
            throws IOException {
        writeMarker(tempDir, "a", "library:sakura-summit");
        writeMarker(tempDir, "c", "library:cherry-ridge");
        List<ModdedProfile> profiles = List.of(
                profile("a"), profile("b"), profile("c"));
        Map<String, String> assigned = store(tempDir).ensureAll(profiles);

        assertEquals("library:sakura-summit", assigned.get("a"));
        assertEquals("library:cherry-ridge", assigned.get("c"));
        String middle = BuildCoverCatalog.libraryId(assigned.get("b"));
        assertNotNull(middle);
        assertNotEquals("sakura-summit", middle);
        assertNotEquals("cherry-ridge", middle);
        assertEquals(assigned.get("b"), readMarker(tempDir, "b"));
    }

    @Test
    void migratesLegacyAndInvalidMarkersButKeepsValidOnes(
            @TempDir Path tempDir) throws IOException {
        writeMarker(tempDir, "legacy", "photo:cherry");
        writeMarker(tempDir, "valid", "library:sakura-summit");
        writeMarker(tempDir, "auto", "auto");
        writeMarker(tempDir, "plain", "plain");
        writeMarker(tempDir, "theme", "theme");
        writeMarker(tempDir, "hardcore", "photo:hardcore");
        writeMarker(tempDir, "update", "photo:update");
        writeMarker(tempDir, "garbage", "not-a-cover");
        writeMarker(tempDir, "empty", "");

        List<ModdedProfile> profiles = List.of(
                profile("legacy"), profile("valid"), profile("auto"),
                profile("plain"), profile("theme"), profile("hardcore"),
                profile("update"), profile("garbage"), profile("empty"));
        Map<String, String> assigned = store(tempDir).ensureAll(profiles);

        assertEquals("library:cherry-ridge", assigned.get("legacy"));
        assertEquals("library:sakura-summit", assigned.get("valid"));
        assertEquals("library:sakura-summit",
                readMarker(tempDir, "valid"));
        for (String id : List.of("auto", "plain", "theme", "hardcore",
                "update", "garbage", "empty")) {
            assertLibraryMarker(assigned.get(id));
            assertEquals(assigned.get(id), readMarker(tempDir, id));
        }
    }

    @Test
    void customCoverStaysWhileImageExistsAndFallsBackWhenDeleted(
            @TempDir Path tempDir) throws IOException {
        writeMarker(tempDir, "custom", "custom");
        Path dir = tempDir.resolve("custom");
        Files.createDirectories(dir);
        Path icon = dir.resolve("icon.png");
        Files.writeString(icon, "fake-png");
        writeMarker(tempDir, "broken", "custom");

        BuildCoverStore store = store(tempDir);
        List<ModdedProfile> profiles = List.of(
                profile("custom"), profile("broken"));
        Map<String, String> assigned = store.ensureAll(profiles);
        assertEquals("custom", assigned.get("custom"));
        assertEquals("custom", store.coverMarker(profiles.get(0)));
        assertEquals(icon, store.customIcon(profiles.get(0)).orElseThrow());
        assertLibraryMarker(assigned.get("broken"));
        assertEquals(assigned.get("broken"), readMarker(tempDir, "broken"));

        Files.delete(icon);
        Map<String, String> afterDelete = store.ensureAll(profiles);
        assertLibraryMarker(afterDelete.get("custom"));
        assertEquals(afterDelete.get("custom"), readMarker(tempDir, "custom"));
    }

    @Test
    void markerlessBuildUsesExistingIconButExplicitCoverIsKept(
            @TempDir Path tempDir) throws IOException {
        writeMarker(tempDir, "manual", "library:golden-valley");
        Path manual = tempDir.resolve("manual");
        Files.createDirectories(manual);
        Files.writeString(manual.resolve("icon.png"), "fake-png");
        Path auto = tempDir.resolve("auto");
        Files.createDirectories(auto);
        Files.writeString(auto.resolve("icon.png"), "fake-png");

        ModdedProfile manualProfile = profile("manual", "Manual");
        ModdedProfile autoProfile = profile("auto", "Auto");
        BuildCoverStore store = store(tempDir);
        Map<String, String> assigned = store.ensureAll(
                List.of(manualProfile, autoProfile));

        assertEquals("library:golden-valley", assigned.get("manual"));
        assertEquals("library:golden-valley", readMarker(tempDir, "manual"));
        assertEquals("custom", assigned.get("auto"));
        assertEquals("custom", readMarker(tempDir, "auto"));
        assertEquals("custom", store.coverMarker(autoProfile));
    }

    @Test
    void vanillaBuildsGetVersionAppropriateCovers(@TempDir Path tempDir)
            throws IOException {
        List<ModdedProfile> profiles = List.of(
                profile("v119", "Ванилла 1.19", ModLoaderType.VANILLA,
                        "1.19.4"),
                profile("v120", "Ванилла 1.20", ModLoaderType.VANILLA,
                        "1.20.1"),
                profile("v116", "Ванилла 1.16", ModLoaderType.VANILLA,
                        "1.16.5"),
                profile("v1214", "Ванилла 1.21.4", ModLoaderType.VANILLA,
                        "1.21.4"));
        Map<String, String> assigned = store(tempDir).ensureAll(profiles);
        for (ModdedProfile p : profiles) {
            String id = BuildCoverCatalog.libraryId(assigned.get(p.id()));
            assertNotNull(id);
            assertTrue(BuildCoverSelector.vanillaCovers(p.minecraftVersion())
                    .contains(id), p.minecraftVersion() + " -> " + id);
            assertEquals(assigned.get(p.id()), readMarker(tempDir, p.id()));
        }
    }

    @Test
    void outdatedFutureVanillaCoverIsMigratedToVersionCover(
            @TempDir Path tempDir) throws IOException {
        writeMarker(tempDir, "v116", "library:sakura-summit");
        ModdedProfile old = profile("v116", "Vanilla 1.16.2",
                ModLoaderType.VANILLA, "1.16.2");
        BuildCoverStore store = store(tempDir);
        Map<String, String> assigned = store.ensureAll(List.of(old));
        assertEquals("library:crimson-forest", assigned.get("v116"));
        assertEquals("library:crimson-forest", readMarker(tempDir, "v116"));
        assertEquals("library:crimson-forest", store.coverMarker(old));
    }

    @Test
    void coverSurvivesRenameBecauseMarkerMovesWithDirectory(
            @TempDir Path tempDir) throws IOException {
        List<ModdedProfile> before = List.of(profile("old-id", "Old"));
        Map<String, String> assigned = store(tempDir).ensureAll(before);
        String marker = assigned.get("old-id");

        Files.move(tempDir.resolve("old-id"), tempDir.resolve("new-id"));
        ModdedProfile renamed = profile("new-id", "New Name");
        Map<String, String> after = store(tempDir).ensureAll(List.of(renamed));
        assertEquals(marker, after.get("new-id"));
        assertEquals(marker, readMarker(tempDir, "new-id"));
    }

    @Test
    void failedMarkerWriteKeepsAssignmentInMemory(@TempDir Path tempDir)
            throws IOException {
        Path blocked = tempDir.resolve("blocked");
        Files.writeString(blocked, "not a directory");
        BuildCoverStore store = new BuildCoverStore(
                p -> blocked.resolve(p.id()), new Random(7L));
        List<ModdedProfile> profiles = List.of(profile("a"), profile("b"));

        Map<String, String> first = store.ensureAll(profiles);
        assertLibraryMarker(first.get("a"));
        assertLibraryMarker(first.get("b"));
        assertNotEquals(first.get("a"), first.get("b"));
        assertFalse(Files.exists(blocked.resolve("a")));

        // Назначение остаётся в памяти, даже если запись на диск не удалась.
        Map<String, String> second = store.ensureAll(profiles);
        assertEquals(first, second);
        assertEquals(first.get("a"), store.coverMarker(profiles.get(0)));
        assertEquals(first.get("b"), store.coverMarker(profiles.get(1)));
    }
}
